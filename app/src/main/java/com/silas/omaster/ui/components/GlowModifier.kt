package com.silas.omaster.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * KMRoot 风格的触摸跟随光。
 *
 * 实现要点（性能）：
 *  - 用 Modifier.Node 而不是 composed{}：按下/移动不会触发重组，也不会为每个元素新建状态对象；
 *  - 只在真正按下时 invalidateDraw，静止时零开销；
 *  - 渐变 Brush 与裁剪 Path 按尺寸缓存，绘制期不再分配对象；
 *  - 光斑半径按元素短边计算，并叠一层大光晕，跟手时中心亮点清晰可见；
 *  - 只观察事件，不消费事件，点击逻辑完全不受影响。
 */
fun Modifier.touchGlow(
    color: Color = Color.White,
    strength: Float = 0.32f,
    radiusScale: Float = 1.15f,
    cornerRadius: Dp = 0.dp
): Modifier = this then TouchGlowElement(color, strength, radiusScale, cornerRadius)

private class TouchGlowElement(
    private val color: Color,
    private val strength: Float,
    private val radiusScale: Float,
    private val cornerRadius: Dp
) : ModifierNodeElement<TouchGlowNode>() {
    override fun create(): TouchGlowNode =
        TouchGlowNode(color, strength, radiusScale, cornerRadius)

    override fun update(node: TouchGlowNode) {
        node.color = color
        node.strength = strength
        node.radiusScale = radiusScale
        node.cornerRadius = cornerRadius
        node.rebuildColors()
        node.invalidateDraw()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TouchGlowElement) return false
        return color == other.color &&
            strength == other.strength &&
            radiusScale == other.radiusScale &&
            cornerRadius == other.cornerRadius
    }

    override fun hashCode(): Int {
        var result = color.hashCode()
        result = 31 * result + strength.hashCode()
        result = 31 * result + radiusScale.hashCode()
        result = 31 * result + cornerRadius.hashCode()
        return result
    }
}

private class TouchGlowNode(
    var color: Color,
    var strength: Float,
    var radiusScale: Float,
    var cornerRadius: Dp
) : Modifier.Node(), PointerInputModifierNode, DrawModifierNode {

    // 默认的自动失效会在任意快照读取时反复请求重绘，这里全部手动控制
    override val shouldAutoInvalidate: Boolean = false

    private var center = Offset.Zero
    private var active = false
    private var activeId: PointerId? = null

    private var coreColors: List<Color> = emptyList()
    private var haloNames: List<Color> = emptyList()

    private var pathCache: Path? = null
    private var pathSize: Size = Size.Zero
    private var pathRadius: Float = -1f

    private var coreBrush: Brush? = null
    private var haloBrush: Brush? = null
    private var coreRadius: Float = -1f
    private var haloRadius: Float = -1f

    init {
        rebuildColors()
    }

    fun rebuildColors() {
        coreColors = listOf(
            color.copy(alpha = strength),
            color.copy(alpha = strength * 0.38f),
            Color.Transparent
        )
        haloNames = listOf(
            color.copy(alpha = strength * 0.30f),
            Color.Transparent
        )
        coreBrush = null
        haloBrush = null
    }

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize
    ) {
        if (pass != PointerEventPass.Initial) return

        val id = activeId
        if (id == null) {
            val down = pointerEvent.changes.firstOrNull { it.pressed && !it.previousPressed } ?: return
            activeId = down.id
            center = down.position
            if (!active) {
                active = true
                invalidateDraw()
            }
            return
        }

        val change = pointerEvent.changes.firstOrNull { it.id == id }
        if (change == null) {
            deactivate()
            return
        }
        center = change.position
        if (!change.pressed) {
            deactivate()
        } else if (active) {
            invalidateDraw()
        }
    }

    override fun onCancelPointerInput() {
        deactivate()
    }

    private fun deactivate() {
        activeId = null
        if (active) {
            active = false
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        if (active) {
            // 光斑以短边为基准：小按钮上是清晰的小亮点，dock 上是较大的光团
            val radius = min(size.width, size.height) * radiusScale
            val path = pathFor(size)
            if (path != null && radius > 0f) {
                val core = coreBrushFor(radius)
                val halo = haloBrushFor(radius * 1.7f)
                clipPath(path) {
                    withTransform({ translate(center.x, center.y) }) {
                        drawCircle(brush = halo, radius = radius * 1.7f, center = Offset.Zero)
                        drawCircle(brush = core, radius = radius, center = Offset.Zero)
                    }
                }
            }
        }
        drawContent()
    }

    private fun pathFor(size: Size): Path? {
        if (size.width <= 0f || size.height <= 0f) return null
        val radiusPx = if (cornerRadius.value > 0f) {
            requireDensity().run { cornerRadius.toPx() }
        } else 0f
        val cached = pathCache
        if (cached != null && pathSize == size && pathRadius == radiusPx) return cached
        val path = Path().apply {
            addRoundRect(
                RoundRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
            )
        }
        pathCache = path
        pathSize = size
        pathRadius = radiusPx
        return path
    }

    private fun coreBrushFor(radius: Float): Brush {
        val cached = coreBrush
        if (cached != null && coreRadius == radius) return cached
        val brush = Brush.radialGradient(colors = coreColors, center = Offset.Zero, radius = radius)
        coreBrush = brush
        coreRadius = radius
        return brush
    }

    private fun haloBrushFor(radius: Float): Brush {
        val cached = haloBrush
        if (cached != null && haloRadius == radius) return cached
        val brush = Brush.radialGradient(colors = haloNames, center = Offset.Zero, radius = radius)
        haloBrush = brush
        haloRadius = radius
        return brush
    }
}

/**
 * KMRoot 风格的按钮拖拽手感：
 * - 位移带阻尼：越拖越沉，渐近到很小的上限（不会整块飞出去）
 * - 拖动时按方向轻微拉伸
 * - 超过触摸阈值后消费事件，按钮自身不会被一起拖动
 * - 松手后弹回
 *
 * 性能要点：
 *  - Modifier.Node + 绘制期变换：不为每个按钮创建 RenderNode 图层，静止时零开销；
 *  - 拖动只触发重绘（invalidateDraw），不重组、不重新测量；
 *  - 只用于不在滚动容器内的元素时请把 dragEnabled 设为 false，
 *    否则会把手势从列表手里抢走，表现为“滑不动”。
 */
fun Modifier.kbTouch(
    stretch: Float = 0.10f,
    stretchY: Float = 0.12f,
    move: Float = 0.24f,
    capX: Float = 7f,
    capY: Float = 6f,
    pressScale: Float = 0f
): Modifier = this then KbTouchElement(stretch, stretchY, move, capX, capY, pressScale)

private class KbTouchElement(
    private val stretch: Float,
    private val stretchY: Float,
    private val move: Float,
    private val capX: Float,
    private val capY: Float,
    private val pressScale: Float
) : ModifierNodeElement<KbTouchNode>() {
    override fun create(): KbTouchNode =
        KbTouchNode(stretch, stretchY, move, capX, capY, pressScale)

    override fun update(node: KbTouchNode) {
        node.stretch = stretch
        node.stretchY = stretchY
        node.move = move
        node.capX = capX
        node.capY = capY
        node.pressScale = pressScale
        node.metricsReady = false
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is KbTouchElement) return false
        return stretch == other.stretch &&
            stretchY == other.stretchY &&
            move == other.move &&
            capX == other.capX &&
            capY == other.capY &&
            pressScale == other.pressScale
    }

    override fun hashCode(): Int {
        var result = stretch.hashCode()
        result = 31 * result + stretchY.hashCode()
        result = 31 * result + move.hashCode()
        result = 31 * result + capX.hashCode()
        result = 31 * result + capY.hashCode()
        result = 31 * result + pressScale.hashCode()
        return result
    }
}

private class KbTouchNode(
    var stretch: Float,
    var stretchY: Float,
    var move: Float,
    var capX: Float,
    var capY: Float,
    var pressScale: Float
) : Modifier.Node(), DrawModifierNode, PointerInputModifierNode {

    override val shouldAutoInvalidate: Boolean = false

    // 绘制期读取，变化时只失效绘制，不触发重组
    private val tx = mutableFloatStateOf(0f)
    private val ty = mutableFloatStateOf(0f)
    private val sx = mutableFloatStateOf(1f)
    private val sy = mutableFloatStateOf(1f)
    private val press = mutableFloatStateOf(1f)

    private var activeId: PointerId? = null
    private var downPos = Offset.Zero
    private var dragging = false
    private var settleJob: Job? = null
    private var pressJob: Job? = null

    private var slopPx = 10f
    private var capXpx = 0f
    private var capYpx = 0f
    private var softnessPx = 0f
    var metricsReady = false

    private val settleSpec = spring<Float>(dampingRatio = 0.46f, stiffness = 320f)

    private fun ensureMetrics() {
        if (metricsReady) return
        val density = requireDensity()
        slopPx = with(density) { 10.dp.toPx() }
        capXpx = with(density) { capX.dp.toPx() }
        capYpx = with(density) { capY.dp.toPx() }
        softnessPx = with(density) { 170.dp.toPx() }
        metricsReady = true
    }

    override fun ContentDrawScope.draw() {
        val vx = tx.floatValue
        val vy = ty.floatValue
        val vSX = sx.floatValue * press.floatValue
        val vSY = sy.floatValue * press.floatValue
        if (vx == 0f && vy == 0f && vSX == 1f && vSY == 1f) {
            drawContent()
        } else {
            val content = this
            withTransform({
                translate(vx, vy)
                scale(vSX, vSY, pivot = center)
            }) {
                content.drawContent()
            }
        }
    }

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize
    ) {
        if (pass != PointerEventPass.Initial) return

        ensureMetrics()

        val id = activeId
        if (id == null) {
            val down = pointerEvent.changes.firstOrNull { it.pressed && !it.previousPressed } ?: return
            activeId = down.id
            downPos = down.position
            dragging = false
            settleJob?.cancel()
            animatePress(pressTargetFor(bounds))
            return
        }

        val change = pointerEvent.changes.firstOrNull { it.id == id }
        if (change == null) {
            finishGesture()
            return
        }

        val dx = change.position.x - downPos.x
        val dy = change.position.y - downPos.y

        if (!dragging && hypot(dx, dy) > slopPx) {
            dragging = true
            animatePress(1f)
        }

        if (dragging) {
            change.consume()
            if (change.pressed) {
                applyDrag(dx, dy)
            } else {
                activeId = null
                animatePress(1f)
                startSettle()
            }
        } else if (!change.pressed) {
            activeId = null
            animatePress(1f)
            resetVisual()
        }
    }

    override fun onCancelPointerInput() {
        finishGesture()
    }

    private fun finishGesture() {
        activeId = null
        animatePress(1f)
        if (dragging) {
            dragging = false
            startSettle()
        } else {
            resetVisual()
        }
    }

    /**
     * 按压目标缩放：复刻 COUI 的面积/长宽比换算。
     * 大胶囊约 0.96，小圆按钮约 0.86，长条按钮取两者均值软化。
     */
    private fun pressTargetFor(bounds: IntSize): Float {
        if (pressScale > 0f) return pressScale
        val w = bounds.width.toFloat()
        val h = bounds.height.toFloat()
        if (w <= 0f || h <= 0f) return 1f
        val density = requireDensity().density
        val minArea = 20f * density * 20f * density
        val maxArea = 150f * density * 150f * density
        val areaProgress = ((w * h - minArea) / (maxArea - minArea)).coerceIn(0f, 1f)
        val areaScale = 0.85f + 0.12f * couiInterpolate(areaProgress)
        val aspect = max(w, h) / min(w, h)
        val candy = aspect > 2f
        val aspectScale = 0.85f + 0.15f * couiInterpolate(((aspect - 2f) / 13f).coerceIn(0f, 1f))
        return (if (candy) (areaScale + aspectScale) * 0.5f else areaScale).coerceIn(0.4f, 1f)
    }

    /** PathInterpolator(0f, 0f, 0f, 1f) 的等价求值。 */
    private fun couiInterpolate(t: Float): Float {
        val u = Math.cbrt(t.toDouble()).toFloat()
        return 3f * (1f - u) * u * u + u * u * u
    }

    private fun animatePress(target: Float) {
        if (press.floatValue == target) return
        pressJob?.cancel()
        pressJob = this.coroutineScope.launch {
            animate(
                press.floatValue,
                target,
                animationSpec = spring(
                    dampingRatio = if (target < 1f) 0.9f else 0.55f,
                    stiffness = if (target < 1f) 1000f else 420f
                )
            ) { v, _ ->
                press.floatValue = v
                invalidateDraw()
            }
        }
    }

    private fun applyDrag(dx: Float, dy: Float) {
        val dist = hypot(dx, dy).coerceAtLeast(1f)
        val t = 1f - 1f / (1f + dist / softnessPx)
        val ux = dx / dist
        val uy = dy / dist
        val wx = ux * ux
        val wy = uy * uy

        sx.floatValue = 1f + stretch * t * wx - stretchY * 0.32f * t * wy
        sy.floatValue = 1f + stretchY * t * wy - stretch * 0.32f * t * wx

        // 阻尼位移：小位移跟手，大位移逐渐变沉，上限很小
        val rawX = dx * move
        val rawY = dy * move
        tx.floatValue = if (capXpx > 0f) {
            capXpx * (1f - exp(-abs(rawX) / capXpx)) * sign(rawX)
        } else rawX
        ty.floatValue = if (capYpx > 0f) {
            capYpx * (1f - exp(-abs(rawY) / capYpx)) * sign(rawY)
        } else rawY

        invalidateDraw()
    }

    private fun startSettle() {
        dragging = false
        settleJob?.cancel()
        if (tx.floatValue == 0f && ty.floatValue == 0f &&
            sx.floatValue == 1f && sy.floatValue == 1f
        ) {
            return
        }
        val startX = tx.floatValue
        val startY = ty.floatValue
        val startSX = sx.floatValue
        val startSY = sy.floatValue
        settleJob = this.coroutineScope.launch {
            coroutineScope {
                launch {
                    animate(startX, 0f, animationSpec = settleSpec) { v, _ ->
                        tx.floatValue = v
                        invalidateDraw()
                    }
                }
                launch {
                    animate(startY, 0f, animationSpec = settleSpec) { v, _ ->
                        ty.floatValue = v
                        invalidateDraw()
                    }
                }
                launch {
                    animate(startSX, 1f, animationSpec = settleSpec) { v, _ ->
                        sx.floatValue = v
                        invalidateDraw()
                    }
                }
                launch {
                    animate(startSY, 1f, animationSpec = settleSpec) { v, _ ->
                        sy.floatValue = v
                        invalidateDraw()
                    }
                }
            }
        }
    }

    private fun resetVisual() {
        settleJob?.cancel()
        if (tx.floatValue == 0f && ty.floatValue == 0f &&
            sx.floatValue == 1f && sy.floatValue == 1f
        ) {
            return
        }
        tx.floatValue = 0f
        ty.floatValue = 0f
        sx.floatValue = 1f
        sy.floatValue = 1f
        invalidateDraw()
    }
}
