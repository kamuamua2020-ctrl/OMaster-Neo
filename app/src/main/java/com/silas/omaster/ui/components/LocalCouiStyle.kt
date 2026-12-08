package com.silas.omaster.ui.components

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 是否启用 ColorOS 17（COUI-Kit）主题。
 * true（默认）：底栏 / 分类按钮 / 主操作按钮走 COUI 原厂组件；
 * false：恢复原版 Glass 风格。
 */
val LocalCouiStyleEnabled = staticCompositionLocalOf { true }
