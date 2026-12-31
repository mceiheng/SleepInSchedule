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

private val WEEKDAY_SHORT = listOf("一", "二", "三", "四", "五", "六", "日")
private val TOP_DATE_FMT = DateTimeFormatter.ofPattern("yyyy/MM/dd")

private data class PositionedCourseCard(
    val primary: CourseEntity,
    val isCurrentWeek: Boolean,
    val allOverlapping: List<CourseEntity>
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScheduleScreen(viewModel: ScheduleViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pendingImport by viewModel.pendingImport.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.toastEvent.collect { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    val totalWeeks = state.settings.totalWeeks.coerceAtLeast(1)
    val pagerState = rememberPagerState(
        initialPage = (state.currentWeek - 1).coerceIn(0, totalWeeks - 1),
        pageCount = { totalWeeks }
    )

    var hasSyncedInitialWeek by remember { mutableStateOf(false) }
    var syncedWeek by remember { mutableIntStateOf(-1) }
    LaunchedEffect(state.isLoaded, state.currentWeek, totalWeeks) {
        if (state.isLoaded && (!hasSyncedInitialWeek || state.currentWeek != syncedWeek)) {
            hasSyncedInitialWeek = true
            syncedWeek=state.currentWeek
            pagerState.scrollToPage((state.currentWeek - 1).coerceIn(0, totalWeeks - 1))
        } else if (pagerState.currentPage >= totalWeeks) {
            pagerState.scrollToPage(totalWeeks - 1)
        }
    }

    val displayedWeek = (pagerState.currentPage + 1).coerceIn(1, totalWeeks)
    val isViewingCurrentWeek = displayedWeek == state.currentWeek

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showWeekPicker by remember { mutableStateOf(false) }
    var showStartDateDialog by remember { mutableStateOf(false) }
    var showDisplaySettings by remember { mutableStateOf(false) }
    var showTimeSlotsEditor by remember { mutableStateOf(false) }


    var detailCourses by remember { mutableStateOf<List<CourseEntity>?>(null) }
    var editingCourse by remember { mutableStateOf<CourseEntity?>(null) }
    var showEditorDialog by remember { mutableStateOf(false) }

    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.parseCsvFromUri(context.contentResolver, uri)
        }
    }


    fun go(week:Int) {
        showOverflowMenu=false
        showWeekPicker=false
        scope.launch{pagerState.animateScrollToPage((week-1).coerceIn(0,totalWeeks-1),
            animationSpec=spring(dampingRatio=0.86f,stiffness=340f))}
    }
    fun add(day:Int,node:Int) {
        editingCourse=CourseEntity(courseName="",dayOfWeek=day,startNode=node,
            endNode=minOf(node+1,state.settings.dailyNodes),weeksText="1-$totalWeeks",colorIndex=6)
        showEditorDialog=true
    }
    val scroll=rememberScrollState()
    Box(Modifier.fillMaxSize().background(ScheduleColors.BackgroundBrush).statusBarsPadding().navigationBarsPadding()){
        Column {
            Row(Modifier.fillMaxWidth().height(45.5.dp).padding(start=12.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f).offset(y=1.2.dp).hit{showWeekPicker=true}){
                    Txt("第${displayedWeek}周"+if(isViewingCurrentWeek)"  周"+WEEKDAY_SHORT[state.today.dayOfWeek.value-1] else "(非本周)",18,Color.Black,true)
                    Spacer(Modifier.height(2.dp))
                    BasicText(state.today.format(TOP_DATE_FMT),Modifier.offset(y=.28.dp),style=TextStyle(fontSize=13.sp,letterSpacing=.32.sp,fontWeight=FontWeight.Bold,color=Color.Black.copy(.8f)))
                }
                listOf("添加课程","导入 CSV","基础设置").forEachIndexed{i,key->
                    Box(Modifier.size(40.dp).bounceHit(0.86f){
                        when(i){
                            0->add(1,1)
                            1->importCsvLauncher.launch(arrayOf("text/calendar","text/csv","text/comma-separated-values","application/csv","text/plain","application/vnd.ms-excel","application/octet-stream","*/*"))
                            else->showOverflowMenu=true
                        }
                    },Alignment.Center){Mark(key,if(i==0)19 else 20,Color.Black)}
                }
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                beyondViewportPageCount = 1
            ) { pageIndex ->
                val weekNumber = pageIndex + 1
                val pageOffset = ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction)
                    .let { kotlin.math.abs(it).coerceIn(0f, 1f) }
                val eased = 1f - pageOffset
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val s = 0.968f + 0.032f * eased
                        scaleX = s
                        scaleY = s
                        alpha = 0.72f + 0.28f * eased
                    }
                ) {
                    WeekSchedulePage(
                        weekNumber = weekNumber, scroll=scroll,
                        courses = state.courses,
                        timeSlots = state.timeSlots,
                        settings = state.settings,
                        today = state.today,
                        onCourseClick = { overlapping ->
                            detailCourses = overlapping
                        },
                        onEmptyCellClick = ::add
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = !isViewingCurrentWeek && state.isLoaded,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(spring(dampingRatio = 0.80f, stiffness = 420f)) { it } + fadeIn(tween(180)),
            exit = slideOutHorizontally(tween(160)) { it } + fadeOut(tween(140))
        ) {
            Box(Modifier.clip(RoundedCornerShape(topStart=10.dp,bottomStart=10.dp))
                .background(Color.Black.copy(.65f)).bounceHit(0.93f){go(state.currentWeek)}.padding(10.dp)){
                Txt("回\n到\n本\n周",13,Color.White,lines=4)
            }
        }

        // 空课表居中极简提示（不遮挡左侧时间轴）
        if (state.isLoaded && state.courses.isEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (-8).dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "无课表，通过 CSV / ICS 导课",
                    fontSize = 14.sp,
                    color = Color(0xFF4A4E57),
                    fontWeight = FontWeight.Normal
                )
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .border(
                            width = 1.dp,
                            color = Color(0xFF7D838F),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { importCsvLauncher.launch(arrayOf("text/calendar","text/csv","text/comma-separated-values","application/octet-stream","*/*")) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "一键导入",
                        fontSize = 14.sp,
                        color = ScheduleColors.InkPrimary,
                        fontWeight = FontWeight.Normal
                    )
                }
            }
        }
    }


    QuickMenu(showOverflowMenu,displayedWeek,totalWeeks,::go,{showOverflowMenu=false}){id->
        showOverflowMenu=false
        when(id){0->showTimeSlotsEditor=true;1->showDisplaySettings=true;2->showStartDateDialog=true;else->showWeekPicker=true}
    }
    if(showWeekPicker) WeekPopup(displayedWeek,totalWeeks,::go,{go(state.currentWeek)},{showWeekPicker=false})
    detailCourses?.let { list ->
        CourseDetailBottomSheet(
            courses = list,
            displayedWeek = displayedWeek,
            timeSlots = state.timeSlots,
            onUpdate = { changed ->
                viewModel.saveCourse(changed)
                detailCourses=list.map{if(it.id==changed.id)changed else it}
            },
            onEdit = { c ->
                detailCourses = null
                editingCourse = c
                showEditorDialog = true
            },
            onDelete = { c ->
                viewModel.deleteCourse(c)
                detailCourses = list.filterNot { it.id == c.id }.takeIf { it.isNotEmpty() }
            },
            onDismiss = { detailCourses = null }
        )
    }

    var lastEditingCourse by remember { mutableStateOf<CourseEntity?>(null) }
    if (editingCourse != null) lastEditingCourse = editingCourse
    AnimatedVisibility(
        visible = showEditorDialog,
        enter = slideInVertically(spring(dampingRatio = 0.88f, stiffness = 420f)) { (it * 0.22f).toInt() } + fadeIn(tween(180)),
        exit = slideOutVertically(tween(170, easing = FastOutLinearInEasing)) { (it * 0.18f).toInt() } + fadeOut(tween(150))
    ) {
        val base = lastEditingCourse ?: CourseEntity(
            courseName = "",
            dayOfWeek = state.today.dayOfWeek.value,
            startNode = 1,
            endNode = minOf(2, state.settings.dailyNodes),
            weeksText = "1-${minOf(16, totalWeeks)}"
        )
        CourseEditorDialog(
            initial = base, timeSlots=state.timeSlots,
            totalWeeks = totalWeeks,
            dailyNodes = state.settings.dailyNodes,
            onSave = { updated ->
                viewModel.savePeriods(updated)
                showEditorDialog = false
                editingCourse = null
            },
            onDismiss = {
                showEditorDialog = false
                editingCourse = null
            }
        )
    }

    pendingImport?.let { result ->
        CsvImportConfirmDialog(
            result = result,
            existingCount = state.courses.size,
            onToggleAlignStartDate = viewModel::setImportAlignStartDate,
            onConfirmReplace = { viewModel.confirmImport(replaceExisting = true) },
            onConfirmAppend = { viewModel.confirmImport(replaceExisting = false) },
            onDismiss = { viewModel.dismissPendingImport() }
        )
    }

    if (showStartDateDialog) {
        SemesterStartDateDialog(
            currentStartDate = state.settings.semesterStartDate,
            onSelectDate = { date ->
                showStartDateDialog = false
                hasSyncedInitialWeek = false
                viewModel.updateSemesterStartDate(date)
            },
            onDismiss = { showStartDateDialog = false }
        )
    }

    AnimatedVisibility(
        visible = showDisplaySettings,
        enter = slideInHorizontally(spring(dampingRatio = 0.88f, stiffness = 420f)) { (it * 0.28f).toInt() } + fadeIn(tween(180)),
        exit = slideOutHorizontally(tween(165, easing = FastOutLinearInEasing)) { (it * 0.28f).toInt() } + fadeOut(tween(145))
    ) {
        DisplayAndGridSettingsDialog(
            settings = state.settings,week=state.currentWeek,rename=viewModel::updateName,
            setWeek={week->
                val weekday=state.settings.semesterStartDate.dayOfWeek
                viewModel.updateSemesterStartDate(state.today.with(weekday).minusWeeks(week-1L))
                go(week)
            },
            onTime={showTimeSlotsEditor=true}, onDate={showStartDateDialog=true},
            onSave = { total, nodes, sat, sun, showNonCurr, showTeacher, showGrid, heightDp ->
                if (total != state.settings.totalWeeks) viewModel.updateTotalWeeks(total)
                if (nodes != state.settings.dailyNodes) viewModel.updateDailyNodes(nodes)
                viewModel.updateDisplayOptions(sat, sun, showNonCurr, showTeacher, showGrid, heightDp)
                showDisplaySettings = false
            },
            onDismiss = { showDisplaySettings = false }
        )
    }

    AnimatedVisibility(
        visible = showTimeSlotsEditor,
        enter = slideInHorizontally(spring(dampingRatio = 0.88f, stiffness = 420f)) { (it * 0.28f).toInt() } + fadeIn(tween(180)),
        exit = slideOutHorizontally(tween(165, easing = FastOutLinearInEasing)) { (it * 0.28f).toInt() } + fadeOut(tween(145))
    ) {
        TimeSlotsEditorDialog(
            initialSlots = state.timeSlots,
            onSave = { updated ->
                viewModel.saveTimeSlots(updated)
                showTimeSlotsEditor = false
            },
            onDismiss = { showTimeSlotsEditor = false }
        )
    }

}

@Composable
private fun WeekSchedulePage(
    scroll:ScrollState,    weekNumber: Int,
    courses: List<CourseEntity>,
    timeSlots: List<TimeSlotEntity>,
    settings: ScheduleSettings,
    today: LocalDate,
    onCourseClick: (List<CourseEntity>) -> Unit,
    onEmptyCellClick: (day: Int, node: Int) -> Unit
) {
    val visibleDays = remember(settings.showSat, settings.showSun) {
        buildList {
            for (d in 1..5) add(d)
            if (settings.showSat) add(6)
            if (settings.showSun) add(7)
        }
    }
    val weekStart = remember(settings.semesterStartDate, weekNumber) {
        settings.semesterStartDate.with(DayOfWeek.MONDAY).plusWeeks((weekNumber - 1).toLong())
    }
    val monthLabel = weekStart.monthValue

    val axis=30.dp
    val height=settings.itemHeightDp.dp
    val cards=remember(courses,weekNumber,settings){
        buildPositionedCardsByDay(courses,weekNumber,settings.showNonCurrentWeek,settings.dailyNodes,visibleDays)
    }
    Column(Modifier.fillMaxSize().padding(end=4.dp)){
        Row(Modifier.fillMaxWidth().height(46.3.dp).padding(top=2.dp),verticalAlignment=Alignment.CenterVertically){
            Txt("$monthLabel\n月",11,Color.Black,true,Modifier.width(axis),2,TextAlign.Center)
            visibleDays.forEach{day->
                val date=weekStart.plusDays(day-1L)
                val now=date==today
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                    Txt(WEEKDAY_SHORT[day-1],11,Color.Black.copy(if(now)1f else .32f),now)
                    Spacer(Modifier.height(2.dp))
                    Box(Modifier.size(if(now)21.dp else 20.dp,20.dp).background(if(now)Color(0xff323235) else Color.Transparent,RoundedCornerShape(4.dp)),Alignment.Center){
                        Txt(date.dayOfMonth.toString(),11,if(now)Color.White else Color.Black.copy(.32f),now)
                    }
                }
            }
        }
        Row(Modifier.fillMaxSize().verticalScroll(scroll)){
            Column(Modifier.width(axis),horizontalAlignment=Alignment.CenterHorizontally){
                repeat(settings.dailyNodes){i->
                    val slot=timeSlots.getOrNull(i)
                    Column(Modifier.height(height),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
                        Txt((i+1).toString(),14,Color.Black,true,Modifier.offset(x=(-.28).dp,y=.42.dp))
                        if(settings.showTimeInLeftAxis && slot!=null){
                            listOf(slot.startTime,slot.endTime).forEach{Txt(it,9,Color.Black.copy(.56f),mod=Modifier.height(12.3.dp).offset(x=(-.28).dp,y=1.86.dp))}
                        }
                    }
                }
            }
            visibleDays.forEach{day->
                Box(Modifier.weight(1f).height(height*settings.dailyNodes)){
                    Column {
                        repeat(settings.dailyNodes){i->
                            Spacer(Modifier.fillMaxWidth().height(height)
                                .then(if(settings.showGridLines)Modifier.border(.25.dp,ScheduleColors.GridLine) else Modifier)
                                .hit{onEmptyCellClick(day,i+1)})
                        }
                    }
                    cards[day].orEmpty().forEach { card->
                        val course=card.primary
                        val m=Modifier.offset(y=height*(course.startNode-1))
                            .fillMaxWidth().height(height*(minOf(settings.dailyNodes,course.endNode)-course.startNode+1))
                            .padding(start=1.dp,end=1.dp,top=2.dp)
                        val fill=ScheduleColors.resolveColor(course.colorIndex,course.colorHex)
                        val shape=RoundedCornerShape(4.dp)
                        val title=(if(card.isCurrentWeek)"" else "[非本周]")+course.courseName
                        val desc=listOfNotNull(course.room.takeIf{it.isNotBlank()}?.let{"@$it"},
                            course.teacher.takeIf{settings.showTeacher && it.isNotBlank()}).joinToString("\n")
                        Column(m.clip(shape).background(fill.copy(alpha=if(card.isCurrentWeek).50f else .25f))
                            .border(2.dp,Color.White.copy(.5f),shape).bounceHit(0.955f){onCourseClick(card.allOverlapping)}
                            .padding(start=6.3.dp,end=2.7.dp,top=4.dp,bottom=2.dp)){
                            val style=TextStyle(fontSize=12.sp,color=Color.White,lineHeight=14.sp,
                                lineBreak=LineBreak.Simple,fontWeight=FontWeight.Medium)
                            BasicText(title,style=style,overflow=TextOverflow.Ellipsis)
                            if(desc.isNotBlank()){
                                Spacer(Modifier.height(5.dp))
                                BasicText(desc,style=style,overflow=TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildPositionedCardsByDay(
    courses: List<CourseEntity>,
    week: Int,
    showNonCurrentWeek: Boolean,
    dailyNodes: Int,
    visibleDays: List<Int>
): Map<Int, List<PositionedCourseCard>> {
    val result = mutableMapOf<Int, List<PositionedCourseCard>>()
    for (day in visibleDays) {
        val candidates = courses
            .filter { it.dayOfWeek == day && it.startNode <= dailyNodes }
            .map { it to it.occursInWeek(week) }
            .filter { (_, inWeek) -> inWeek || showNonCurrentWeek }
            .sortedWith(
                compareByDescending<Pair<CourseEntity, Boolean>> { it.second }
                    .thenBy { it.first.startNode }
                    .thenByDescending { it.first.endNode }
                    .thenBy { it.first.id }
            )

        val groups = mutableListOf<MutableList<Pair<CourseEntity, Boolean>>>()
        for (item in candidates) {
            val (course, _) = item
            val existingGroup = groups.firstOrNull { grp ->
                grp.any { (other, _) ->
                    rangesOverlap(course.startNode, course.endNode, other.startNode, other.endNode)
                }
            }
            if (existingGroup != null) {
                existingGroup.add(item)
            } else {
                groups.add(mutableListOf(item))
            }
        }

        result[day] = groups.map { grp ->
            val best = grp.first()
            PositionedCourseCard(
                primary = best.first,
                isCurrentWeek = best.second,
                allOverlapping = grp.map { it.first }
            )
        }
    }
    return result
}

private fun rangesOverlap(aStart: Int, aEnd: Int, bStart: Int, bEnd: Int): Boolean {
    return aStart <= bEnd && bStart <= aEnd
}
