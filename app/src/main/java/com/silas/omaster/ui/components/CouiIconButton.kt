package com.silas.omaster.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.motion.couiTouchMotion
import com.itos.coui.motion.rememberCouiTouchMotion
import com.silas.omaster.ui.theme.PureBlack

/**
 * 圆形玻璃图标按钮（顶栏 / 卡片通用）。
 *
 * 拖动与回弹**直接用 COUI 的触摸动效**：`rememberCouiTouchMotion` + `Modifier.couiTouchMotion`
 * 把触点换算成位移/拉伸，`graphicsLayer` 只负责把状态画出来 —— 手感与原厂
 * `TopAppBarButton` 一致。
 *
 * 不直接摆 `TopAppBarButton` 的原因：它的 `foregroundComposition` 会把材质叠在图标上
 * （单颗圆钮会盖出一层"蒙版"），且在本工程里会触发 RenderThread SIGSEGV。
 * 这里只借用它的动效系统，材质用同参数的绘制复刻。
 */
@Composable
fun CouiIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
    backdropColor: Color? = null,
    externalBackdrop: com.itos.coui.backdrop.CouiBackdrop? = null,
    size: Dp = 40.dp
) {
    val isDark = MaterialTheme.colorScheme.background == PureBlack
    val contentColor = tint ?: MaterialTheme.colorScheme.onSurface

    val motion = rememberCouiTouchMotion(expanded = enabled)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = modifier
            .size(size)
            .couiTouchMotion(motion, expanded = enabled)
            .graphicsLayer {
                translationX = motion.translationX.value
                translationY = motion.translationY.value
                scaleX = motion.scaleX.value
                scaleY = motion.scaleY.value
            }
            .clip(CircleShape)
            .background(
                backdropColor
                    ?: if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
            )
            .border(
                width = 0.7.dp,
                brush = if (isDark) {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.20f),
                            Color.White.copy(alpha = 0.04f),
                            Color.White.copy(alpha = 0.12f)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.90f),
                            Color.White.copy(alpha = 0.30f),
                            Color.White.copy(alpha = 0.60f)
                        )
                    )
                },
                shape = CircleShape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .touchGlow(
                    color = Color.White,
                    strength = if (pressed) 0.30f else 0.20f,
                    radiusScale = 1.4f
                )
        )
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(size * 0.5f)
        )
    }
}
