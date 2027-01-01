package com.sleepin.schedule

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sleepin.schedule.ui.ScheduleViewModel
import com.sleepin.schedule.ui.screens.ScheduleScreen
import com.sleepin.schedule.ui.theme.SleepInTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val app = application as SleepInApp
        setContent {
            SleepInTheme {
                val viewModel: ScheduleViewModel = viewModel(
                    factory = ScheduleViewModel.Factory(app.repository)
                )
                ScheduleScreen(viewModel = viewModel)
            }
        }
    }
}
