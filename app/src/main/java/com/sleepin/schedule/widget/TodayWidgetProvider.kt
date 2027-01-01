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

class TodayWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val act = intent.action
        if (act == WidgetUpdater.ACTION_REFRESH_TODAY ||
            act == Intent.ACTION_DATE_CHANGED ||
            act == Intent.ACTION_TIME_CHANGED ||
            act == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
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
                    val views = buildRemoteViews(context, snapshot)
                    appWidgetManager.updateAppWidget(id, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun buildRemoteViews(context: Context, snapshot: WidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_today)
        val weekdays = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
        val dow = weekdays[snapshot.today.dayOfWeek.value - 1]
        views.setTextViewText(R.id.tv_widget_title, "${snapshot.settings.termLabel(snapshot.today)} · $dow")
        views.setTextViewText(
            R.id.tv_widget_subtitle,
            "${snapshot.today.monthValue}月${snapshot.today.dayOfMonth}日"
        )
        val count = snapshot.todayCourses.size
        views.setTextViewText(R.id.tv_widget_count, if (count == 0) "无课" else "$count 门")

        // 点击主体打开 App
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val launchPi = PendingIntent.getActivity(
            context, 1001, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_today_root, launchPi)

        // 点击刷新按钮
        val refreshIntent = Intent(context, TodayWidgetProvider::class.java).apply {
            action = WidgetUpdater.ACTION_REFRESH_TODAY
        }
        val refreshPi = PendingIntent.getBroadcast(
            context, 1002, refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.btn_widget_refresh, refreshPi)

        val rowIds = listOf(
            RowRefs(R.id.row_1, R.id.bar_1, R.id.name_1, R.id.meta_1),
            RowRefs(R.id.row_2, R.id.bar_2, R.id.name_2, R.id.meta_2),
            RowRefs(R.id.row_3, R.id.bar_3, R.id.name_3, R.id.meta_3),
            RowRefs(R.id.row_4, R.id.bar_4, R.id.name_4, R.id.meta_4),
            RowRefs(R.id.row_5, R.id.bar_5, R.id.name_5, R.id.meta_5),
            RowRefs(R.id.row_6, R.id.bar_6, R.id.name_6, R.id.meta_6)
        )

        if (snapshot.todayCourses.isEmpty()) {
            views.setViewVisibility(R.id.tv_widget_empty, View.VISIBLE)
            views.setViewVisibility(R.id.tv_widget_more, View.GONE)
            rowIds.forEach { views.setViewVisibility(it.row, View.GONE) }
        } else {
            views.setViewVisibility(R.id.tv_widget_empty, View.GONE)
            val displayList = snapshot.todayCourses.take(rowIds.size)
            rowIds.forEachIndexed { idx, ref ->
                if (idx < displayList.size) {
                    val c = displayList[idx]
                    val timeRange = WidgetDataHelper.slotTimeRange(c, snapshot.timeSlots)
                    val meta = buildString {
                        append(timeRange)
                        append("  ")
                        append(
                            if (c.endNode > c.startNode) "第${c.startNode}-${c.endNode}节"
                            else "第${c.startNode}节"
                        )
                        if (c.room.isNotBlank()) {
                            append("  @")
                            append(c.room)
                        }
                    }
                    val color = ScheduleColors.resolveColor(c.colorIndex, c.colorHex)
                    val argb = Color.argb(
                        255,
                        (color.red * 255).toInt(),
                        (color.green * 255).toInt(),
                        (color.blue * 255).toInt()
                    )
                    views.setViewVisibility(ref.row, View.VISIBLE)
                    views.setInt(ref.bar, "setBackgroundColor", argb)
                    views.setTextViewText(ref.name, c.courseName)
                    views.setTextViewText(ref.meta, meta)
                } else {
                    views.setViewVisibility(ref.row, View.GONE)
                }
            }
            val extra = snapshot.todayCourses.size - displayList.size
            if (extra > 0) {
                views.setViewVisibility(R.id.tv_widget_more, View.VISIBLE)
                views.setTextViewText(R.id.tv_widget_more, "另有 $extra 门课程，点击查看全部")
            } else {
                views.setViewVisibility(R.id.tv_widget_more, View.GONE)
            }
        }
        return views
    }

    private data class RowRefs(val row: Int, val bar: Int, val name: Int, val meta: Int)
}
