package com.sleepin.schedule.ui.screens

import androidx.activity.compose.*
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
            val card=Modifier.fillMaxWidth().glass(20.dp,.54f,1.dp)
            Column(card.padding(start=18.dp,end=18.dp,top=14.dp,bottom=7.dp)) {
                        Row {
                            Txt("切换周次", 14, bold=true, mod = Modifier.weight(1f))
                            Txt("第${kotlin.math.round(n).toInt()}周", 14, purple, true, Modifier.bounceHit { if(visible)select(3) })
                        }
                        Slider(
                            n,
                            { n = it },
                            enabled = total > 1,
                            valueRange = 1f..total.coerceAtLeast(2).toFloat(),
                            onValueChangeFinished = { if(visible) go(n.toInt()) },
                            thumb = {
                                Box(Modifier.size(25.dp).shadow(3.dp,CircleShape)
                                    .background(Color.White,CircleShape)
                                    .border(1.dp,Color(0xffd4d9e9),CircleShape))
                            },
                            track = {
                                Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                                    val fraction=((n-1f)/(total-1).coerceAtLeast(1)).coerceIn(0f,1f)
                                    val edge=androidx.compose.ui.geometry.Offset(0f,center.y)
                                    drawLine(Color(0xffdfe2ef),edge,edge.copy(x=size.width),size.height,StrokeCap.Round)
                                    if(fraction>0f) drawLine(purple,edge,edge.copy(x=size.width*fraction),size.height,StrokeCap.Round)
                                    if(total in 2..26) for(i in 1 until total-1) {
                                        drawCircle(Color.White.copy(.7f),1.dp.toPx(),edge.copy(x=i*size.width/(total-1)))
                                    }
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(10.dp))
            Column(card.padding(horizontal=15.dp)){
                listOf("上课时间","课表设置","开学日期","切换周次").forEachIndexed{i,t->
                    if (i>0) HorizontalDivider(Modifier.padding(start=40.dp),.5.dp,slate.copy(.16f))
                    Row(Modifier.fillMaxWidth().height(54.dp).hit{ select(i) },verticalAlignment=Alignment.CenterVertically){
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
                Txt("回到本周",14,ocean,true,Modifier.glass(24.dp,.66f,2.dp).hit(back).padding(14.dp,9.dp))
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
                                if(n!=null)Box(Modifier.size(39.dp).hit{go(n)}
                                    .background(if(week==n)ocean else Color.White.copy(.63f),CircleShape),Alignment.Center){
                                    Txt("$n",16,if(week==n)Color.White else midnight,week==n)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
