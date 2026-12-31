package com.sleepin.schedule.domain

import com.sleepin.schedule.data.local.CourseEntity
import com.sleepin.schedule.ui.theme.ScheduleColors
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 通用七列 CSV 课表纯离线编解码器：
 * 列顺序固定为：
 * 0: 课程名称
 * 1: 星期（1~7，或 星期一~星期日 / 周一~周日）
 * 2: 开始节数（1~60）
 * 3: 结束节数（1~60）
 * 4: 老师（可选）
 * 5: 地点（可选）
 * 6: 周数（顿号 `、` 或英文逗号 `,` 分隔，支持 `1-16` / `1-15单` / `2-16双` / `1、3、5周`）
 * 可选扩展列（导出备份时附带，向后兼容）：
 * 7: 备注
 * 8: 学分
 *
 * 自动识别分隔符（`,`、`;`、`\t`）与文件编码（UTF-8 BOM / UTF-8 / GB18030(GBK)）。
 */
object CsvScheduleCodec {
    private const val HEADER_LINE = "课程名称,星期,开始节数,结束节数,老师,地点,周数,备注,学分"
    private const val UTF8_BOM_STR = "\uFEFF"

    data class ParseResult(
        val courses: List<CourseEntity>,
        val warnings: List<String>,
        val detectedEncoding: String,
        val detectedDelimiter: Char,
        val rawRowCount: Int
    )

    class CsvFormatException(message: String) : Exception(message)

    fun decodeBytes(bytes: ByteArray): ParseResult {
        val (text, encoding) = decodeTextWithAutoEncoding(bytes)
        return decodeText(text, encoding)
    }

    fun decodeTextWithAutoEncoding(bytes: ByteArray): Pair<String, String> {
        if (bytes.isEmpty()) throw CsvFormatException("所选文件内容为空")

        // UTF-8 BOM
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8) to "UTF-8 BOM"
        }

        // UTF-16 LE / BE BOM
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE) to "UTF-16LE"
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE) to "UTF-16BE"
        }

        // 严格 UTF-8 校验
        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val utf8Result = runCatching {
            utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrNull()
        if (utf8Result != null) {
            return utf8Result to "UTF-8"
        }

        // 回退至 GB18030（兼容 GBK / GB2312）
        val gbCharset = runCatching { Charset.forName("GB18030") }
            .getOrElse { Charset.forName("GBK") }
        return String(bytes, gbCharset) to "GBK/GB18030"
    }

    fun decodeText(rawText: String, encodingName: String = "UTF-8"): ParseResult {
        val text = rawText.removePrefix(UTF8_BOM_STR)
        if (text.isBlank()) throw CsvFormatException("所选文件内容为空")

        val headerLine = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val delimiter = listOf(',', ';', '\t').maxBy { sep -> headerLine.count { it == sep } }

        val rows = parseCsvRows(text, delimiter)
            .filter { row -> row.any { it.isNotBlank() } }

        if (rows.isEmpty()) {
            throw CsvFormatException("未在文件中找到任何数据行")
        }

        val header = rows[0].map { it.trim().removePrefix(UTF8_BOM_STR) }
        if (!header.any { it.contains("课程名称") } || !header.any { it.contains("开始节数") }) {
            throw CsvFormatException(
                "表头不符合模板格式：首行必须包含「课程名称」与「开始节数」\n" +
                    "标准表头：课程名称,星期,开始节数,结束节数,老师,地点,周数"
            )
        }

        // 默认按标准 0..6 列顺序，同时若表头存在可选扩展列则动态识别
        val nameIdx = header.indexOfFirst { it.contains("课程名称") }.takeIf { it >= 0 } ?: 0
        val dayIdx = header.indexOfFirst { it.contains("星期") }.takeIf { it >= 0 } ?: 1
        val startNodeIdx = header.indexOfFirst { it.contains("开始节") }.takeIf { it >= 0 } ?: 2
        val endNodeIdx = header.indexOfFirst { it.contains("结束节") }.takeIf { it >= 0 } ?: 3
        val teacherIdx = header.indexOfFirst { it.contains("老师") || it.contains("教师") }.takeIf { it >= 0 } ?: 4
        val roomIdx = header.indexOfFirst { it.contains("地点") || it.contains("教室") }.takeIf { it >= 0 } ?: 5
        val weeksIdx = header.indexOfFirst { it.contains("周数") || it.contains("周次") }.takeIf { it >= 0 } ?: 6
        val noteIdx = header.indexOfFirst { it.contains("备注") }
        val creditIdx = header.indexOfFirst { it.contains("学分") }

        val courses = mutableListOf<CourseEntity>()
        val warnings = mutableListOf<String>()
        val assignedColorByName = mutableMapOf<String, Int>()
        var nextColorSlot = 0

        for (i in 1 until rows.size) {
            val row = rows[i]
            val lineNum = i + 1
            if (row.size < 7) {
                warnings.add("第 $lineNum 行列数不足 7 列（实际 ${row.size} 列），已跳过")
                continue
            }

            val courseName = row.getOrNull(nameIdx)?.trim().orEmpty()
            if (courseName.isEmpty()) continue

            val dayRaw = row.getOrNull(dayIdx)?.trim().orEmpty()
            val day = parseWeekday(dayRaw)
            if (day == null) {
                warnings.add("第 $lineNum 行「$courseName」的星期「$dayRaw」无效，已跳过")
                continue
            }

            val startNode = row.getOrNull(startNodeIdx)?.trim()?.toIntOrNull()
            val endNode = row.getOrNull(endNodeIdx)?.trim()?.toIntOrNull()
            if (startNode == null || endNode == null ||
                startNode < 1 || endNode < 1 || startNode > 60 || endNode > 60
            ) {
                warnings.add("第 $lineNum 行「$courseName」的节次不在 1~60 范围内，已跳过")
                continue
            }
            val safeStart = minOf(startNode, endNode)
            val safeEnd = maxOf(startNode, endNode)

            val teacher = row.getOrNull(teacherIdx)?.trim().orEmpty()
            val room = row.getOrNull(roomIdx)?.trim().orEmpty()
            val rawWeeks = row.getOrNull(weeksIdx)?.trim().orEmpty()
            val parsedWeeks = WeekPatternParser.parse(rawWeeks, maxAllowedWeek = 52)
            if (parsedWeeks.isEmpty() || !WeekPatternParser.isValid(rawWeeks)) {
                warnings.add("第 $lineNum 行「$courseName」的周数「$rawWeeks」无法识别，已跳过")
                continue
            }

            val note = if (noteIdx >= 0) row.getOrNull(noteIdx)?.trim().orEmpty() else ""
            val credit = if (creditIdx >= 0) {
                row.getOrNull(creditIdx)?.trim()?.toFloatOrNull() ?: 0f
            } else {
                0f
            }

            val normalizedWeeks = WeekPatternParser.format(parsedWeeks)
            val colorIdx = assignedColorByName.getOrPut(courseName) {
                (nextColorSlot++ + 6) % ScheduleColors.CoursePalette.size
            }
            courses.add(
                CourseEntity(
                    courseName = courseName,
                    dayOfWeek = day,
                    startNode = safeStart,
                    endNode = safeEnd,
                    teacher = teacher,
                    room = room,
                    weeksText = normalizedWeeks,
                    colorIndex = colorIdx,
                    note = note,
                    credit = credit
                )
            )
        }

        if (courses.isEmpty()) {
            val detail = if (warnings.isNotEmpty()) "\n" + warnings.take(3).joinToString("\n") else ""
            throw CsvFormatException("未能解析出任何有效课程$detail")
        }

        return ParseResult(
            courses = courses,
            warnings = warnings,
            detectedEncoding = encodingName,
            detectedDelimiter = delimiter,
            rawRowCount = rows.size - 1
        )
    }

    /**
     * 导出为 UTF-8 BOM 标准 CSV，既可被 Excel 正常打开，也能重新导入本应用。
     */
    fun encodeToCsvBytes(courses: List<CourseEntity>): ByteArray {
        val sb = StringBuilder()
        sb.append(UTF8_BOM_STR)
        sb.append(HEADER_LINE).append("\r\n")
        for (c in courses.sortedWith(compareBy({ it.dayOfWeek }, { it.startNode }, { it.courseName }))) {
            val weeksFormatted = WeekPatternParser.format(c.parsedWeeks()).ifBlank { c.weeksText }
            val creditStr = if (c.credit > 0f) {
                if (c.credit % 1f == 0f) c.credit.toInt().toString() else c.credit.toString()
            } else {
                ""
            }
            val fields = listOf(
                c.courseName,
                c.dayOfWeek.toString(),
                c.startNode.toString(),
                c.endNode.toString(),
                c.teacher,
                c.room,
                weeksFormatted,
                c.note,
                creditStr
            )
            sb.append(fields.joinToString(",") { escapeCsvField(it) }).append("\r\n")
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    private fun escapeCsvField(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') ||
            value.contains('\n') || value.contains('\r')
        if (!needsQuotes) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }

    private fun parseWeekday(raw: String): Int? {
        raw.toIntOrNull()?.let { n ->
            return if (n in 1..7) n else null
        }
        return when (raw.replace(" ", "")) {
            "星期一", "周一", "礼拜一", "一", "Mon", "MON", "Monday" -> 1
            "星期二", "周二", "礼拜二", "二", "Tue", "TUE", "Tuesday" -> 2
            "星期三", "周三", "礼拜三", "三", "Wed", "WED", "Wednesday" -> 3
            "星期四", "周四", "礼拜四", "四", "Thu", "THU", "Thursday" -> 4
            "星期五", "周五", "礼拜五", "五", "Fri", "FRI", "Friday" -> 5
            "星期六", "周六", "礼拜六", "六", "Sat", "SAT", "Saturday" -> 6
            "星期日", "星期天", "周日", "周天", "礼拜日", "礼拜天", "日", "天", "Sun", "SUN", "Sunday" -> 7
            else -> null
        }
    }

    /**
     * 完整 RFC 4180 CSV 解析器，正确处理双引号包裹的字段、转义引号 `""`、字段内换行与 CRLF/LF/CR。
     */
    private fun parseCsvRows(input: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = input.length

        while (i < len) {
            val ch = input[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && input[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> if (field.isEmpty()) inQuotes = true else field.append(ch)
                    delimiter -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                        if (i + 1 < len && input[i + 1] == '\n') i++
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow)
        }
        return rows
    }
}
