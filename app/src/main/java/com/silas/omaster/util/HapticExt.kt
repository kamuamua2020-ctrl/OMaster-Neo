package com.silas.omaster.util

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * 全局震感开关
 * 日后可在设置中修改
 */
object HapticSettings {
    var enabled: Boolean = true
}

/**
 * 执行震感反馈
 */
fun HapticFeedback.perform(type: HapticFeedbackType) {
    if (HapticSettings.enabled) {
        performHapticFeedback(type)
    }
}

/**
 * 带震感反馈的点击
 */
fun Modifier.hapticClickable(
    type: HapticFeedbackType = HapticFeedbackType.TextHandleMove,
    enabled: Boolean = true,
    onClick: () -> Unit
) = composed {
    val haptic = LocalHapticFeedback.current
    clickable(enabled = enabled) {
        haptic.perform(type)
        onClick()
    }
}

@Composable
fun rememberScrollHaptics(scrollState: ScrollState) {
    val haptic = LocalHapticFeedback.current
    var hasHapticAtTop by remember { mutableStateOf(false) }
    var hasHapticAtBottom by remember { mutableStateOf(false) }

    // 关键：不要再把 scrollState.value 当作 LaunchedEffect 的 key。
    // 那样每滚动一个像素就会取消并重启一条协程（每帧一次），在低端机上是实打实的掉帧来源。
    // 这里改成只监听“是否停在顶部/底部”这一件事，状态不变就不会有任何开销。
    LaunchedEffect(scrollState) {
        snapshotFlow {
            val value = scrollState.value
            val max = scrollState.maxValue
            when {
                value <= 0 -> -1
                max > 0 && value >= max -> 1
                else -> 0
            }
        }.collect { edge ->
            when (edge) {
                -1 -> if (!hasHapticAtTop) {
                    haptic.perform(HapticFeedbackType.TextHandleMove)
                    hasHapticAtTop = true
                    hasHapticAtBottom = false
                }
                else -> {
                    if (edge == 1 && !hasHapticAtBottom) {
                        haptic.perform(HapticFeedbackType.TextHandleMove)
                        hasHapticAtBottom = true
                        hasHapticAtTop = false
                    } else if (edge == 0) {
                        hasHapticAtTop = false
                        hasHapticAtBottom = false
                    }
                }
            }
        }
    }
}
