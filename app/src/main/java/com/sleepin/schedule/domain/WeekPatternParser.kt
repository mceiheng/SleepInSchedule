package com.sleepin.schedule.domain

/**
 * 解析与格式化课程周次表达式。
 * 支持常见写法：
 * - 单周数字：1、3、5 或 1,3,5
 * - 连续区间：1-16、1~16、1至16、1到16
 * - 单双周：1-15单、1-15(单)、1-15单周、2-16双、2-16（双）、2-16双周
 * - 混合表达式：1-8、10-16单、18
 * - 忽略前缀/后缀：“第”、“周”及多余空白
 */
object WeekPatternParser {
    private val SPLIT_REGEX = Regex("[、,，;；\\s]+")
    private val RANGE_REGEX = Regex("^(\\d+)(?:\\s*[-~～至到]\\s*(\\d+))?(.*)$")

    fun parse(raw: String, maxAllowedWeek: Int = 52): Set<Int> {
        val cleaned = raw
            .trim()
            .replace("第", "")
            .replace("周数", "")
            .replace("(", "")
            .replace(")", "")
            .replace("（", "")
            .replace("）", "")
            .replace("周", "")
            .replace("—", "-")
            .replace("–", "-")
            .replace(Regex("""\s*([-~～至到])\s*"""), "$1")
            .replace(Regex("""\s+(?=单|双)"""), "")
            .trim()
        if (cleaned.isEmpty()) return emptySet()

        val result = sortedSetOf<Int>()
        val tokens = cleaned.split(SPLIT_REGEX).filter { it.isNotBlank() }
        for (token in tokens) {
            val match = RANGE_REGEX.matchEntire(token.trim()) ?: continue
            val start = match.groupValues[1].toIntOrNull() ?: continue
            val endStr = match.groupValues[2]
            val end = if (endStr.isBlank()) start else endStr.toIntOrNull() ?: continue
            val modifier = match.groupValues[3].trim()
            val lo = minOf(start, end).coerceAtLeast(1)
            val hi = maxOf(start, end).coerceAtMost(maxAllowedWeek)
            val oddOnly = modifier.contains("单") || modifier.equals("odd", ignoreCase = true)
            val evenOnly = modifier.contains("双") || modifier.equals("even", ignoreCase = true)
            for (w in lo..hi) {
                when {
                    oddOnly && w % 2 == 0 -> continue
                    evenOnly && w % 2 == 1 -> continue
                    else -> result.add(w)
                }
            }
        }
        return result
    }

    fun isValid(raw: String, maxAllowedWeek: Int = 52): Boolean {
        val cleaned = raw
            .trim()
            .replace("第", "")
            .replace("(", "")
            .replace(")", "")
            .replace("（", "")
            .replace("）", "")
            .replace("周", "")
            .replace("—", "-")
            .replace("–", "-")
            .replace(Regex("""\s*([-~～至到])\s*"""), "$1")
            .replace(Regex("""\s+(?=单|双)"""), "")
            .trim()
        if (cleaned.isEmpty()) return false
        val tokens = cleaned.split(SPLIT_REGEX).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return false
        var anyWeek = false
        for (token in tokens) {
            val match = RANGE_REGEX.matchEntire(token.trim()) ?: return false
            val start = match.groupValues[1].toIntOrNull() ?: return false
            val endStr = match.groupValues[2]
            val end = if (endStr.isBlank()) start else endStr.toIntOrNull() ?: return false
            if (start < 1 || end < 1 || start > end || end > maxAllowedWeek) return false
            val modifier = match.groupValues[3].trim()
            if (modifier.isNotEmpty() &&
                modifier != "单" && modifier != "双" &&
                !modifier.equals("odd", true) && !modifier.equals("even", true)
            ) {
                return false
            }
            anyWeek = true
        }
        return anyWeek
    }

    /**
     * 将周次集合格式化为紧凑中文周次字符串（段间使用中文顿号 `、` 分隔）。
     * 例如 {1,2,3,4,5,6,8,10,12} -> "1-6、8-12双"
     */
    fun format(weeks: Set<Int>): String {
        val sorted = weeks.filter { it >= 1 }.distinct().sorted()
        if (sorted.isEmpty()) return ""
        val parts = mutableListOf<String>()
        var i = 0
        while (i < sorted.size) {
            val start = sorted[i]
            // 先尝试匹配连续区间
            var j = i
            while (j + 1 < sorted.size && sorted[j + 1] == sorted[j] + 1) {
                j++
            }
            if (j - i >= 2) {
                parts.add("$start-${sorted[j]}")
                i = j + 1
                continue
            }
            // 再尝试匹配等步长为 2 的连续单周或双周（至少 3 个）
            var k = i
            while (k + 1 < sorted.size && sorted[k + 1] == sorted[k] + 2) {
                k++
            }
            if (k - i >= 2) {
                val suffix = if (start % 2 == 1) "单" else "双"
                parts.add("$start-${sorted[k]}$suffix")
                i = k + 1
                continue
            }
            parts.add(start.toString())
            i++
        }
        return parts.joinToString("、")
    }

    /**
     * 人类可读展示（例如 “第1-16周”、“第1-15周 (单周)”）
     */
    fun formatDisplay(rawOrFormatted: String): String {
        val weeks = parse(rawOrFormatted)
        if (weeks.isEmpty()) return rawOrFormatted
        val formatted = format(weeks)
        return when {
            !formatted.contains("、") && formatted.endsWith("单") ->
                "第${formatted.removeSuffix("单")}周 (单)"
            !formatted.contains("、") && formatted.endsWith("双") ->
                "第${formatted.removeSuffix("双")}周 (双)"
            else -> "第${formatted}周"
        }
    }
}
