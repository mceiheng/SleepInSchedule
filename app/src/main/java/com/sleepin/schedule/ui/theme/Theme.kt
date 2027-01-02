package com.sleepin.schedule.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ScheduleColors {
    // 柔和冷灰淡紫蓝微渐变背景
    val BgGradientTop = Color(0xFFE9E9F5)
    val BgGradientMid = Color(0xFFD3DBED)
    val BgGradientBottom = Color(0xFFBFCDE5)

    val BackgroundBrush: Brush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to BgGradientTop,
            0.50f to BgGradientMid,
            1.0f to BgGradientBottom
        )
    )

    val InkPrimary = Color(0xFF1A1B1E)
    val InkSecondary = Color(0xFF6B707A)
    val InkMuted = Color(0xFF7B7F89)
    val AccentBlue = Color(0xFF5A7AE6)
    val TodayPillBg = Color(0xFF323235)
    val TodaySoftBg = Color(0xFFE1E8FF)
    val GridLine = Color(0x18656C80)
    val NonCurrentBg = Color(0xB8F0F2F6)
    val NonCurrentText = Color(0xFF7D828D)
    val Danger = Color(0xFFE05260)

    val CoursePalette=listOf(0xFFFF1744,0xFFFA6278,0xFF2979FF,0xFF02C1B2,0xFFA375FF,
        0xFFFF9100,0xFFFF3D00,0xFF2196F3,0xFF005CAF).map{Color(it)}

    val CoursePaletteHex: List<String> = CoursePalette.map { c ->
        val argb = (c.alpha * 255).toInt().shl(24) or
            (c.red * 255).toInt().shl(16) or
            (c.green * 255).toInt().shl(8) or
            (c.blue * 255).toInt()
        String.format("#%06X", argb and 0xFFFFFF)
    }

    fun pickColorIndex(courseName: String): Int {
        if (courseName.isBlank()) return 0
        return (courseName.trim().hashCode() and 0x7FFFFFFF) % CoursePalette.size
    }

    fun resolveColor(colorIndex: Int, colorHex: String?): Color {
        if (!colorHex.isNullOrBlank()) {
            val parsed = runCatching { Color(android.graphics.Color.parseColor(colorHex.trim())) }.getOrNull()
            if (parsed != null) return parsed
        }
        return CoursePalette[((colorIndex % CoursePalette.size) + CoursePalette.size) % CoursePalette.size]
    }
}

private val PureLightColorScheme = lightColorScheme(
    primary = ScheduleColors.AccentBlue,
    onPrimary = Color.White,
    secondary = Color(0xFF8B82DC),
    onSecondary = Color.White,
    background = ScheduleColors.BgGradientMid,
    onBackground = ScheduleColors.InkPrimary,
    surface = Color.White,
    onSurface = ScheduleColors.InkPrimary,
    surfaceVariant = Color(0xFFF3F5FC),
    onSurfaceVariant = ScheduleColors.InkSecondary,
    error = ScheduleColors.Danger
)

private val PureTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ScheduleColors.InkPrimary),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ScheduleColors.InkPrimary),
    bodyMedium = TextStyle(fontSize = 14.sp, color = ScheduleColors.InkPrimary),
    bodySmall = TextStyle(fontSize = 12.sp, color = ScheduleColors.InkSecondary),
    labelSmall = TextStyle(fontSize = 10.sp, color = ScheduleColors.InkMuted)
)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SleepInTheme(content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalRippleConfiguration provides null) {
    MaterialTheme(
        colorScheme = PureLightColorScheme,
        typography = PureTypography,
        content = content
    )
    }
}
