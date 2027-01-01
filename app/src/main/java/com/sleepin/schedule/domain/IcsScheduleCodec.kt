package com.sleepin.schedule.domain

import com.sleepin.schedule.data.local.CourseEntity
import com.sleepin.schedule.data.local.TimeSlotEntity
import com.sleepin.schedule.ui.theme.ScheduleColors
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/**
 * 纯离线 RFC 5545 iCalendar (.ics) 课表解析器（零外部依赖）。
 * 特性：
 * - 自动识别编码（UTF-8 BOM / UTF-8 / UTF-16 / GB18030）
 * - 支持 RFC 5545 长行折叠（CRLF/LF + 空格/制表符续行）与转义字符（\, \; \n \\）
 * - 支持 TZID（如 Asia/Shanghai）、本地浮动时间与 UTC（Z 结尾）转目标本地时区
 * - 同时兼容带 RRULE（FREQ=WEEKLY / INTERVAL / COUNT / UNTIL / BYDAY / EXDATE）与
 *   无 RRULE 的展开式多条 VEVENT（按 课程名 + 教室 + 星期 + 节次 自动聚类合并周次）
 * - 将 DTSTART/DTEND 就近映射到当前作息时间表（±15 分钟优先，兼容连堂课）
 * - 检测开学日期偏差，支持在导入前一键切换「按当前开学日期」或「自动对齐首周周一」
 */
object IcsScheduleCodec {

    private const val MAX_OCCURRENCES_PER_EVENT = 200
    private const val MAX_SPAN_WEEKS = 52
    private const val FALLBACK_TOLERANCE_MINUTES = 45L

    private val BASIC_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val BASIC_DATETIME_FMT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    private val TEACHER_REGEX = Regex(
        "(?:授课教师|任课教师|授课老师|主讲教师|教师|老师|Instructor|Teacher)\\s*[:：]\\s*([^\\n;；,，]+)",
        RegexOption.IGNORE_CASE
    )
    private val DURATION_REGEX = Regex(
        "^P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?$",
        RegexOption.IGNORE_CASE
    )

    class IcsFormatException(message: String) : Exception(message)

    data class RawOccurrence(
        val summary: String,
        val location: String,
        val teacher: String,
        val note: String,
        val date: LocalDate,
        val startTime: LocalTime,
        val endTime: LocalTime
    )

    data class ParsedCalendar(
        val occurrences: List<RawOccurrence>,
        val warnings: List<String>,
        val detectedEncoding: String,
        val earliestMonday: LocalDate,
        val eventCount: Int,
        val timeZoneId: ZoneId
    ) {
        fun shouldSuggestAlignStartDate(currentStartDate: LocalDate): Boolean {
            val currentMonday = currentStartDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val deltaWeeks = ChronoUnit.DAYS.between(currentMonday, earliestMonday) / 7L
            // 若课表首周早于当前开学日期，或远晚于当前开学日期（超过 2 周），建议自动对齐
            return deltaWeeks < 0 || deltaWeeks > 2
        }

        fun buildCourses(
            semesterStartDate: LocalDate,
            timeSlots: List<TimeSlotEntity>,
            maxAllowedWeek: Int = MAX_SPAN_WEEKS
        ): Pair<List<CourseEntity>, List<String>> {
            if (timeSlots.isEmpty()) {
                return emptyList<CourseEntity>() to listOf("当前作息时间表为空，无法映射课程节次")
            }
            val startMonday = semesterStartDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val slotStarts = timeSlots.sortedBy { it.node }.mapNotNull { slot ->
                runCatching { slot.node to LocalTime.parse(slot.startTime.trim()) }.getOrNull()
            }
            val slotEnds = timeSlots.sortedBy { it.node }.mapNotNull { slot ->
                runCatching { slot.node to LocalTime.parse(slot.endTime.trim()) }.getOrNull()
            }
            if (slotStarts.isEmpty() || slotEnds.isEmpty()) {
                return emptyList<CourseEntity>() to listOf("作息时间表格式异常")
            }

            data class ClusterKey(
                val name: String,
                val room: String,
                val dayOfWeek: Int,
                val startNode: Int,
                val endNode: Int,
                val start: LocalTime,
                val end: LocalTime,
                val instructor: String,
                val memo: String
            )

            class ClusterAcc(
                var teacher: String = "",
                var note: String = "",
                val weeks: MutableSet<Int> = sortedSetOf(),
                var customStart: String? = null,
                var customEnd: String? = null
            )

            val clusters = linkedMapOf<ClusterKey, ClusterAcc>()
            val extraWarnings = mutableListOf<String>()
            var skippedOutOfRangeWeek = 0

            for (occ in occurrences) {
                val dayOffset = ChronoUnit.DAYS.between(startMonday, occ.date)
                val week = if (dayOffset >= 0) (dayOffset / 7L).toInt() + 1 else 0
                if (week < 1 || week > maxAllowedWeek) {
                    skippedOutOfRangeWeek++
                    continue
                }

                val (sNode, sDiff) = matchNode(occ.startTime, slotStarts)
                val (eNodeRaw, eDiff) = matchNode(occ.endTime, slotEnds)
                if (sDiff > FALLBACK_TOLERANCE_MINUTES && eDiff > FALLBACK_TOLERANCE_MINUTES) {
                    extraWarnings.add(
                        "「${occ.summary}」(${occ.startTime}-${occ.endTime}) 与当前作息偏差较大，已就近对齐第 $sNode-${maxOf(sNode, eNodeRaw)} 节"
                    )
                }
                val eNode = maxOf(sNode, eNodeRaw)

                val key = ClusterKey(
                    name = occ.summary,
                    room = occ.location,
                    dayOfWeek = occ.date.dayOfWeek.value,
                    startNode = sNode,
                    endNode = eNode,
                    start = occ.startTime, end = occ.endTime,
                    instructor = occ.teacher, memo = occ.note
                )
                val acc = clusters.getOrPut(key) { ClusterAcc() }
                acc.weeks.add(week)
                if (acc.teacher.isBlank() && occ.teacher.isNotBlank()) acc.teacher = occ.teacher
                if (acc.note.isBlank() && occ.note.isNotBlank()) acc.note = occ.note

                // 对齐节次只影响布局，提醒和详情必须使用日历的实际时间。
                if (sDiff != 0L || eDiff != 0L || eNode != eNodeRaw) {
                    val fmt = DateTimeFormatter.ofPattern("HH:mm")
                    if (acc.customStart == null) acc.customStart = occ.startTime.format(fmt)
                    if (acc.customEnd == null) acc.customEnd = occ.endTime.format(fmt)
                }
            }

            if (skippedOutOfRangeWeek > 0) {
                extraWarnings.add("有 $skippedOutOfRangeWeek 个课次不在 1~${maxAllowedWeek} 周范围内，已跳过（可尝试对齐开学日期）")
            }

            val assignedColorByName = mutableMapOf<String, Int>()
            var nextColorSlot = 0
            val courses = clusters.entries.mapNotNull { (key, acc) ->
                if (acc.weeks.isEmpty()) return@mapNotNull null
                val colorIdx = assignedColorByName.getOrPut(key.name) {
                    (nextColorSlot++ + 6) % ScheduleColors.CoursePalette.size
                }
                CourseEntity(
                    courseName = key.name,
                    dayOfWeek = key.dayOfWeek,
                    startNode = key.startNode,
                    endNode = key.endNode,
                    teacher = acc.teacher,
                    room = key.room,
                    weeksText = WeekPatternParser.format(acc.weeks),
                    colorIndex = colorIdx,
                    note = acc.note,
                    customStart = acc.customStart,
                    customEnd = acc.customEnd
                )
            }

            return courses to (warnings + extraWarnings).distinct()
        }
    }

    fun isIcsContent(bytes: ByteArray, displayName: String? = null): Boolean {
        if (displayName?.endsWith(".ics", ignoreCase = true) == true) return true
        val head = runCatching {
            val len = minOf(bytes.size, 512)
            String(bytes, 0, len, Charsets.UTF_8).removePrefix("\uFEFF")
        }.getOrDefault("")
        return head.contains("BEGIN:VCALENDAR", ignoreCase = true)
    }

    fun parseBytes(
        bytes: ByteArray,
        defaultZone: ZoneId = ZoneId.of("Asia/Shanghai")
    ): ParsedCalendar {
        val (text, encoding) = CsvScheduleCodec.decodeTextWithAutoEncoding(bytes)
        return parseText(text, encoding, defaultZone)
    }

    fun parseText(
        rawText: String,
        encodingName: String = "UTF-8",
        defaultZone: ZoneId = ZoneId.of("Asia/Shanghai")
    ): ParsedCalendar {
        val text = rawText.removePrefix("\uFEFF")
        if (!text.contains("BEGIN:VCALENDAR", ignoreCase = true)) {
            throw IcsFormatException("文件不包含有效的 BEGIN:VCALENDAR 头")
        }

        val unfoldedLines = unfoldLines(text)
        var calendarZone = defaultZone
        val warnings = mutableListOf<String>()
        val occurrences = mutableListOf<RawOccurrence>()

        var inEvent = false
        var eventProps = mutableListOf<PropLine>()
        var eventCount = 0

        for (line in unfoldedLines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            when {
                trimmed.equals("BEGIN:VEVENT", ignoreCase = true) -> {
                    inEvent = true
                    eventProps = mutableListOf()
                }
                trimmed.equals("END:VEVENT", ignoreCase = true) -> {
                    if (inEvent) {
                        inEvent = false
                        eventCount++
                        processEvent(eventProps, calendarZone, warnings, occurrences)
                    }
                }
                inEvent -> {
                    parsePropLine(line)?.let { eventProps.add(it) }
                }
                else -> {
                    val prop = parsePropLine(line) ?: continue
                    if (prop.name.equals("X-WR-TIMEZONE", ignoreCase = true)) {
                        resolveZone(prop.value.trim(), null)?.let { calendarZone = it }
                    }
                }
            }
        }

        if (occurrences.isEmpty()) {
            val extra = if (warnings.isNotEmpty()) "\n" + warnings.take(3).joinToString("\n") else ""
            throw IcsFormatException("未从 ICS 文件中解析出任何有效课程日程$extra")
        }

        val earliestDate = occurrences.minOf { it.date }
        val earliestMonday = earliestDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

        return ParsedCalendar(
            occurrences = occurrences,
            warnings = warnings,
            detectedEncoding = encodingName,
            earliestMonday = earliestMonday,
            eventCount = eventCount,
            timeZoneId = calendarZone
        )
    }

    private data class PropLine(
        val name: String,
        val params: Map<String, String>,
        val value: String
    )

    private fun processEvent(
        props: List<PropLine>,
        calendarZone: ZoneId,
        warnings: MutableList<String>,
        out: MutableList<RawOccurrence>
    ) {
        if (props.any { it.name == "STATUS" && it.value.trim().equals("CANCELLED",true) }) return
        val summaryProp = props.firstOrNull { it.name == "SUMMARY" } ?: return
        val summary = unescapeIcsText(summaryProp.value).trim()
        if (summary.isEmpty()) return

        val dtStartProp = props.firstOrNull { it.name == "DTSTART" }
        if (dtStartProp == null) {
            warnings.add("「$summary」缺少 DTSTART，已跳过")
            return
        }
        val startParsed = parseDateTime(dtStartProp, calendarZone)
        if (startParsed == null) {
            warnings.add("「$summary」的开始时间「${dtStartProp.value}」无法识别，已跳过")
            return
        }
        if (startParsed.isAllDay) {
            // 全天事件通常是放假/考试周提示而非具体课表节次，跳过以避免误映射
            return
        }

        val dtEndProp = props.firstOrNull { it.name == "DTEND" }
        val durationProp = props.firstOrNull { it.name == "DURATION" }
        val endDateTime = when {
            dtEndProp != null -> parseDateTime(dtEndProp, calendarZone)?.dateTime
            durationProp != null -> parseDuration(durationProp.value.trim())?.let { startParsed.dateTime.plus(it) }
            else -> startParsed.dateTime.plusMinutes(50)
        } ?: startParsed.dateTime.plusMinutes(50)

        val startTime = startParsed.dateTime.toLocalTime()
        val endTime = if (endDateTime.toLocalDate() == startParsed.dateTime.toLocalDate() &&
            endDateTime.toLocalTime().isAfter(startTime)
        ) {
            endDateTime.toLocalTime()
        } else {
            startTime.plusMinutes(50).let { if (it.isAfter(startTime)) it else LocalTime.of(23, 59) }
        }

        val location = props.firstOrNull { it.name == "LOCATION" }
            ?.let { unescapeIcsText(it.value).trim() }
            .orEmpty()
        val descriptionRaw = props.firstOrNull { it.name == "DESCRIPTION" }
            ?.let { unescapeIcsText(it.value).trim() }
            .orEmpty()
        val (teacher, note) = extractTeacherAndNote(descriptionRaw)

        // 收集 EXDATE 排除日期
        val excludedDates = mutableSetOf<LocalDate>()
        props.filter { it.name == "EXDATE" }.forEach { exProp ->
            exProp.value.split(",").forEach { part ->
                val p = part.trim()
                if (p.isNotEmpty()) {
                    parseRawDateTimeValue(p, exProp.params, calendarZone)?.dateTime?.toLocalDate()?.let {
                        excludedDates.add(it)
                    }
                }
            }
        }

        val rruleProp = props.firstOrNull { it.name == "RRULE" }
        val dates = if (rruleProp == null) {
            listOf(startParsed.dateTime.toLocalDate())
        } else {
            expandRRule(rruleProp.value, startParsed.dateTime, calendarZone, summary, warnings)
        }

        for (d in dates) {
            if (d in excludedDates) continue
            out.add(
                RawOccurrence(
                    summary = summary,
                    location = location,
                    teacher = teacher,
                    note = note,
                    date = d,
                    startTime = startTime,
                    endTime = endTime
                )
            )
        }
    }

    private fun expandRRule(
        ruleStr: String,
        start: LocalDateTime,
        calendarZone: ZoneId,
        summary: String,
        warnings: MutableList<String>
    ): List<LocalDate> {
        val startDate = start.toLocalDate()
        val parts = ruleStr.split(";").mapNotNull { kv ->
            val idx = kv.indexOf('=')
            if (idx <= 0) null
            else kv.substring(0, idx).trim().uppercase() to kv.substring(idx + 1).trim()
        }.toMap()

        val freq = parts["FREQ"]?.uppercase()
        if (freq != "WEEKLY") {
            warnings.add("「$summary」使用了暂不支持的重复规则 FREQ=$freq，仅导入首次日期")
            return listOf(startDate)
        }

        val interval = (parts["INTERVAL"]?.toIntOrNull() ?: 1).coerceAtLeast(1)
        val count = parts["COUNT"]?.toIntOrNull()?.coerceIn(1, MAX_OCCURRENCES_PER_EVENT)
        val untilDate = parts["UNTIL"]?.let { untilStr ->
            parseRawDateTimeValue(untilStr, emptyMap(), calendarZone)?.let { cutoff ->
                val day = cutoff.dateTime.toLocalDate()
                if (cutoff.isAllDay || !cutoff.dateTime.toLocalTime().isBefore(start.toLocalTime())) day
                else day.minusDays(1)
            }
        }
        val byDays = parts["BYDAY"]?.split(",")?.mapNotNull { parseRRuleDay(it.trim()) }
            ?.distinct()
            ?.takeIf { it.isNotEmpty() }
            ?: listOf(startDate.dayOfWeek)

        val result = mutableListOf<LocalDate>()
        val weekZeroMonday = startDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val hardEnd = untilDate ?: startDate.plusWeeks(MAX_SPAN_WEEKS.toLong())

        var weekOffset = 0L
        while (weekOffset <= MAX_SPAN_WEEKS) {
            val baseMonday = weekZeroMonday.plusWeeks(weekOffset)
            if (baseMonday.isAfter(hardEnd)) break
            for (dow in byDays.sortedBy { it.value }) {
                val candidate = baseMonday.plusDays((dow.value - 1).toLong())
                if (candidate.isBefore(startDate)) continue
                if (candidate.isAfter(hardEnd)) continue
                result.add(candidate)
                if (count != null && result.size >= count) return result
                if (result.size >= MAX_OCCURRENCES_PER_EVENT) return result
            }
            weekOffset += interval
        }
        return result
    }

    private fun parseRRuleDay(token: String): DayOfWeek? {
        val code = token.uppercase().takeLast(2)
        return when (code) {
            "MO" -> DayOfWeek.MONDAY
            "TU" -> DayOfWeek.TUESDAY
            "WE" -> DayOfWeek.WEDNESDAY
            "TH" -> DayOfWeek.THURSDAY
            "FR" -> DayOfWeek.FRIDAY
            "SA" -> DayOfWeek.SATURDAY
            "SU" -> DayOfWeek.SUNDAY
            else -> null
        }
    }

    private data class ParsedDateTime(
        val dateTime: LocalDateTime,
        val isAllDay: Boolean
    )

    private fun parseDateTime(prop: PropLine, calendarZone: ZoneId): ParsedDateTime? {
        return parseRawDateTimeValue(prop.value.trim(), prop.params, calendarZone)
    }

    private fun parseRawDateTimeValue(
        rawValue: String,
        params: Map<String, String>,
        calendarZone: ZoneId
    ): ParsedDateTime? {
        val isDateOnly = params["VALUE"]?.equals("DATE", ignoreCase = true) == true ||
            (rawValue.length == 8 && rawValue.all(Char::isDigit))
        if (isDateOnly && rawValue.length >= 8) {
            val date = runCatching { LocalDate.parse(rawValue.substring(0, 8), BASIC_DATE_FMT) }.getOrNull()
                ?: return null
            return ParsedDateTime(date.atStartOfDay(), isAllDay = true)
        }

        val tzParam = params["TZID"]
        val isUtc = rawValue.endsWith("Z", ignoreCase = true)
        val clean = rawValue.removeSuffix("Z").removeSuffix("z")
        val ldt = runCatching { LocalDateTime.parse(clean, BASIC_DATETIME_FMT) }.getOrNull()
            ?: runCatching {
                // 兼容 HHmm 简写或带秒偏移
                if (clean.length == 13 && clean[8] == 'T') {
                    LocalDateTime.parse(clean + "00", BASIC_DATETIME_FMT)
                } else null
            }.getOrNull()
            ?: return null

        val zoned = when {
            isUtc -> ldt.atZone(ZoneOffset.UTC).withZoneSameInstant(calendarZone).toLocalDateTime()
            tzParam != null -> {
                val sourceZone = resolveZone(tzParam, calendarZone) ?: calendarZone
                if (sourceZone == calendarZone) ldt
                else ldt.atZone(sourceZone).withZoneSameInstant(calendarZone).toLocalDateTime()
            }
            else -> ldt
        }
        return ParsedDateTime(zoned, isAllDay = false)
    }

    private fun resolveZone(tzid: String?, fallback: ZoneId?): ZoneId? {
        if (tzid.isNullOrBlank()) return fallback
        val trimmed = tzid.trim().removeSurrounding("\"")
        runCatching { return ZoneId.of(trimmed) }
        val alias = when {
            trimmed.contains("China", ignoreCase = true) ||
                trimmed.contains("Beijing", ignoreCase = true) ||
                trimmed.contains("Shanghai", ignoreCase = true) ||
                trimmed.equals("CST", ignoreCase = true) -> "Asia/Shanghai"
            trimmed.equals("UTC", ignoreCase = true) || trimmed.equals("GMT", ignoreCase = true) -> "UTC"
            else -> null
        }
        return alias?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: fallback
    }

    private fun parseDuration(raw: String): Duration? {
        val m = DURATION_REGEX.matchEntire(raw) ?: return null
        val weeks = m.groupValues[1].toLongOrNull() ?: 0L
        val days = m.groupValues[2].toLongOrNull() ?: 0L
        val hours = m.groupValues[3].toLongOrNull() ?: 0L
        val mins = m.groupValues[4].toLongOrNull() ?: 0L
        val secs = m.groupValues[5].toLongOrNull() ?: 0L
        return Duration.ofDays(weeks * 7 + days)
            .plusHours(hours)
            .plusMinutes(mins)
            .plusSeconds(secs)
    }

    private fun matchNode(target: LocalTime, slots: List<Pair<Int, LocalTime>>): Pair<Int, Long> {
        val targetMin = target.hour * 60L + target.minute
        var bestNode = slots.first().first
        var bestDiff = Long.MAX_VALUE
        for ((node, time) in slots) {
            val slotMin = time.hour * 60L + time.minute
            val diff = abs(targetMin - slotMin)
            if (diff < bestDiff) {
                bestDiff = diff
                bestNode = node
            }
        }
        return bestNode to bestDiff
    }

    private fun extractTeacherAndNote(description: String): Pair<String, String> {
        if (description.isBlank()) return "" to ""
        val match = TEACHER_REGEX.find(description)
        val teacher = match?.groupValues?.get(1)?.trim().orEmpty()
        // 清理多余空白，保留简短备注
        val cleanNote = description
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        return teacher to if (cleanNote == teacher) "" else cleanNote
    }

    /**
     * RFC 5545 行折叠展开：以单个空格或制表符开头的行拼接到上一行末尾。
     */
    private fun unfoldLines(text: String): List<String> {
        val normalized = text.replace("\r\n", "\n").replace("\r", "\n")
        val rawLines = normalized.split("\n")
        val out = mutableListOf<String>()
        for (line in rawLines) {
            if ((line.startsWith(' ') || line.startsWith('\t')) && out.isNotEmpty()) {
                out[out.lastIndex] = out.last() + line.substring(1)
            } else {
                out.add(line)
            }
        }
        return out
    }

    private fun parsePropLine(line: String): PropLine? {
        // 找到第一个位于引号外的冒号 `:`
        var inQuote = false
        var colonIdx = -1
        for (i in line.indices) {
            val ch = line[i]
            if (ch == '"') inQuote = !inQuote
            else if (ch == ':' && !inQuote) {
                colonIdx = i
                break
            }
        }
        if (colonIdx <= 0) return null
        val left = line.substring(0, colonIdx)
        val value = line.substring(colonIdx + 1)

        val parts = mutableListOf<String>()
        val cur = StringBuilder()
        inQuote = false
        for (ch in left) {
            if (ch == '"') {
                inQuote = !inQuote
                cur.append(ch)
            } else if (ch == ';' && !inQuote) {
                parts.add(cur.toString())
                cur.setLength(0)
            } else {
                cur.append(ch)
            }
        }
        parts.add(cur.toString())

        val name = parts[0].trim().uppercase()
        val params = mutableMapOf<String, String>()
        for (i in 1 until parts.size) {
            val p = parts[i]
            val eq = p.indexOf('=')
            if (eq > 0) {
                val k = p.substring(0, eq).trim().uppercase()
                val v = p.substring(eq + 1).trim().removeSurrounding("\"")
                params[k] = v
            }
        }
        return PropLine(name, params, value)
    }

    internal fun unescapeIcsText(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                val next = raw[i + 1]
                when (next) {
                    'n', 'N' -> sb.append('\n')
                    ',' -> sb.append(',')
                    ';' -> sb.append(';')
                    '\\' -> sb.append('\\')
                    else -> sb.append(next)
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }
}
