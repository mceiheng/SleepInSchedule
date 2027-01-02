package com.sleepin.schedule.ui.screens

import androidx.activity.compose.*
import kotlinx.coroutines.flow.drop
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


private val WEEKDAY_SHORT = listOf("一", "二", "三", "四", "五", "六", "日")
private val TOP_DATE_FMT = DateTimeFormatter.ofPattern("yyyy/MM/dd")

internal data class PositionedCourseCard(
    val primary: CourseEntity,
    val isCurrentWeek: Boolean,
    val allOverlapping: List<CourseEntity>
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScheduleScreen(viewModel: ScheduleViewModel) {
    var notice by remember { mutableStateOf<Pair<String,Long>?>(null) }
    val notify:(String)->Unit=remember { { msg -> notice=msg to System.nanoTime() } }
    GlassScene {
        CompositionLocalProvider(LocalNotice provides notify){ ScheduleContent(viewModel) }
        NoticeOverlay(notice){notice=null}
    }
}

@Composable private fun ScheduleContent(viewModel:ScheduleViewModel) {
    val notify=LocalNotice.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pendingImport by viewModel.pendingImport.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.toastEvent.collect { msg ->
            notify(msg)
        }
    }

    val totalWeeks = state.settings.totalWeeks.coerceAtLeast(1)
    val pagerState = rememberPagerState(
        initialPage = (state.currentWeek - 1).coerceIn(0, totalWeeks - 1),
        pageCount = { totalWeeks }
    )

    var hasSyncedInitialWeek by remember(state.settings.semesterStartDate) { mutableStateOf(false) }
    var syncedWeek by remember { mutableIntStateOf(-1) }
    LaunchedEffect(state.isLoaded, state.currentWeek, totalWeeks, state.settings.semesterStartDate) {
        if (state.isLoaded && (!hasSyncedInitialWeek || state.currentWeek != syncedWeek)) {
            hasSyncedInitialWeek = true
            syncedWeek=state.currentWeek
            pagerState.scrollToPage((state.currentWeek - 1).coerceIn(0, totalWeeks - 1))
        } else if (pagerState.currentPage >= totalWeeks) {
            pagerState.scrollToPage(totalWeeks - 1)
        }
    }

    val displayedWeek by remember(pagerState,totalWeeks) { derivedStateOf { (pagerState.currentPage + 1).coerceIn(1,totalWeeks) } }
    val termWeek = state.settings.weekOn(state.today)

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showWeekPicker by remember { mutableStateOf(false) }
    var showStartDateDialog by remember { mutableStateOf(false) }
    var showDisplaySettings by remember { mutableStateOf(false) }
    var showTimeSlotsEditor by remember { mutableStateOf(false) }


    var detailCourses by remember { mutableStateOf<List<CourseEntity>?>(null) }
    var editingCourse by remember { mutableStateOf<CourseEntity?>(null) }
    var showEditorDialog by remember { mutableStateOf(false) }
    var editorSession by remember { mutableIntStateOf(0) }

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
        editorSession++
        showEditorDialog=true
    }
    val scroll=rememberScrollState()
    val tactile=LocalView.current
    val courseText=rememberTextMeasurer(cacheSize=144)
    LaunchedEffect(pagerState){
        snapshotFlow{pagerState.settledPage}.drop(1).collect{
            tactile.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
    }
    Box(Modifier.fillMaxSize().air().statusBarsPadding().navigationBarsPadding().padding(horizontal=4.dp)){
        FrostHeader(Modifier.fillMaxSize(),134.dp,scroll,header={
            Column{
            Row(Modifier.fillMaxWidth().height(74.dp).padding(start=14.dp,end=10.dp),verticalAlignment=Alignment.CenterVertically) {
                val anchor = state.settings.semesterStartDate.with(DayOfWeek.MONDAY)
                AnimatedContent(
                    targetState = displayedWeek,
                    modifier = Modifier.weight(1f).bounceHit(.97f) { tactile.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);showWeekPicker=true },
                    transitionSpec = {
                        val direction = if (targetState>initialState) 1 else -1
                        (slideInVertically(spring(.94f,650f)) { direction*it/4 } + fadeIn(spring(.96f,665f)))
                            .togetherWith(slideOutVertically(spring(.94f,650f)){ -direction*it/4 } + fadeOut(spring(.96f,665f)))
                    }, label = "weekTitle"
                ) { week ->
                    val monday = anchor.plusWeeks(week-1L)
                    val sunday = monday.plusDays(6)
                    val current = week == termWeek
                    val label = when {
                        current -> "  周"+WEEKDAY_SHORT[state.today.dayOfWeek.value-1]
                        termWeek==null && week==state.currentWeek -> "  "+state.settings.termLabel(state.today)
                        else -> ""
                    }
                    Column(Modifier.fillMaxWidth()){
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Txt("第${week}周",23,midnight,true)
                            if(label.isNotEmpty()) Txt(label,17,slate,true,Modifier.weight(1f,false))
                            Spacer(Modifier.width(3.dp))
                            Mark("展开",15,slate)
                        }
                        Spacer(Modifier.height(2.dp))
                        val date = if(current) state.today.format(TOP_DATE_FMT)
                            else "${monday.monthValue}/${monday.dayOfMonth} – ${sunday.monthValue}/${sunday.dayOfMonth}"
                        Txt(date,13,slate)
                    }
                }
                AnimatedVisibility(
                    visible = displayedWeek!=state.currentWeek && state.isLoaded,
                    enter = fadeIn(spring(.96f,665f))+scaleIn(spring(.85f,520f),initialScale=.91f),
                    exit = fadeOut(spring(.96f,665f))
                ) {
                    Box(Modifier.padding(end=4.dp).height(40.dp).bounceHit { go(state.currentWeek) },
                        Alignment.Center) {
                        Txt(if(termWeek==null)"返回" else "本周",13,purple,true,
                            Modifier.glass(18.dp,.53f,3.dp).padding(10.dp,7.dp))
                    }
                }
                Row(Modifier.glass(26.dp,.43f,10.dp).padding(horizontal=4.dp)){
                listOf("添加课程","导入 CSV","基础设置").forEachIndexed{i,key->
                    Box(Modifier.size(44.dp).bounceHit(0.955f){
                        tactile.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                        when(i){
                            0->add(1,1)
                            1->importCsvLauncher.launch(arrayOf("text/calendar","text/csv","text/comma-separated-values","application/csv","text/plain","application/vnd.ms-excel","application/octet-stream","*/*"))
                            else->showOverflowMenu=true
                        }
                    },Alignment.Center){Mark(key,if(i==0)21 else 20,midnight)}
                }
                }
            }
            val start=state.settings.semesterStartDate.with(DayOfWeek.MONDAY)
            DateStrip(start.plusWeeks(displayedWeek-1L),state.settings,state.today,pagerState)
            }
        }){
            val rowPitch=with(LocalDensity.current){
                maxOf(state.settings.itemHeightDp.dp,41.sp.toDp()+4.dp).roundToPx().toDp()
            }
            Row(Modifier.fillMaxSize()) {
                TimeAxis(scroll,rowPitch,state.settings,state.timeSlots)
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxHeight().weight(1f),
                    userScrollEnabled = state.isLoaded,
                    flingBehavior = PagerDefaults.flingBehavior(pagerState, snapAnimationSpec = spring(.94f,485f)),
                    beyondViewportPageCount = 1
                ) { pageIndex ->
                    val weekNumber = pageIndex + 1
                    Box(
                        Modifier.fillMaxSize().graphicsLayer {
                            // Offset changes every frame. Read it in the layer only.
                            val distance = kotlin.math.abs(pagerState.getOffsetDistanceInPages(pageIndex)).coerceAtMost(1f)
                            scaleX = 1f - .012f * distance
                            scaleY = 1f
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                            alpha = 1f - .12f * distance
                        }
                    ) {
                        WeekSchedulePage(
                            weekNumber = weekNumber, scroll=scroll, courseText=courseText,
                            courses = state.courses,
                            height = rowPitch,
                            settings = state.settings,
                            onCourseClick = { overlapping ->
                                detailCourses = overlapping
                            },
                            onEmptyCellClick = ::add
                        )
                    }
                }
            }
        }
        // 空课表居中极简提示（不遮挡左侧时间轴）
        AnimatedVisibility(
            visible = state.isLoaded && state.courses.isEmpty(),
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(spring(.96f,665f))+scaleIn(initialScale=.96f),
            exit = fadeOut(spring(.96f,665f))
        ) {
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                Txt("还没有课程",17,ScheduleColors.InkPrimary,true)
                Spacer(Modifier.height(6.dp))
                Txt("轻点空白格添加，或导入 CSV / ICS",13,Color(0xff535b70))
                Spacer(Modifier.height(16.dp))
                Row(Modifier.bounceHit(.96f) {
                    if (state.courses.isEmpty()) importCsvLauncher.launch(arrayOf("*/*"))
                }.glass(24.dp,.58f,5.dp).padding(20.dp,11.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Mark("导入 CSV",17,purple)
                    Spacer(Modifier.width(7.dp))
                    Txt("导入课表",14,purple,true)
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
                editorSession++
                showEditorDialog = true
            },
            onDelete = { c ->
                viewModel.deleteCourse(c)
                detailCourses = list.filterNot { it.id == c.id }.takeIf { it.isNotEmpty() }
            },
            onDismiss = { detailCourses = null }
        )
    }

    AnimatedVisibility(
        visible = showEditorDialog,
        enter = slideInVertically(spring(dampingRatio = 0.94f, stiffness = 480f)) { (it * 0.105f).toInt() } + fadeIn(spring(.96f,665f)),
        exit = slideOutVertically(spring(.96f,635f)) { (it * 0.09f).toInt() } + fadeOut(spring(.96f,665f))
    ) {
        val base = editingCourse ?: return@AnimatedVisibility
        key(editorSession) {
        CourseEditorDialog(
            initial = base, timeSlots=state.timeSlots,
            totalWeeks = totalWeeks,
            dailyNodes = state.settings.dailyNodes,
            onSave = { updated ->
                if (showEditorDialog) viewModel.savePeriods(updated)
                showEditorDialog = false
            },
            onDismiss = {
                showEditorDialog = false
            }
        )
        }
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
                viewModel.updateSemesterStartDate(date)
            },
            onDismiss = { showStartDateDialog = false }
        )
    }

    AnimatedVisibility(
        visible = showDisplaySettings,
        enter = slideInHorizontally(spring(dampingRatio = 0.94f, stiffness = 480f)) { (it * 0.14f).toInt() } + fadeIn(spring(.96f,665f)),
        exit = slideOutHorizontally(spring(.96f,635f)) { (it * 0.14f).toInt() } + fadeOut(spring(.96f,665f))
    ) {
        DisplayAndGridSettingsDialog(
            settings = state.settings,week=state.currentWeek,rename=viewModel::updateName,
            setWeek={week->
                val weekday=state.settings.semesterStartDate.dayOfWeek
                viewModel.updateSemesterStartDate(state.today.with(weekday).minusWeeks(week-1L))
                go(week)
            },
            onTime={showTimeSlotsEditor=true}, onDate={showStartDateDialog=true},
            onReminder = viewModel::updateReminderSettings,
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
        enter = slideInHorizontally(spring(dampingRatio = 0.94f, stiffness = 480f)) { (it * 0.14f).toInt() } + fadeIn(spring(.96f,665f)),
        exit = slideOutHorizontally(spring(.96f,635f)) { (it * 0.14f).toInt() } + fadeOut(spring(.96f,665f))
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
    scroll:ScrollState, weekNumber: Int, courseText:TextMeasurer,
    courses: List<CourseEntity>,
    height: Dp,
    settings: ScheduleSettings,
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
    val cards=remember(courses,weekNumber,settings){
        buildPositionedCardsByDay(courses,weekNumber,settings.showNonCurrentWeek,settings.dailyNodes,visibleDays)
    }
    Row(Modifier.fillMaxSize().padding(end=2.dp).verticalScroll(scroll).padding(top=134.dp,bottom=22.dp)){
            visibleDays.forEach{day->
                Box(Modifier.weight(1f).height(height*settings.dailyNodes)){
                    // One hit surface per column instead of 4–60 clickable layouts.
                    // Cards are later siblings and win hit testing. Scroll/fling cancels the tap.
                    val addAt by rememberUpdatedState(onEmptyCellClick)
                    val count = settings.dailyNodes
                    val dayCards=cards[day].orEmpty()
                    Box(Modifier.matchParentSize().drawBehind {
                        if(settings.showGridLines){
                            val step = size.height/count
                            val stroke = 1f
                            for (i in 0..count) {
                                val y = i*step
                                drawLine(ScheduleColors.GridLine,androidx.compose.ui.geometry.Offset(0f,y),
                                    androidx.compose.ui.geometry.Offset(size.width,y),stroke)
                            }
                            drawLine(ScheduleColors.GridLine,androidx.compose.ui.geometry.Offset.Zero,
                                androidx.compose.ui.geometry.Offset(0f,size.height),stroke)
                        }
                    }.semantics {
                        contentDescription="周"+WEEKDAY_SHORT[day-1]+"空白时段"
                        customActions=(1..count).filter { n ->
                            dayCards.none { n in it.primary.startNode..it.primary.endNode }
                        }.map { n -> CustomAccessibilityAction("第${n}节添加课程") { addAt(day,n);true } }
                    }.pointerInput(day,count){
                        detectTapGestures { tap ->
                            val node = (tap.y*count/size.height).toInt().coerceIn(0,count-1)+1
                            addAt(day,node)
                        }
                    })
                    dayCards.forEach { card->
                        val course=card.primary
                        val m=Modifier.offset(y=height*(course.startNode-1))
                            .fillMaxWidth().height(height*(minOf(settings.dailyNodes,course.endNode)-course.startNode+1))
                        val fill=ScheduleColors.resolveColor(course.colorIndex,course.colorHex)
                        key(course.id) {
                            CourseBlock(m, card, fill, settings.showTeacher, courseText) {
                                onCourseClick(card.allOverlapping)
                            }
                        }
                    }
                }
            }
    }
}

@Composable
private fun CourseBlock(
    modifier: Modifier, card: PositionedCourseCard, fill: Color,
    showTeacher: Boolean, measure: TextMeasurer, open: ()->Unit
) {
    val c = card.primary
    val active = card.isCurrentWeek
    val pigment = if(active) fill else Color(0xffa3b1c5)
    val ink = if(active)lerp(Color(0xff101e32),fill,.22f) else slate
    val bg = lerp(Color.White,pigment,if(active).44f else .13f)
    val extra = listOfNotNull(c.room.trim().removePrefix("@").takeIf { it.isNotEmpty() }?.let{"@$it"},
        c.teacher.takeIf { showTeacher && it.isNotBlank() }).joinToString("\n")
    val view=LocalView.current
    // Reuse shaped paragraphs between weeks. Constrain to the actual column and row
    // rather than predicting line count from the user's preferred grid size.
    Spacer(modifier.bounceHit(.956f){
        view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        open()
    }.semantics {
        contentDescription=listOf(if(active)"" else "非本周",c.courseName,if(active)extra else "")
            .filter{it.isNotEmpty()}.joinToString("，")
    }
        // The gap is optical. The full time slot belongs to this course for hit testing.
        .padding(start=1.7.dp,end=1.7.dp,top=3.8.dp)
        .glass(12.dp,.78f,4.dp,bg)
        .padding(start=3.5.dp,end=2.1.dp,top=7.dp,bottom=2.dp)
        .drawWithCache {
            val w=size.width.toInt().coerceAtLeast(1)
            val h=size.height.toInt().coerceAtLeast(1)
            val titleStyle=TextStyle(fontSize=11.5.sp,lineHeight=14.sp,color=ink,
                lineBreak=LineBreak.Heading,fontWeight=FontWeight.SemiBold)
            val gap=(if(c.nodeStep>1)5.dp else 2.dp).roundToPx()
            val metaLine=12.sp.roundToPx()
            val hasMeta=h>=14.sp.roundToPx()+gap+metaLine && (!active || extra.isNotEmpty())
            val bias=if(hasMeta)gap+metaLine else 0
            val title=measure.measure(c.courseName,style=titleStyle,overflow=TextOverflow.Ellipsis,
                constraints=Constraints(maxWidth=w,maxHeight=(h-bias).coerceAtLeast(1)))
            val room=extra.substringBefore('\n')
            val sizeSp=when {
                room.count{it.code>255}>=3->9.sp
                room.length>=5->9.5.sp
                else->10.sp
            }
            val meta=if(hasMeta)measure.measure(if(active)extra else "非本周",
                style=TextStyle(fontSize=sizeSp,lineHeight=12.sp,fontFeatureSettings="tnum",
                    letterSpacing=(-.22).sp,color=ink.copy(.91f)),
                constraints=Constraints(maxWidth=w,maxHeight=(h-title.size.height-gap).coerceAtLeast(1)),
                overflow=TextOverflow.Ellipsis) else null
            onDrawBehind {
                drawText(title)
                if(meta!=null)drawText(meta,topLeft=androidx.compose.ui.geometry.Offset(0f,title.size.height+gap.toFloat()))
            }
        })
}


internal fun buildPositionedCardsByDay(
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

        // A hidden off-week block must never swallow two non-overlapping current classes.
        val groups = mutableListOf<MutableList<Pair<CourseEntity, Boolean>>>()
        val owners = arrayOfNulls<MutableList<Pair<CourseEntity,Boolean>>>(dailyNodes+1)
        for (item in candidates) {
            val course = item.first
            val nodes = course.startNode..minOf(dailyNodes,course.endNode)
            val overlaps = nodes.mapNotNull { owners[it] }.distinctBy { it.first().first.startNode }
            if (overlaps.isEmpty()) {
                val group = mutableListOf(item)
                groups.add(group)
                for (n in nodes) owners[n] = group
            } else {
                overlaps.forEach { it.add(item) }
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


@Composable private fun railWidth()=with(LocalDensity.current){maxOf(31.dp,28.sp.toDp())}

@Composable private fun DateStrip(start:LocalDate,settings:ScheduleSettings,today:LocalDate,pager:PagerState){
    val days=(1..7).filter{it<=5 || (it==6 && settings.showSat) || (it==7 && settings.showSun)}
    Box(Modifier.fillMaxWidth().padding(end=2.dp).height(55.dp).glass(25.dp,.39f,6.dp)){
    Row(Modifier.fillMaxSize().graphicsLayer{
        val fraction=pager.currentPageOffsetFraction
        alpha=(1f-1.9f*kotlin.math.abs(fraction)).coerceIn(.05f,1f)
        translationX=-fraction*26.dp.toPx()
        compositingStrategy=CompositingStrategy.ModulateAlpha
    },
        verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.width(railWidth()),horizontalAlignment=Alignment.CenterHorizontally){
            Txt(start.monthValue.toString(),13,slate,true)
            Txt("月",10,slate)
        }
        days.forEach{day->
            val date=start.plusDays(day-1L)
            val now=date==today
            Box(Modifier.weight(1f),Alignment.Center){
                Column(Modifier.width(34.dp).height(47.dp)
                    .then(if(now)Modifier.glass(19.dp,1f,5.dp,ocean) else Modifier),
                    verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
                    Txt(WEEKDAY_SHORT[day-1],11,if(now)Color.White else slate,now)
                    Spacer(Modifier.height(2.dp))
                    Txt(date.dayOfMonth.toString(),15,if(now)Color.White else midnight,true)
                }
            }
        }
    }
}

}

@Composable private fun TimeAxis(
    scroll:ScrollState, height: Dp, settings: ScheduleSettings, timeSlots: List<TimeSlotEntity>
) {
    Column(Modifier.width(railWidth()).fillMaxHeight().verticalScroll(scroll).padding(top=134.dp,bottom=22.dp),
        horizontalAlignment=Alignment.CenterHorizontally) {
            repeat(settings.dailyNodes){i->
                val slot=timeSlots.getOrNull(i)
                Column(Modifier.height(height),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
                    Txt((i+1).toString(),13,midnight,true,Modifier.offset(x=(-.28).dp,y=.42.dp))
                    if(settings.showTimeInLeftAxis && slot!=null){
                        listOf(slot.startTime,slot.endTime).forEach{Txt(it,9,slate,mod=Modifier.height(with(LocalDensity.current){12.3.sp.toDp()}).offset(x=(-.28).dp,y=1.86.dp))}
                    }
                }
            }
        }
    }
