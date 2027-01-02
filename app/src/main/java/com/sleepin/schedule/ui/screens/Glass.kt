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

internal val ocean = Color(0xff0869e9)
internal val midnight = Color(0xff16243b)
internal val slate = Color(0xff4b607c)
internal val mist = Color(0xfff3f8ff)

internal fun Modifier.air()=drawWithCache {
    // Static low-frequency light field. Bake its gradients once per viewport, leaving
    // the scroll, glass rim and type layers at native resolution.
    val mesh=ImageBitmap((size.width/4).toInt().coerceAtLeast(1),(size.height/4).toInt().coerceAtLeast(1))
    val bounds=androidx.compose.ui.geometry.Size(mesh.width.toFloat(),mesh.height.toFloat())
    val output=IntSize(size.width.toInt(),size.height.toInt())
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(this,layoutDirection,Canvas(mesh),bounds){
        drawRect(Brush.linearGradient(listOf(Color(0xfffafcff),Color(0xfff6f8ff),Color(0xffe7f1ff))))
        fun pool(c:Long,x:Float,y:Float,r:Float){
            drawRect(Brush.radialGradient(listOf(Color(c),Color(c).copy(0f)),
                Offset(bounds.width*x,bounds.height*y),bounds.width*r))
        }
        pool(0xc698bdff,.87f,.01f,.87f)
        pool(0x9fa9efe5,1.03f,.36f,.76f)
        pool(0xb6cbbaff,-.09f,.41f,.73f)
        pool(0x91a8c9ff,.88f,.8f,.80f)
        pool(0x9cffcab0,.10f,.92f,.63f)
        pool(0xe1ffffff,.42f,.27f,.50f)
    }
    mesh.prepareToDraw()
    onDrawBehind { drawImage(mesh,dstSize=output,filterQuality=FilterQuality.Low) }
}

internal fun Modifier.glass(radius:Dp=23.dp, opacity:Float=.54f, lift:Dp=7.dp, tint:Color=Color.White):Modifier {
    val shape=RoundedCornerShape(radius)
    val shade=if(tint==Color.White) Color(0xff446bab).copy(.27f) else lerp(tint,midnight,.38f).copy(.32f)
    return shadow(lift,shape,true,shade,shade).drawWithCache {
        val edge=Brush.linearGradient(0f to Color.White,.23f to Color.White.copy(.86f),
            .55f to Color.White.copy(.21f),.80f to Color.White.copy(.08f),1f to Color.White.copy(.56f))
        val isAction=tint==ocean
        val fill=Brush.linearGradient(0f to lerp(tint,Color.White,if(isAction).13f else .32f).copy((opacity+.17f).coerceAtMost(1f)),
            .48f to tint.copy(opacity),1f to lerp(tint,mist,if(isAction)0f else .12f).copy((opacity-.09f).coerceAtLeast(.08f)))
        val sheen=Brush.verticalGradient(listOf(Color.White.copy(if(isAction).16f else .42f),Color.Transparent),
            endY=minOf(9.dp.toPx(),size.height*.38f))
        val bounce=Brush.verticalGradient(listOf(Color.Transparent,Color.White.copy(if(isAction).09f else .23f)),startY=size.height*.8f)
        val line=.8.dp.toPx()
        val capsule=size.width>size.height*1.55f && size.height<=64.dp.toPx()
        val caustic=if(capsule) Brush.radialGradient(
            listOf(Color.White.copy(.38f),Color.Transparent), Offset(size.width*.81f,size.height*1.45f),size.height*.85f
        ) else null
        val r=radius.toPx().coerceAtMost(size.minDimension/2)
        val inset=Offset(line/2,line/2)
        val inner=androidx.compose.ui.geometry.Size((size.width-line).coerceAtLeast(0f),(size.height-line).coerceAtLeast(0f))
        val corner=androidx.compose.ui.geometry.CornerRadius((r-line/2).coerceAtLeast(0f))
        val stroke=androidx.compose.ui.graphics.drawscope.Stroke(line)
        onDrawWithContent {
            drawRect(fill)
            drawRect(sheen)
            drawRect(bounce)
            if(caustic!=null)drawRect(caustic)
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
        val feather=12.dp
        Box(Modifier.fillMaxSize().then(if(modern && moving)Modifier.drawWithCache {
            val top=height.toPx()
            val bottom=top+feather.toPx()
            val band=androidx.compose.ui.geometry.Rect(0f,top,size.width,bottom)
            val paint=Paint()
            val mask=Brush.verticalGradient(listOf(Color.Transparent,Color.Black),top,bottom)
            onDrawWithContent {
                layer.record { this@onDrawWithContent.drawContent() }
                clipRect(top=bottom) { drawLayer(layer) }
                // A narrow alpha ramp reveals the actual wallpaper, with no white seam.
                clipRect(top=top,bottom=bottom) {
                    drawContext.canvas.saveLayer(band,paint)
                    drawLayer(layer)
                    drawRect(mask,blendMode=BlendMode.DstIn)
                    drawContext.canvas.restore()
                }
            }
        } else Modifier.drawWithContent {
            clipRect(top=height.toPx()) { this@drawWithContent.drawContent() }
        })){ body() }
        if(moving && modern) {
            Canvas(Modifier.fillMaxWidth().height(height+feather)
                .graphicsLayer{alpha=.52f;compositingStrategy=CompositingStrategy.Offscreen}
                .drawWithCache {
                    val mask=Brush.verticalGradient(0f to Color.Transparent,.24f to Color.Black,
                        height.toPx()/size.height to Color.Black,1f to Color.Transparent)
                    onDrawWithContent {drawContent();drawRect(mask,blendMode=BlendMode.DstIn)}
                }.blur(11.dp)) {
                if(scroll.value>0)drawLayer(layer)
            }
        }
        Box(Modifier.fillMaxWidth().height(height).clipToBounds()
            .pointerInput(Unit){detectTapGestures{}}){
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
    val radius=with(LocalDensity.current){13.dp.toPx()}
    val effect=remember(radius){
        if(Build.VERSION.SDK_INT>=31) BlurEffect(radius,radius,TileMode.Clamp) else null
    }
    val dim=animateFloatAsState(if(depth.count>0).115f else 0f,spring(.97f,690f),label="dim")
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

private val LocalPanelExit=staticCompositionLocalOf<(() -> Unit) -> Unit>{ { it() } }

@Composable internal fun Modifier.finishPanel(action:()->Unit):Modifier{
    val exit=LocalPanelExit.current
    return bounceHit(.96f){ exit(action) }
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
    fun finish(action:()->Unit){
        if(shown){
            shown=false
            scope.launch {progress.animateTo(0f,spring(.91f,1200f));action()}
        }
    }
    fun dismiss()=finish(close)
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
                }.glass(32.dp,.71f,18.dp)
                .pointerInput(Unit){detectTapGestures{}}){
                CompositionLocalProvider(LocalPullHandle provides handle,LocalPanelExit provides ::finish){ content() }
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

@Composable internal fun FrostAction(onClick:()->Unit,enabled:Boolean=true,stay:Boolean=false,content:@Composable ()->Unit){
    val exit=LocalPanelExit.current
    Box(Modifier.heightIn(min=43.dp).alpha(if(enabled)1f else .38f)
        .bounceHit(.96f){if(enabled){if(stay)onClick() else exit(onClick)}}.padding(horizontal=12.dp),Alignment.Center){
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
            enter=fadeIn(spring(.92f,590f))+slideInVertically(spring(.84f,565f)){-it/2},
            exit=fadeOut(spring(.94f,680f))+slideOutVertically(spring(.94f,700f)){-it/3}){
            var last by remember{mutableStateOf("")}
            SideEffect{message?.let{last=it.first}}
            Txt(message?.first?:last,14,midnight,true,Modifier.padding(horizontal=26.dp)
                .glass(21.dp,.93f,8.dp).semantics{liveRegion=LiveRegionMode.Polite}
                .padding(horizontal=19.dp,vertical=11.dp),4,TextAlign.Center)
        }
    }
}
