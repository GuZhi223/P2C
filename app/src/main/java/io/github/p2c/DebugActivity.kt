package io.github.p2c

import android.Manifest
import android.bluetooth.BluetoothManager
import android.companion.AssociationInfo
import android.companion.CompanionDeviceManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.IntentSender
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.edit
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.*

class DebugActivity : ComponentActivity() {
    private var cardRequest by mutableIntStateOf(0)
    private var setupId by mutableStateOf<String?>(null)
    private val systemDialog = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        finishSetup(it.resultCode == RESULT_OK)
    }
    private fun finishSetup(approved: Boolean) {
        val requested = setupId ?: return
        setupId = null
        if (requested != Bridge.prefs(this).getString("id",null)) return
        val registered = SystemWake.sync(this)
        message(when {
            registered -> "已开启系统唤醒"
            !approved -> "未完成关联，继续使用应用自动连接"
            else -> "系统未能登记唤醒，请查看通信诊断"
        })
        // Reacquire the link released for discovery, including after cancel.
        Bridge.MAIN.postDelayed({ AutoConnect.start(applicationContext,0) },350)
    }
    private fun setupWake() {
        if (setupId != null || AutoConnect.target(this) == null) return
        if (!CoolerService.permitted(this)) return message("请先授权附近设备")
        if (getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled != true)
            return message("请先开启蓝牙")
        if (SystemWake.sync(this)) return message("已开启系统唤醒")
        if (SystemWake.linked(this)) return message("登记失败，请查看通信诊断")
        setupId = Bridge.prefs(this).getString("id",null)
        Store.service?.releaseForSetup()
        try {
            SystemWake.request(this,object: CompanionDeviceManager.Callback() {
                private var launched = false
                override fun onAssociationPending(sender: IntentSender) {
                    if (isDestroyed || setupId == null) return
                    try {
                        launched = true
                        systemDialog.launch(IntentSenderRequest.Builder(sender).build())
                    } catch (e: RuntimeException) { finishSetup(false) }
                }
                override fun onAssociationCreated(info: AssociationInfo) {
                    if (!launched && !isDestroyed) finishSetup(true)
                }
                override fun onFailure(reason: CharSequence?) {
                    if (!isDestroyed && setupId != null) finishSetup(false)
                }
            })
        } catch (e: RuntimeException) {
            SystemWake.report(this,"关联失败 · "+e.javaClass.simpleName)
            finishSetup(false)
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("setupId",setupId)
        super.onSaveInstanceState(outState)
    }
    private fun fallback(intent: Intent) {
        if (intent.action != Bridge.PANEL && intent.action != Bridge.PAGE) return
        val id = intent.getStringExtra("device_id")
        val b = Store.read(this)
        if (Bridge.owns(id) && id == b.getString("id") && b.getBoolean("native") && b.getBoolean("enabled")) {
            cardRequest++
            // A tap on our own card also works when the system hasn't delivered presence yet.
            if (SystemWake.armed(this)) AutoConnect.start(this,0)
            Bridge.log("路由 · 已打开 P2C 本地设备面板")
        } else Bridge.log("卡片进入 P2C 主页")
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        fallback(intent)
    }
    override fun onStart() {
        super.onStart()
        if (setupId == null) AutoConnect.restore(this)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupId = savedInstanceState?.getString("setupId")
        enableEdgeToEdge()
        if (savedInstanceState == null) fallback(intent)
        setContent {
            val night = isSystemInDarkTheme()
            MiuixTheme(colors = if (night) darkColorScheme() else lightColorScheme(
                primary = Color(0xff196cf5), surface = Color(0xfff3f4f7)
            )) { Dashboard() }
        }
    }
    private fun message(s: String) {
        Bridge.log(s)
        Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    }
    private fun start(select: Boolean) {
        try {
            startForegroundService(Intent(this,CoolerService::class.java).putExtra("choose",select))
        } catch (e: RuntimeException) { message("无法启动连接服务 "+e.javaClass.simpleName) }
    }
    @Composable private fun Dashboard() {
        val pager = rememberPagerState(pageCount = { Section.entries.size })
        val scope = rememberCoroutineScope()
        val scrolls = Section.entries.map { rememberScrollState() }
        val home = Section.HOME.ordinal
        var preview by rememberSaveable { mutableStateOf(false) }
        var timerOpen by remember { mutableStateOf(false) }
        var remove by rememberSaveable { mutableStateOf(false) }
        var wakeDialog by rememberSaveable { mutableStateOf(false) }
        val supportsWake = remember { SystemWake.supported(this) }
        var choose by rememberSaveable { mutableStateOf(false) }
        var state by remember { mutableStateOf(Store.read(this)) }
        LaunchedEffect(cardRequest) {
            if (cardRequest > 0) {
                remove=false; wakeDialog=false; timerOpen=false
                pager.scrollToPage(home)
                preview=true
            }
        }
        fun refresh() { state = Store.read(this) }
        LaunchedEffect(Unit) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    refresh()
                    delay(650)
                }
            }
        }
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (CoolerService.permitted(this)) start(choose) else message("请在系统设置中允许访问附近设备")
        }
        fun begin(select: Boolean) {
            choose = select
            if (CoolerService.permitted(this)) start(select)
            else launcher.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.POST_NOTIFICATIONS))
        }
        fun stop() {
            Store.service?.disconnect() ?: run {
                AutoConnect.pause(this@DebugActivity,true)
                stopService(Intent(this@DebugActivity,CoolerService::class.java))
            }
            refresh()
        }
        fun toggle(key: String, on: Boolean) {
            Bridge.prefs(this).edit { putBoolean(key,on) }
            Bridge.log((if (key=="native") "宿主面板" else "独立卡片") + if (on) "已开启" else "已关闭")
            Store.notifyHost(this)
            refresh()
        }
        val running = state.getBoolean("running")
        val b = state
        val data = DisplayState(b)
        // A page may be disposed between swipes. Retain only the draft keyed to this live reading.
        var lightsDraft by remember(b.getLong("session"),b.getString("id"),data.ready,data.powered,data.led) {
            mutableStateOf(LightPanel.Draft())
        }
        fun sendLight(request:Bundle) { Store.light(request); refresh() }
        fun openLights(next:LightPanel.Draft) {
            lightsDraft=next
            scope.launch {
                val index=Section.LIGHTS.ordinal
                scrolls[index].scrollTo(0)
                pager.animateScrollToPage(index)
            }
        }
        val change: (Int) -> Unit = { gear ->
            Store.request(b.getString("id"),b.getLong("session"),gear)
            refresh()
        }
        val remembered = !b.getString("mac").isNullOrBlank()
        val scan = running && !data.ready
        val hasCandidates = !b.getStringArray("nearby").isNullOrEmpty()
        LaunchedEffect(hasCandidates,preview) {
            if (hasCandidates) {
                preview=false
                pager.scrollToPage(home)
                scrolls[home].scrollTo(0)
            }
        }
        val autoWaiting = b.getBoolean("automatic") && running && !data.ready
        val action = if (autoWaiting) "暂停自动连接"
                     else if (running) { if (data.ready) "断开连接" else "取消连接" }
                     else if (remembered) "重新连接" else "开始扫描"
        val press = { if (running) stop() else begin(false) }
        MainPages(pager,scrolls,homeAction={ TimerShortcut(data) { timerOpen=true } }) { section,split,compact ->
            when (section) {
                Section.HOME -> {
                    val spacing=if(compact) 12.dp else 16.dp
                    if (split && !hasCandidates) {
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                            Box(Modifier.weight(1f)) { Device(data,scan,action,press,compact) { preview=true } }
                            Box(Modifier.weight(1f)) { Presets(data,change,compact=false) }
                        }
                    } else {
                        Device(data,scan,action,press,compact) { preview=true }
                    }
                    b.getStringArray("nearby")?.takeIf { it.isNotEmpty() }?.let { devices ->
                        Space()
                        Card(Modifier.fillMaxWidth()) {
                            SmallTitle("选择附近的设备")
                            devices.forEach { mac ->
                                BasicComponent(title="X35 Pro   …"+Bridge.shortAddress(mac),endActions={
                                    TextButton("连接",{ Store.service?.pick(mac) },colors=ButtonDefaults.textButtonColorsPrimary())
                                })
                            }
                        }
                    }
                    if (!hasCandidates) {
                        if (!split) {
                            Spacer(Modifier.height(spacing))
                            Presets(data,change,compact)
                        }
                        Spacer(Modifier.height(spacing))
                        LightShortcuts(data,compact,split,open={ openLights(lightsDraft.open(true)) },
                            onPower={ sendLight(LightPanel.request(b,Lights.POWER,if(it) 1 else 0)) },
                            onEffect={ effect ->
                                if (!data.ready) {
                                    openLights(lightsDraft.preview(effect))
                                } else if (data.canEdit()) {
                                    if (data.led.effect()==effect) openLights(lightsDraft.open(false))
                                    else sendLight(LightPanel.request(b,Lights.EFFECT,effect))
                                }
                            })
                    }
                }
                Section.LIGHTS -> Lighting(b,data,lightsDraft,
                    active=pager.currentPage==Section.LIGHTS.ordinal && !pager.isScrollInProgress,send=::sendLight)
                Section.DIAGNOSTICS -> Diagnostics(b,data,remembered,action,press,
                    active=pager.currentPage==Section.DIAGNOSTICS.ordinal)
                Section.SETTINGS -> Settings(b,remembered,hasCandidates,supportsWake,
                    onAuto={ AutoConnect.setEnabled(this@DebugActivity,it); refresh() },
                    onWake={ wakeDialog=true }, onPreview={ preview=true }, onToggle=::toggle,
                    onChoose={
                        scope.launch {
                            pager.scrollToPage(home)
                            scrolls[home].scrollTo(0)
                            begin(true)
                        }
                    },onRemove={ remove=true })
            }
        }
        if (timerOpen) TimerSheet(b,{timerOpen=false}) { Store.timedOff(it); refresh() }
        if (preview) PanelPreview(b,change,{preview=false},{
            if(hasCandidates) preview=false
            else if (Store.service==null) begin(false)
            else if (!DisplayState(Store.read(this)).ready) stop()
        })
        if (wakeDialog) Dialog(onDismissRequest={wakeDialog=false}) {
            val linked = SystemWake.linked(this@DebugActivity)
            Card(Modifier.fillMaxWidth(),insideMargin=PaddingValues(20.dp)) {
                Text(if (linked) "解除系统关联？" else "开启系统唤醒",fontWeight=FontWeight.Medium,fontSize=19.sp)
                Text(if (linked) "解除后，自动连接需要 P2C 在后台运行。"
                    else "请保持散热器通电，打开蓝牙和系统定位。P2C 会暂时断开连接，方便系统发现这台 X35 Pro。请在系统弹窗中确认关联。",
                    Modifier.padding(vertical=14.dp),color=muted())
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    TextButton("取消",{wakeDialog=false},Modifier.weight(1f))
                    TextButton(if (linked) "解除关联" else "去关联",{
                        wakeDialog=false
                        if (linked) {
                            if (!SystemWake.remove(this@DebugActivity)) message("解除失败，请检查系统设置")
                            AutoConnect.restore(this@DebugActivity)
                        } else setupWake()
                        refresh()
                    },Modifier.weight(1f),colors=ButtonDefaults.textButtonColorsPrimary())
                }
            }
        }
        if (remove) Dialog(onDismissRequest={remove=false}) {
            Card(Modifier.fillMaxWidth(),insideMargin=PaddingValues(20.dp)) {
                Text("移除设备及卡片？",fontWeight=FontWeight.Medium,fontSize=19.sp)
                Text("将断开蓝牙并忘记设备，下次需要重新选择。",Modifier.padding(vertical=14.dp),color=muted())
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    TextButton("取消",{remove=false},Modifier.weight(1f))
                    TextButton("移除",{
                        stop()
                        if (!SystemWake.remove(this@DebugActivity)) message("本地已移除，请在系统设置中解除关联")
                        Bridge.prefs(this@DebugActivity).edit { remove("mac"); remove("id") }
                        Store.publish(this@DebugActivity,Bundle())
                        Bridge.log("已移除本地设备记录")
                        remove=false
                        refresh()
                    },Modifier.weight(1f),colors=ButtonDefaults.textButtonColors(textColor=palette.error))
                }
            }
        }
    }

    @Composable
    private fun Diagnostics(b:Bundle,data:DisplayState,remembered:Boolean,action:String,press:()->Unit,active:Boolean) {
        val log = if (active) Bridge.logs() else ""
        Card(Modifier.fillMaxWidth()) {
            BasicComponent(title="派威 X35 Pro",summary=data.status+if(remembered) "  ·  …"+Bridge.shortAddress(b.getString("mac")) else "",
                endActions={ TextButton(action,press,minWidth=86.dp,insideMargin=PaddingValues(10.dp)) })
            if (data.ready || data.metrics) Readings(data)
        }
        Space()
        Card(Modifier.fillMaxWidth()) {
            BasicComponent(title="查询状态",summary=if(Bridge.fresh(b,"statusAt"))
                "20A6   电源 "+(if(b.getBoolean("on")) "开" else "关")+"   模式 "+b.getInt("mode")+"   档位 "+b.getInt("gear")+
                "\n风扇原值 "+b.getInt("percent")+(if (data.metrics) "   热端温度 "+b.getInt("hot")+" °C" else "")
                else "等待 20A6 状态包",onClick={ Store.service?.refresh() ?: message("请先连接") })
            BasicComponent(title="定时关机",summary=data.timer?.let {
                data.timerHint+"  ·  20A4  "+TimedOff.clock(it.primary())+
                    if(it.extra()>0) " / "+TimedOff.clock(it.extra()) else ""
            } ?: data.timerHint,onClick={ Store.service?.refresh() ?: message("请先连接") })
        }
        Space()
        Card(Modifier.fillMaxWidth()) {
            BasicComponent(title="设备空间",summary=listOf(Store.hostReport,Store.routeReport).filter { it.isNotBlank() }.joinToString("\n"))
            BasicComponent(title="最近一次系统唤醒记录",summary=SystemWake.note(this@DebugActivity).ifBlank { "暂无记录" })
        }
        Space()
        Card(Modifier.fillMaxWidth()) {
            BasicComponent(title="通信日志",summary="最近 100 条",endActions={
                TextButton("复制",{
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("P2C",Bridge.logs()))
                    Toast.makeText(this@DebugActivity,"日志已复制",Toast.LENGTH_SHORT).show()
                })
            })
            SelectionContainer {
                Text(log.ifBlank { "暂无通信记录" },Modifier.padding(18.dp,0.dp,18.dp,18.dp),fontSize=12.sp,fontFamily=FontFamily.Monospace,color=muted())
            }
        }
    }

    @Composable
    private fun Settings(
        b:Bundle,remembered:Boolean,hasCandidates:Boolean,supportsWake:Boolean,
        onAuto:(Boolean)->Unit,onWake:()->Unit,onPreview:()->Unit,onToggle:(String,Boolean)->Unit,
        onChoose:()->Unit,onRemove:()->Unit
    ) {
        GroupTitle("连接")
        Card(Modifier.fillMaxWidth()) {
            val auto = b.getBoolean("autoConnect")
            BasicComponent(title="自动连接",summary=when {
                !auto -> "仅在手动连接时查找设备"
                !remembered -> "首次连接后记住这台散热器"
                b.getBoolean("autoPaused") -> "已暂停，点「重新连接」恢复"
                !CoolerService.permitted(this@DebugActivity) -> "点「重新连接」授予附近设备权限"
                SystemWake.armed(this@DebugActivity) -> "通电或回到附近时自动连接"
                else -> "由 P2C 在后台等待设备通电"
            },startAction={ Leading(Glyph.BLUETOOTH) },
                endActions={ Switch(checked=auto,onCheckedChange=onAuto) },
                onClick={ onAuto(!auto) })
            if (remembered && (auto || SystemWake.linked(this@DebugActivity))) {
                val linked = SystemWake.linked(this@DebugActivity)
                val available = supportsWake && setupId == null &&
                    (linked || (auto && !b.getBoolean("autoPaused") && !hasCandidates))
                HorizontalDivider(Modifier.padding(start=56.dp,end=18.dp))
                BasicComponent(title="系统唤醒",summary=when {
                    !supportsWake -> "此系统不支持配套设备"
                    setupId != null -> "等待系统确认"
                    SystemWake.armed(this@DebugActivity) -> "已开启，退出 P2C 也能等待"
                    linked && (!auto || b.getBoolean("autoPaused")) -> "已关联，等待已暂停"
                    linked -> "未登记成功，请查看通信诊断"
                    b.getBoolean("autoPaused") -> "请先恢复自动连接"
                    else -> "关联后，系统可在设备通电时唤醒 P2C"
                },enabled=available,startAction={ Leading(Glyph.PULSE) },
                    endActions={ Text(if (linked) "管理" else "设置",color=muted(),fontSize=14.sp)
                        Symbol(Glyph.ARROW,18,muted()) },
                    onClick={ if (available) onWake() })
            }
        }
        Row(Modifier.fillMaxWidth().padding(start=6.dp,top=10.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("设备空间",Modifier.weight(1f),fontSize=15.sp,color=muted())
            Row(Modifier.clip(CircleShape).clickable { onPreview() }.padding(horizontal=8.dp).heightIn(min=44.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Text("预览面板",fontSize=14.sp,color=palette.primary)
                Symbol(Glyph.ARROW,16,palette.primary)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            val enabled = b.getBoolean("enabled")
            Setting("显示独立设备卡片",Glyph.CARDS,enabled,true) { onToggle("integration",it) }
            HorizontalDivider(Modifier.padding(start=56.dp,end=18.dp))
            Setting("点击卡片使用宿主面板",Glyph.PANEL,b.getBoolean("native"),enabled) { onToggle("native",it) }
        }
        GroupTitle("设备管理",top=16)
        Card(Modifier.fillMaxWidth()) {
            BasicComponent(title=if (remembered) "重新选择设备" else "查找设备",
                startAction={ Leading(Glyph.BLUETOOTH) },
                endActions={ Symbol(Glyph.ARROW,18,muted()) },onClick=onChoose)
            if (remembered) {
                HorizontalDivider(Modifier.padding(start=56.dp,end=18.dp))
                BasicComponent(title="移除设备及卡片",startAction={ Leading(Glyph.CLOSE) },onClick=onRemove)
            }
        }
    }
}

private val spectrum = Brush.sweepGradient(listOf(Color(0xff7365ff),Color(0xff39afff),
    Color(0xff40dcb3),Color(0xffffc254),Color(0xffff6683),Color(0xffba63ed),Color(0xff7365ff)))

// Illustrations of effects, independent of the device's RGB readings and preview draft.
@Composable
private fun EffectMark(effect:Int,enabled:Boolean,diameter:Int) {
    val brush=remember(effect) {
        when(effect) {
            4 -> Brush.linearGradient(listOf(Color(0xff28dac0),Color(0xff31a5fa),Color(0xff8856fd)))
            9 -> spectrum
            10 -> Brush.linearGradient(listOf(Color(0xffffaf52),Color(0xffff5371)))
            else -> Brush.linearGradient(listOf(Color(0xffb18aff),Color(0xff7350ed)))
        }
    }
    Canvas(Modifier.size(diameter.dp)) {
        val alpha=if(enabled) 1f else .35f
        val r=size.minDimension/2
        when(effect) {
            4 -> {
                val stroke=Stroke(r*.29f,cap=StrokeCap.Round)
                val inset=r*.16f
                for(start in listOf(-40f,140f))
                    drawArc(brush,start,150f,false,Offset(inset,inset),androidx.compose.ui.geometry.Size(2*(r-inset),2*(r-inset)),
                        alpha=alpha,style=stroke)
            }
            10 -> {
                drawCircle(brush,r,alpha=.18f*alpha)
                drawCircle(brush,r*.74f,alpha=.36f*alpha)
                drawCircle(brush,r*.48f,alpha=alpha)
            }
            else -> drawCircle(brush,r*.84f,alpha=alpha,style=Stroke(r*.32f))
        }
    }
}

@Composable
private fun LightShortcuts(data:DisplayState,compact:Boolean,split:Boolean,open:()->Unit,
                           onPower:(Boolean)->Unit,onEffect:(Int)->Unit) {
    val led=data.led?.takeIf { data.powered }
    val inline=split && LocalDensity.current.fontScale<=1.15f
    val hint=if(data.ready) data.ledHint else "离线试色"
    val hintColor=if(data.ledHint=="灯效未确认") palette.error else muted()
    Card(Modifier.fillMaxWidth(),cornerRadius=24.dp,
        insideMargin=PaddingValues(horizontal=16.dp,vertical=if(compact && !inline) 2.dp else 6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=if(inline) 52.dp else 48.dp),verticalAlignment=Alignment.CenterVertically) {
            if(inline) {
                Column(Modifier.widthIn(max=112.dp)) {
                    Text("灯效",fontWeight=FontWeight.Medium,fontSize=18.sp)
                    Text(hint,fontSize=13.sp,color=hintColor)
                }
                Spacer(Modifier.width(12.dp))
            } else {
                Text("灯效",fontWeight=FontWeight.Medium,fontSize=18.sp)
                Spacer(Modifier.width(10.dp))
                Text(hint,Modifier.weight(1f),fontSize=13.sp,color=hintColor)
            }
            if(led!=null) Switch(checked=led.on(),enabled=data.canToggle(),onCheckedChange=onPower,
                modifier=Modifier.semantics { contentDescription="灯效开关" })
            if(inline) EffectButtons(data,true,true,Modifier.weight(1f),onEffect)
            Row(Modifier.clip(CircleShape).clickable(role=Role.Button,onClickLabel="打开全部灯效",onClick=open)
                .heightIn(min=48.dp).padding(start=14.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("全部",fontSize=14.sp,color=muted())
                Symbol(Glyph.ARROW,16,muted())
            }
        }
        if(!inline) EffectButtons(data,false,compact,Modifier.fillMaxWidth().padding(bottom=6.dp),onEffect)
    }
}

@Composable
private fun EffectButtons(data:DisplayState,inline:Boolean,compact:Boolean,modifier:Modifier,onEffect:(Int)->Unit) {
    val enabled=!data.ready || data.canEdit()
    Row(modifier,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        for(effect in listOf(4,9,10,13)) {
            val active=data.powered && data.led?.on()==true && data.led.effect()==effect
            val name=Lights.NAMES[effect]
            val label=if(!data.ready) "试色" else if(active) "调节" else "切换到"
            val tint=if(active) palette.primary else if(enabled) palette.onSurface else muted()
            val button=Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                .background(if(active) palette.primary.copy(alpha=.12f) else Color.Transparent)
                .semantics { selected=active }
                .clickable(enabled=enabled,role=Role.Button,onClickLabel=label+name) { onEffect(effect) }
            if(inline) {
                Row(button.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.Center) {
                    EffectMark(effect,enabled,24)
                    Spacer(Modifier.width(6.dp))
                    Text(name,fontSize=14.sp,color=tint)
                }
            } else {
                Column(button.padding(vertical=if(compact) 6.dp else 8.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    EffectMark(effect,enabled,if(compact) 30 else 36)
                    Spacer(Modifier.height(if(compact) 4.dp else 7.dp))
                    Text(name,fontSize=14.sp,color=tint)
                }
            }
        }
    }
}

@Composable
private fun Lighting(b:Bundle,data:DisplayState,draft:LightPanel.Draft,active:Boolean,send:(Bundle)->Unit) {
    val latestSend by rememberUpdatedState(send)
    val led = data.led
    val canShowPower = data.powered && led != null
    val hint = when {
        !data.ready -> "试试不同颜色与节奏"
        canShowPower && !led.on() -> "开灯后可调整模式和颜色"
        else -> data.ledHint
    }
    Card(Modifier.fillMaxWidth(),cornerRadius=24.dp) {
        Row(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=13.dp),verticalAlignment=Alignment.CenterVertically) {
            Symbol(Glyph.LIGHT,24,palette.primary)
            Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                Text(if (data.ready) "灯效开关" else "离线试色",fontSize=18.sp,fontWeight=FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Text(hint,color=muted(),fontSize=14.sp)
            }
            if (canShowPower) Switch(checked=led.on(),enabled=data.canToggle(),onCheckedChange={
                send(LightPanel.request(b,Lights.POWER,if(it) 1 else 0))
            })
        }
    }
    Space()
    key(draft) {
        AndroidView(factory={ c -> LightPanel(c,{ latestSend(it) },null,draft) },
            modifier=Modifier.fillMaxWidth(),update={ it.render(b); it.setPageActive(active) })
    }
}

@Composable private fun GroupTitle(title:String,top:Int=0) {
    Text(title,Modifier.padding(start=6.dp,top=top.dp,bottom=9.dp),fontSize=15.sp,color=muted())
}
internal val palette @Composable get() = MiuixTheme.colorScheme
@Composable internal fun muted() = if(isSystemInDarkTheme()) Color(0xffabaeb6) else Color(0xff69707e)
@Composable private fun Space() = Spacer(Modifier.height(12.dp))
@Composable internal fun Symbol(kind:Int, size:Int, color:Color) {
    val glyph=remember(kind,color){ Glyph(kind,color.toArgb()) }
    Canvas(Modifier.size(size.dp)) {
        glyph.setBounds(0,0,this.size.width.toInt(),this.size.height.toInt())
        drawIntoCanvas { glyph.draw(it.nativeCanvas) }
    }
}
@Composable private fun Leading(kind:Int) {
    Row { Symbol(kind,22,palette.primary); Spacer(Modifier.width(14.dp)) }
}
@Composable private fun Setting(name:String,kind:Int,on:Boolean,enabled:Boolean,save:(Boolean)->Unit) {
    BasicComponent(title=name,enabled=enabled,startAction={Leading(kind)},
        endActions={ Switch(checked=on,onCheckedChange=save,enabled=enabled) },onClick={if(enabled)save(!on)})
}

@Composable private fun Device(data:DisplayState,scan:Boolean,action:String,press:()->Unit,compact:Boolean,open:()->Unit) {
    val dark=isSystemInDarkTheme()
    val sky=if(dark) listOf(Color(0xff202735),Color(0xff203b58)) else listOf(Color(0xfff6faff),Color(0xffd6eaff))
    val resources=LocalResources.current
    val product=remember(resources){ resources.openRawResource(R.raw.p2c_cooler).use {
        BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=2 })!!.asImageBitmap()
    } }
    val shape=RoundedCornerShape(28.dp)
    Card(Modifier.fillMaxWidth().clip(shape).clickable(role=Role.Button,onClickLabel="打开设备面板",onClick=open),cornerRadius=28.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth().background(Brush.horizontalGradient(sky)).drawBehind {
            val center=Offset(size.width*.758f,size.height*.49f)
            val radius=minOf(size.width*.23f,size.height*.52f)
            drawCircle(Color.White.copy(alpha=if(dark) .035f else .28f),radius,center)
            drawCircle(Color.White.copy(alpha=if(dark) .075f else .55f),radius*1.16f,center,style=Stroke(1.dp.toPx()))
        }) {
            val small=maxWidth<340.dp || resources.configuration.fontScale>1.15f
            val windowHeight=LocalWindowInfo.current.containerSize.height
            val photoLimit=if(compact) 132.dp else with(LocalDensity.current) { (windowHeight.toDp()*.22f).coerceIn(146.dp,200.dp) }
            val photoWidth=(maxWidth * (if(small) .39f else .433f)).coerceAtMost(photoLimit)
            Row(Modifier.fillMaxWidth().padding(start=if(small) 17.dp else 21.dp,end=14.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical=if(compact) 14.dp else 20.dp)) {
                    Text("派威 X35 Pro",fontWeight=FontWeight.SemiBold,color=palette.onSurface,
                        autoSize=androidx.compose.foundation.text.TextAutoSize.StepBased(14.sp,22.sp),maxLines=1)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        if(scan) CircularProgressIndicator(size=13.dp,strokeWidth=2.dp)
                        else Box(Modifier.size(6.dp).background(if(data.ready) Color(0xff15b178) else Color(0xff929eac),CircleShape))
                        Spacer(Modifier.width(7.dp))
                        Text(if(data.status.startsWith("未发现目标")) "未发现设备" else data.status,color=muted(),fontSize=14.sp)
                    }
                    Spacer(Modifier.height(if(compact) 12.dp else if(small) 16.dp else 20.dp))
                    val color=if(scan||data.ready) palette.primary else Color.White
                    Row(Modifier.clip(CircleShape).background(if(scan||data.ready) palette.surfaceContainer else palette.primary)
                        .clickable(role=Role.Button,onClick=press).heightIn(min=44.dp)
                        .padding(horizontal=if(small) 13.dp else 18.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(!small) {
                            Symbol(Glyph.BLUETOOTH,17,color)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(action,color=color,fontWeight=FontWeight.Medium,fontSize=15.sp)
                    }
                }
                Image(product,"派威 X35 Pro 散热器",Modifier.padding(vertical=if(compact) 8.dp else 12.dp).width(photoWidth).aspectRatio(1f))
            }
        }
        Readings(data,compact)
    }
}
@Composable private fun Readings(data:DisplayState,compact:Boolean=false) {
    val resources=LocalResources.current
    val icons=intArrayOf(R.drawable.p2c_temperature,R.drawable.p2c_power,R.drawable.p2c_fan)
    val ink=muted()
    // Preserve the original white strokes, turning the black tile into a faint, themed backing.
    val filter=remember(ink) { ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        0f,0f,0f,0f,ink.red*255,
        0f,0f,0f,0f,ink.green*255,
        0f,0f,0f,0f,ink.blue*255,
        .9f,0f,0f,1f,-229.5f
    ))) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=6.dp,vertical=if(compact) 10.dp else 16.dp)) {
      val iconsFit = maxWidth/3 >= 26.dp + with(LocalDensity.current){13.sp.toDp()*4}
      Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        icons.forEachIndexed { i,icon ->
            if(i>0) Spacer(Modifier.width(1.dp).height(30.dp).background(muted().copy(alpha=.14f)))
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                Row(verticalAlignment=Alignment.CenterVertically){
                    if(iconsFit) {
                        val symbol=remember(icon,resources){ BitmapFactory.decodeResource(resources,icon,BitmapFactory.Options().apply {
                            inSampleSize=intArrayOf(16,8,1)[i]
                        }).asImageBitmap() }
                        Image(symbol,null,Modifier.size(20.dp),colorFilter=filter)
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(DisplayState.NAMES[i],maxLines=1,color=ink,
                        autoSize=androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp,13.sp))
                }
                Spacer(Modifier.height(if(compact) 4.dp else 7.dp))
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(data.values[i],maxLines=1,fontWeight=FontWeight.SemiBold,
                        color=if(data.values[i]=="—") ink else palette.onSurface,
                        autoSize=androidx.compose.foundation.text.TextAutoSize.StepBased(11.sp,23.sp),
                        modifier=Modifier.weight(1f,fill=false).alignByBaseline())
                    Spacer(Modifier.width(4.dp))
                    Text(DisplayState.UNITS[i],fontSize=12.sp,color=muted(),modifier=Modifier.alignByBaseline())
                }
            }
        }
      }
    }
}
@Composable private fun Presets(data:DisplayState,change:(Int)->Unit,compact:Boolean) {
    Card(Modifier.fillMaxWidth(),cornerRadius=24.dp,insideMargin=PaddingValues(horizontal=16.dp,vertical=if(compact) 14.dp else 16.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("散热模式",Modifier.weight(1f),fontWeight=FontWeight.Medium,fontSize=18.sp)
            if(data.pending>0) {
                CircularProgressIndicator(size=15.dp,strokeWidth=2.dp)
                Spacer(Modifier.width(7.dp))
            }
            Text(data.hint,color=if(data.hint=="切换未确认")palette.error else muted(),fontSize=13.sp)
        }
        Spacer(Modifier.height(if(compact) 10.dp else 16.dp))
        for (choices in listOf(1..3,Protocol.RAGE..Protocol.SMART)) {
            if(choices.first==Protocol.RAGE) Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            choices.forEach { gear ->
                val active=data.selected==gear
                val enabled=data.enabled(gear)
                val tint=if(active) Color.White else if(enabled)palette.onSurface else muted()
                val base by animateColorAsState(if(active) palette.primary else if(isSystemInDarkTheme()) Color(0xff343437) else palette.surface)
                val item=Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(base)
                    .semantics{selected=active}.clickable(enabled=enabled,role=Role.Button){change(gear)}
                if (gear>=Protocol.RAGE) {
                    BoxWithConstraints(item.heightIn(min=48.dp).padding(5.dp),contentAlignment=Alignment.Center) {
                        val iconFits = maxWidth >= 28.dp + with(LocalDensity.current){ 15.sp.toDp()*4 }
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            if (iconFits) {
                                Symbol(Glyph.modeIcon(gear),22,tint)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(Protocol.LABELS[gear],maxLines=1,color=tint,
                                autoSize=androidx.compose.foundation.text.TextAutoSize.StepBased(12.sp,15.sp))
                        }
                    }
                } else Column(item.padding(vertical=if(compact) 8.dp else 11.dp),horizontalAlignment=Alignment.CenterHorizontally){
                    Symbol(gear,23,tint)
                    Spacer(Modifier.height(if(compact) 4.dp else 7.dp))
                    Text(Protocol.LABELS[gear],fontSize=15.sp,color=tint)
                }
            }
            }
        }
    }
}
@Composable private fun TimerShortcut(data:DisplayState,open:()->Unit) {
    val active=data.timer!=null && data.timer.option()>0
    val color=if(active) palette.primary else muted()
    Row(Modifier.clip(CircleShape).background(if(active) color.copy(alpha=.11f) else palette.surfaceContainer)
        .clickable(role=Role.Button,onClickLabel="设置定时关机",onClick=open)
        .heightIn(min=44.dp).padding(horizontal=14.dp,vertical=8.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Symbol(Glyph.TIMER,19,color)
        Spacer(Modifier.width(6.dp))
        Text(if(data.timing || active || data.timerHint.contains("未确认")) data.timerHint else "定时关机",
            color=color,fontSize=14.sp,fontWeight=FontWeight.Medium)
    }
}

@Composable private fun TimerSheet(b:Bundle,close:()->Unit,send:(Bundle)->Unit) {
    val latestSend by rememberUpdatedState(send)
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.BottomCenter){
            Box(Modifier.matchParentSize().clickable(interactionSource=null,indication=null,onClick=close))
            AndroidView(factory={ c -> TimerPanel(c,{ latestSend(it) },close) },
                modifier=Modifier.safeDrawingPadding().padding(horizontal=12.dp,vertical=12.dp)
                    .widthIn(max=540.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState()),
                update={ it.render(b) })
        }
    }
}

@Composable private fun PanelPreview(b:Bundle,change:(Int)->Unit,close:()->Unit,connect:()->Unit){
    val latestChange by rememberUpdatedState(change)
    val latestConnect by rememberUpdatedState(connect)
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        val window=(LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(.36f) }
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.BottomCenter){
            Box(Modifier.matchParentSize().clickable(interactionSource=null,indication=null,onClick=close))
            AndroidView(factory={ c ->
                val sheet=Controls(c,{ latestChange(it) },{ Store.light(it) },{ Store.timedOff(it) },close,{ latestConnect() },true)
                sheet.setPhoto(c.resources.openRawResource(R.raw.p2c_cooler).use {
                    BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply {inSampleSize=2})
                })
                sheet.scrollContainer()
            },modifier=Modifier.safeDrawingPadding().padding(horizontal=16.dp,vertical=14.dp).widthIn(max=568.dp).fillMaxWidth(),
                update={ (it.getChildAt(0) as Controls).render(b) })
        }
    }
}
