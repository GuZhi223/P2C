package io.github.p2c

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text

internal enum class Section(val label:String, val title:String, val icon:Int) {
    HOME("首页", "P2C", Glyph.HOME),
    LIGHTS("灯效", "灯效", Glyph.LIGHT),
    DIAGNOSTICS("诊断", "通信诊断", Glyph.PULSE),
    SETTINGS("设置", "设置", Glyph.SETTINGS)
}

@Composable
internal fun MainPages(
    pager: PagerState,
    scrolls: List<ScrollState>,
    homeAction: @Composable () -> Unit,
    content: @Composable ColumnScope.(Section, Boolean, Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    val go: (Int) -> Unit = { index ->
        scope.launch {
            if (index == pager.settledPage && !pager.isScrollInProgress) scrolls[index].animateScrollTo(0)
            else pager.animateScrollToPage(index)
        }
    }
    BackHandler(pager.currentPage != Section.HOME.ordinal) { go(Section.HOME.ordinal) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rail = maxWidth >= 600.dp && maxWidth > maxHeight && maxHeight >= 320.dp
        Scaffold(bottomBar = {
            if (!rail) Box(Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(start=22.dp,end=22.dp,top=6.dp,bottom=10.dp),
                contentAlignment=Alignment.Center) {
                Destinations(pager, false, go)
            }
        }) { padding ->
            Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                verticalAlignment=Alignment.CenterVertically) {
                if (rail) Destinations(pager, true, go)
                HorizontalPager(
                    state=pager,
                    modifier=Modifier.weight(1f).fillMaxHeight(),
                    key={ Section.entries[it].name }
                ) { i ->
                    val section = Section.entries[i]
                    BoxWithConstraints(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
                        val split = section==Section.HOME && maxWidth>=648.dp
                        val compact = section==Section.HOME && maxHeight<745.dp
                        Column(Modifier.widthIn(max=if (split) 948.dp else 600.dp).fillMaxWidth().verticalScroll(scrolls[i])
                            .padding(horizontal=16.dp).padding(top=if(compact) 8.dp else 16.dp,bottom=if(compact) 12.dp else 20.dp)) {
                            Row(Modifier.fillMaxWidth().padding(start=5.dp,end=5.dp,bottom=if(compact) 10.dp else 18.dp)
                                .heightIn(min=if(compact) 38.dp else 46.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Text(section.title,Modifier.weight(1f),fontSize=if(compact) 28.sp else 31.sp,
                                    fontWeight=FontWeight.SemiBold)
                                if (section == Section.HOME) homeAction()
                                if (section == Section.DIAGNOSTICS)
                                    Text(BuildConfig.VERSION_NAME + "  Debug",color=muted(),fontSize=13.sp)
                            }
                            content(section,split,compact)
                        }
                    }
                }
            }
        }
    }
}

// The moving highlight reads the actual pager offset, including a partially cancelled swipe.
@Composable
private fun Destinations(pager:PagerState,rail:Boolean,go:(Int)->Unit) {
    val shape = RoundedCornerShape(36.dp)
    val dark = isSystemInDarkTheme()
    val highlight = palette.primary.copy(alpha=if(dark) .17f else .10f)
    val base = if (rail) Modifier.padding(start=12.dp,top=6.dp,bottom=6.dp).width(76.dp)
        .heightIn(max=344.dp).fillMaxHeight()
        else Modifier.widthIn(max=390.dp).fillMaxWidth()
    val bar = base.shadow(7.dp,shape,ambientColor=Color(0x40213962),spotColor=Color(0x40213962))
        .background(palette.surfaceContainer,shape).padding(5.dp).selectableGroup().drawBehind {
            val count = Section.entries.size
            val position = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f,count-1f)
            val cell = if(rail) Size(size.width,size.height/count) else Size(size.width/count,size.height)
            val y = if(rail) position*cell.height else 0f
            val x = if(rail) 0f else cell.width * (if(layoutDirection==LayoutDirection.Rtl) count-1-position else position)
            drawRoundRect(highlight,Offset(x,y),cell,CornerRadius(size.minDimension/2f))
        }
    if (rail) Column(bar) {
        Section.entries.forEach { tab ->
            Destination(tab,pager.currentPage==tab.ordinal,go,Modifier.weight(1f).fillMaxWidth())
        }
    } else Row(bar,verticalAlignment=Alignment.CenterVertically) {
        Section.entries.forEach { tab ->
            Destination(tab,pager.currentPage==tab.ordinal,go,Modifier.weight(1f).heightIn(min=56.dp))
        }
    }
}

@Composable
private fun Destination(section:Section,selected:Boolean,go:(Int)->Unit,modifier:Modifier) {
    val accent = if (isSystemInDarkTheme()) Color(0xff93c2ff) else Color(0xff105dce)
    val tint by animateColorAsState(if(selected) accent else muted())
    Column(modifier.clip(RoundedCornerShape(32.dp))
        .selectable(selected=selected,role=Role.Tab,onClick={go(section.ordinal)})
        .padding(vertical=5.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
        Symbol(section.icon,23,tint)
        Spacer(Modifier.height(3.dp))
        Text(section.label,color=tint,fontSize=12.sp,lineHeight=15.sp,maxLines=1,
            fontWeight=if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}
