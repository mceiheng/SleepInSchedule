package com.sleepin.schedule.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.RemoteViews
import androidx.core.content.FileProvider
import com.sleepin.schedule.MainActivity
import com.sleepin.schedule.R
import com.sleepin.schedule.data.local.CourseEntity
import com.sleepin.schedule.ui.theme.ScheduleColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.time.DayOfWeek
import kotlin.math.max
import kotlin.math.roundToInt

class WeekWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val act = intent.action
        if (act == WidgetUpdater.ACTION_REFRESH_WEEK ||
            act == Intent.ACTION_DATE_CHANGED ||
            act == Intent.ACTION_TIME_CHANGED ||
            act == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, WeekWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                onUpdate(context, mgr, ids)
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val snapshot = WidgetDataHelper.loadSnapshot(context)
                for (id in appWidgetIds) {
                    val opts = appWidgetManager.getAppWidgetOptions(id)
                    val wDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320).coerceIn(220, 460)
                    val hDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 380).coerceIn(220, 620)
                    val views = buildRemoteViews(context, id, snapshot, wDp, hDp)
                    appWidgetManager.updateAppWidget(id, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun buildRemoteViews(
        context: Context,
        widgetId: Int,
        snapshot: WidgetSnapshot,
        wDp: Int,
        hDp: Int
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_week)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val launchPi = PendingIntent.getActivity(
            context, 2001, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_week_root, launchPi)

        // 按 2.4x 超采样渲染高质量 PNG，通过 FileProvider 授权桌面读取，规避 Binder 1MB 限制
        val scale = 2.4f
        val bmpW = (wDp * scale).roundToInt().coerceIn(560, 1020)
        val bmpH = (hDp * scale).roundToInt().coerceIn(580, 1320)
        val bitmap = renderWeekBitmap(snapshot, bmpW, bmpH, wDp.toFloat())

        val boundViaUri = runCatching {
            val dir = File(context.cacheDir, "widgets").apply { mkdirs() }
            // 避免桌面缓存旧图，写入带时间戳的文件名并清理旧文件
            dir.listFiles()?.filter { it.name.startsWith("week_${widgetId}_") }?.forEach { it.delete() }
            val outFile = File(dir, "week_${widgetId}_${System.currentTimeMillis()}.png")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.widgetprovider", outFile)
            grantToLaunchers(context, uri)
            views.setImageViewUri(R.id.img_week_widget, uri)
            bitmap.recycle()
            true
        }.getOrDefault(false)

        if (!boundViaUri) {
            // 兜底：缩小为安全的 RGB_565 位图直接传递
            val safeW = 500
            val safeH = (bmpH * (safeW.toFloat() / bmpW)).roundToInt().coerceIn(460, 620)
            val scaled = Bitmap.createScaledBitmap(bitmap, safeW, safeH, true)
            val rgb565 = scaled.copy(Bitmap.Config.RGB_565, false)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            views.setImageViewBitmap(R.id.img_week_widget, rgb565)
        }
        return views
    }

    private fun grantToLaunchers(context: Context, uri: android.net.Uri) {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfos = context.packageManager.queryIntentActivities(homeIntent, 0)
        resolveInfos.forEach { info ->
            runCatching {
                context.grantUriPermission(
                    info.activityInfo.packageName,
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        // 也授权给系统 UI
        runCatching {
            context.grantUriPermission("com.android.systemui", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun renderWeekBitmap(
        snapshot: WidgetSnapshot,
        widthPx: Int,
        heightPx: Int,
        widthDp: Float
    ): Bitmap {
        val pxPerDp = widthPx / widthDp
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val w = widthPx.toFloat()
        val h = heightPx.toFloat()
        val corner = 18f * pxPerDp

        // 圆角裁剪
        val clipPath = Path().apply {
            addRoundRect(RectF(0f, 0f, w, h), corner, corner, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)

        // 背景渐变（对齐 App 主界面 #E7E8F3 -> #D8DEEC -> #C1CDE3）
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(0xFFE7E8F3.toInt(), 0xFFD8DEEC.toInt(), 0xFFC1CDE3.toInt()),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // 顶部栏
        val padH = 10f * pxPerDp
        val topBarH = 30f * pxPerDp
        val headerH = 28f * pxPerDp
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1A1B1E.toInt()
            textSize = 13.5f * pxPerDp
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF5D626D.toInt()
            textSize = 9.5f * pxPerDp
            textAlign = Paint.Align.RIGHT
        }
        val weekdays = listOf("一", "二", "三", "四", "五", "六", "日")
        val dowLabel = weekdays[snapshot.today.dayOfWeek.value - 1]
        canvas.drawText("${snapshot.settings.termLabel(snapshot.today)}  周$dowLabel", padH, 19.5f * pxPerDp, titlePaint)
        canvas.drawText(
            "${snapshot.today.monthValue}月${snapshot.today.dayOfMonth}日",
            w - padH,
            19f * pxPerDp,
            subPaint
        )

        // 可见星期列与节数计算
        val visibleDays = buildList {
            for (d in 1..5) add(d)
            if (snapshot.settings.showSat) add(6)
            if (snapshot.settings.showSun) add(7)
        }
        val weekStart = snapshot.today.with(DayOfWeek.MONDAY)
        val courses = if (snapshot.settings.weekOn(snapshot.today) == null) emptyList() else snapshot.courses
        val maxCourseNode = courses
            .filter { it.occursInWeek(snapshot.currentWeek) }
            .maxOfOrNull { it.endNode } ?: 8
        val displayNodes = minOf(snapshot.settings.dailyNodes, max(maxCourseNode, 10))

        val axisW = 24f * pxPerDp
        val gridLeft = padH * 0.5f + axisW
        val gridRight = w - padH * 0.5f
        val colW = (gridRight - gridLeft) / visibleDays.size
        val gridTop = topBarH + headerH
        val gridBottom = h - 7f * pxPerDp
        val rowH = (gridBottom - gridTop) / displayNodes

        // 日期表头
        val monthPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1A1B1E.toInt()
            textSize = 8.5f * pxPerDp
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("${weekStart.monthValue}月", padH * 0.5f + axisW / 2f, topBarH + 17f * pxPerDp, monthPaint)

        val dayLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.0f * pxPerDp
            textAlign = Paint.Align.CENTER
        }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF323235.toInt()
        }
        visibleDays.forEachIndexed { i, dayNum ->
            val date = weekStart.plusDays((dayNum - 1).toLong())
            val isToday = date == snapshot.today
            val cx = gridLeft + colW * (i + 0.5f)
            dayLabelPaint.color = if (isToday) 0xFF1A1B1E.toInt() else 0xFF6B707A.toInt()
            dayLabelPaint.typeface = if (isToday) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            canvas.drawText(weekdays[dayNum - 1], cx, topBarH + 10.5f * pxPerDp, dayLabelPaint)

            if (isToday) {
                val bw = 17f * pxPerDp
                val bh = 13f * pxPerDp
                val br = RectF(cx - bw / 2f, topBarH + 13.5f * pxPerDp, cx + bw / 2f, topBarH + 13.5f * pxPerDp + bh)
                canvas.drawRoundRect(br, 3.5f * pxPerDp, 3.5f * pxPerDp, badgePaint)
                dayLabelPaint.color = Color.WHITE
                dayLabelPaint.textSize = 8.2f * pxPerDp
                canvas.drawText("${date.dayOfMonth}", cx, topBarH + 22.8f * pxPerDp, dayLabelPaint)
                dayLabelPaint.textSize = 9.0f * pxPerDp
            } else {
                dayLabelPaint.color = 0xFF7B7F89.toInt()
                dayLabelPaint.textSize = 8.2f * pxPerDp
                canvas.drawText("${date.dayOfMonth}", cx, topBarH + 22.8f * pxPerDp, dayLabelPaint)
                dayLabelPaint.textSize = 9.0f * pxPerDp
            }
        }

        // 左侧节次号与时间
        val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1A1B1E.toInt()
            textSize = 9.5f * pxPerDp
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val slotTimePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x8F141414.toInt()
            textSize = 6.2f * pxPerDp
            textAlign = Paint.Align.CENTER
        }
        for (n in 1..displayNodes) {
            val cy = gridTop + (n - 0.5f) * rowH
            val slot = snapshot.timeSlots.getOrNull(n - 1)
            canvas.drawText("$n", padH * 0.5f + axisW / 2f, cy - 1.5f * pxPerDp, nodePaint)
            if (slot != null && rowH > 22f * pxPerDp) {
                canvas.drawText(slot.startTime, padH * 0.5f + axisW / 2f, cy + 6.5f * pxPerDp, slotTimePaint)
            }
        }

        // 课程卡片绘制
        val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f * pxPerDp
            color = 0x80FFFFFF.toInt()
        }
        val cardTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.2f * pxPerDp
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val roomTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xF2FFFFFF.toInt()
            textSize = 7.0f * pxPerDp
        }

        val dayIndexMap = visibleDays.withIndex().associate { (idx, d) -> d to idx }
        val sortedCourses = courses
            .filter { it.dayOfWeek in dayIndexMap && it.startNode <= displayNodes }
            .map { it to it.occursInWeek(snapshot.currentWeek) }
            .filter { (_, inWeek) -> inWeek || snapshot.settings.showNonCurrentWeek }
            .sortedWith(compareBy<Pair<CourseEntity, Boolean>> { it.second }.thenBy { it.first.startNode })

        // 若同一时间段有本周与非本周重叠，确保本周覆盖非本周
        val occupiedByDay = mutableMapOf<Int, MutableSet<Int>>()
        val toDraw = mutableListOf<Pair<CourseEntity, Boolean>>()
        for (pair in sortedCourses.asReversed()) {
            val (c, _) = pair
            val occ = occupiedByDay.getOrPut(c.dayOfWeek) { mutableSetOf() }
            val range = c.startNode.coerceAtLeast(1)..c.endNode.coerceAtMost(displayNodes)
            if (range.none { it in occ }) {
                occ.addAll(range)
                toDraw.add(pair)
            }
        }

        val gap = 1.2f * pxPerDp
        val cardRadius = 4f * pxPerDp
        for ((c, inWeek) in toDraw.asReversed()) {
            val colIdx = dayIndexMap[c.dayOfWeek] ?: continue
            val startN = c.startNode.coerceIn(1, displayNodes)
            val endN = c.endNode.coerceIn(startN, displayNodes)
            val rect = RectF(
                gridLeft + colIdx * colW + gap,
                gridTop + (startN - 1) * rowH + gap,
                gridLeft + (colIdx + 1) * colW - gap,
                gridTop + endN * rowH - gap
            )
            val col = ScheduleColors.resolveColor(c.colorIndex, c.colorHex)
            val alpha = if (inWeek) 168 else 72
            cardFillPaint.color = Color.argb(
                alpha,
                (col.red * 255).toInt(),
                (col.green * 255).toInt(),
                (col.blue * 255).toInt()
            )
            canvas.drawRoundRect(rect, cardRadius, cardRadius, cardFillPaint)
            canvas.drawRoundRect(rect, cardRadius, cardRadius, cardBorderPaint)

            // 文本裁剪到卡片内
            canvas.save()
            canvas.clipRect(rect)
            val innerW = max(12, (rect.width() - 5f * pxPerDp).toInt())
            val title = (if (inWeek) "" else "[非本周]") + c.courseName
            val titleLayout = StaticLayout.Builder.obtain(title, 0, title.length, cardTextPaint, innerW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.08f)
                .setMaxLines(4)
                .build()
            val tx = rect.left + 2.8f * pxPerDp
            val ty = rect.top + 2.8f * pxPerDp
            canvas.translate(tx, ty)
            titleLayout.draw(canvas)

            if (c.room.isNotBlank() && rect.height() > titleLayout.height + 14f * pxPerDp) {
                val room = if (c.room.startsWith("@")) c.room else "@${c.room}"
                val roomLayout = StaticLayout.Builder.obtain(room, 0, room.length, roomTextPaint, innerW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setMaxLines(3)
                    .build()
                canvas.translate(0f, titleLayout.height + 2f * pxPerDp)
                roomLayout.draw(canvas)
            }
            canvas.restore()
        }

        // 若完全无课程
        if (snapshot.courses.isEmpty()) {
            val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF5D626D.toInt()
                textSize = 11f * pxPerDp
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("点击打开 SleepIn 导入课表", w / 2f, (gridTop + gridBottom) / 2f, emptyPaint)
        }

        // 微妙白边
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * pxPerDp
            color = 0x99FFFFFF.toInt()
        }
        canvas.drawRoundRect(
            RectF(0.75f * pxPerDp, 0.75f * pxPerDp, w - 0.75f * pxPerDp, h - 0.75f * pxPerDp),
            corner, corner, borderPaint
        )
        canvas.restore()
        return bmp
    }
}
