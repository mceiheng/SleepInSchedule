package com.sleepin.schedule.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

object WidgetUpdater {
    const val ACTION_REFRESH_TODAY = "com.sleepin.schedule.ACTION_REFRESH_TODAY_WIDGET"
    const val ACTION_REFRESH_WEEK = "com.sleepin.schedule.ACTION_REFRESH_WEEK_WIDGET"
    const val ACTION_REFRESH_MINI = "com.sleepin.schedule.ACTION_REFRESH_MINI_WIDGET"

    fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)

        val todayIds = manager.getAppWidgetIds(ComponentName(appContext, TodayWidgetProvider::class.java))
        if (todayIds.isNotEmpty()) {
            appContext.sendBroadcast(Intent(appContext, TodayWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, todayIds)
            })
        }

        val weekIds = manager.getAppWidgetIds(ComponentName(appContext, WeekWidgetProvider::class.java))
        if (weekIds.isNotEmpty()) {
            appContext.sendBroadcast(Intent(appContext, WeekWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, weekIds)
            })
        }

        val miniIds = manager.getAppWidgetIds(ComponentName(appContext, MiniTodayWidgetProvider::class.java))
        if (miniIds.isNotEmpty()) {
            appContext.sendBroadcast(Intent(appContext, MiniTodayWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, miniIds)
            })
        }
    }
}
