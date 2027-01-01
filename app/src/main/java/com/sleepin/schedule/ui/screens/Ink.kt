package com.sleepin.schedule.ui.screens

import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import android.widget.Toast

private val paths=mapOf(
 "展开" to "M6 9L12 15L18 9",
 "添加课程" to "M12 3V21 M3 12H21",
 "导入 CSV" to "M12 2.5V15 M7.4 10.5L12 15L16.6 10.5 M3 14V18Q3 21 6 21H18Q21 21 21 18V14",
 "基础设置" to "M4.3 11.7h.1M12 11.7h.1M19.7 11.7h.1",
 "返回" to "M16 3L7 12L16 21",
 "下级" to "M9 5L16 12L9 19",
 "关闭" to "M5 5L19 19 M19 5L5 19",
 "周数" to "M5 4H19Q21 4 21 6V19Q21 21 19 21H5Q3 21 3 19V6Q3 4 5 4Z M3 9H21 M8 2V6 M16 2V6",
 "节数" to "M12 2.5A9.5 9.5 0 1 1 11.99 2.5Z M12 6V12L15 14",
 "教室" to "M12 22Q3 15 3 10A9 8.5 0 1 1 21 10Q21 15 12 22Z M12 6.5A3.3 3.3 0 1 1 11.99 6.5Z",
 "老师" to "M10 2A4.4 4.4 0 1 1 9.99 2Z M2 21V17Q2 14 5 14H15 M14 21L21 10",
 "备注" to "M5 3H19Q21 3 21 5V19Q21 21 19 21H5Q3 21 3 19V5Q3 3 5 3Z M8 8H16 M8 12H12",
 "学分" to "M12 2A10 10 0 1 1 11.99 2Z M12 7L14 10L17 11L15 14L15 17L12 15L9 17L9 14L7 11L10 10Z",
 "颜色" to "M12 22A10 10 0 1 1 22 12Q22 16 17 15Q13 14 15 19Q16 22 12 22Z M7 12h.4 M10 7h.4 M16 8h.4",
 "编辑" to "M12 3H5Q3 3 3 5V19Q3 21 5 21H19Q21 21 21 19V12M10 14L21 3",
 "删除" to "M3 6H21 M9 6V3H15V6 M5 6L6 19Q6 21 9 21H15Q18 21 18 19L19 6",
 "复制" to "M5 6H14Q16 6 16 8V19Q16 21 14 21H5Q3 21 3 19V8Q3 6 5 6Z M8 6V3H20V16H16",
 "课表设置" to "M3 6H7M11 6H21M3 12H14M18 12H21M3 18H6M10 18H21M9 4A2 2 0 1 1 8.99 4 M16 10A2 2 0 1 1 15.99 10 M8 16A2 2 0 1 1 7.99 16",
 "选择" to "M4 12L10 18L21 6",
 "新建" to "M4 3H20Q21 3 21 5V19Q21 21 19 21H5Q3 21 3 19V5Q3 3 4 3Z M8 12H16 M12 8V16"
)
private val glyphs=paths.mapValues{(name,d)->
    ImageVector.Builder(name,24.dp,24.dp,24f,24f).apply {
        addPath(PathParser().parsePathString(d).toNodes(),
            stroke=SolidColor(Color.Black),strokeLineWidth=when(name){
                "基础设置"->3.7f;"添加课程"->2.15f;"导入 CSV"->2f;else->1.72f
            },strokeLineCap=StrokeCap.Round,
            strokeLineJoin=StrokeJoin.Round)
    }.build()
}
@Composable fun Mark(id:String,size:Int=18,color:Color=Color(0xff141414)) {
    Icon(glyphs.getValue(id),if(id=="导入 CSV") "导入 CSV 或 ICS" else id,Modifier.size(size.dp),color)
}
@Composable fun Modifier.hit(block:()->Unit)=bounceHit(.97f,block)
@Composable fun Modifier.bounceHit(scaleDown:Float=.95f,block:()->Unit):Modifier {
    val src=remember{MutableInteractionSource()}
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue=if(pressed)scaleDown else 1f,
        animationSpec=if (pressed) spring(dampingRatio=.96f,stiffness=1450f) else spring(dampingRatio=.72f,stiffness=600f),
        label="bounceScale"
    )
    return clickable(src,null,onClick=block).graphicsLayer{scaleX=scale;scaleY=scale;alpha=(1f-(1f-scale)*1.3f).coerceIn(.78f,1f)}
}
@Composable fun Txt(s:String,sz:Int=15,c:Color=midnight,bold:Boolean=false,
    mod:Modifier=Modifier,lines:Int=1,align:TextAlign=TextAlign.Start) {
    BasicText(s,mod,style=TextStyle(color=c,fontSize=sz.sp,fontWeight=if(bold)FontWeight.Bold else FontWeight.Normal,
        fontFeatureSettings="tnum",textAlign=align,platformStyle=PlatformTextStyle(includeFontPadding=false)),maxLines=lines,overflow=TextOverflow.Ellipsis)
}
