package io.github.p2c;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.*;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import java.util.*;

@SuppressLint("MissingPermission")
public final class CoolerService extends Service {
    private final Handler loop=new Handler(Looper.getMainLooper());
    private final Handler deadline=new Handler(Looper.getMainLooper());
    private final Handler confirm=new Handler(Looper.getMainLooper());
    private final Map<String,BluetoothDevice> nearby=new LinkedHashMap<>();
    private final ArrayDeque<byte[]> writes=new ArrayDeque<>();
    private BluetoothLeScanner scanner;
    private ScanCallback scan;
    private BluetoothGatt link;
    private BluetoothGattCharacteristic tx,rx;
    private byte[] busy;
    private String mac,id,phase="未连接",result="";
    private long session,statusAt,metricsAt,connectedAt,disconnectedAt;
    private int retry;
    private boolean subscribed,restoring,manualScan,automatic,waitingBluetooth;
    private boolean listening;
    private Protocol.Status status;
    private Protocol.Metrics metrics;
    private Protocol.Change pending;
    private Lights.Change lighting;
    private byte[] led;
    private long ledAt;
    private String ledResult="";
    private TimedOff.Change timing;
    private int timingFrom;
    private byte[] timer;
    private long timerAt;
    private String timerResult="";

    static boolean permitted(Context c){
        return c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED
            && c.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)==PackageManager.PERMISSION_GRANTED;
    }
    private static long now(){return SystemClock.elapsedRealtime();}
    private static String hex(byte[] b){
        StringBuilder s=new StringBuilder();
        for(byte v:b) s.append(String.format(Locale.ROOT,"%02X ",v&255));
        return s.toString();
    }
    private void emit(){
        Bundle b=new Bundle();
        b.putLong("session",session);
        b.putLong("connectedAt",connectedAt);
        b.putLong("disconnectedAt",disconnectedAt);
        b.putString("id",id);
        b.putString("phase",phase);
        b.putString("result",result);
        b.putInt("pending",pending==null?0:pending.target);
        b.putBoolean("lighting",lighting!=null);
        b.putBoolean("timing",timing!=null);
        b.putString("timerResult",timerResult);
        if(timer!=null){b.putByteArray("timer",timer);b.putLong("timerAt",timerAt);}
        b.putBoolean("automatic",automatic);
        b.putString("ledResult",ledResult);
        if(led!=null){b.putByteArray("led",led);b.putLong("ledAt",ledAt);}
        b.putStringArray("nearby",nearby.keySet().toArray(new String[0]));
        if(status!=null){
            b.putLong("statusAt",statusAt);
            b.putBoolean("known",status.known());
            b.putString("label",status.label());
            b.putInt("mode",status.mode());
            b.putInt("gear",status.gear());
            b.putInt("percent",status.percent());
            b.putBoolean("on",status.on());
        }
        if(metrics!=null){
            b.putLong("metricsAt",metricsAt);
            b.putInt("cold",metrics.cold());
            b.putInt("hot",metrics.hot());
            b.putInt("watts",metrics.watts());
            b.putInt("rpm",metrics.rpm());
        }
        Store.publish(this,b);
    }
    private void phase(String s){phase=s; Bridge.log(s); emit();}
    private void guard(Runnable action){
        try{action.run();} catch(RuntimeException e){fail("蓝牙异常 "+e.getClass().getSimpleName());}
    }
    private void timeout(int ms,String message){
        deadline.removeCallbacksAndMessages(null);
        deadline.postDelayed(()->fail(message),ms);
    }
    private void stopScan(){
        ScanCallback old=scan;
        scan=null;
        try{if(old!=null) scanner.stopScan(old);}catch(RuntimeException ignored){}
    }
    private void reset(){
        session=SystemClock.elapsedRealtimeNanos();
        loop.removeCallbacksAndMessages(null);
        deadline.removeCallbacksAndMessages(null);
        confirm.removeCallbacksAndMessages(null);
        stopScan();
        BluetoothGatt old=link;
        link=null;
        if(old!=null){
            try{old.disconnect();}catch(RuntimeException ignored){}
            try{old.close();}catch(RuntimeException ignored){}
        }
        if(changing())Bridge.log("连接中断，切换未确认");
        timing=null;timer=null;timerAt=0;timerResult="";
        lighting=null;led=null;ledAt=0;ledResult="";restoring=false;
        result="";
        pending=null; busy=null; tx=null; rx=null; subscribed=false;
        if(id!=null)disconnectedAt=System.currentTimeMillis();
        status=null; metrics=null; writes.clear(); id=null; nearby.clear();
    }
    private boolean canWait(){
        return !manualScan && mac!=null && mac.equals(AutoConnect.target(this)) && permitted(this);
    }
    private void finishConnection(String why){
        automatic=false;
        waitingBluetooth=false;
        reset();
        phase(why);
        stopSelf();
    }
    private void fail(String why){
        if(!canWait()){finishConnection(why);return;}
        reset();
        automatic=true;
        // Back off on repeated connection/scan errors. A dormant, filtered scan has no timer.
        int delay=2<<Math.min(retry,5);
        retry=Math.min(retry+1,5);
        Bridge.log(why+" · "+delay+" 秒后自动重试");
        phase("等待自动连接");
        loop.postDelayed(()->guard(()->beginScan(false)),delay*1000L);
    }
    private final BroadcastReceiver radio=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(!BluetoothAdapter.ACTION_STATE_CHANGED.equals(i.getAction()))return;
            guard(()->{
                BluetoothManager manager=getSystemService(BluetoothManager.class);
                BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
                if(adapter==null || !permitted(c)){finishConnection("请检查蓝牙权限");return;}
                int state=adapter.getState();
                if(state==BluetoothAdapter.STATE_ON && waitingBluetooth && canWait()){
                    beginScan(false);
                }else if((state==BluetoothAdapter.STATE_TURNING_OFF || state==BluetoothAdapter.STATE_OFF)
                        && !waitingBluetooth){
                    if(canWait())waitForBluetooth();
                    else finishConnection("蓝牙已关闭");
                }
            });
        }
    };
    private void waitForBluetooth(){
        if(SystemWake.armed(this)){finishConnection("等待蓝牙开启");return;}
        reset();
        automatic=true;
        waitingBluetooth=true;
        phase("等待蓝牙开启");
    }
    @Override public void onCreate(){
        super.onCreate();
        Store.service=this;
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("ble","散热器连接",NotificationManager.IMPORTANCE_LOW));
    }
    @Override public int onStartCommand(Intent i,int flags,int startId){
        boolean resume=i==null || i.getBooleanExtra("automatic",false);
        if(resume && (link!=null || scan!=null || !nearby.isEmpty() || automatic))return START_STICKY;
        if(resume && AutoConnect.target(this)==null){stopSelf(startId);return START_NOT_STICKY;}
        if(resume && i!=null){
            int wakeId=i.getIntExtra("wakeId",0);
            if(!Bridge.prefs(this).getString("id","").equals(i.getStringExtra("targetId"))
                    || (wakeId!=0 && !SystemWake.accepts(this,wakeId))){
                stopSelf(startId);return START_NOT_STICKY;
            }
        }
        if(i!=null && i.hasExtra("scanId")){
            if(link!=null || scan!=null || !nearby.isEmpty())return START_NOT_STICKY;
            Bundle b=Store.read(this);
            if(!b.getBoolean("enabled") || !b.getBoolean("native") ||
                !b.getString("id","").equals(i.getStringExtra("scanId"))){
                stopSelf(startId);return START_NOT_STICKY;
            }
        }
        if(!permitted(this)){finishConnection("请授予附近设备权限");return START_NOT_STICKY;}
        try{
            PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,DebugActivity.class),PendingIntent.FLAG_IMMUTABLE);
            startForeground(35,new Notification.Builder(this,"ble").setSmallIcon(R.drawable.p2c)
                .setContentTitle("P2C · X35 Pro").setContentText("点按查看连接或断开设备")
                .setContentIntent(open).setOngoing(true).build());
            if(!listening){
                registerReceiver(radio,new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),RECEIVER_EXPORTED);
                listening=true;
            }
        }catch(RuntimeException e){
            if(resume)SystemWake.report(this,"后台服务受限，点「重新连接」 · "+e.getClass().getSimpleName());
            finishConnection("连接服务受限 · "+e.getClass().getSimpleName());
            return START_NOT_STICKY;
        }
        boolean choose=i!=null && i.getBooleanExtra("choose",false);
        if(!resume)AutoConnect.pause(this,choose);
        retry=0;automatic=resume;
        mac=Bridge.prefs(this).getString("mac",null);
        guard(()->beginScan(choose));
        return AutoConnect.enabled(this)?START_STICKY:START_NOT_STICKY;
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){
        if(listening)unregisterReceiver(radio);
        automatic=false;
        reset();
        Store.service=null;
        if(phase.startsWith("已连接") || phase.startsWith("正在") || phase.startsWith("等待") || phase.startsWith("选择")) phase="已断开";
        emit();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
    void disconnect(){
        AutoConnect.pause(this,true);
        finishConnection("已断开");
    }
    void releaseForSetup(){
        finishConnection("等待系统关联");
    }
    void cancelAutomatic(){
        if(automatic)finishConnection("已断开");
    }
    private void beginScan(boolean choose){
        reset();
        manualScan=choose;
        waitingBluetooth=false;
        if(automatic && !canWait()){finishConnection("自动连接已停止");return;}
        BluetoothManager manager=getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
        if(adapter==null){finishConnection("设备不支持蓝牙");return;}
        if(!adapter.isEnabled()){
            if(canWait())waitForBluetooth();
            else finishConnection("请开启蓝牙");
            return;
        }
        scanner=adapter.getBluetoothLeScanner();
        if(scanner==null){fail("扫描器不可用");return;}
        phase(automatic?"等待 X35 Pro 上线":"正在扫描 X35 Pro");
        scan=new ScanCallback(){
            @Override public void onScanFailed(int error){
                loop.post(()->{if(scan==this)fail("扫描失败 "+error);});
            }
            @Override public void onScanResult(int type,ScanResult r){
                if(r.getScanRecord()==null || !Protocol.candidate(r.getScanRecord().getDeviceName())) return;
                loop.post(()->{if(scan==this)guard(()->found(r));});
            }
        };
        List<ScanFilter> filters=!choose && BluetoothAdapter.checkBluetoothAddress(mac)
            ?Collections.singletonList(new ScanFilter.Builder().setDeviceAddress(mac).build()):null;
        int mode=automatic?ScanSettings.SCAN_MODE_LOW_POWER:ScanSettings.SCAN_MODE_LOW_LATENCY;
        scanner.startScan(filters,new ScanSettings.Builder().setScanMode(mode).build(),scan);
        if(automatic){
            // Catch short power interruptions even if Android hasn't reported a disappearance.
            // Once idle, CDM owns the wait; no foreground service or periodic rescan needed.
            if(SystemWake.armed(this))loop.postDelayed(()->{
                if(scan!=null && automatic && SystemWake.sync(this)){
                    SystemWake.report(this,"未收到目标广播，交回系统等待");
                    finishConnection("系统等待中");
                }
            },25000);
            return;
        }
        loop.postDelayed(()->{
            if(scan==null)return;
            stopScan();
            if(nearby.isEmpty()) fail("未发现目标，请检查供电或重新选择设备");
            else {phase("选择附近的 X35 Pro");timeout(60000,"选择超时");}
        },15000);
    }
    private void found(ScanResult r){
        String address=r.getDevice().getAddress();
        if(!manualScan && mac!=null){
            if(mac.equals(address)) connect(r.getDevice());
            return;
        }
        if(nearby.size()<12 && nearby.putIfAbsent(address,r.getDevice())==null){
            Bridge.log("候选 …"+Bridge.shortAddress(address)+"  "+r.getRssi()+" dBm");
            phase("选择附近的 X35 Pro");
        }
    }
    void pick(String address){
        BluetoothDevice d=nearby.get(address);
        if(d!=null) guard(()->connect(d));
    }
    private void connect(BluetoothDevice d){
        reset();
        mac=d.getAddress();
        phase("正在连接 …"+Bridge.shortAddress(mac));
        link=d.connectGatt(this,false,callback,BluetoothDevice.TRANSPORT_LE);
        if(link==null){fail("连接请求被拒绝");return;}
        timeout(15000,"连接超时");
    }
    private void dispatch(BluetoothGatt g,Runnable task){
        loop.post(()->{if(link==g)guard(task);});
    }
    private final BluetoothGattCallback callback=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt g,int code,int state){
            dispatch(g,()->{
                if(code!=0 || state==BluetoothProfile.STATE_DISCONNECTED){fail("连接断开 "+code);return;}
                if(state==BluetoothProfile.STATE_CONNECTED){
                    phase("正在发现服务");
                    if(!g.discoverServices())fail("无法发现服务");else timeout(10000,"服务发现超时");
                }
            });
        }
        @Override public void onServicesDiscovered(BluetoothGatt g,int code){
            dispatch(g,()->subscribe(g,code));
        }
        @Override public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor d,int code){
            dispatch(g,()->{
                if(rx==null || d.getCharacteristic()!=rx || !Protocol.CCCD.equals(d.getUuid()) || subscribed)return;
                if(code!=0){fail("订阅失败 "+code);return;}
                subscribed=true;
                phase("正在等待 20A6 回读");
                deadline.removeCallbacksAndMessages(null);
                long s=session;
                loop.postDelayed(()->{if(session==s)guard(CoolerService.this::poll);},200);
                loop.postDelayed(()->{if(session==s && id==null)fail("未收到有效 20A6");},8500);
            });
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] value){
            dispatch(g,()->{if(c==rx && subscribed) receive(value);});
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic c,int code){
            dispatch(g,()->{
                if(c!=tx || busy==null)return;
                if(code!=0){fail("写入失败 "+code);return;}
                deadline.removeCallbacksAndMessages(null);
                int cmd=Protocol.command(busy);
                busy=null;
                if(pending!=null) pending.written(cmd);
                if(lighting!=null && lighting.written(cmd)){
                    loop.postDelayed(()->guard(()->{
                        if(lighting==null)return;
                        writes.add(Protocol.frame(Lights.QUERY));
                        pump();
                    }),220);
                    return;
                }
                if(restoring && (cmd==0x200a || cmd==0x2009))
                    loop.postDelayed(()->guard(CoolerService.this::pump),10);
                else pump();
            });
        }
    };
    private void subscribe(BluetoothGatt g,int code){
        BluetoothGattService service=g.getService(Protocol.SERVICE);
        if(code!=0 || service==null){fail("未找到目标服务 "+code);return;}
        tx=service.getCharacteristic(Protocol.WRITE);
        rx=service.getCharacteristic(Protocol.NOTIFY);
        if(tx==null || rx==null || (tx.getProperties()&12)==0 || (rx.getProperties()&48)==0){
            fail("特征或读写属性不匹配");return;
        }
        Bridge.log("GATT write="+tx.getProperties()+" notify="+rx.getProperties());
        BluetoothGattDescriptor d=rx.getDescriptor(Protocol.CCCD);
        byte[] enable=(rx.getProperties()&16)!=0 ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                                                  : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
        if(d==null || !g.setCharacteristicNotification(rx,true) || g.writeDescriptor(d,enable)!=BluetoothStatusCodes.SUCCESS){
            fail("无法开启通知");return;
        }
        timeout(6000,"订阅超时");
    }
    private void poll(){
        if(!subscribed)return;
        if(status!=null && now()-statusAt>=Bridge.FRESH){fail("状态回读过期");return;}
        if(pending==null) refresh();
        loop.postDelayed(()->guard(this::poll),2500);
    }
    private boolean changing(){return pending!=null || lighting!=null || timing!=null;}
    void refresh(){
        if(!subscribed || changing() || busy!=null || !writes.isEmpty())return;
        writes.add(Protocol.frame(Protocol.STATUS)); writes.add(Protocol.frame(Protocol.METRICS));
        writes.add(Protocol.frame(Lights.QUERY));
        writes.add(Protocol.frame(TimedOff.QUERY));
        guard(this::pump);
    }
    private boolean canSendTimer(int from){
        TimedOff.State base=TimedOff.decode(timer);
        return id!=null && status!=null && status.known() && status.on() && now()-statusAt<Bridge.FRESH &&
            base!=null && now()-timerAt<Bridge.FRESH && base.option()==from;
    }
    void timedOff(int option,int duration,int from){
        if(changing() || !canSendTimer(from)){
            Bridge.log("定时请求过期或设备忙");return;
        }
        timing=TimedOff.Change.create(option,duration);
        if(timing==null){Bridge.log("拒绝不支持的定时时长");return;}
        timingFrom=from;
        writes.clear();
        writes.add(timing.frame());
        writes.add(Protocol.frame(TimedOff.QUERY));
        timerResult="等待定时回读";
        emit();
        guard(this::pump);
    }
    void light(int command,int[] payload,byte[] base){
        if(id==null || status==null || !status.known() || now()-statusAt>=Bridge.FRESH ||
            changing() || led==null || now()-ledAt>=Bridge.FRESH ||
            !Arrays.equals(base,led)){
            Bridge.log("灯效请求过期或设备忙");return;
        }
        lighting=Lights.Change.create(Lights.decode(led),status.on(),command,payload);
        if(lighting==null){Bridge.log("拒绝不支持的灯效设置");return;}
        writes.clear();
        writes.add(lighting.frame());
        ledResult="等待灯效回读";
        emit();
        guard(this::pump);
    }
    void change(int gear){
        if(id==null || status==null || !status.known() || !Protocol.allowed(gear,status.on())
            || now()-statusAt>=Bridge.FRESH || changing()){
            Bridge.log("当前无法切档");return;
        }
        pending=new Protocol.Change(gear);
        Bridge.log("切换至"+Protocol.LABELS[gear]+"，等待设备回读");
        restoring=!status.on();
        writes.clear();
        Collections.addAll(writes,pending.sequence(status.on()));
        result="等待设备确认";
        emit();
        guard(this::pump);
    }
    private void pump(){
        if(busy!=null || writes.isEmpty())return;
        busy=writes.removeFirst();
        // A polling write may have been in flight when the user pressed Apply.
        if(Protocol.command(busy)==TimedOff.SET && (timing==null || !canSendTimer(timingFrom))){
            busy=null;writes.clear();timing=null;
            timerResult="定时未确认，设备状态已变化或过期";Bridge.log(timerResult);emit();refresh();return;
        }
        int type=(tx.getProperties()&BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0 ?
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        Bridge.log("TX "+hex(busy));
        if(link.writeCharacteristic(tx,busy,type)!=BluetoothStatusCodes.SUCCESS){fail("系统拒绝写入");return;}
        timeout(4500,"写入回调超时");
        if(Protocol.command(busy)==TimedOff.QUERY && timing!=null){
            TimedOff.Change sent=timing;
            sent.querySent();
            confirm.postDelayed(()->{
                if(timing!=sent)return;
                timing=null;timerResult="定时未确认，请检查回读";
                Bridge.log(timerResult);emit();refresh();
            },3500);
        }
        if(Protocol.command(busy)==Lights.QUERY && lighting!=null){
            lighting.querySent();
            confirm.postDelayed(()->{
                if(lighting!=null){
                    lighting=null;ledResult="灯效未确认，请检查回读";Bridge.log(ledResult);emit();refresh();
                }
            },3500);
        }
        if(Protocol.command(busy)==Protocol.STATUS && pending!=null && pending.awaiting){
            confirm.postDelayed(()->{
                if(pending!=null){
                    pending=null; result="切换未确认，请检查回读";Bridge.log(result);emit();refresh();
                }
            },3500);
        }
    }
    private void receive(byte[] value){
        int cmd=Protocol.command(value);
        Bridge.log("RX "+hex(value));
        if(cmd==Protocol.STATUS){
            Protocol.Status s=Protocol.status(value);
            if(s==null){Bridge.log("20A6 长度不足");return;}
            if(pending==null && status!=null && (s.on()!=status.on() ||
                s.mode()!=status.mode() || s.gear()!=status.gear())) result="";
            if(status!=null && status.on()!=s.on()){led=null;ledResult="";timer=null;timerResult="";}
            status=s;statusAt=now();
            if(id==null && s.known()){
                id=Store.remember(this,mac);
                connectedAt=System.currentTimeMillis();
                manualScan=false;
                if(AutoConnect.paused(this))AutoConnect.pause(this,false);
                if(automatic && SystemWake.armed(this))SystemWake.report(this,"已收到 20A6，自动连接成功");
                automatic=false;retry=0;
                phase="已连接"; Bridge.log("已同步 20A6");
            }
            if(!s.known()) Bridge.log("未知模式或档位，暂停控制");
            if(pending!=null && pending.confirms(s)){
                result="回读确认 · "+s.label();
                Bridge.log(result);pending=null;confirm.removeCallbacksAndMessages(null);
            }
        }else if(cmd==Lights.QUERY || cmd==Lights.COMPAT){
            Lights.State s=Lights.decode(value);
            if(s==null){
                Bridge.log("未知灯效或回包布局，暂停灯效控制");
                led=null;ledResult="灯效数据不支持";
            }else{
                if(lighting==null && !s.equals(Lights.decode(led)))ledResult="";
                led=value.clone();ledAt=now();
                if(lighting!=null && lighting.confirms(s)){
                    lighting=null;confirm.removeCallbacksAndMessages(null);
                    ledResult="灯效回读确认";Bridge.log(ledResult);
                }
            }
        }else if(cmd==TimedOff.QUERY){
            TimedOff.State s=TimedOff.decode(value);
            if(s==null){
                timer=null;timerResult="定时数据不支持";Bridge.log(timerResult);
            }else{
                if(timing==null && (timer==null || !s.equals(TimedOff.decode(timer))))timerResult="";
                timer=value.clone();timerAt=now();
                if(timing!=null && timing.confirms(s)){
                    timing=null;confirm.removeCallbacksAndMessages(null);
                    timerResult="定时回读确认 · "+s.label();Bridge.log(timerResult);
                }
            }
        }else if(cmd==Protocol.METRICS){
            Protocol.Metrics m=Protocol.metrics(value);
            if(m==null){Bridge.log("20A5 长度不足");return;}
            metrics=m;metricsAt=now();
        }else{
            if(cmd==-1)Bridge.log("丢弃长度、帧头或校验异常的数据");
            return;
        }
        emit();
    }
}
