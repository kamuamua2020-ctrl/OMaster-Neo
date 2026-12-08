package com.silas.omaster.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.silas.omaster.R
import com.silas.omaster.ui.theme.PureBlack
import com.silas.omaster.util.perform
import com.silas.omaster.ui.components.touchGlow
import android.os.Build
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar as CouiNavigationBar
import kotlin.math.abs

data class NavItem(
    val route: String,
    val title: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon
)

/**
 * 底栏：对齐 ColorOS 17 / COUI-Kit 的胶囊 dock。
 *
 * 规格取自 COUI-Kit 17.0 `NavigationBar`：
 *  - 胶囊高 56.dp，条目 48.dp，条目最小宽 70.dp，条目间距 8.dp，左右内边距 12.dp；
 *  - 图标 24.dp，文字 10.sp / 行高 12.sp / Medium；
 *  - 选中只靠颜色（90% 前景）+ 实心图标区分，不画选中胶囊；
 *  - 材质为「凝光」玻璃：半透明中性色 + 顶部轮廓微光 + 外投影；
 *  - 横向拖动经过条目即预览，松手落到手指所在条目（COUI 原厂交互）。
 */
@Composable
fun PillNavBar(
    visible: Boolean,
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    usePremiumGlass: Boolean = true,
    backdrop: CouiBackdrop? = null
) {
    val homeLabel = stringResource(R.string.nav_home)
    val discoverLabel = stringResource(R.string.nav_discover)
    val aboutLabel = stringResource(R.string.nav_about)

    val routes = remember { listOf("home", "discover", "about") }
    val selected = routes.indexOfFirst { it == currentRoute }.let { if (it < 0) 0 else it }

    if (!LocalCouiStyleEnabled.current) {
        LegacyGlassDock(
            visible = visible,
            currentRoute = currentRoute,
            onNavigate = onNavigate,
            modifier = modifier,
            usePremiumGlass = usePremiumGlass
        )
        return
    }

    // 浮层渲染器可能因设备不支持 RuntimeShader 而创建失败，失败时退回本地底栏
    val couiRenderer = if (Build.VERSION.SDK_INT >= 34) {
        remember { runCatching { CouiFloatingRenderer() }.getOrNull() }
    } else {
        null
    }

    if (Build.VERSION.SDK_INT >= 34 && backdrop != null && couiRenderer != null) {
        // 原厂 COUI NavigationBar：凝光材质、拖动预览切页、左右融合附件
        CouiNavigationBar(
            modifier = modifier,
            backdrop = backdrop,
            renderer = couiRenderer,
            items = listOf(
                CouiNavigationItem(homeLabel, Icons.Outlined.Home, Icons.Filled.Home),
                CouiNavigationItem(discoverLabel, Icons.Outlined.Explore, Icons.Filled.Explore),
                CouiNavigationItem(aboutLabel, Icons.Outlined.Info, Icons.Filled.Info)
            ),
            selectedIndex = selected,
            visible = visible,
            onSelection = { onNavigate(routes[it]) }
        )
    } else {
        LocalDock(
            visible = visible,
            currentRoute = currentRoute,
            onNavigate = onNavigate,
            modifier = modifier,
            usePremiumGlass = usePremiumGlass,
            labels = Triple(homeLabel, discoverLabel, aboutLabel)
        )
    }
}

/**
 * 本地降级底栏（Android 13 及以下，或没有背景源时）：
 * 同 COUI 的几何与配色，横向拖动预览切页。
 */
@Composable
private fun LocalDock(
    visible: Boolean,
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    usePremiumGlass: Boolean = true,
    labels: Triple<String, String, String>
) {
    val isDark = MaterialTheme.colorScheme.background == PureBlack
    val haptic = LocalHapticFeedback.current

    val homeLabel = labels.first
    val discoverLabel = labels.second
    val aboutLabel = labels.third

    // 稳定引用：拖动时不会导致 pointerInput 重启
    val navItems = remember(homeLabel, discoverLabel, aboutLabel) {
        listOf(
            NavItem("home", homeLabel, Icons.Outlined.Home, Icons.Filled.Home),
            NavItem("discover", discoverLabel, Icons.Outlined.Explore, Icons.Filled.Explore),
            NavItem("about", aboutLabel, Icons.Outlined.Info, Icons.Filled.Info)
        )
    }

    val selectedIndex = navItems.indexOfFirst { it.route == currentRoute }.let { if (it < 0) 0 else it }

    // 显隐：原地缩放 + 淡出，布局位置保留，不会让正文跳动
    val visibility by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(
            dampingRatio = if (visible) 0.75f else 1f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "dockVisibility"
    )

    val shape = RoundedCornerShape(28.dp)
    val selectedColor =
        if (isDark) Color.White.copy(alpha = 230f / 255f) else Color.Black.copy(alpha = 220f / 255f)
    val unselectedColor =
        if (isDark) Color.White.copy(alpha = 184f / 255f) else Color.Black.copy(alpha = 150f / 255f)

    // 拖动预览的选中项（松手才真正切换）
    var previewIndex by remember(selectedIndex) { mutableIntStateOf(selectedIndex) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val scale = 0.88f + 0.12f * visibility
                    scaleX = scale
                    scaleY = scale
                    alpha = visibility
                    translationY = (1f - visibility) * 28f
                }
                .width(250.dp)
                .height(56.dp)
                .shadow(
                    elevation = 22.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.55f),
                    spotColor = Color.Black.copy(alpha = 0.75f)
                )
                .clip(shape)
                .background(
                    brush = if (isDark) {
                        // 没有实时背景模糊时，用高不透明度的深色玻璃保证任何底图上都读得清
                        Brush.verticalGradient(
                            listOf(
                                Color(0xF21A1A1C),
                                Color(0xE61A1A1C)
                            )
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFAFFFFFF),
                                Color(0xF2FFFFFF)
                            )
                        )
                    }
                )
                .background(
                    // 顶部一层很淡的白，模拟凝光材质的高光叠加
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (isDark) 0.06f else 0.55f),
                            Color.Transparent
                        )
                    ),
                    shape = shape
                )
                .border(
                    width = 0.8.dp,
                    brush = if (isDark) {
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.20f),
                                Color.White.copy(alpha = 0.04f),
                                Color.White.copy(alpha = 0.10f)
                            )
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.95f),
                                Color.White.copy(alpha = 0.35f),
                                Color.White.copy(alpha = 0.70f)
                            )
                        )
                    },
                    shape = shape
                )
                .then(
                    if (!visible) {
                        Modifier
                    } else {
                        Modifier.pointerInput(navItems, selectedIndex) {
                            // 原厂交互：从按下位置起算目标条目，横向拖动经过条目即时预览，
                            // 松手（含纯点按）落到手指最终所在条目。
                            val inset = 12.dp.toPx()
                            val gap = 8.dp.toPx()
                            val usable = (size.width - inset * 2f).coerceAtLeast(1f)
                            val itemWidth = (usable - gap * (navItems.size - 1)) / navItems.size
                            val slop = 6.dp.toPx()

                            fun indexAt(x: Float): Int {
                                val local = (x - inset).coerceIn(0f, (usable - 0.01f).coerceAtLeast(0f))
                                val idx = (local / (itemWidth + gap)).toInt()
                                return idx.coerceIn(0, navItems.lastIndex)
                            }

                            awaitEachGesture {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = PointerEventPass.Main
                                )
                                var target = indexAt(down.position.x)
                                var moved = 0f

                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    moved = maxOf(moved, abs(change.position.x - down.position.x))

                                    if (moved > slop) {
                                        change.consume()
                                        val next = indexAt(change.position.x)
                                        if (next != target) {
                                            target = next
                                            previewIndex = next
                                            haptic.perform(HapticFeedbackType.TextHandleMove)
                                        }
                                    }

                                    if (!change.pressed) {
                                        if (moved > slop) change.consume()
                                        if (target != selectedIndex) {
                                            haptic.perform(HapticFeedbackType.ToggleOn)
                                            onNavigate(navItems[target].route)
                                        } else {
                                            previewIndex = selectedIndex
                                        }
                                        break
                                    }
                                }
                            }
                        }
                    }
                )
        ) {
            // 跟手光：手指在哪，光就在哪（原厂 feedback 蒙版）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .touchGlow(
                        color = Color.White,
                        strength = if (isDark) 0.22f else 0.30f,
                        radiusScale = 1.9f,
                        cornerRadius = 28.dp
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                navItems.forEachIndexed { index, item ->
                    val selected = previewIndex == index
                    val contentColor = if (selected) selectedColor else unselectedColor

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            // 点击与拖动统一由胶囊上的手势处理，这里只保留无障碍语义
                            .semantics(mergeDescendants = true) {
                                role = Role.Tab
                                this.selected = selected
                                onClick {
                                    if (index != selectedIndex) onNavigate(item.route)
                                    true
                                }
                            }
                            .then(if (visible) Modifier else Modifier.clearAndSetSemantics {}),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Top
                        ) {
                            Icon(
                                imageVector = if (selected) item.selectedIcon else item.icon,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = item.title,
                                color = contentColor,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
