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

private val WEEKDAY_FULL="一二三四五六日".map{"周$it"}
private val paper=Color(0xffeef3fb)
private val pink=Color(0xffd62b52)
private val gray=slate
private val faint=Color(0xff61718a)
private val group=RoundedCornerShape(18.dp)

@Composable private fun Page(title:String,close:()->Unit,save:()->Unit,settings:Boolean=false,
    content:@Composable ColumnScope.()->Unit){
    BackHandler(onBack=close)
    val scroll=rememberScrollState()
    FrostHeader(Modifier.fillMaxSize().air().pointerInput(Unit){detectTapGestures{}}
        .statusBarsPadding().imePadding(),66.dp,scroll,header={
        Box(Modifier.fillMaxWidth().height(55.dp).padding(horizontal=14.dp)){
            Box(Modifier.align(Alignment.CenterStart).size(40.dp).bounceHit(.95f,close).glass(20.dp),Alignment.Center){
                Mark(if(title=="添加课程"||title=="编辑课程")"关闭" else "返回",19,midnight)
            }
            Txt(title,19,midnight,true,Modifier.align(Alignment.Center))
            Box(Modifier.align(Alignment.CenterEnd).bounceHit(.95f,save).size(62.dp,38.dp)
                .glass(22.dp,1f,4.dp,ocean),Alignment.Center){Txt("保存",15,Color.White,true)}
        }
    }){
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal=14.dp).padding(top=70.dp).navigationBarsPadding()){
            content()
            Spacer(Modifier.height(38.dp))
        }
    }
}

@Composable private fun Panel(bg:Color=Color.White, content:@Composable ColumnScope.()->Unit){
    Column(Modifier.fillMaxWidth().glass(21.dp,.68f,4.dp,bg).padding(horizontal=15.dp),content=content)
}
@Composable private fun Line(){HorizontalDivider(Modifier.padding(start=23.dp),thickness=.5.dp,color=slate.copy(.16f))}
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
    FloatPanel(onDismiss,true){
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=12.dp),
            horizontalAlignment=Alignment.CenterHorizontally){
            Box(Modifier.fillMaxWidth().height(24.dp).then(LocalPullHandle.current),Alignment.Center){
                Box(Modifier.size(34.dp,4.dp).background(slate.copy(.3f),CircleShape))
            }
            courses.forEach { c->
                Spacer(Modifier.height(5.dp))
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
                                .bounceHit{when(i){0->onEdit(c);1->onEdit(c.copy(id=0,weekNotes=null));else->remove=c}}.background(if(i==2)Color(0xffffeef0) else if(i==0)ocean else paper,CircleShape),Alignment.Center){
                                if(i==0)Txt(k,15,Color.White,bold=true) else Mark(k,18,if(i==2)Color(0xffce3151) else Color.Black)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
    remove?.let{course->
        FrostAlert(onDismissRequest={remove=null},title={Txt("删除课程",20)},text={Txt(course.courseName,16,lines=3)},
            confirmButton={FrostAction({remove=null;onDelete(course)}){Txt("删除",15,pink,true)}},
            dismissButton={FrostAction({remove=null}){Txt("取消",15,purple)}})
    }
}

@Composable private fun Wheel(items:List<String>,value:Int,mod:Modifier,pick:(Int)->Unit){
    val base=items.size*500
    val state=rememberLazyListState(base+value)
    val view=LocalView.current
    var touched by remember{mutableStateOf(false)}
    val center by remember{derivedStateOf{
        val m=state.layoutInfo
        val mid=(m.viewportStartOffset+m.viewportEndOffset)/2
        m.visibleItemsInfo.minByOrNull{kotlin.math.abs(it.offset+it.size/2-mid)}?.index?:(base+value)
    }}
    val scope=rememberCoroutineScope()
    LaunchedEffect(center){if(touched)view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);touched=true;pick(center%items.size)}
    LazyColumn(mod.height(225.dp),state=state,contentPadding=PaddingValues(vertical=90.dp),
        flingBehavior=rememberSnapFlingBehavior(state)){
        items(items.size*1001){i->
            Box(Modifier.fillMaxWidth().height(45.dp).hit{scope.launch{state.animateScrollToItem(i)}},Alignment.Center){
                val delta=kotlin.math.abs(center-i)
                Txt(items[i%items.size],if(delta==0)18 else 14,midnight.copy(when(delta){0->1f;1->.52f;else->.22f}),delta==0)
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
    val notify=LocalNotice.current
    fun warn(msg:String)=notify(msg)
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
                Box(Modifier.size(24.dp).border(1.dp,slate.copy(.22f),CircleShape).padding(2.dp)
                    .border(1.dp,Color.White,CircleShape).background(ScheduleColors.resolveColor(c.colorIndex,c.colorHex),CircleShape))
            }
            Cell("学分"){Field(credit,"选填",Modifier.weight(1f).height(52.dp),keyboard=KeyboardType.Decimal){credit=it}}
        }
        periods.forEachIndexed { index,item->
            Row(Modifier.height(45.dp).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                Txt("时段 ${index+1}",14,slate,mod=Modifier.weight(1f))
                Txt("复制",14,ocean,true,Modifier.hit{periods.add(item.copy(id=0,weekNotes=null))}.padding(8.dp))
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
    var appending by remember { mutableStateOf(false) }
    if (appending) {
        FrostAlert(onDismissRequest={appending=false},containerColor=sheet,title={Txt("同时修改开学日？",19,bold=true)},
            text={Txt("追加后，已有 $existingCount 条课程也会按 ${result.suggestedStartDate} 重新计算日期。如需保留原日期，请返回选择“按当前开学日期”。",15,lines=6)},
            confirmButton={FrostAction(onConfirmAppend){Txt("对齐并追加",14,purple,true)}},
            dismissButton={FrostAction({appending=false}){Txt("返回",14,gray)}})
        return
    }
    var replacing by remember{mutableStateOf(false)}
    if(replacing){
        FrostAlert(onDismissRequest={replacing=false},containerColor=sheet,title={Txt("覆盖当前课表？",19,bold=true)},
            text={Txt("现有 $existingCount 条课程及其备注将被替换。",15,lines=3)},
            confirmButton={FrostAction(onConfirmReplace){Txt("确认覆盖",14,pink)}},
            dismissButton={FrostAction({replacing=false}){Txt("取消",14,purple)}})
        return
    }
    val fmtLabel = if (result.isIcs) "ICS" else "CSV"
    FrostAlert(
        onDismissRequest = onDismiss,
        containerColor = sheet,
        title = { Txt("确认导入 $fmtLabel 课表",19,midnight,true) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "已解析 ${result.courses.size} 门课程\n${result.summaryDetail}",
                    fontSize = 13.5.sp,
                    color = midnight
                )
                result.suggestedStartDate?.let { suggested ->
                    Surface(
                        shape = RoundedCornerShape(15.dp),
                        color = ocean.copy(.06f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "首周从 $suggested 开始，与当前开学日不同",
                                fontSize = 12.sp,
                                color = midnight
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    true to "对齐首周",
                                    false to "按当前开学日期"
                                ).forEach { (alignOpt, text) ->
                                    val selected = result.alignStartDate == alignOpt
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (selected) purple else Color.White)
                                            .hit { onToggleAlignStartDate(alignOpt) }
                                            .padding(vertical = 10.dp, horizontal = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = text,
                                            fontSize = 13.sp,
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
                        text = "当前已有 $existingCount 门课程",
                        fontSize = 12.sp,
                        color = slate
                    )
                }
                if (result.courses.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(15.dp),
                        color = Color.White.copy(.60f),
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
                                    color = midnight,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (result.courses.size > 5) {
                                Text(
                                    text = "… 另有 ${result.courses.size - 5} 条课程",
                                    fontSize = 11.5.sp,
                                    color = slate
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
                FrostAction(onClick = onDismiss) { Txt("取消",15,slate) }
                if (existingCount > 0 && result.courses.isNotEmpty()) {
                    FrostAction(onClick = {if(result.alignStartDate) appending=true else onConfirmAppend()}) { Txt("追加导入",15,ocean,true) }
                }
            }
        },
        confirmButton = {
            FrostAction(
                onClick = {if(existingCount>0)replacing=true else onConfirmReplace()},
                enabled = result.courses.isNotEmpty(),

            ) {
                Txt(if (existingCount > 0) "覆盖导入" else "确认导入",15,if(existingCount>0)pink else ocean,true)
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
    var selected by remember{mutableStateOf(currentStartDate)}
    val years=remember{(minOf(1970,currentStartDate.year)..maxOf(2100,currentStartDate.year)).toList()}
    FloatPanel(onDismiss,true){
        PickerTitle("开学日期",onDismiss){onSelectDate(selected)}
        WheelRow{
            Wheel(years.map{"${it}年"},years.indexOf(selected.year),Modifier.weight(1.35f)){selected=selected.withYear(years[it])}
            Wheel((1..12).map{"${it}月"},selected.monthValue-1,Modifier.weight(1f)){selected=selected.withMonth(it+1)}
            key(selected.lengthOfMonth()){
                Wheel((1..selected.lengthOfMonth()).map{"${it}日"},selected.dayOfMonth-1,Modifier.weight(1f)){selected=selected.withDayOfMonth((it+1).coerceAtMost(selected.lengthOfMonth()))}
            }
        }
    }
}

@Composable private fun PickerTitle(label:String,close:()->Unit,save:()->Unit) {
    Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
        FrostAction(close){Txt("取消",16,slate)}
        Txt(label,17,midnight,true,Modifier.weight(1f),align=TextAlign.Center)
        FrostAction(save){Txt("完成",16,ocean,true)}
    }
}
@Composable private fun WheelRow(content:@Composable RowScope.()->Unit){
    Box(Modifier.fillMaxWidth().padding(start=16.dp,end=16.dp,bottom=18.dp),Alignment.Center){
        Box(Modifier.fillMaxWidth().height(44.dp).glass(14.dp,.72f,1.dp))
        Row(verticalAlignment=Alignment.CenterVertically,content=content)
    }
}
@Composable private fun PickClock(value:LocalTime,close:()->Unit,save:(LocalTime)->Unit){
    var hour by remember{mutableIntStateOf(value.hour)}
    var minute by remember{mutableIntStateOf(value.minute)}
    FloatPanel(close,true){
        PickerTitle("选择时间",close){save(LocalTime.of(hour,minute))}
        WheelRow{
            Wheel((0..23).map{it.toString().padStart(2,'0')},hour,Modifier.weight(1f)){hour=it}
            Txt(":",19,midnight,true)
            Wheel((0..59).map{it.toString().padStart(2,'0')},minute,Modifier.weight(1f)){minute=it}
        }
    }
}

@Composable fun DisplayAndGridSettingsDialog(settings:ScheduleSettings,week:Int,rename:(String)->Unit,setWeek:(Int)->Unit,onTime:()->Unit,onDate:()->Unit,
    onReminder:(Boolean,Int,Boolean)->Unit,
    onSave:(Int,Int,Boolean,Boolean,Boolean,Boolean,Boolean,Int)->Unit,onDismiss:()->Unit){
    var v by remember{mutableStateOf(settings)}
    var edit by remember{mutableStateOf("")}
    var showReminderMins by remember{mutableStateOf(false)}
    val notify=LocalNotice.current
    val widgetCtx=LocalContext.current
    val notifPermLauncher=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        if(granted){
            onReminder(true,settings.reminderMinutesBefore,settings.reminderAutoDnd)
            val tip=if(com.sleepin.schedule.reminder.ReminderScheduler.canScheduleExact(widgetCtx))
                "已开启课前提醒" else "已开启课前提醒，建议开启精确闹钟以保证准时"
            notify(tip)
        }else{
            notify("未授予通知权限，无法发送课前提醒")
        }
    }
    Page("课表设置",onDismiss,{
        if(v.name!=settings.name)rename(v.name)
        onSave(v.totalWeeks,v.dailyNodes,v.showSat,v.showSun,v.showNonCurrentWeek,v.showTeacher,v.showGridLines,v.itemHeightDp)
    },true){
        Spacer(Modifier.height(14.dp))
        Panel(Color.White){
            Row(Modifier.height(55.dp),verticalAlignment=Alignment.CenterVertically){
                Txt("课表名称",16,midnight)
                Field(v.name,"未命名",Modifier.weight(1f).height(55.dp),14){v=v.copy(name=it.take(36))}
            }
        }
        Spacer(Modifier.height(15.dp))
        Txt("课表数据",13,slate,true,mod=Modifier.padding(16.dp))
        Panel(Color.White){
            val sections=listOf("上课时间" to "点击此处更改","开学时间" to settings.semesterStartDate.format(DateTimeFormatter.ofPattern("yyyy-M-d")),
                "每周起始日" to "星期一","当前周" to "第 $week 周",
                "一天课程节数" to "${v.dailyNodes} 节","学期周数" to "${v.totalWeeks} 周","课程格子高度" to "${v.itemHeightDp-2} dp")
            sections.forEachIndexed{i,(k,value)->
                if(i>0)Line()
                Row(Modifier.height(55.dp).fillMaxWidth().hit{when(i){0->onTime();1->onDate();2->Unit;else->edit=k}},
                    verticalAlignment=Alignment.CenterVertically){
                    Txt(k,16,midnight,mod=Modifier.weight(1f));Txt(value,14,slate)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Panel(Color.White){
            listOf("显示周六" to v.showSat,"显示周日" to v.showSun,"显示非本周课程" to v.showNonCurrentWeek,
                "显示老师" to v.showTeacher,"显示分隔线" to v.showGridLines).forEachIndexed{i,(k,value)->
                if(i>0)Line()
                val toggle:()->Unit={
                    v=when(i){0->v.copy(showSat=!value);1->v.copy(showSun=!value);2->v.copy(showNonCurrentWeek=!value)
                        3->v.copy(showTeacher=!value);else->v.copy(showGridLines=!value)}
                }
                Row(Modifier.height(55.dp).fillMaxWidth().hit(toggle),verticalAlignment=Alignment.CenterVertically){
                    Txt(k,16,midnight,mod=Modifier.weight(1f))
                    ScheduleSwitch(value,toggle)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Txt("课前提醒",13,slate,true,mod=Modifier.padding(16.dp))
        Panel(Color.White){
            val remOn=settings.reminderEnabled
            val remMins=settings.reminderMinutesBefore
            val dndOn=settings.reminderAutoDnd
            val toggle:()->Unit={
                if(!remOn){
                    if(android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.TIRAMISU &&
                        !com.sleepin.schedule.reminder.ReminderScheduler.hasNotificationPermission(widgetCtx)){
                        notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }else{
                        onReminder(true,remMins,dndOn)
                        val tip=if(com.sleepin.schedule.reminder.ReminderScheduler.canScheduleExact(widgetCtx))
                            "已开启课前提醒" else "已开启课前提醒，建议开启精确闹钟以保证准时"
                        notify(tip)
                    }
                }else{
                    onReminder(false,remMins,false)
                    notify("已关闭课前提醒")
                }
            }
                Row(Modifier.height(55.dp).fillMaxWidth().hit(toggle),verticalAlignment=Alignment.CenterVertically){
                Txt("课前通知提醒",16,midnight,mod=Modifier.weight(1f))
                ScheduleSwitch(remOn,toggle)
            }
            Line()
            Row(Modifier.height(55.dp).fillMaxWidth().hit{showReminderMins=true},
                verticalAlignment=Alignment.CenterVertically){
                Txt("提前提醒时间",16,midnight,mod=Modifier.weight(1f))
                Txt("提前 $remMins 分钟",14,slate)
            }
            AnimatedVisibility(visible=remOn,enter=expandVertically(spring(.95f,520f))+fadeIn(),exit=shrinkVertically()+fadeOut()){
                Column {
                Line()
                val toggle:()->Unit={
                    if(!dndOn && !com.sleepin.schedule.reminder.ReminderScheduler.hasDndPermission(widgetCtx)){
                        notify("请先授予「勿扰/免打扰」权限")
                        runCatching{
                            widgetCtx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                        }
                    }else{
                        onReminder(true,remMins,!dndOn)
                    }
                }
                Row(Modifier.height(55.dp).fillMaxWidth().hit(toggle),verticalAlignment=Alignment.CenterVertically){
                    Txt("上课时自动免打扰",16,midnight,mod=Modifier.weight(1f))
                    ScheduleSwitch(dndOn,toggle)
                }
                if(android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.S &&
                    !com.sleepin.schedule.reminder.ReminderScheduler.canScheduleExact(widgetCtx)){
                    Line()
                    Row(Modifier.height(55.dp).fillMaxWidth().hit{
                        runCatching{
                            val i=android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                .setData(android.net.Uri.parse("package:${widgetCtx.packageName}"))
                            widgetCtx.startActivity(i)
                        }
                    },verticalAlignment=Alignment.CenterVertically){
                        Txt("精确闹钟权限",16,midnight,mod=Modifier.weight(1f))
                        Txt("去开启",14,purple)
                        Spacer(Modifier.width(6.dp))
                        Mark("下级",15,Color.Gray)
                    }
                }
                Line()
                Row(Modifier.height(55.dp).fillMaxWidth().hit{
                    if(com.sleepin.schedule.reminder.ReminderScheduler.hasNotificationPermission(widgetCtx)){
                        com.sleepin.schedule.reminder.ReminderScheduler.sendTestNotification(widgetCtx,remMins)
                        notify("已发送测试提醒（下拉或锁屏查看倒计时）")
                    }else if(android.os.Build.VERSION.SDK_INT>=33){
                        notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                },verticalAlignment=Alignment.CenterVertically){
                    Txt("发送测试提醒",16,midnight,mod=Modifier.weight(1f))
                    Txt("立即预览",14,slate)
                    Spacer(Modifier.width(6.dp))
                    Mark("下级",15,Color.Gray)
                }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Txt("桌面小组件",13,slate,true,mod=Modifier.padding(16.dp))
        Panel(Color.White){
            listOf(
                "添加「今日迷你」" to ("2×2" to com.sleepin.schedule.widget.MiniTodayWidgetProvider::class.java),
                "添加「今日课程」" to ("4×2" to com.sleepin.schedule.widget.TodayWidgetProvider::class.java),
                "添加「本周课表」" to ("4×4" to com.sleepin.schedule.widget.WeekWidgetProvider::class.java)
            ).forEachIndexed{i,(label,meta)->
                if(i>0)Line()
                val (sizeText,cls)=meta
                Row(Modifier.height(55.dp).fillMaxWidth().hit{
                    val mgr=android.appwidget.AppWidgetManager.getInstance(widgetCtx)
                    val cn=android.content.ComponentName(widgetCtx,cls)
                    val ok=android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.O &&
                        mgr.isRequestPinAppWidgetSupported &&
                        runCatching{mgr.requestPinAppWidget(cn,null,null)}.getOrDefault(false)
                    if(!ok){
                        notify("请在桌面双指捏合 → 卡片 → 经典小工具 中添加")
                    }
                },verticalAlignment=Alignment.CenterVertically){
                    Txt(label,16,midnight,mod=Modifier.weight(1f))
                    Txt(sizeText,14,slate)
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
        FrostAlert(onDismissRequest={edit=""},modifier=Modifier.width(296.dp),containerColor=Color(0xffeae9f1),title={Txt(edit,20)},text={
            FrostField(x,{if(it.length<=2 && it.all(Char::isDigit))x=it},singleLine=true,
                shape=group,prefix=if(current){{Txt("第")}}else null,suffix=if(current){{Txt("周")}}else null,
                supportingText={Txt("范围 ${bounds.first} ~ ${bounds.last}",12)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
        },confirmButton={FrostAction({
            v=when{current->{setWeek(x.toInt());v};nodes->v.copy(dailyNodes=x.toInt());weeks->v.copy(totalWeeks=x.toInt());else->v.copy(itemHeightDp=x.toInt()+2)}
            edit=""
        },enabled=(x.toIntOrNull()?:0) in bounds){Txt("确定",14,purple)}},dismissButton={FrostAction({edit=""}){Txt("取消",14,purple)}})
    }
    if(showReminderMins){
        val options=listOf(5,10,15,20,30,45,60)
        FrostAlert(onDismissRequest={showReminderMins=false},modifier=Modifier.width(296.dp),containerColor=Color(0xffeae9f1),
            title={Txt("提前提醒时间",20)},
            text={
                Column{
                    options.forEach{m->
                        val selected=m==settings.reminderMinutesBefore
                        Row(Modifier.fillMaxWidth().height(46.dp).hit{
                            onReminder(settings.reminderEnabled,m,settings.reminderAutoDnd)
                            showReminderMins=false
                        },verticalAlignment=Alignment.CenterVertically){
                            Txt("提前 $m 分钟",15,if(selected)purple else Color.Black,bold=selected,mod=Modifier.weight(1f))
                            if(selected)Mark("选择",16,purple)
                        }
                    }
                }
            },
            confirmButton={FrostAction({showReminderMins=false}){Txt("关闭",14,purple)}})
    }
}

@Composable fun TimeSlotsEditorDialog(initialSlots:List<TimeSlotEntity>,onSave:(List<TimeSlotEntity>)->Unit,onDismiss:()->Unit){
    val times=remember{initialSlots.toMutableStateList()}
    var edit by remember{mutableIntStateOf(-1)}
    val notify=LocalNotice.current
    var fixed by remember{mutableStateOf(false)}
    Page("编辑时间表",onDismiss,{
        if(times.any{it.startTime>=it.endTime})notify("结束时间应晚于开始时间")
        else onSave(times.toList())
    }){
        Panel{Row(Modifier.height(52.dp),verticalAlignment=Alignment.CenterVertically){Txt("时间表名称",mod=Modifier.weight(1f));Txt("默认",15,gray)}}
        Spacer(Modifier.height(12.dp))
        Panel{
            val toggle:()->Unit={fixed=!fixed}
                Row(Modifier.height(52.dp).hit(toggle),verticalAlignment=Alignment.CenterVertically){
                Txt("固定上课时长",mod=Modifier.weight(1f))
                ScheduleSwitch(fixed,toggle)
            }
            Txt(if(fixed)"调整上课时间时同步调整下课时间" else "上课、下课时间可以分别调整",12,gray,mod=Modifier.padding(bottom=14.dp))
        }
        Txt("每日作息 · 24 小时制",13,Color.Gray,mod=Modifier.padding(16.dp,14.dp))
        Panel{
            times.forEachIndexed{i,t->
                if(i>0)Line()
                Row(Modifier.height(52.dp),verticalAlignment=Alignment.CenterVertically){
                    Txt("第 ${t.node} 节课",mod=Modifier.weight(1f))
                    listOf(t.startTime,t.endTime).forEachIndexed{j,str->
                        if(j==1)Txt(" - ",16,bold=true)
                        Box(Modifier.width(62.dp).height(43.dp).hit{edit=i*2+j}.padding(vertical=5.dp).background(paper,RoundedCornerShape(10.dp)),Alignment.Center){Txt(str)}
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
        PickClock(value,{edit=-1}){time->
                val len=Duration.between(LocalTime.parse(t.startTime),LocalTime.parse(t.endTime))
                times[i]=if(start)t.copy(startTime=time.toString(),endTime=if(fixed)time.plus(len).toString() else t.endTime)
                    else t.copy(endTime=time.toString())
                edit=-1

        }
    }
}


@Composable private fun NoteRow(c:CourseEntity,week:Int,update:(CourseEntity)->Unit) {
    val entries=remember(c.weekNotes){runCatching{org.json.JSONObject(c.weekNotes?:"{}")}.getOrElse{org.json.JSONObject()}}
    var local by remember(c.id,week){mutableStateOf(true)}
    var editing by remember{mutableStateOf(false)}
    val thumb by animateFloatAsState(if(local)0f else 1f,spring(.84f,540f),label="noteScope")
    val note=if(local)entries.optString(week.toString(),"") else c.note
    Row(Modifier.height(56.dp).fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Mark("备注",17,faint)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f).fillMaxHeight().hit{editing=true},Alignment.CenterStart){
            val hint=if(local && c.note.isNotBlank())c.note else "添加备注"
            Txt(note.ifBlank{hint},15,if(note.isBlank() && hint!=c.note)faint else gray,lines=2)
        }
        Box(Modifier.background(Color(0xffeeeff3),RoundedCornerShape(10.dp)).padding(2.dp)){
            Box(Modifier.size(52.dp,32.dp).graphicsLayer{translationX=52.dp.toPx()*thumb}
                .shadow(1.dp,RoundedCornerShape(8.dp)).background(Color.White,RoundedCornerShape(8.dp)))
            Row {
                listOf("仅本周","所有周").forEachIndexed{i,label->
                    val on=local==(i==0)
                    Box(Modifier.size(52.dp,32.dp).bounceHit(.96f){local=i==0},Alignment.Center){
                        Txt(label,12,if(on)Color.Black else gray,on)
                    }
                }
            }
        }
    }
    if(editing) {
        var text by remember{mutableStateOf(note)}
        FrostAlert(onDismissRequest={editing=false},title={Txt(if(local)"第${week}周备注" else "所有周备注",19)},
            text={FrostField(text,{text=it},maxLines=4,shape=group)},
            confirmButton={FrostAction({
                if(local) {
                    val map=org.json.JSONObject(entries.toString())
                    if(text.isBlank())map.remove(week.toString()) else map.put(week.toString(),text)
                    update(c.copy(weekNotes=map.toString()))
                } else update(c.copy(note=text))
                editing=false
            }){Txt("保存",14,purple,true)}},dismissButton={FrostAction({editing=false}){Txt("取消",14,purple)}})
    }
}

@Composable private fun CustomHours(c:CourseEntity,slots:List<TimeSlotEntity>,close:()->Unit,save:(String?,String?)->Unit){
    var a by remember{mutableStateOf(c.customStart?:slots.getOrNull(c.startNode-1)?.startTime?:"08:00")}
    var b by remember{mutableStateOf(c.customEnd?:slots.getOrNull(c.endNode-1)?.endTime?:"08:50")}
    var pick by remember{mutableIntStateOf(-1)}
    FrostAlert(onDismissRequest=close,containerColor=paper,title={Txt("自定义时间",20)},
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
                FrostAction({save(null,null)}){Txt("使用默认作息",14,pink)}
            }
        },confirmButton={FrostAction({save(a,b)},enabled=a<b){Txt("保存",14,if(a<b)ocean else faint,true)}},
        dismissButton={FrostAction(close){Txt("取消",14,gray)}})
    if(pick>=0){
        val start=pick==0
        PickClock(LocalTime.parse(if(start)a else b),{pick=-1}){time->
            if(start)a=time.toString() else b=time.toString()
            pick=-1
        }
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
    FloatPanel(close){
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=18.dp)){
            Box(Modifier.fillMaxWidth().height(59.dp),Alignment.Center){Txt("选择颜色",18,bold=true)}
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)){
                Canvas(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(14.dp)).track(false)){
                    drawRect(Brush.horizontalGradient(listOf(Color.White,Color.hsv(hue,1f,1f))))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent,Color.Black)))
                    val inset=11.dp.toPx().coerceAtMost(size.minDimension/2)
                    val pos=androidx.compose.ui.geometry.Offset((size.width*sat).coerceIn(inset,size.width-inset),(size.height*(1-lum)).coerceIn(inset,size.height-inset))
                    drawCircle(Color.Black.copy(.12f),8.5.dp.toPx(),pos)
                    drawCircle(Color.White,7.5.dp.toPx(),pos)
                    drawCircle(chosen,5.dp.toPx(),pos)
                }
                Spacer(Modifier.width(16.dp))
                Canvas(Modifier.width(32.dp).fillMaxHeight().track(true)){
                    drawRoundRect(Brush.verticalGradient((6 downTo 0).map{Color.hsv(it*60f,1f,1f)}),cornerRadius=androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()))
                    val y=(1f-hue/360f)*size.height
                    drawLine(Color.White,androidx.compose.ui.geometry.Offset(-5.dp.toPx(),y),
                        androidx.compose.ui.geometry.Offset(size.width+5.dp.toPx(),y),6.dp.toPx(),StrokeCap.Round)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top=20.dp).height(38.dp),verticalAlignment=Alignment.CenterVertically){
                Spacer(Modifier.width(72.dp).height(36.dp).background(chosen,RoundedCornerShape(11.dp)))
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)){
                    Row(Modifier.height(40.dp).glass(12.dp,.62f,1.dp).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
                        Txt("# ",16,gray)
                        BasicTextField(hex,{s->
                            hex=s.removePrefix("#").filter{it.digitToIntOrNull(16)!=null}.take(6).uppercase()
                            if(hex.length==6){
                                val z=hsv(Color(android.graphics.Color.parseColor("#$hex")))
                                hue=z[0];sat=z[1];lum=z[2]
                            }
                        },singleLine=true,textStyle=TextStyle(fontSize=17.sp,color=Color.Black))
                    }
                    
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
        FloatPanel({popup=""},true){
            PickerTitle("选择上课时间",{popup=""}){
                change(c.copy(dayOfWeek=day,startNode=minOf(a,b),endNode=maxOf(a,b)));popup=""
            }
            WheelRow{
                Wheel(WEEKDAY_FULL,day-1,Modifier.weight(1f)){day=it+1}
                Wheel(slots,a-1,Modifier.weight(1f)){a=it+1}
                Txt("—",14,gray)
                Wheel(slots,b-1,Modifier.weight(1f)){b=it+1}
            }
        }
    }
    if(popup=="周数"){
        val picked=remember{mutableStateListOf<Int>().also{it.addAll(c.parsedWeeks())}}
        FrostAlert(onDismissRequest={popup=""},title={Txt("选择周数",19,midnight,true)},text={
            Column(Modifier.heightIn(max=370.dp).verticalScroll(rememberScrollState())){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceAround){
                    listOf("全选","单周","双周").forEachIndexed{i,t-> FrostAction({picked.clear();picked.addAll((1..totalWeeks).filter{i==0||it%2==i%2})}){Txt(t,14,purple)} }
                }
                (1..maxOf(totalWeeks,c.parsedWeeks().maxOrNull()?:1)).chunked(5).forEach{row->
                    Row(Modifier.fillMaxWidth()){repeat(5){col->val i=row.getOrNull(col)
                        Box(Modifier.weight(1f).height(46.dp),Alignment.Center){
                        if(i!=null)Box(Modifier.size(39.dp).background(if(i in picked)purple else Color.White,CircleShape).hit{
                        if(i in picked)picked.remove(i) else picked.add(i)
                    },Alignment.Center){Txt("$i",16,if(i in picked)Color.White else gray)}}}}
                }
            }
        },confirmButton={FrostAction({change(c.copy(weeksText=WeekPatternParser.format(picked.toSet())));popup=""},enabled=picked.isNotEmpty()){Txt("确定",14,purple)}})
    }

}

@Composable
private fun ScheduleSwitch(on: Boolean, toggle:()->Unit) {
    val span=with(LocalDensity.current){18.dp.toPx()}
    var drag by remember{mutableStateOf<Float?>(null)}
    val view=LocalView.current
    var previous by remember{mutableStateOf(on)}
    LaunchedEffect(on){if(previous!=on)view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);previous=on}
    val color by animateColorAsState(if(on) Color(0xff30bb75) else Color(0xffd9dfe9), spring(.95f,630f), label="track")
    val offset by animateFloatAsState(if(on) 1f else 0f,spring(.82f,600f),label="thumb")
    Box(Modifier.size(44.dp,26.dp)
        .draggable(rememberDraggableState { dx -> drag=((drag?:offset)+dx/span).coerceIn(0f,1f) },Orientation.Horizontal,
            onDragStopped={velocity->
                val target=(drag?:offset)+velocity*.04f/span>.5f
                drag=null
                if(target!=on)toggle()
            }).background(color,CircleShape).padding(3.dp)
        .semantics { stateDescription=if(on)"已开启" else "已关闭" }){
        Box(Modifier.size(20.dp).graphicsLayer { translationX=span*(drag?:offset) }
            .shadow(1.dp,CircleShape).background(Color.White,CircleShape))
    }
}
