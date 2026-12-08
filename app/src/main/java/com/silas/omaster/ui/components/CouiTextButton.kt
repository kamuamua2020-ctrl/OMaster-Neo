package com.silas.omaster.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle

/**
 * COUI-Kit 的原厂胶囊文字按钮（Android 12+）。
 *
 * 自带按压缩放、轮廓光、跟手光；primary 为强调色实心，secondary 为半透明玻璃。
 * Android 11 及以下退化为同形状的本地胶囊。
 */
@Composable
fun CouiTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    accent: Color = MaterialTheme.colorScheme.primary,
    height: Dp = 52.dp
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        CouiButton(
            modifier = modifier.height(height),
            text = text,
            onClick = onClick,
            enabled = enabled,
            style = if (primary) CouiButtonStyle.Primary else CouiButtonStyle.Secondary,
            colors = if (primary) {
                CouiButtonDefaults.primaryColors(accent)
            } else {
                CouiButtonDefaults.secondaryColors()
            }
        )
    } else {
        val shape = RoundedCornerShape(percent = 50)
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .clip(shape)
                .background(if (primary) accent else Color.White.copy(alpha = 0.10f))
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = if (primary) Color.White else MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}
