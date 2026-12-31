package com.sleepin.schedule.ui.screens

import androidx.activity.compose.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*

internal val purple = Color(0xff4c5d95)
internal val sheet = Color(0xfff9f7ff)

@Composable
fun QuickMenu(visible: Boolean, week: Int, total: Int, go: (Int) -> Unit, close: () -> Unit, select: (Int) -> Unit) {
    if (visible) BackHandler(onBack = close)
    var n by remember(week, visible) { mutableFloatStateOf(week.toFloat()) }
    Box(Modifier.fillMaxSize()) {
        // 平滑遮罩淡入淡出
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160))
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.14f)).hit(close))
        }
        // 底部面板弹性上滑
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
                initialOffsetY = { (it * 0.55f).toInt() }
            ) + fadeIn(tween(170)),
            exit = slideOutVertically(
                animationSpec = tween(165, easing = FastOutLinearInEasing),
                targetOffsetY = { (it * 0.55f).toInt() }
            ) + fadeOut(tween(150))
        ) {
            Box(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(Modifier.fillMaxWidth().widthIn(max = 460.dp).hit {}) {
                    val card = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(sheet.copy(.96f))
                    Column(card.padding(16.dp, 14.dp)) {
                        Row {
                            Txt("周数", 12, mod = Modifier.weight(1f))
                            Txt("第${n.toInt()}周", 12, purple, mod = Modifier.bounceHit { select(3) })
                        }
                        Slider(
                            n,
                            { n = kotlin.math.round(it) },
                            enabled = total > 1,
                            valueRange = 1f..total.coerceAtLeast(2).toFloat(),
                            onValueChangeFinished = { go(n.toInt()) },
                            colors = SliderDefaults.colors(
                                thumbColor = purple,
                                activeTrackColor = purple,
                                inactiveTrackColor = Color(0xffdce1ff)
                            )
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(card.padding(vertical = 20.dp)) {
                        listOf("上课时间", "课表设置", "开学时间", "切换周次").forEachIndexed { i, t ->
                            Column(
                                Modifier.weight(1f).bounceHit(0.92f) { select(i) },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    Modifier.size(32.dp).background(Color.Black.copy(.06f), CircleShape),
                                    Alignment.Center
                                ) {
                                    Mark(listOf("节数", "课表设置", "周数", "编辑")[i], 16)
                                }
                                Spacer(Modifier.height(7.dp))
                                Txt(t, 12)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WeekPopup(week: Int, total: Int, go: (Int) -> Unit, back: () -> Unit, close: () -> Unit) {
    var choose by remember { mutableStateOf(false) }
    if (!choose) Popup(
        Alignment.TopStart,
        with(LocalDensity.current) { IntOffset(12.dp.roundToPx(), 70.dp.roundToPx()) },
        close,
        PopupProperties(focusable = true)
    ) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(tween(140)) + scaleIn(
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 520f),
                initialScale = 0.88f,
                transformOrigin = TransformOrigin(0.15f, 0f)
            ),
            exit = fadeOut(tween(110))
        ) {
            Column(
                Modifier.width(190.dp).shadow(12.dp, RoundedCornerShape(16.dp)).background(Color.White)
                    .padding(vertical = 4.dp)
            ) {
                listOf("切换周次", "回到本周").forEachIndexed { i, label ->
                    Row(
                        Modifier.fillMaxWidth().height(46.dp)
                            .bounceHit(0.97f) { if (i == 0) choose = true else back() }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Mark(if (i == 0) "周数" else "节数")
                        Spacer(Modifier.width(12.dp))
                        Txt(label)
                    }
                    if (i == 0) HorizontalDivider(thickness = .4.dp, color = Color.Black.copy(.08f))
                }
            }
        }
    } else {
        var v by remember { mutableStateOf(week.toString()) }
        AlertDialog(
            onDismissRequest = close,
            containerColor = Color(0xffeae9f1),
            modifier = Modifier.width(296.dp),
            title = { MatchDialogDim(); Txt("切换周次", 22) },
            text = {
                Column {
                    OutlinedTextField(
                        v,
                        { if (it.length <= 2 && it.all(Char::isDigit)) v = it },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        prefix = { Txt("第") },
                        suffix = { Txt("周") }
                    )
                    Txt("范围 1 ~ $total", 12, mod = Modifier.padding(12.dp))
                }
            },
            confirmButton = {
                TextButton({ go(v.toInt()) }, enabled = (v.toIntOrNull() ?: 0) in 1..total) {
                    Txt("确定", 14, purple, true)
                }
            },
            dismissButton = { TextButton(close) { Txt("取消", 14, purple) } }
        )
    }
}

@Composable
internal fun MatchDialogDim() {
    val parent = LocalView.current.parent as? DialogWindowProvider
    DisposableEffect(parent) {
        val window = parent?.window
        val old = window?.attributes?.dimAmount
        window?.setDimAmount(.32f)
        onDispose { if (old != null) window.setDimAmount(old) }
    }
}
