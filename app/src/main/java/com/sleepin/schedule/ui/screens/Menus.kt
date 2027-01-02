package com.sleepin.schedule.ui.screens

import androidx.activity.compose.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import kotlin.math.roundToInt
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*

internal val purple = ocean
internal val sheet = mist

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickMenu(visible: Boolean, week: Int, total: Int, go: (Int) -> Unit, close: () -> Unit, select: (Int) -> Unit) {
    if (!visible) return
    var n by remember(week) {mutableFloatStateOf(week.toFloat())}
    FloatPanel(close,true){
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(10.dp)){
            val card=Modifier.fillMaxWidth().glass(22.dp,.39f,1.dp)
            Column(card.padding(start=18.dp,end=18.dp,top=14.dp,bottom=7.dp)) {
                        Row {
                            Txt("切换周次", 14, bold=true, mod = Modifier.weight(1f))
                            Txt("第${kotlin.math.round(n).toInt()}周", 15, purple, true, Modifier.finishPanel { if(visible)select(3) })
                        }
                        if(total>1){
                            val view=LocalView.current
                            val currentGo by rememberUpdatedState(go)
                            val f by animateFloatAsState((n-1)/(total-1),spring(.88f,930f),label="weekProgress")
                            Canvas(Modifier.fillMaxWidth().height(50.dp).semantics{
                                progressBarRangeInfo=ProgressBarRangeInfo(n,1f..total.toFloat(),total-2)
                                setProgress{currentGo(it.roundToInt().coerceIn(1,total));true}
                            }.pointerInput(total){
                                awaitEachGesture{
                                    val down=awaitFirstDown()
                                    fun seek(x:Float){
                                        val pad=14.dp.toPx()
                                        val next=1f+((x-pad)/(size.width-2*pad).coerceAtLeast(1f)).coerceIn(0f,1f)*(total-1)
                                        if(n.roundToInt()!=next.roundToInt())view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                        n=next
                                    }
                                    seek(down.position.x)
                                    down.consume()
                                    var up=false
                                    while(!up){
                                        val p=awaitPointerEvent().changes.firstOrNull{it.id==down.id}?:break
                                        if(p.isConsumed)break
                                        seek(p.position.x)
                                        up=!p.pressed
                                        p.consume()
                                    }
                                    if(up)currentGo(n.roundToInt()) else n=week.toFloat()
                                }
                            }){
                                val start=center.copy(x=14.dp.toPx())
                                val end=center.copy(x=size.width-start.x)
                                val point=start.copy(x=start.x+(end.x-start.x)*f)
                                drawLine(slate.copy(.14f),start,end,5.dp.toPx(),StrokeCap.Round)
                                drawLine(ocean,start,point,5.dp.toPx(),StrokeCap.Round)
                                drawCircle(slate.copy(.15f),14.dp.toPx(),point.copy(y=point.y+1.dp.toPx()))
                                drawCircle(Color.White,13.dp.toPx(),point)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
            Column(card.padding(horizontal=15.dp)){
                listOf("上课时间","课表设置","开学日期","切换周次").forEachIndexed{i,t->
                    if (i>0) HorizontalDivider(Modifier.padding(start=40.dp),.5.dp,slate.copy(.16f))
                    Row(Modifier.fillMaxWidth().height(54.dp).finishPanel{ select(i) },verticalAlignment=Alignment.CenterVertically){
                        Box(Modifier.size(30.dp).background(ocean.copy(.09f),CircleShape),Alignment.Center){
                            Mark(listOf("节数","课表设置","周数","新建")[i],16,ocean)
                        }
                        Spacer(Modifier.width(12.dp))
                        Txt(t,16,midnight,mod=Modifier.weight(1f))
                        Mark("下级",14,slate.copy(.55f))
                    }
                }
            }
        }
    }
}

@Composable
fun WeekPopup(week:Int,total:Int,go:(Int)->Unit,back:()->Unit,close:()->Unit) {
    FloatPanel(close) {
        Column(Modifier.fillMaxWidth().padding(18.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Txt("切换周次",20,midnight,true,Modifier.weight(1f))
                Txt("回到本周",14,ocean,true,Modifier.finishPanel(back).glass(24.dp,.66f,2.dp).padding(14.dp,9.dp))
            }
            Spacer(Modifier.height(14.dp))
            val scroll=rememberScrollState()
            val density=LocalDensity.current
            LaunchedEffect(Unit){scroll.scrollTo(with(density){(46.dp*((week-1)/5-2).coerceAtLeast(0)).roundToPx()})}
            Column(Modifier.heightIn(max=280.dp).verticalScroll(scroll)){
                (1..total).chunked(5).forEach { nums->
                    Row(Modifier.fillMaxWidth()){
                        repeat(5){ j->
                            val n=nums.getOrNull(j)
                            Box(Modifier.weight(1f).height(46.dp),Alignment.Center){
                                if(n!=null)Box(Modifier.size(44.dp).finishPanel{go(n)}.padding(2.dp)
                                    .then(if(week==n)Modifier.glass(22.dp,1f,5.dp,ocean) else Modifier),Alignment.Center){
                                    Txt("$n",17,if(week==n)Color.White else midnight,week==n)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
