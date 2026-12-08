package com.silas.omaster.ui.components.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.silas.omaster.ui.components.LocalCouiStyleEnabled
import com.silas.omaster.ui.components.kbTouch
import com.silas.omaster.ui.components.touchGlow
import com.silas.omaster.ui.theme.PureBlack

/**
 * 按钮视觉层级，对齐 ColorOS / COUI-Kit 的 Primary / Secondary / Transparent 三档。
 */
enum class CouiButtonTone { Primary, Secondary, Transparent }

/**
 * 统一按钮。
 *
 * - ColorOS 17 主题开启：COUI 几何的胶囊按钮（强调色实心 / 半透明玻璃 / 跟手光 / 按压缩放）；
 * - 关闭：原版 6 层 Glassmorphism 实现（LegacyGlassButton）。
 */
@Composable
fun GlassButton(
    isActive: Boolean,
    glowColor: Color,
    isPremium: Boolean = true,
    size: Dp = 36.dp,
    width: Dp? = null,
    height: Dp? = null,
    config: GlassEffectConfig = GlassEffectConfig.DefaultButton,
    scalePressed: Float = 0.96f,
    dragEnabled: Boolean = false,
    glowEnabled: Boolean = true,
    // 压在图片上时用更深的一层玻璃，保证任何底图上都看得清
    onPhoto: Boolean = false,
    // 撑满可用宽度（整行主操作按钮）
    fillWidth: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (!LocalCouiStyleEnabled.current) {
        LegacyGlassButton(
            isActive = isActive,
            glowColor = glowColor,
            isPremium = isPremium,
            size = size,
            width = width,
            height = height,
            config = config,
            scalePressed = scalePressed,
            onClick = onClick,
            modifier = if (fillWidth) modifier.fillMaxWidth() else modifier,
            content = content
        )
        return
    }

    val targetWidth = width ?: size
    val targetHeight = height ?: size
    val sizeModifier = if (fillWidth) {
        modifier.fillMaxWidth().height(targetHeight)
    } else {
        modifier.size(targetWidth, targetHeight)
    }

    CapsuleButton(
        modifier = sizeModifier,
        isActive = isActive,
        glowColor = glowColor,
        onPhoto = onPhoto,
        dragEnabled = dragEnabled,
        glowEnabled = glowEnabled,
        onClick = onClick,
        content = content
    )
}

/**
 * COUI 几何的胶囊按钮：同形状、同配色，按压与跟手光由触摸修饰符负责。
 */
@Composable
private fun CapsuleButton(
    modifier: Modifier,
    isActive: Boolean,
    glowColor: Color,
    onPhoto: Boolean,
    dragEnabled: Boolean,
    glowEnabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background == PureBlack
    val shape = RoundedCornerShape(percent = 50)

    val surface = when {
        isActive -> glowColor
        onPhoto -> if (isDark) Color.Black.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.70f)
        else -> if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
    }
    val contentColor = if (isActive || onPhoto) Color.White else MaterialTheme.colorScheme.onSurface

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = modifier
            .then(
                if (dragEnabled) {
                    Modifier.kbTouch(
                        stretch = 0.10f,
                        stretchY = 0.16f,
                        move = 0.24f,
                        capX = 18f,
                        capY = 14f
                    )
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .background(surface)
            .border(
                width = 0.7.dp,
                brush = if (isDark) {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.16f),
                            Color.White.copy(alpha = 0.03f),
                            Color.White.copy(alpha = 0.10f)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.85f),
                            Color.White.copy(alpha = 0.25f),
                            Color.White.copy(alpha = 0.55f)
                        )
                    )
                },
                shape = shape
            )
            .drawWithContent {
                drawContent()
                if (isPressed) {
                    drawRect(if (isDark) Color.Black.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f))
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (glowEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .touchGlow(color = Color.White, strength = 0.26f, radiusScale = 1.8f)
            )
        }
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                content()
            }
        }
    }
}

/**
 * 简写：无激活态语义的胶囊按钮。
 */
@Composable
fun GlassButton(
    glowColor: Color,
    isPremium: Boolean = true,
    size: Dp = 36.dp,
    config: GlassEffectConfig = GlassEffectConfig.DefaultButton,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    GlassButton(
        isActive = false,
        glowColor = glowColor,
        isPremium = isPremium,
        size = size,
        config = config,
        onClick = onClick,
        modifier = modifier,
        content = content
    )
}
