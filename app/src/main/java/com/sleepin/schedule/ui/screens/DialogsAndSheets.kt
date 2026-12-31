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
import android.widget.Toast

import java.time.temporal.TemporalAdjusters
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior

private val WEEKDAY_FULL="一二三四五六日".map{"周$it"}
private val paper=Color(0xfff7f7f7)
private val pink=Color(0xffff2d55)
private val gray=Color(0xff626466)
private val faint=Color(0xffb9babd)
private val group=RoundedCornerShape(12.dp)

@Composable private fun Page(title:String,close:()->Unit,save:()->Unit,settings:Boolean=false,
    content:@Composable ColumnScope.()->Unit){
    BackHandler(onBack=close)
    Column(Modifier.fillMaxSize().background(if(settings)sheet else paper)
        .pointerInput(Unit){detectTapGestures{}}.statusBarsPadding().imePadding().navigationBarsPadding()){
        Box(Modifier.fillMaxWidth().height(if(settings)64.dp else 56.dp).offset(y=if(settings)0.dp else (-4).dp).padding(horizontal=12.dp)){
            Box(Modifier.align(Alignment.CenterStart).size(32.dp).hit(close),Alignment.Center){
                Mark(if(title=="添加课程"||title=="编辑课程")"关闭" else "返回",21)
            }
            Txt(title,if(settings)22 else 17,bold=!settings,mod=if(settings)Modifier.align(Alignment.CenterStart).padding(start=48.dp) else Modifier.align(Alignment.Center))
            Box(Modifier.align(Alignment.CenterEnd).size(62.dp,32.dp).background(Color.White,RoundedCornerShape(9.dp)).hit(save),Alignment.Center){
                Txt("保存",14,if(settings)purple else pink,true)
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=if(settings)16.dp else 12.dp)){
            content()
            Spacer(Modifier.height(36.dp))
        }
    }
}

@Composable private fun Panel(bg:Color=Color.White, content:@Composable ColumnScope.()->Unit){
    Column(Modifier.fillMaxWidth().clip(group).background(bg).padding(horizontal=16.dp),content=content)
}
@Composable private fun Line(){HorizontalDivider(thickness=.5.dp,color=Color(0xffeeeeee))}
@Composable private fun Field(value:String,placeholder:String,mod:Modifier,sz:Int=15,left:Boolean=false,
    keyboard:KeyboardType=KeyboardType.Text,change:(String)->Unit){
    val align=if(left)TextAlign.Start else TextAlign.End
    BasicTextField(value,change,mod,keyboardOptions=KeyboardOptions(keyboardType=keyboard),
        singleLine=true,textStyle=TextStyle(color=if(left)Color(0xff141414) else gray,fontSize=sz.sp,
        fontWeight=if(left)FontWeight.Bold else FontWeight.Normal,textAlign=align),
        decorationBox={inner-> Box(Modifier.fillMaxSize(),if(left)Alignment.CenterStart else Alignment.CenterEnd){
            if(value.isEmpty())Txt(placeholder,sz,faint)
            inner()
        }})
}
@Composable private fun Cell(label:String,click:(()->Unit)?=null,end:@Composable RowScope.()->Unit){
    Line()
    Row(Modifier.fillMaxWidth().height(52.dp).then(if(click!=null)Modifier.hit(click) else Modifier),
        verticalAlignment=Alignment.CenterVertically){
        Mark(if(label=="自定义时间")"编辑" else label)
        Spacer(Modifier.width(6.dp));Txt(label)
        Spacer(Modifier.width(12.dp))
        end()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun CourseDetailBottomSheet(courses:List<CourseEntity>,displayedWeek:Int,timeSlots:List<TimeSlotEntity>,
    onUpdate:(CourseEntity)->Unit,onEdit:(CourseEntity)->Unit,onDelete:(CourseEntity)->Unit,onDismiss:()->Unit){
    var remove by remember{mutableStateOf<CourseEntity?>(null)}
    ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        shape=RoundedCornerShape(14.dp,14.dp),containerColor=paper,scrimColor=Color.Black.copy(.32f),dragHandle=null){
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=12.dp),
            horizontalAlignment=Alignment.CenterHorizontally){
            Spacer(Modifier.height(8.dp))
            Box(Modifier.size(32.dp,5.dp).background(Color(0xffc8c9cb),CircleShape))
            courses.forEach { c->
                Spacer(Modifier.height(16.dp))
                Panel {
                    Row(Modifier.height(57.dp),verticalAlignment=Alignment.CenterVertically){
                        Box(Modifier.padding(start=4.dp).size(4.dp,16.dp).background(ScheduleColors.resolveColor(c.colorIndex,c.colorHex),CircleShape))
                        Spacer(Modifier.width(12.dp));Txt(c.courseName,18,bold=true,lines=2)
                    }
                    Line()
                    Spacer(Modifier.height(4.dp))
                    val start=c.customStart?:timeSlots.getOrNull(c.startNode-1)?.startTime.orEmpty()
                    val end=c.customEnd?:timeSlots.getOrNull(c.endNode-1)?.endTime.orEmpty()
                    val info=listOf("周数" to "第${c.weeksText.replace("-"," - ")}周",
                        "节数" to "第${c.startNode} - ${c.endNode}节    $start - $end","教室" to c.room,
                        "老师" to c.teacher,"学分" to if(c.credit>0)c.credit.toString() else "")
                    info.filter{it.second.isNotBlank()}.forEach{(k,v)->
                        Row(Modifier.heightIn(min=40.dp),verticalAlignment=Alignment.CenterVertically){
                            Mark(k,17,faint);Spacer(Modifier.width(12.dp));Txt(v,15,lines=5)
                        }
                    }
                    NoteRow(c,displayedWeek,onUpdate)
                    Spacer(Modifier.height(21.dp))
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                        listOf("编辑","复制","删除").forEachIndexed{i,k->
                            Box((if(i==0)Modifier.weight(1f) else Modifier.width(40.dp)).height(40.dp)
                                .background(paper,group).hit{when(i){0->onEdit(c);1->onEdit(c.copy(id=0));else->remove=c}},Alignment.Center){
                                if(i==0)Txt(k,15,bold=true) else Mark(k,18)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
            Spacer(Modifier.height(36.dp))
        }
    }
    remove?.let{course->
        AlertDialog(onDismissRequest={remove=null},title={Txt("删除课程",20)},text={Txt(course.courseName,16,lines=3)},
            confirmButton={TextButton({remove=null;onDelete(course)}){Txt("删除",15,pink)}},
            dismissButton={TextButton({remove=null}){Txt("取消",15,purple)}})
    }
}

@Composable private fun Wheel(items:List<String>,value:Int,mod:Modifier,pick:(Int)->Unit){
    val base=items.size*500
    val state=rememberLazyListState(base+value)
    val center by remember{derivedStateOf{
        val m=state.layoutInfo
        val mid=(m.viewportStartOffset+m.viewportEndOffset)/2
        m.visibleItemsInfo.minByOrNull{kotlin.math.abs(it.offset+it.size/2-mid)}?.index?:(base+value)
    }}
    val scope=rememberCoroutineScope()
    LaunchedEffect(center){pick(center%items.size)}
    LazyColumn(mod.height(225.dp),state=state,contentPadding=PaddingValues(vertical=90.dp),
        flingBehavior=rememberSnapFlingBehavior(state)){
        items(items.size*1001){i->
            Box(Modifier.fillMaxWidth().height(45.dp).hit{scope.launch{state.animateScrollToItem(i)}},Alignment.Center){
                val delta=kotlin.math.abs(center-i)
                Txt(items[i%items.size],if(delta==0)15 else 12,Color.Black.copy(when(delta){0->1f;1->.28f;else->.09f}))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun CourseEditorDialog(initial:CourseEntity,timeSlots:List<TimeSlotEntity>,totalWeeks:Int,dailyNodes:Int,
    onSave:(List<CourseEntity>)->Unit,onDismiss:()->Unit){
    val periods=remember(initial){mutableStateListOf(initial)}
    var c by remember(initial){mutableStateOf(initial)}
    var credit by remember{mutableStateOf(if(initial.credit>0)initial.credit.toString() else "")}
    var popup by remember{mutableStateOf("")}
    val ctx=LocalContext.current
    fun warn(msg:String)=Toast.makeText(ctx,msg,Toast.LENGTH_SHORT).show()
    Page(if(c.id==0L)"添加课程" else "编辑课程",onDismiss,{
        when{
            c.courseName.isBlank()->warn("请输入课程名称")
            periods.any{!WeekPatternParser.isValid(it.weeksText,52)}->warn("请检查周数")
            credit.isNotBlank() && credit.toFloatOrNull()?.let{it.isFinite() && it>=0}!=true->warn("请检查学分")
            else->onSave(periods.mapIndexed { index,slot->
                slot.copy(id=if(index==0)initial.id else 0L,courseName=c.courseName.trim(),
                    colorIndex=c.colorIndex,colorHex=c.colorHex,credit=credit.toFloatOrNull()?:0f)
            })
        }
    }){
        Panel{
            Field(c.courseName,"输入课程名称",Modifier.fillMaxWidth().height(57.dp),18,true){c=c.copy(courseName=it)}
            Cell("颜色",{popup="颜色"}){
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(24.dp).background(Brush.sweepGradient(listOf(pink,Color.Blue,Color.Cyan,Color.Green,Color.Yellow,pink)),CircleShape).padding(2.dp)
                    .border(1.dp,Color.White,CircleShape).background(ScheduleColors.resolveColor(c.colorIndex,c.colorHex),CircleShape))
            }
            Cell("学分"){Field(credit,"选填",Modifier.weight(1f).height(52.dp),keyboard=KeyboardType.Decimal){credit=it}}
        }
        periods.forEachIndexed { index,item->
            Row(Modifier.height(45.dp).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                Txt("时段${index+1}",14,Color(0xff87888a),mod=Modifier.weight(1f))
                Txt("复制",14,pink,true,Modifier.hit{periods.add(item.copy(id=0,weekNotes=null))}.padding(8.dp))
                Txt("删除",14,gray,true,Modifier.hit{
                    if(periods.size>1)periods.removeAt(index)
                    else warn("请至少保留一个时段")
                }.padding(top=8.dp,bottom=8.dp,start=8.dp))
            }
            PeriodEditor(item,timeSlots,totalWeeks,dailyNodes){periods[index]=it}
        }
    }
    if(popup=="颜色"){
        ColorChooser(ScheduleColors.resolveColor(c.colorIndex,c.colorHex),{popup=""}){
            c=c.copy(colorHex=it)
            popup=""
        }
    }
}
@Composable
fun CsvImportConfirmDialog(
    result: PendingImportPreview,
    existingCount: Int,
    onToggleAlignStartDate: (Boolean) -> Unit = {},
    onConfirmReplace: () -> Unit,
    onConfirmAppend: () -> Unit,
    onDismiss: () -> Unit
) {
    var replacing by remember{mutableStateOf(false)}
    if(replacing){
        AlertDialog(onDismissRequest={replacing=false},containerColor=sheet,title={Txt("覆盖当前课表？",19,bold=true)},
            text={Txt("现有 $existingCount 条课程及其备注将被替换。",15,lines=3)},
            confirmButton={TextButton(onConfirmReplace){Txt("确认覆盖",14,pink)}},
            dismissButton={TextButton({replacing=false}){Txt("取消",14,purple)}})
        return
    }
    val fmtLabel = if (result.isIcs) "ICS" else "CSV"
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = sheet,
        title = { Text("确认导入 $fmtLabel 课表", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "成功解析 ${result.courses.size} 条课程（${result.summaryDetail}）",
                    fontSize = 13.5.sp,
                    color = ScheduleColors.InkPrimary
                )
                result.suggestedStartDate?.let { suggested ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFECEAF6),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "检测到课表首周周一（$suggested）与当前开学日期不一致：",
                                fontSize = 12.sp,
                                color = ScheduleColors.InkPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    true to "对齐至 $suggested",
                                    false to "按当前开学日期"
                                ).forEach { (alignOpt, text) ->
                                    val selected = result.alignStartDate == alignOpt
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (selected) purple else Color.White)
                                            .clickable { onToggleAlignStartDate(alignOpt) }
                                            .padding(vertical = 6.dp, horizontal = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = text,
                                            fontSize = 11.sp,
                                            color = if (selected) Color.White else ScheduleColors.InkPrimary,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (existingCount > 0 && result.courses.isNotEmpty()) {
                    Text(
                        text = "当前课表已有 $existingCount 条课程，请选择导入方式：",
                        fontSize = 12.sp,
                        color = ScheduleColors.InkSecondary
                    )
                }
                if (result.courses.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFF6F7FB),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            result.courses.take(5).forEach { c ->
                                Text(
                                    text = "• ${c.courseName}（${WEEKDAY_FULL[c.dayOfWeek - 1]} ${c.startNode}-${c.endNode}节，${WeekPatternParser.formatDisplay(c.weeksText)}）",
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp,
                                    color = ScheduleColors.InkPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (result.courses.size > 5) {
                                Text(
                                    text = "… 另有 ${result.courses.size - 5} 条课程",
                                    fontSize = 11.5.sp,
                                    color = ScheduleColors.InkSecondary
                                )
                            }
                        }
                    }
                }
                if (result.warnings.isNotEmpty()) {
                    Text(
                        text = "提示（${result.warnings.size} 条）：\n" +
                            result.warnings.take(4).joinToString("\n"),
                        fontSize = 11.5.sp,
                        color = Color(0xFFC26A00)
                    )
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDismiss) { Text("取消") }
                if (existingCount > 0 && result.courses.isNotEmpty()) {
                    TextButton(onClick = onConfirmAppend) { Text("追加导入") }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {if(existingCount>0)replacing=true else onConfirmReplace()},
                enabled = result.courses.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = ScheduleColors.AccentBlue)
            ) {
                Text(if (existingCount > 0) "覆盖当前课表" else "确认导入")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SemesterStartDateDialog(
    currentStartDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val initialMillis = currentStartDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = datePickerState.selectedDateMillis
                    if (millis != null) {
                        val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onSelectDate(picked)
                    } else {
                        onDismiss()
                    }
                }
            ) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    ) {
        Column {
            Text(
                text = "选择开学日期，按周一划分教学周",
                fontSize = 12.sp,
                color = ScheduleColors.InkSecondary,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
            )
            DatePicker(state = datePickerState)
        }
    }
}

@Composable fun DisplayAndGridSettingsDialog(settings:ScheduleSettings,week:Int,rename:(String)->Unit,setWeek:(Int)->Unit,onTime:()->Unit,onDate:()->Unit,
    onSave:(Int,Int,Boolean,Boolean,Boolean,Boolean,Boolean,Int)->Unit,onDismiss:()->Unit){
    var v by remember{mutableStateOf(settings)}
    var edit by remember{mutableStateOf("")}
    Page("课表设置",onDismiss,{
        if(v.name!=settings.name)rename(v.name)
        onSave(v.totalWeeks,v.dailyNodes,v.showSat,v.showSun,v.showNonCurrentWeek,v.showTeacher,v.showGridLines,v.itemHeightDp)
    },true){
        Spacer(Modifier.height(35.dp))
        Panel(Color(0xfff1eff8)){
            Row(Modifier.height(64.dp),verticalAlignment=Alignment.CenterVertically){
                Txt("课表名称",16,bold=true)
                Field(v.name,"未命名",Modifier.weight(1f).height(64.dp),14){v=v.copy(name=it.take(36))}
            }
        }
        Spacer(Modifier.height(15.dp))
        Txt("课表数据",14,mod=Modifier.padding(16.dp))
        Panel(Color(0xfff1eff8)){
            val sections=listOf("上课时间" to "点击此处更改","开学时间" to settings.semesterStartDate.format(DateTimeFormatter.ofPattern("yyyy-M-d")),
                "每周起始日" to "星期一","当前周" to "第 $week 周",
                "一天课程节数" to "${v.dailyNodes} 节","学期周数" to "${v.totalWeeks} 周","课程格子高度" to "${v.itemHeightDp-2} dp")
            sections.forEachIndexed{i,(k,value)->
                Row(Modifier.height(64.dp).fillMaxWidth().hit{when(i){0->onTime();1->onDate();2->Unit;else->edit=k}},
                    verticalAlignment=Alignment.CenterVertically){
                    Txt(k,16,bold=true,mod=Modifier.weight(1f));Txt(value,14,Color(0xff494650))
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Panel(Color(0xfff1eff8)){
            listOf("显示周六" to v.showSat,"显示周日" to v.showSun,"显示非本周课程" to v.showNonCurrentWeek,
                "显示老师" to v.showTeacher,"显示分隔线" to v.showGridLines).forEachIndexed{i,(k,value)->
                Row(Modifier.height(64.dp).fillMaxWidth().hit{
                    v=when(i){0->v.copy(showSat=!value);1->v.copy(showSun=!value);2->v.copy(showNonCurrentWeek=!value)
                        3->v.copy(showTeacher=!value);else->v.copy(showGridLines=!value)}
                },verticalAlignment=Alignment.CenterVertically){
                    Txt(k,16,bold=true,mod=Modifier.weight(1f))
                    Box(Modifier.size(18.dp).border(2.dp,if(value)purple else gray,RoundedCornerShape(2.dp))
                        .background(if(value)purple else Color.Transparent),Alignment.Center){if(value)Mark("选择",15,Color.White)}
                }
            }
        }
        val widgetCtx=LocalContext.current
        Spacer(Modifier.height(24.dp))
        Txt("桌面小组件",14,mod=Modifier.padding(16.dp))
        Panel(Color(0xfff1eff8)){
            listOf(
                "添加「今日迷你」" to ("2×2" to com.sleepin.schedule.widget.MiniTodayWidgetProvider::class.java),
                "添加「今日课程」" to ("4×2" to com.sleepin.schedule.widget.TodayWidgetProvider::class.java),
                "添加「本周课表」" to ("4×4" to com.sleepin.schedule.widget.WeekWidgetProvider::class.java)
            ).forEachIndexed{i,(label,meta)->
                if(i>0)Line()
                val (sizeText,cls)=meta
                Row(Modifier.height(64.dp).fillMaxWidth().hit{
                    val mgr=android.appwidget.AppWidgetManager.getInstance(widgetCtx)
                    val cn=android.content.ComponentName(widgetCtx,cls)
                    val ok=android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.O &&
                        mgr.isRequestPinAppWidgetSupported &&
                        mgr.requestPinAppWidget(cn,null,null)
                    if(!ok){
                        Toast.makeText(widgetCtx,"请在桌面双指捏合 → 卡片 → 经典小工具 中添加",Toast.LENGTH_LONG).show()
                    }
                },verticalAlignment=Alignment.CenterVertically){
                    Txt(label,16,bold=true,mod=Modifier.weight(1f))
                    Txt(sizeText,14,Color(0xff494650))
                    Spacer(Modifier.width(6.dp))
                    Mark("下级",15,Color.Gray)
                }
            }
        }
    }
    if(edit.isNotEmpty()){
        val nodes=edit=="一天课程节数"
        val weeks=edit=="学期周数"
        val current=edit=="当前周"
        val bounds=if(current)1..settings.totalWeeks else if(nodes)4..60 else if(weeks)1..52 else 42..86
        var x by remember(edit){mutableStateOf((if(current)week else if(nodes)v.dailyNodes else if(weeks)v.totalWeeks else v.itemHeightDp-2).toString())}
        AlertDialog(onDismissRequest={edit=""},modifier=Modifier.width(296.dp),containerColor=Color(0xffeae9f1),title={MatchDialogDim();Txt(edit,20)},text={
            OutlinedTextField(x,{if(it.length<=2 && it.all(Char::isDigit))x=it},singleLine=true,
                shape=group,prefix=if(current){{Txt("第")}}else null,suffix=if(current){{Txt("周")}}else null,
                supportingText={Txt("范围 ${bounds.first} ~ ${bounds.last}",12)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
        },confirmButton={TextButton({
            v=when{current->{setWeek(x.toInt());v};nodes->v.copy(dailyNodes=x.toInt());weeks->v.copy(totalWeeks=x.toInt());else->v.copy(itemHeightDp=x.toInt()+2)}
            edit=""
        },enabled=(x.toIntOrNull()?:0) in bounds){Txt("确定",14,purple)}},dismissButton={TextButton({edit=""}){Txt("取消",14,purple)}})
    }
}

@Composable fun TimeSlotsEditorDialog(initialSlots:List<TimeSlotEntity>,onSave:(List<TimeSlotEntity>)->Unit,onDismiss:()->Unit){
    val times=remember{initialSlots.toMutableStateList()}
    var edit by remember{mutableIntStateOf(-1)}
    val context=LocalContext.current
    var fixed by remember{mutableStateOf(false)}
    Page("编辑时间表",onDismiss,{
        if(times.any{it.startTime>=it.endTime})Toast.makeText(context,"结束时间应晚于开始时间",Toast.LENGTH_SHORT).show()
        else onSave(times.toList())
    }){
        Panel{Row(Modifier.height(52.dp),verticalAlignment=Alignment.CenterVertically){Txt("时间表名称",mod=Modifier.weight(1f));Txt("默认",15,gray)}}
        Spacer(Modifier.height(12.dp))
        Panel{
            Row(Modifier.height(52.dp).hit{fixed=!fixed},verticalAlignment=Alignment.CenterVertically){
                Txt("固定上课时长",mod=Modifier.weight(1f))
                Box(Modifier.size(52.dp,32.dp).background(if(fixed)pink else Color(0xffe8e8eb),CircleShape).padding(3.dp)){
                    Box(Modifier.align(if(fixed)Alignment.CenterEnd else Alignment.CenterStart).size(26.dp).background(Color.White,CircleShape))
                }
            }
            Txt("可随意调整节上课时间",12,gray,mod=Modifier.padding(bottom=14.dp))
        }
        Txt("请注意是 24 小时制！",13,Color.Gray,mod=Modifier.padding(16.dp,14.dp))
        Panel{
            times.forEachIndexed{i,t->
                if(i>0)Line()
                Row(Modifier.height(52.dp),verticalAlignment=Alignment.CenterVertically){
                    Txt("第 ${t.node} 节课",mod=Modifier.weight(1f))
                    listOf(t.startTime,t.endTime).forEachIndexed{j,str->
                        if(j==1)Txt(" - ",16,bold=true)
                        Box(Modifier.size(62.dp,28.dp).background(paper,RoundedCornerShape(8.dp)).hit{edit=i*2+j},Alignment.Center){Txt(str)}
                    }
                }
            }
        }
    }
    if(edit>=0){
        val i=edit/2
        val t=times[i]
        val start=edit%2==0
        val value=LocalTime.parse(if(start)t.startTime else t.endTime)
        DisposableEffect(edit){
            val dialog=android.app.TimePickerDialog(context,{_,h,m->
                val time=LocalTime.of(h,m)
                val len=Duration.between(LocalTime.parse(t.startTime),LocalTime.parse(t.endTime))
                times[i]=if(start)t.copy(startTime=time.toString(),endTime=if(fixed)time.plus(len).toString() else t.endTime)
                    else t.copy(endTime=time.toString())
                edit=-1
            },value.hour,value.minute,true)
            dialog.setOnDismissListener{edit=-1}
            dialog.show()
            onDispose{dialog.dismiss()}
        }
    }
}


@Composable private fun NoteRow(c:CourseEntity,week:Int,update:(CourseEntity)->Unit) {
    val entries=remember(c.weekNotes){org.json.JSONObject(c.weekNotes?:"{}")}
    var local by remember(c.id,week){mutableStateOf(true)}
    var editing by remember{mutableStateOf(false)}
    val note=if(local)entries.optString(week.toString(),"") else c.note
    Row(Modifier.height(56.dp).fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Mark("备注",17,faint)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f).fillMaxHeight().hit{editing=true},Alignment.CenterStart){
            val hint=if(local && c.note.isNotBlank())c.note else "备注（可不填）"
            Txt(note.ifBlank{hint},15,if(note.isBlank() && hint!=c.note)faint else gray,lines=2)
        }
        Row(Modifier.background(paper,RoundedCornerShape(8.dp)).padding(2.dp)){
            listOf("仅本周","所有周").forEachIndexed{i,label->
                val on=local==(i==0)
                Box(Modifier.size(52.dp,32.dp).background(if(on)Color.White else Color.Transparent,RoundedCornerShape(6.dp))
                    .hit{local=i==0},Alignment.Center){Txt(label,12,if(on)Color.Black else Color.Gray,on)}
            }
        }
    }
    if(editing) {
        var text by remember{mutableStateOf(note)}
        AlertDialog(onDismissRequest={editing=false},title={Txt(if(local)"第${week}周备注" else "所有周备注",19)},
            text={OutlinedTextField(text,{text=it},maxLines=4,shape=group)},
            confirmButton={TextButton({
                if(local) {
                    val map=org.json.JSONObject(c.weekNotes?:"{}")
                    if(text.isBlank())map.remove(week.toString()) else map.put(week.toString(),text)
                    update(c.copy(weekNotes=map.toString()))
                } else update(c.copy(note=text))
                editing=false
            }){Txt("保存",14,purple,true)}},dismissButton={TextButton({editing=false}){Txt("取消",14,purple)}})
    }
}

@Composable private fun CustomHours(c:CourseEntity,slots:List<TimeSlotEntity>,close:()->Unit,save:(String?,String?)->Unit){
    val context=LocalContext.current
    var a by remember{mutableStateOf(c.customStart?:slots.getOrNull(c.startNode-1)?.startTime?:"08:00")}
    var b by remember{mutableStateOf(c.customEnd?:slots.getOrNull(c.endNode-1)?.endTime?:"08:50")}
    var pick by remember{mutableIntStateOf(-1)}
    AlertDialog(onDismissRequest=close,containerColor=paper,title={Txt("自定义时间",20)},
        text={
            Column {
                Panel {
                    listOf(a,b).forEachIndexed{i,v->
                        Row(Modifier.fillMaxWidth().height(52.dp).hit{pick=i},verticalAlignment=Alignment.CenterVertically){
                            Txt(if(i==0)"开始" else "结束",mod=Modifier.weight(1f))
                            Txt(v,15,gray)
                        }
                    }
                }
                if(a>=b)Txt("结束时间应晚于开始时间",13,pink)
                TextButton({save(null,null)}){Txt("使用默认作息",14,pink)}
            }
        },confirmButton={TextButton({save(a,b)},enabled=a<b){Txt("保存",14,if(a<b)pink else faint,true)}},
        dismissButton={TextButton(close){Txt("取消",14,gray)}})
    if(pick>=0)DisposableEffect(pick){
        val start=pick==0
        val t=LocalTime.parse(if(start)a else b)
        val picker=android.app.TimePickerDialog(context,{_,h,m->
            val value=LocalTime.of(h,m).toString()
            if(start)a=value else b=value
        },t.hour,t.minute,true)
        picker.setOnDismissListener{pick=-1}
        picker.show()
        onDispose{picker.dismiss()}
    }
}

@Composable private fun ColorChooser(initial:Color,close:()->Unit,save:(String)->Unit) {
    fun hsv(color:Color)=FloatArray(3).also{android.graphics.Color.colorToHSV(color.toArgb(),it)}
    fun rgb(color:Color)="%06X".format(color.toArgb() and 0xffffff)
    val init=remember{hsv(initial)}
    var hue by remember{mutableFloatStateOf(init[0])}
    var sat by remember{mutableFloatStateOf(init[1])}
    var lum by remember{mutableFloatStateOf(init[2])}
    var hex by remember{mutableStateOf(rgb(initial))}
    val chosen=Color.hsv(hue,sat,lum)
    fun touch(bar:Boolean,x:Float,y:Float) {
        if(bar)hue=(1f-y)*360 else {sat=x;lum=1f-y}
        hex=rgb(Color.hsv(hue,sat,lum))
    }
    val onTouch by rememberUpdatedState(::touch)
    fun Modifier.track(bar:Boolean)=pointerInput(bar){
        awaitEachGesture {
            val first=awaitFirstDown()
            fun update(event:androidx.compose.ui.input.pointer.PointerInputChange){
                onTouch(bar,(event.position.x/size.width).coerceIn(0f,1f),(event.position.y/size.height).coerceIn(0f,1f))
                event.consume()
            }
            update(first)
            do{
                val event=awaitPointerEvent().changes.find{it.id==first.id}?:break
                update(event)
            }while(event.pressed)
        }
    }
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)){
        MatchDialogDim()
        Column(Modifier.widthIn(max=400.dp).fillMaxWidth().padding(horizontal=20.dp)
            .background(Color(0xffe8e8f2),RoundedCornerShape(14.dp)).padding(horizontal=16.dp)){
            Box(Modifier.fillMaxWidth().height(59.dp),Alignment.Center){Txt("选择颜色",14,bold=true)}
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)){
                Canvas(Modifier.weight(1f).aspectRatio(1f).track(false)){
                    drawRect(Brush.horizontalGradient(listOf(Color.White,Color.hsv(hue,1f,1f))))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent,Color.Black)))
                    val pos=androidx.compose.ui.geometry.Offset(size.width*sat,size.height*(1-lum))
                    drawCircle(Color.Black.copy(.12f),8.5.dp.toPx(),pos)
                    drawCircle(Color.White,7.5.dp.toPx(),pos)
                }
                Spacer(Modifier.width(16.dp))
                Canvas(Modifier.width(32.dp).fillMaxHeight().track(true)){
                    drawRect(Brush.verticalGradient((6 downTo 0).map{Color.hsv(it*60f,1f,1f)}))
                    val y=(1f-hue/360f)*size.height
                    drawLine(Color(0xff5a5456),androidx.compose.ui.geometry.Offset(-5.dp.toPx(),y),
                        androidx.compose.ui.geometry.Offset(size.width+5.dp.toPx(),y),9.dp.toPx())
                }
            }
            Row(Modifier.fillMaxWidth().padding(top=20.dp).height(38.dp),verticalAlignment=Alignment.CenterVertically){
                Spacer(Modifier.width(72.dp).height(32.dp).background(chosen))
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)){
                    Row(Modifier.height(30.dp),verticalAlignment=Alignment.CenterVertically){
                        Txt("# ",16,gray)
                        BasicTextField(hex,{s->
                            hex=s.removePrefix("#").filter{it.digitToIntOrNull(16)!=null}.take(6).uppercase()
                            if(hex.length==6){
                                val z=hsv(Color(android.graphics.Color.parseColor("#$hex")))
                                hue=z[0];sat=z[1];lum=z[2]
                            }
                        },singleLine=true,textStyle=TextStyle(fontSize=17.sp,color=Color.Black))
                    }
                    HorizontalDivider(thickness=1.dp,color=Color.Gray)
                }
            }
            Row(Modifier.fillMaxWidth().height(60.dp)){
                listOf("取消","保存").forEachIndexed{i,t->
                    Box(Modifier.weight(1f).fillMaxHeight().hit{if(i==0)close() else if(hex.length==6)save("#$hex")},Alignment.Center){
                        Txt(t,14,if(i==1 && hex.length!=6)faint else purple,i==1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun PeriodEditor(c:CourseEntity,timeSlots:List<TimeSlotEntity>,totalWeeks:Int,dailyNodes:Int,
    change:(CourseEntity)->Unit){
    var popup by remember{mutableStateOf("")}
        Panel{
            listOf("周数","节数").forEach{k->
                Cell(k,{popup=k}){
                    val text=if(k=="周数")"第${c.weeksText.replace("-"," - ")}周" else "${WEEKDAY_FULL[c.dayOfWeek-1]}    第${c.startNode} - ${c.endNode}节"
                    Txt(text,15,gray,mod=Modifier.weight(1f),align=TextAlign.End)
                    Spacer(Modifier.width(5.dp));Mark("下级",15,Color.Gray)
                }
            }
            Cell("自定义时间",{popup="时间"}){
                Txt(if(c.customStart==null)"关闭" else "${c.customStart} - ${c.customEnd}",15,gray,mod=Modifier.weight(1f),align=TextAlign.End)
                Spacer(Modifier.width(5.dp));Mark("下级",15,Color.Gray)
            }
            Cell("教室"){Field(c.room,"选填",Modifier.weight(1f).height(52.dp)){change(c.copy(room=it))}}
            Cell("老师"){Field(c.teacher,"选填",Modifier.weight(1f).height(52.dp)){change(c.copy(teacher=it))}}
            Cell("备注"){Field(c.note,"选填",Modifier.weight(1f).height(52.dp)){change(c.copy(note=it))}}
        }
    if(popup=="时间"){
        CustomHours(c,timeSlots,{popup=""}){a,b-> change(c.copy(customStart=a,customEnd=b));popup=""}
    }
    if(popup=="节数"){
        var day by remember{mutableIntStateOf(c.dayOfWeek)}
        var a by remember{mutableIntStateOf(c.startNode)}
        var b by remember{mutableIntStateOf(c.endNode)}
        val slots=remember{(1..maxOf(dailyNodes,c.endNode)).map{"第 $it 节"}}
        ModalBottomSheet(onDismissRequest={popup=""},scrimColor=Color.Black.copy(.60f),containerColor=Color.White,shape=RoundedCornerShape(14.dp,14.dp),dragHandle=null,
            sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
            Box(Modifier.fillMaxWidth().height(47.dp),Alignment.Center){
                Txt("选择上课时间",16,bold=true)
                Box(Modifier.align(Alignment.CenterEnd).size(42.dp).hit{popup=""},Alignment.Center){Box(Modifier.size(21.dp).background(paper,CircleShape),Alignment.Center){Mark("关闭",13,Color.Gray)}}
            }
            Box(Modifier.fillMaxWidth().padding(horizontal=16.dp),Alignment.Center){
                Column(Modifier.height(45.dp),verticalArrangement=Arrangement.SpaceBetween){Line();Line()}
                Row(verticalAlignment=Alignment.CenterVertically){
                    Wheel(WEEKDAY_FULL,day-1,Modifier.weight(1f)){day=it+1}
                    Wheel(slots,a-1,Modifier.weight(1f)){a=it+1}
                    Txt("—",14,gray)
                    Wheel(slots,b-1,Modifier.weight(1f)){b=it+1}
                }
            }
            Box(Modifier.padding(start=12.dp,end=12.dp,top=25.dp,bottom=30.dp).fillMaxWidth().height(44.dp).background(pink,group).hit{
                change(c.copy(dayOfWeek=day,startNode=minOf(a,b),endNode=maxOf(a,b)));popup=""
            },Alignment.Center){Txt("保存",16,Color.White,true)}
        }
    }
    if(popup=="周数"){
        val picked=remember{mutableStateListOf<Int>().also{it.addAll(c.parsedWeeks())}}
        AlertDialog(onDismissRequest={popup=""},title={MatchDialogDim();Txt("选择周数",20)},text={
            Column(Modifier.heightIn(max=370.dp).verticalScroll(rememberScrollState())){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceAround){
                    listOf("全选","单周","双周").forEachIndexed{i,t-> TextButton({picked.clear();picked.addAll((1..totalWeeks).filter{i==0||it%2==i%2})}){Txt(t,14,purple)} }
                }
                (1..maxOf(totalWeeks,c.parsedWeeks().maxOrNull()?:1)).chunked(5).forEach{row->
                    Row{row.forEach{i->Box(Modifier.padding(2.dp).size(36.dp).background(if(i in picked)purple else Color.White,group).hit{
                        if(i in picked)picked.remove(i) else picked.add(i)
                    },Alignment.Center){Txt("$i",14,if(i in picked)Color.White else gray)}}}
                }
            }
        },confirmButton={TextButton({change(c.copy(weeksText=WeekPatternParser.format(picked.toSet())));popup=""},enabled=picked.isNotEmpty()){Txt("确定",14,purple)}})
    }

}
