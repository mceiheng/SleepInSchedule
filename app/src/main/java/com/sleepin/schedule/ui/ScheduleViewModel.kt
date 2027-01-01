package com.sleepin.schedule.ui

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sleepin.schedule.data.ScheduleRepository
import com.sleepin.schedule.data.local.AppDatabase
import com.sleepin.schedule.data.local.CourseEntity
import com.sleepin.schedule.data.local.ScheduleSettings
import com.sleepin.schedule.data.local.TimeSlotEntity
import com.sleepin.schedule.domain.CsvScheduleCodec
import com.sleepin.schedule.domain.IcsScheduleCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

data class ScheduleUiState(
    val courses: List<CourseEntity> = emptyList(),
    val timeSlots: List<TimeSlotEntity> = AppDatabase.DEFAULT_TIME_SLOTS,
    val settings: ScheduleSettings = ScheduleSettings(
        semesterStartDate = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    ),
    val currentWeek: Int = 1,
    val today: LocalDate = LocalDate.now(),
    val isLoaded: Boolean = false
)

data class PendingImportPreview(
    val isIcs: Boolean,
    val courses: List<CourseEntity>,
    val warnings: List<String>,
    val summaryDetail: String,
    val detectedEncoding: String,
    val suggestedStartDate: LocalDate? = null,
    val currentStartDate: LocalDate? = null,
    val alignStartDate: Boolean = false
)

class ScheduleViewModel(private val repository: ScheduleRepository) : ViewModel() {

    init { viewModelScope.launch { repository.initializeSemester() } }

    fun updateName(value:String) {
        viewModelScope.launch { repository.updateName(value) }
    }

    val uiState: StateFlow<ScheduleUiState> = combine(
        repository.coursesFlow,
        repository.timeSlotsFlow,
        repository.settingsFlow,
        kotlinx.coroutines.flow.flow {
            while (true) {
                emit(LocalDate.now())
                kotlinx.coroutines.delay(60_000L)
            }
        }.distinctUntilChanged()
    ) { courses, slots, settings, today ->
        val currentWeek = settings.nearestWeek(today)
        val effectiveSlots = ensureTimeSlots(slots, settings.dailyNodes)
        ScheduleUiState(
            courses = courses,
            timeSlots = effectiveSlots,
            settings = settings,
            currentWeek = currentWeek,
            today = today,
            isLoaded = true
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ScheduleUiState()
    )

    private val _pendingImport = MutableStateFlow<PendingImportPreview?>(null)
    val pendingImport: StateFlow<PendingImportPreview?> = _pendingImport.asStateFlow()
    private var importAlternatives = emptyMap<Boolean,PendingImportPreview>()

    private val _toastEvent = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastEvent: SharedFlow<String> = _toastEvent.asSharedFlow()

    fun savePeriods(items:List<CourseEntity>) {
        if(items.size==1) return saveCourse(items.first())
        viewModelScope.launch {
            repository.importCourses(items,replaceExisting=false)
            _toastEvent.emit("已保存 ${items.size} 个时段")
        }
    }

    fun saveCourse(course: CourseEntity) {
        viewModelScope.launch {
            if (course.id == 0L) {
                repository.addCourse(course)
                _toastEvent.emit("已添加「${course.courseName}」")
            } else {
                repository.updateCourse(course)
                _toastEvent.emit("已更新「${course.courseName}」")
            }
        }
    }

    fun deleteCourse(course: CourseEntity) {
        viewModelScope.launch {
            repository.deleteCourse(course.id)
            _toastEvent.emit("已删除「${course.courseName}」")
        }
    }

    fun clearAllCourses() {
        viewModelScope.launch {
            repository.clearCourses()
            _toastEvent.emit("已清空全部课程")
        }
    }

    private var importJob: kotlinx.coroutines.Job? = null
    fun parseCsvFromUri(contentResolver: ContentResolver, uri: Uri) {
        dismissPendingImport()
        importJob = viewModelScope.launch {
            try {
                val (displayName, bytes) = withContext(Dispatchers.IO) {
                    val name = contentResolver.query(
                        uri,
                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )?.use { if (it.moveToFirst()) it.getString(0) else null }
                    val dataBytes = contentResolver.openInputStream(uri)?.use { stream ->
                        val data = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = stream.read(buf)
                            if (n < 0) break
                            if (data.size() + n > 4 * 1024 * 1024) {
                                throw CsvScheduleCodec.CsvFormatException("文件超过 4 MB")
                            }
                            data.write(buf, 0, n)
                        }
                        data.toByteArray()
                    } ?: throw CsvScheduleCodec.CsvFormatException("无法读取所选文件")
                    name to dataBytes
                }

                if (IcsScheduleCodec.isIcsContent(bytes, displayName)) {
                    val cal = withContext(Dispatchers.IO) { IcsScheduleCodec.parseBytes(bytes) }
                    val state = uiState.value
                    val currentStart = state.settings.semesterStartDate
                    val shouldSuggest = cal.shouldSuggestAlignStartDate(currentStart)
                    // Compute both previews off Main. A toggle is then a constant-time swap,
                    // never a race between the preview on screen and the selected import.
                    importAlternatives = withContext(Dispatchers.Default) {
                        (if(shouldSuggest) listOf(false,true) else listOf(false)).associateWith { align ->
                            val start = if(align) cal.earliestMonday else currentStart
                            val (courses,warnings) = cal.buildCourses(start,state.timeSlots)
                            PendingImportPreview(
                                isIcs=true, courses=courses, warnings=warnings,
                                summaryDetail="编码：${cal.detectedEncoding}，时区：${cal.timeZoneId.id}",
                                detectedEncoding=cal.detectedEncoding,
                                suggestedStartDate=cal.earliestMonday.takeIf { shouldSuggest },
                                currentStartDate=currentStart, alignStartDate=align
                            )
                        }
                    }
                    _pendingImport.value=importAlternatives.getValue(shouldSuggest)
                } else if (displayName?.endsWith(".csv", ignoreCase = true) == true ||
                    runCatching {
                        val head = String(bytes, 0, minOf(bytes.size, 256), Charsets.UTF_8)
                        head.contains("课程名称") && head.contains("开始节数")
                    }.getOrDefault(false)
                ) {
                    importAlternatives = emptyMap()
                    val result = withContext(Dispatchers.IO) { CsvScheduleCodec.decodeBytes(bytes) }
                    val delimName = when (result.detectedDelimiter) {
                        ';' -> "分号"
                        '\t' -> "制表符"
                        else -> "逗号"
                    }
                    _pendingImport.value = PendingImportPreview(
                        isIcs = false,
                        courses = result.courses,
                        warnings = result.warnings,
                        summaryDetail = "编码：${result.detectedEncoding}，分隔符：$delimName",
                        detectedEncoding = result.detectedEncoding
                    )
                } else {
                    throw CsvScheduleCodec.CsvFormatException("请选择 .csv 或 .ics 文件")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                importAlternatives = emptyMap()
                _toastEvent.emit("导入失败：${e.message ?: "文件格式错误"}")
            }
        }
    }

    fun setImportAlignStartDate(align: Boolean) {
        importAlternatives[align]?.let { _pendingImport.value=it }
    }

    fun dismissPendingImport() {
        importJob?.cancel()
        importAlternatives = emptyMap()
        _pendingImport.value = null
    }

    fun confirmImport(replaceExisting: Boolean) {
        val pending = _pendingImport.value ?: return
        val calToAlign = if (pending.isIcs && pending.alignStartDate) pending.suggestedStartDate else null
        importAlternatives = emptyMap()
        _pendingImport.value = null
        viewModelScope.launch {
            if (pending.courses.isEmpty()) {
                _toastEvent.emit("没有可导入的课程（可尝试开启自动对齐开学日期）")
                return@launch
            }
            val hadExisting = uiState.value.courses.isNotEmpty()
            val maxNode = pending.courses.maxOfOrNull { it.endNode } ?: uiState.value.settings.dailyNodes
            val maxWeek = pending.courses.flatMap { it.parsedWeeks() }.maxOrNull() ?: uiState.value.settings.totalWeeks
            if (calToAlign != null) {
                repository.updateSemesterStartDate(calToAlign)
            }
            repository.importCourses(pending.courses, replaceExisting)
            if (maxNode > uiState.value.settings.dailyNodes && maxNode <= 60) {
                repository.updateDailyNodes(maxNode)
            }
            if (maxWeek > uiState.value.settings.totalWeeks && maxWeek <= 52) {
                repository.updateTotalWeeks(maxWeek)
            }
            val modeText = when {
                !hadExisting -> "导入"
                replaceExisting -> "覆盖导入"
                else -> "追加导入"
            }
            val alignNote = if (calToAlign != null) "，已对齐开学日期" else ""
            _toastEvent.emit("已${modeText} ${pending.courses.size} 条课程（${pending.detectedEncoding}$alignNote）")
        }
    }

    fun exportCsvToUri(contentResolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            try {
                val courses = withContext(Dispatchers.IO) { repository.getAllCourses() }
                if (courses.isEmpty()) {
                    _toastEvent.emit("当前课表为空，无需导出")
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    val bytes = CsvScheduleCodec.encodeToCsvBytes(courses)
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: throw IllegalStateException("无法写入目标文件")
                }
                _toastEvent.emit("已导出 ${courses.size} 条课程至 CSV 备份")
            } catch (e: Exception) {
                _toastEvent.emit("导出失败：${e.message ?: "写入异常"}")
            }
        }
    }

    fun updateSemesterStartDate(date: LocalDate) {
        viewModelScope.launch {
            repository.updateSemesterStartDate(date)
            _toastEvent.emit("已更新开学日期")
        }
    }

    fun updateTotalWeeks(weeks: Int) {
        viewModelScope.launch {
            repository.updateTotalWeeks(weeks)
        }
    }

    fun updateDailyNodes(nodes: Int) {
        viewModelScope.launch {
            repository.updateDailyNodes(nodes)
            val currentSlots = repository.getTimeSlots()
            val updated = ensureTimeSlots(currentSlots, nodes)
            repository.saveTimeSlots(updated + currentSlots.filter { it.node > nodes })
        }
    }

    fun updateDisplayOptions(
        showSat: Boolean,
        showSun: Boolean,
        showNonCurrentWeek: Boolean,
        showTeacher: Boolean,
        showGridLines: Boolean,
        itemHeightDp: Int
    ) {
        viewModelScope.launch {
            repository.updateDisplayOptions(showSat, showSun, showNonCurrentWeek, showTeacher, showGridLines, itemHeightDp)
        }
    }

    fun updateReminderSettings(
        enabled: Boolean,
        minutesBefore: Int,
        autoDnd: Boolean
    ) {
        viewModelScope.launch {
            repository.updateReminderSettings(enabled, minutesBefore, autoDnd)
        }
    }

    fun saveTimeSlots(slots: List<TimeSlotEntity>) {
        viewModelScope.launch {
            repository.saveTimeSlots(slots + repository.getTimeSlots().filter { it.node > slots.size })
            _toastEvent.emit("作息时间表已保存")
        }
    }

    private fun ensureTimeSlots(existing: List<TimeSlotEntity>, targetNodes: Int): List<TimeSlotEntity> {
        val map = existing.associateBy { it.node }.toMutableMap()
        val defaults = AppDatabase.DEFAULT_TIME_SLOTS.associateBy { it.node }
        val fmt = DateTimeFormatter.ofPattern("HH:mm")
        for (n in 1..targetNodes) {
            if (n !in map) {
                val def = defaults[n]
                if (def != null) {
                    map[n] = def
                } else {
                    val prev = map[n - 1]
                    val start = runCatching {
                        LocalTime.parse(prev?.endTime ?: "21:20", fmt).plusMinutes(10)
                    }.getOrDefault(LocalTime.of(22, 0))
                    val end = start.plusMinutes(45)
                    map[n] = if(end>start) TimeSlotEntity(n, start.format(fmt), end.format(fmt))
                        else TimeSlotEntity(n,"00:00","00:45")
                }
            }
        }
        return (1..targetNodes).map { map.getValue(it) }
    }

    class Factory(private val repository: ScheduleRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ScheduleViewModel(repository) as T
        }
    }
}
