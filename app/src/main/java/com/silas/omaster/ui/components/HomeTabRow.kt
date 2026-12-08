package com.silas.omaster.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.silas.omaster.ui.theme.AppDesign
import com.silas.omaster.ui.theme.themedBackground
import com.silas.omaster.util.perform

/**
 * 首页分类栏：三个 COUI-Kit 胶囊按钮（选中 = 强调色实心，未选中 = 半透明玻璃）。
 * 按压形变、轮廓光、跟手光全部由 COUI 负责。
 */
@Composable
fun HomeTabRow(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    tabs: List<Pair<String, Int>>,
    modifier: Modifier = Modifier
) {
    if (!LocalCouiStyleEnabled.current) {
        LegacyHomeTabRow(
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            tabs = tabs,
            modifier = modifier
        )
        return
    }

    val haptic = LocalHapticFeedback.current
    val accent = MaterialTheme.colorScheme.primary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(themedBackground())
            .padding(horizontal = AppDesign.TabBarPadding, vertical = AppDesign.ItemSpacing),
        horizontalArrangement = Arrangement.spacedBy(AppDesign.ItemSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEachIndexed { index, (title, count) ->
            val isSelected = selectedTab == index
            val displayText = if (count > 0) "$title $count" else title

            CouiButton(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp),
                text = displayText,
                onClick = {
                    haptic.perform(HapticFeedbackType.ToggleOn)
                    onTabSelected(index)
                },
                style = if (isSelected) CouiButtonStyle.Primary else CouiButtonStyle.Secondary,
                colors = if (isSelected) {
                    CouiButtonDefaults.primaryColors(accent)
                } else {
                    CouiButtonDefaults.secondaryColors()
                }
            )
        }
    }
}
