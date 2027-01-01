package com.sleepin.schedule.ui.screens

import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sleepin.schedule.data.local.*
import com.sleepin.schedule.domain.*
import com.sleepin.schedule.ui.*
import com.sleepin.schedule.ui.theme.ScheduleColors
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch


import java.time.temporal.TemporalAdjusters
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import android.os.Build

internal val ocean = Color(0xff1265d6)
internal val midnight = Color(0xff182741)
internal val slate = Color(0xff526683)
internal val mist = Color(0xfff3f8ff)

internal fun Modifier.air()=drawWithCache {
    val base=Brush.linearGradient(listOf(Color(0xffe3f1ff),Color(0xfff6f8ff),Color(0xffd8e4fb)))
    fun pool(c:Long,x:Float,y:Float,r:Float)=Brush.radialGradient(
        listOf(Color(c),Color(c).copy(0f)),Offset(size.width*x,size.height*y),size.width*r)
    val pools=listOf(pool(0xa5a6caff,.95f,.08f,.85f),pool(0x9fe4cfff,-.1f,.45f,.94f),
        pool(0x89a1eadf,1.08f,.67f,.88f),pool(0xb8ffdfce,.25f,1f,.83f))
    onDrawBehind { drawRect(base);pools.forEach {drawRect(it)} }
}

internal fun Modifier.glass(radius:Dp=22.dp, opacity:Float=.66f, lift:Dp=6.dp, tint:Color=Color.White):Modifier {
    val shape=RoundedCornerShape(radius)
    val shade=Color(0xff354d75).copy(.24f)
    val edge=Brush.linearGradient(0f to Color.White.copy(.99f),.32f to Color.White.copy(.56f),
        .67f to Color.White.copy(.19f),1f to Color.White.copy(.9f))
    val fill=Brush.linearGradient(listOf(lerp(tint,Color.White,if(tint==ocean).13f else .30f).copy((opacity+.13f).coerceAtMost(1f)),
        tint.copy(opacity),lerp(tint,mist,.16f).copy((opacity-.08f).coerceAtLeast(.1f))))
    // One outline for both elevation and clipping, with a direct subpixel rim.
    return shadow(lift,shape,true,shade,shade).drawWithCache {
        val line=.75.dp.toPx()
        val r=radius.toPx().coerceAtMost(size.minDimension/2)
        val inset=Offset(line/2,line/2)
        val inner=androidx.compose.ui.geometry.Size((size.width-line).coerceAtLeast(0f),(size.height-line).coerceAtLeast(0f))
        val corner=androidx.compose.ui.geometry.CornerRadius((r-line/2).coerceAtLeast(0f))
        val stroke=androidx.compose.ui.graphics.drawscope.Stroke(line)
        onDrawWithContent {
            drawRect(fill)
            drawContent()
            drawRoundRect(edge,inset,inner,corner,style=stroke)
        }
    }
}

// Capture the scrolling content once, then replay only its top strip under the fixed header.
@Composable internal fun FrostHeader(
    modifier:Modifier, height:Dp, scroll:ScrollState,
    header:@Composable ()->Unit, body:@Composable ()->Unit
) {
    val layer=rememberGraphicsLayer()
    val modern=Build.VERSION.SDK_INT>=31
    val moving by remember(scroll){derivedStateOf{scroll.value>0}}
    Box(modifier){
        Box(Modifier.fillMaxSize().then(if(modern && moving)Modifier.drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            clipRect(top=height.toPx()) { drawLayer(layer) }
        } else Modifier.drawWithContent {
            clipRect(top=height.toPx()) { this@drawWithContent.drawContent() }
        })){ body() }
        Box(Modifier.fillMaxWidth().height(height).clipToBounds()){
            if(moving && modern) {
                Canvas(Modifier.matchParentSize().blur(15.dp).graphicsLayer{alpha=.16f}) {
                    if(scroll.value>0)drawLayer(layer)
                }

            }
            header()
        }
    }
}

internal class PanelDepth {
    val stack=mutableStateListOf<Any>()
    val count get()=stack.size
}
internal val LocalPanelDepth=staticCompositionLocalOf<PanelDepth>{error("Missing scene")}

// Blur the edge-to-edge host. Some OEM dialog surfaces exclude the cutout on both sides.
@Composable internal fun GlassScene(content:@Composable ()->Unit){
    val depth=remember{PanelDepth()}
    val radius=with(LocalDensity.current){11.dp.toPx()}
    val effect=remember(radius){
        if(Build.VERSION.SDK_INT>=31) BlurEffect(radius,radius,TileMode.Clamp) else null
    }
    val dim=animateFloatAsState(if(depth.count>0).17f else 0f,spring(.97f,690f),label="dim")
    CompositionLocalProvider(LocalPanelDepth provides depth) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            renderEffect=if(depth.count>0)effect else null
        }.drawWithContent {
            drawContent()
            if(dim.value>0f)drawRect(midnight.copy(dim.value))
        }) { content() }
    }
}

@Composable internal fun WindowFrost() {
    val window=(LocalView.current.parent as? DialogWindowProvider)?.window
    LaunchedEffect(window) {
        window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        if(window!=null && Build.VERSION.SDK_INT>=30){
            window.attributes=window.attributes.apply {
                setFitInsetsTypes(0)
                layoutInDisplayCutoutMode=android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                width=android.view.WindowManager.LayoutParams.MATCH_PARENT
                height=android.view.WindowManager.LayoutParams.MATCH_PARENT
            }
        }
        androidx.compose.runtime.withFrameNanos { }
        window?.let {
            androidx.core.view.WindowCompat.getInsetsController(it,it.decorView).apply {
                isAppearanceLightStatusBars=true
                isAppearanceLightNavigationBars=true
            }
        }

    }
}

internal val LocalPullHandle=staticCompositionLocalOf<Modifier>{Modifier}

@Composable internal fun FloatPanel(close:()->Unit, bottom:Boolean=false, content:@Composable ColumnScope.()->Unit) {
    val depth=LocalPanelDepth.current
    val token=remember{Any()}
    DisposableEffect(depth,token){
        depth.stack.add(token)
        onDispose { depth.stack.remove(token) }
    }
    val covered=depth.stack.lastOrNull()?.let{it!==token}?:false
    val visibility=animateFloatAsState(if(covered)0f else 1f,spring(.93f,810f),label="panelStack")
    var shown by remember{mutableStateOf(false)}
    val progress=remember{Animatable(0f)}
    val scope=rememberCoroutineScope()
    fun dismiss(){
        if(shown){
            shown=false
            scope.launch {progress.animateTo(0f,spring(.95f,780f));close()}
        }
    }
    Dialog(onDismissRequest=::dismiss,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        WindowFrost()
        LaunchedEffect(Unit){shown=true;progress.animateTo(1f,spring(.84f,460f))}
        var pull by remember{mutableFloatStateOf(0f)}
        var dragging by remember{mutableStateOf(false)}
        val threshold=with(LocalDensity.current){64.dp.toPx()}
        val offset by animateFloatAsState(pull,if(dragging)snap() else spring(.84f,545f),label="pull")
        val handle=Modifier.draggable(rememberDraggableState{pull=(pull+it).coerceAtLeast(0f)},Orientation.Vertical,
            onDragStarted={dragging=true},onDragStopped={v->
                dragging=false
                if(pull>threshold||v>threshold*9f)dismiss() else pull=0f
            })
        Box(Modifier.fillMaxSize()
            .pointerInput(Unit){detectTapGestures{dismiss()}}
            .systemBarsPadding().imePadding().padding(horizontal=14.dp, vertical=12.dp),
            if(bottom) Alignment.BottomCenter else Alignment.Center){
            Column(Modifier.widthIn(max=if(bottom)510.dp else 360.dp).fillMaxWidth()
                .graphicsLayer {
                    val f=progress.value
                    alpha=(visibility.value*f).coerceIn(0f,1f)
                    scaleX=.95f+.05f*f;scaleY=scaleX
                    translationY=offset+(1f-f)*(if(bottom)100.dp.toPx() else 16.dp.toPx())
                }.glass(28.dp,.81f,14.dp)
                .pointerInput(Unit){detectTapGestures{}}){
                CompositionLocalProvider(LocalPullHandle provides handle){ content() }
            }
        }
    }
}

@Composable internal fun FrostAlert(
    onDismissRequest:()->Unit, modifier:Modifier=Modifier, containerColor:Color=mist,
    title:@Composable ()->Unit, text:@Composable ()->Unit,
    confirmButton:@Composable ()->Unit,dismissButton:(@Composable ()->Unit)?=null
){
    FloatPanel(onDismissRequest){
        Column(Modifier.fillMaxWidth().weight(1f,fill=false).verticalScroll(rememberScrollState())
            .padding(horizontal=19.dp,vertical=21.dp),horizontalAlignment=Alignment.CenterHorizontally){
            title()
            Spacer(Modifier.height(14.dp))
            text()
        }
        HorizontalDivider(thickness=.5.dp,color=slate.copy(.18f))
        Row(Modifier.fillMaxWidth().padding(horizontal=6.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.SpaceEvenly){
            dismissButton?.invoke()
            confirmButton()
        }
    }
}

@Composable internal fun FrostAction(onClick:()->Unit,enabled:Boolean=true,content:@Composable ()->Unit){
    Box(Modifier.heightIn(min=43.dp).alpha(if(enabled)1f else .38f)
        .bounceHit(.96f){if(enabled)onClick()}.padding(horizontal=12.dp),Alignment.Center){
        CompositionLocalProvider(LocalContentColor provides ocean){content()}
    }
}

@Composable internal fun FrostField(value:String,onValueChange:(String)->Unit,singleLine:Boolean=false,
    maxLines:Int=1,shape:Shape=CircleShape,keyboardOptions:KeyboardOptions=KeyboardOptions.Default,
    prefix:(@Composable ()->Unit)?=null,suffix:(@Composable ()->Unit)?=null,supportingText:(@Composable ()->Unit)?=null){
    Column {
        Row(Modifier.fillMaxWidth().glass(14.dp,.82f,1.dp).padding(14.dp,12.dp),
            verticalAlignment=Alignment.CenterVertically){
            prefix?.invoke()
            BasicTextField(value,onValueChange,Modifier.weight(1f).padding(horizontal=6.dp),singleLine=singleLine,
                maxLines=maxLines,keyboardOptions=keyboardOptions,textStyle=TextStyle(fontSize=17.sp,color=midnight,
                textAlign=if(singleLine)TextAlign.Center else TextAlign.Start))
            suffix?.invoke()
        }
        supportingText?.invoke()
    }
}

internal val LocalNotice=staticCompositionLocalOf<(String)->Unit>{{}}
@Composable internal fun NoticeOverlay(message:Pair<String,Long>?,clear:()->Unit) {
    LaunchedEffect(message){
        if(message!=null){kotlinx.coroutines.delay(if(message.first.length>15)2600L else 1450L);clear()}
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top=64.dp),Alignment.TopCenter){
        AnimatedVisibility(visible=message!=null,
            enter=fadeIn()+slideInVertically(spring(.84f,565f)){-it/2},
            exit=fadeOut()+slideOutVertically(spring(.94f,700f)){-it/3}){
            var last by remember{mutableStateOf("")}
            SideEffect{message?.let{last=it.first}}
            Txt(message?.first?:last,14,midnight,true,Modifier.padding(horizontal=26.dp)
                .glass(21.dp,.93f,8.dp).semantics{liveRegion=LiveRegionMode.Polite}
                .padding(horizontal=19.dp,vertical=11.dp),4,TextAlign.Center)
        }
    }
}
