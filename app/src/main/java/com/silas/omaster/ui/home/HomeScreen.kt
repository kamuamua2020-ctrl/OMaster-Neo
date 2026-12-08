package com.silas.omaster.ui.home

import android.app.Application
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.silas.omaster.R
import com.silas.omaster.data.config.ConfigCenter
import com.silas.omaster.data.repository.PresetRepository
import com.silas.omaster.model.MasterPreset
import com.silas.omaster.ui.animation.AnimationSpecs
import com.silas.omaster.ui.animation.ListItemPlacementSpec
import com.silas.omaster.ui.animation.calculateStaggerDelay
import com.silas.omaster.ui.components.HomeTabRow
import com.silas.omaster.ui.components.OMasterTopAppBar
import com.silas.omaster.ui.components.PresetCard
import com.silas.omaster.ui.service.FloatingWindowController
import com.silas.omaster.ui.theme.AppDesign
import com.silas.omaster.ui.theme.themedBackground
import com.silas.omaster.ui.theme.themedTextSecondary
import com.silas.omaster.util.hapticClickable
import com.silas.omaster.util.perform
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterialApi::class)
@Composable
fun HomeScreen(
    onNavigateToDetail: (MasterPreset) -> Unit,
    onNavigateToCreate: () -> Unit,
    onScrollStateChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    refreshTrigger: Int = 0,
    usePremiumGlass: Boolean = true
) {
    val context = LocalContext.current
    val repository = remember { PresetRepository.getInstance(context) }
    val viewModel: HomeViewModel = viewModel(
        factory = HomeViewModelFactory(repository, context.applicationContext as Application)
    )
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val allPresets by viewModel.allPresets.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val customPresets by viewModel.customPresets.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    
    // 当 refreshTrigger 变化时刷新数据
    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0) {
            viewModel.refresh()
        }
    }

    // 读取默认启动 Tab 设置
    val config = remember { ConfigCenter.getInstance(context) }
    val defaultStartTab by config.defaultStartTabFlow.collectAsState()

    val pagerState = rememberPagerState(initialPage = defaultStartTab, pageCount = { 3 })

    // 全局悬浮窗控制器
    val floatingWindowController = remember { FloatingWindowController.getInstance(context) }

    // 当预设列表或选中的 Tab 变化时，更新到全局控制器
    LaunchedEffect(allPresets, favorites, customPresets, selectedTab) {
        val currentList = when (selectedTab) {
            0 -> allPresets
            1 -> favorites
            2 -> customPresets
            else -> allPresets
        }
        floatingWindowController.setPresetList(currentList)
    }

    // 删除确认对话框状态
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var presetToDelete by remember { mutableStateOf<String?>(null) }
    
    // 提取 usePremiumGlass 为局部变量，便于在 lambda 中使用
    val usePremiumGlassLocal = usePremiumGlass

    // 同步 Tab 和 Pager 的状态
    LaunchedEffect(selectedTab) {
        if (pagerState.currentPage != selectedTab) {
            // 禁用动画，直接跳转，避免动画过程中的中间状态导致页面卡住
            pagerState.scrollToPage(selectedTab)
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != selectedTab) {
            viewModel.selectTab(pagerState.currentPage)
        }
    }

    // 当从其他页面返回主页时，直接跳转到默认启动页，无动画
    LaunchedEffect(Unit) {
        if (selectedTab != defaultStartTab) {
            // 先同步 ViewModel 状态
            viewModel.selectTab(defaultStartTab)
            // 直接跳转，无动画
            pagerState.scrollToPage(defaultStartTab)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(themedBackground())
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            OMasterTopAppBar(
                title = stringResource(R.string.app_name),
                modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)
            )

            HomeTabRow(
                selectedTab = selectedTab,
                onTabSelected = { index ->
                    scope.launch {
                        pagerState.scrollToPage(index)
                    }
                    viewModel.selectTab(index)
                },
                tabs = listOf(
                    stringResource(R.string.tab_all) to allPresets.size,
                    stringResource(R.string.tab_favorites) to favorites.size,
                    stringResource(R.string.tab_my) to customPresets.size
                )
            )

            Spacer(modifier = Modifier.height(AppDesign.ItemSpacing))

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                // 使用 key 确保切换页面时重新创建组件，触发动画
                androidx.compose.runtime.key(page) {
                    when (page) {
                        0 -> PresetGrid(
                            presets = allPresets,
                            tabIndex = 0,
                            onNavigateToDetail = onNavigateToDetail,
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                            onDeletePreset = {
                                presetToDelete = it
                                showDeleteConfirm = true
                            },
                            onScrollStateChanged = onScrollStateChanged,
                            onRefresh = { onComplete -> viewModel.refresh(onComplete) },
                            usePremiumGlass = usePremiumGlass
                        )
                        1 -> PresetGrid(
                            presets = favorites,
                            tabIndex = 1,
                            onNavigateToDetail = onNavigateToDetail,
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                            onDeletePreset = {
                                presetToDelete = it
                                showDeleteConfirm = true
                            },
                            onScrollStateChanged = onScrollStateChanged,
                            showLoadingTip = false,
                            onRefresh = { onComplete -> viewModel.refresh(onComplete) },
                            usePremiumGlass = usePremiumGlass
                        )
                        2 -> PresetGrid(
                            presets = customPresets,
                            tabIndex = 2,
                            onNavigateToDetail = onNavigateToDetail,
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                            onDeletePreset = {
                                presetToDelete = it
                                showDeleteConfirm = true
                            },
                            showLoadingTip = false,
                            showTopHint = false,
                            onScrollStateChanged = onScrollStateChanged,
                            onRefresh = { onComplete -> viewModel.refresh(onComplete) },
                            usePremiumGlass = usePremiumGlass
                        )
                    }
                }
            }
        }

        // 悬浮添加按钮（只在"我的"Tab显示）
        if (selectedTab == 2) {
            FloatingActionButton(
                onClick = {
                    haptic.perform(HapticFeedbackType.Confirm)
                    onNavigateToCreate()
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = AppDesign.ButtonShape,
                elevation = androidx.compose.material3.FloatingActionButtonDefaults.elevation(
                    defaultElevation = 8.dp,
                    pressedElevation = 12.dp
                ),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = AppDesign.ScreenPadding, bottom = 100.dp)
                    .size(AppDesign.FABSize + 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.create_preset),
                    modifier = Modifier.size(AppDesign.FABSize / 2 + 4.dp)
                )
            }
        }
    }

    // 删除确认对话框
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = {
                showDeleteConfirm = false
                presetToDelete = null
            },
            title = { Text(stringResource(R.string.delete_preset_title)) },
            text = { Text(stringResource(R.string.delete_preset_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.perform(HapticFeedbackType.Confirm)
                        val id = presetToDelete
                        if (id != null) {
                            viewModel.deleteCustomPreset(id)
                        }
                        showDeleteConfirm = false
                        presetToDelete = null
                    }
                ) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        haptic.perform(HapticFeedbackType.TextHandleMove)
                        showDeleteConfirm = false
                        presetToDelete = null
                    }
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
private fun PresetGrid(
    presets: List<MasterPreset>,
    tabIndex: Int,
    onNavigateToDetail: (MasterPreset) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onScrollStateChanged: (Boolean) -> Unit = {},
    showLoadingTip: Boolean = true,
    showTopHint: Boolean = false,
    onRefresh: (onComplete: (HomeViewModel.RefreshResult) -> Unit) -> Unit = {},
    usePremiumGlass: Boolean = true
) {
    val listState = rememberLazyStaggeredGridState()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current

    // Pull-to-refresh state
    var refreshing by remember { mutableStateOf(false) }
    val pullRefreshState = rememberPullRefreshState(refreshing, onRefresh = {
        refreshing = true
        onRefresh { result ->
            refreshing = false
            // 显示刷新结果 Toast
            val message = when (result) {
                is HomeViewModel.RefreshResult.Success -> "成功更新 ${result.count} 个订阅"
                is HomeViewModel.RefreshResult.PartialUpdate -> "成功更新 ${result.updated} 个，${result.upToDate} 个已是最新"
                is HomeViewModel.RefreshResult.UpToDate -> "所有订阅均已是最新"
                is HomeViewModel.RefreshResult.Failed -> "更新失败，请检查网络"
                is HomeViewModel.RefreshResult.NoSubscriptions -> ""
            }
            if (message.isNotEmpty()) {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    })

    // Remove the problematic LaunchedEffect
    // LaunchedEffect(presets) {
    //    if (refreshing) refreshing = false
    // }

    // 滚动方向检测：只在方向真正变化时通知外部（避免每滚动一个像素就回调一次，
    // 那会让上层反复重组，是列表掉帧的常见原因）
    var isScrollingUp by remember { mutableStateOf(true) }
    var previousIndex by remember { mutableIntStateOf(0) }
    var previousScrollOffset by remember { mutableIntStateOf(0) }
    var hasHapticAtTop by remember { mutableStateOf(false) }
    var hasHapticAtBottom by remember { mutableStateOf(false) }
    // 标记是否是首次收集，避免初始化时的错误判断
    var isInitialCollection by remember { mutableStateOf(true) }

    LaunchedEffect(listState) {
        var lastNotified: Boolean? = null
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (currentIndex, currentOffset) ->
            // 首次收集时，仅记录状态，不触发回调
            if (isInitialCollection) {
                isInitialCollection = false
                previousIndex = currentIndex
                previousScrollOffset = currentOffset
                // 页面重建时默认显示导航栏（无论是否在顶部）
                isScrollingUp = true
                lastNotified = true
                onScrollStateChanged(true)
                return@collect
            }

            val isUp = currentIndex < previousIndex ||
                       (currentIndex == previousIndex && currentOffset <= previousScrollOffset)
            previousIndex = currentIndex
            previousScrollOffset = currentOffset

            if (lastNotified != isUp) {
                lastNotified = isUp
                isScrollingUp = isUp
                onScrollStateChanged(isUp)
            }
        }
    }

    // 触感反馈：只在滚动停下来时判断一次是否到达顶部/底部。
    // 原实现在每个滚动像素里都读取 layoutInfo，等于每帧强制做一次布局信息查询。
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { scrolling ->
                if (scrolling) return@collect

                val layoutInfo = listState.layoutInfo
                val totalItems = layoutInfo.totalItemsCount
                if (totalItems <= 0) return@collect
                val firstVisible = layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: 0
                val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0

                if (firstVisible == 0 && listState.firstVisibleItemScrollOffset == 0 && !hasHapticAtTop) {
                    // 滚动到顶部
                    haptic.perform(HapticFeedbackType.TextHandleMove)
                    hasHapticAtTop = true
                    hasHapticAtBottom = false
                } else if (lastVisibleItem >= totalItems - 1 && !hasHapticAtBottom) {
                    // 滚动到底部（最后一个可见 item 是最后一个 item）
                    haptic.perform(HapticFeedbackType.TextHandleMove)
                    hasHapticAtBottom = true
                    hasHapticAtTop = false
                } else if (firstVisible > 0 && lastVisibleItem < totalItems - 1) {
                    // 在中间位置，重置状态
                    hasHapticAtTop = false
                    hasHapticAtBottom = false
                }
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pullRefresh(pullRefreshState)
    ) {
        if (presets.isEmpty()) {
            // 使用 LazyColumn 确保即使为空也能触发下拉刷新
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    EmptyState(tabIndex)
                }
            }
        } else {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(2),
                state = listState,
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,  // 优化：顶部边距增加，与 Tab 栏呼吸感更好
                    bottom = 80.dp  // 优化：底部边距减少，更紧凑
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalItemSpacing = 16.dp,
                modifier = Modifier.fillMaxSize()
            ) {
                if (showTopHint) {
                    item(span = StaggeredGridItemSpan.FullLine) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.feature_coming_soon),
                                style = MaterialTheme.typography.bodyMedium,
                                color = themedTextSecondary()
                            )
                        }
                    }
                }

                itemsIndexed(
                    items = presets,
                    key = { index, preset -> preset.id?.let { "${it}_$index" } ?: "preset_$index" }
                ) { index, preset ->
                    // 优化：更 subtle 的高度差，视觉更和谐
                    val imageHeight = remember(index) {
                        when (index % 4) {
                            0 -> 200  // 标准
                            1 -> 170  // 稍矮
                            2 -> 230  // 稍高
                            else -> 190  // 接近标准
                        }
                    }

                    if (preset.id != null) {
                        // 入场错开延迟只给首屏的卡片。
                        // 原来这里读了 visibleStartIndex（一个会随滚动变化的 derivedState），
                        // 每滑过一屏边界，所有可见卡片都会因此重组一次；而且滚动进来的卡片
                        // 还会重新播放入场动画，正是“上下翻页卡”的主要来源。
                        val delayMillis = if (index < 8) {
                            calculateStaggerDelay(index, 0)
                        } else {
                            0
                        }

                        PresetCardItem(
                            preset = preset,
                            index = index,
                            tabIndex = tabIndex,
                            imageHeight = imageHeight,
                            delayMillis = delayMillis,
                            onNavigateToDetail = onNavigateToDetail,
                            onToggleFavorite = onToggleFavorite,
                            onDeletePreset = onDeletePreset,
                            usePremiumGlass = usePremiumGlass,
                            modifier = Modifier.animateItem(
                                placementSpec = ListItemPlacementSpec
                            )
                        )
                    }
                }

                // 底部提示（仅在全部预设页面显示）
                if (showLoadingTip) {
                    item(span = StaggeredGridItemSpan.FullLine) {
                        LoadingMoreTip()
                    }
                }
            }
        }

        // Pull refresh indicator overlay
        PullRefreshIndicator(
            refreshing = refreshing,
            state = pullRefreshState,
            modifier = Modifier.align(Alignment.TopCenter),
            contentColor = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun PresetCardItem(
    preset: MasterPreset,
    index: Int,
    tabIndex: Int,
    imageHeight: Int,
    delayMillis: Int,
    onNavigateToDetail: (MasterPreset) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
    usePremiumGlass: Boolean = true,
    modifier: Modifier = Modifier
) {
    // 只有首屏卡片播放入场动画；滚动进来的卡片直接以最终状态出现。
    // 否则每滑入一张卡片就要跑一次 alpha/scale 动画（还带一个图层），滚动必然掉帧。
    val animateIn = index < 8
    val animatedProgress = remember(preset.id, tabIndex) {
        Animatable(if (animateIn) 0f else 1f)
    }

    LaunchedEffect(preset.id, tabIndex) {
        if (!animateIn) return@LaunchedEffect
        // 添加延迟，实现错开动画效果
        if (delayMillis > 0) {
            delay(delayMillis.toLong())
        }
        animatedProgress.animateTo(
            targetValue = 1f,
            animationSpec = AnimationSpecs.CardSpring
        )
    }

    // 使用 graphicsLayer 进行硬件加速友好的变换。
    // 注意：动画值必须在 graphicsLayer 的 block 里读取，
    // 原来写在组合作用域里会让卡片每一帧都重组一次（60 次/秒），是列表掉帧的大头。
    Box(
        modifier = modifier
            .graphicsLayer {
                val progress = animatedProgress.value
                this.alpha = progress
                val s = 0.85f + (0.15f * progress)
                this.scaleX = s
                this.scaleY = s
                this.translationY = (1f - progress) * 30f
            }
    ) {
        PresetCard(
            preset = preset,
            onClick = { onNavigateToDetail(preset) },
            onFavoriteClick = { onToggleFavorite(preset.id!!) },
            onDeleteClick = { onDeletePreset(preset.id!!) },
            showFavoriteButton = true,
            showDeleteButton = tabIndex == 2,
            imageHeight = imageHeight,
            usePremiumGlass = usePremiumGlass
        )
    }
}

@Composable
private fun EmptyState(tabIndex: Int) {
    val message = when (tabIndex) {
        0 -> stringResource(R.string.empty_no_presets)
        1 -> stringResource(R.string.empty_no_favorites)
        2 -> stringResource(R.string.empty_no_custom)
        else -> stringResource(R.string.empty_no_data)
    }

    val subMessage = when (tabIndex) {
        0 -> stringResource(R.string.empty_hint_add_presets)
        1 -> stringResource(R.string.empty_hint_favorite)
        2 -> stringResource(R.string.empty_hint_create)
        else -> ""
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = themedTextSecondary(),
                textAlign = TextAlign.Center
            )
            if (subMessage.isNotEmpty()) {
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = subMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * 底部加载更多提示 - 持续更新 敬请期待
 */
@Composable
private fun LoadingMoreTip() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 装饰线条
            Box(
                modifier = Modifier
                    .width(60.dp)
                    .height(2.dp)
                    .background(
                        brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                Color.Transparent
                            )
                        )
                    )
            )

            // 主文字
            Text(
                text = stringResource(R.string.load_more_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                fontWeight = FontWeight.Medium,
                letterSpacing = 2.sp
            )

            // 装饰线条
            Box(
                modifier = Modifier
                    .width(60.dp)
                    .height(2.dp)
                    .background(
                        brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
    }
}
