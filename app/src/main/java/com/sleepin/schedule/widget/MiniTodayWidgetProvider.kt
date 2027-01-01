package com.sleepin.schedule.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import com.sleepin.schedule.MainActivity
import com.sleepin.schedule.R
import com.sleepin.schedule.ui.theme.ScheduleColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalTime

/**
 * 2×2 迷你今日课程桌面小组件：
 * 优先展示「尚未结束的接下来 2 门课」，若今日课程已全部结束则展示「今日已下课」，无课则显示「今日无课」。
 */
class MiniTodayWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val act = intent.action
        if (act == WidgetUpdater.ACTION_REFRESH_MINI ||
            act == Intent.ACTION_DATE_CHANGED ||
            act == Intent.ACTION_TIME_CHANGED ||
            act == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, MiniTodayWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                onUpdate(context, mgr, ids)
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val snapshot = WidgetDataHelper.loadSnapshot(context)
                for (id in appWidgetIds) {
                    appWidgetManager.updateAppWidget(id, buildRemoteViews(context, snapshot))
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun buildRemoteViews(context: Context, snapshot: WidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_mini)
        val weekdays = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
        val dow = weekdays[snapshot.today.dayOfWeek.value - 1]
        views.setTextViewText(R.id.tv_mini_day, dow)
        views.setTextViewText(R.id.tv_mini_date, "${snapshot.today.monthValue}/${snapshot.today.dayOfMonth}")
        views.setTextViewText(R.id.tv_mini_week, snapshot.settings.weekOn(snapshot.today)?.let { "W$it" } ?: "—")

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val launchPi = PendingIntent.getActivity(
            context, 3001, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_mini_root, launchPi)

        // 优先筛选尚未结束的课程
        val now = LocalTime.now()
        val upcoming = snapshot.todayCourses.filter { c ->
            val endStr = c.customEnd ?: snapshot.timeSlots.firstOrNull { it.node == c.endNode }?.endTime
            val endTime = endStr?.let { runCatching { LocalTime.parse(it.trim()) }.getOrNull() }
            endTime == null || endTime.isAfter(now)
        }
        val displaySource = upcoming.ifEmpty { snapshot.todayCourses }
        val allFinished = snapshot.todayCourses.isNotEmpty() && upcoming.isEmpty()

        val slots = listOf(
            Triple(R.id.mini_row_1, R.id.mini_bar_1, R.id.mini_name_1 to R.id.mini_meta_1),
            Triple(R.id.mini_row_2, R.id.mini_bar_2, R.id.mini_name_2 to R.id.mini_meta_2)
        )

        if (snapshot.todayCourses.isEmpty()) {
            views.setViewVisibility(R.id.mini_empty_box, View.VISIBLE)
            views.setTextViewText(R.id.tv_mini_empty_title, "今日无课")
            views.setTextViewText(R.id.tv_mini_empty_sub, "好好休息")
            views.setViewVisibility(R.id.tv_mini_more, View.GONE)
            slots.forEach { views.setViewVisibility(it.first, View.GONE) }
        } else {
            views.setViewVisibility(R.id.mini_empty_box, View.GONE)
            val showList = displaySource.take(2)
            slots.forEachIndexed { idx, (rowId, barId, textPair) ->
                if (idx < showList.size) {
                    val c = showList[idx]
                    val startStr = c.customStart
                        ?: snapshot.timeSlots.firstOrNull { it.node == c.startNode }?.startTime
                        ?: "第${c.startNode}节"
                    val meta = if (c.room.isNotBlank()) "$startStr @${c.room}" else startStr
                    val col = ScheduleColors.resolveColor(c.colorIndex, c.colorHex)
                    val argb = Color.argb(
                        255,
                        (col.red * 255).toInt(),
                        (col.green * 255).toInt(),
                        (col.blue * 255).toInt()
                    )
                    views.setViewVisibility(rowId, View.VISIBLE)
                    views.setInt(barId, "setBackgroundColor", argb)
                    views.setTextViewText(textPair.first, c.courseName)
                    views.setTextViewText(textPair.second, meta)
                } else {
                    views.setViewVisibility(rowId, View.GONE)
                }
            }
            val remain = displaySource.size - showList.size
            when {
                allFinished -> {
                    views.setViewVisibility(R.id.tv_mini_more, View.VISIBLE)
                    views.setTextViewText(R.id.tv_mini_more, "今日课程已结束")
                }
                remain > 0 -> {
                    views.setViewVisibility(R.id.tv_mini_more, View.VISIBLE)
                    views.setTextViewText(R.id.tv_mini_more, "还有 $remain 门课")
                }
                else -> views.setViewVisibility(R.id.tv_mini_more, View.GONE)
            }
        }
        return views
    }
}
