package com.nyapic.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * 静止时让圆圈额外上移的距离：圆圈本体在 pull=0 时已位于裁剪区之上，但其阴影会向下
 * 溢出一小段导致"崭露头角"。多藏这一段保证连阴影也完全不可见；对应地，刷新/就绪时
 * 的停留位置也要下移同样距离，让整个圆圈（含阴影）完整露在顶栏下方。
 */
private val IndicatorHideExtra = 12.dp

/**
 * 给圆圈阴影预留的空间：外层裁剪区必须比圆圈本体大一圈，否则 6dp 的阴影溢出会被矩形
 * 裁边切成"方块"。四周各留这段，阴影才能保持圆形。
 */
private val IndicatorShadowPad = 10.dp

/** 下拉刷新状态，由 [rememberPullRefreshState] 创建，容器与指示器共享。 */
class PullRefreshState internal constructor() {
    var pull by mutableFloatStateOf(0f)
        internal set
    var armed by mutableStateOf(false)
        internal set
    // 由界面层（feature 模块）置位以驱动转圈圈动画，故 setter 需对外可见
    var refreshing by mutableStateOf(false)
    internal var onRefresh: (() -> Unit)? = null
}

@Composable
fun rememberPullRefreshState(onRefresh: () -> Unit): PullRefreshState {
    val state = remember { PullRefreshState() }
    val currentOnRefresh by rememberUpdatedState(onRefresh)
    state.onRefresh = { currentOnRefresh() }
    return state
}

/**
 * 只负责捕获下拉手势与位置状态，不绘制指示器。指示器由 [PullRefreshIndicator]
 * 单独绘制，便于调用方控制与顶栏/标签栏的层级关系。
 */
@Composable
fun PullRefreshBox(
    state: PullRefreshState,
    modifier: Modifier = Modifier,
    threshold: Dp = 64.dp,
    indicatorSize: Dp = 36.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val thresholdPx = with(density) { threshold.toPx() }
    val indicatorPx = with(density) { indicatorSize.toPx() }
    val hideExtraPx = with(density) { IndicatorHideExtra.toPx() }
    val shadowPadPx = with(density) { IndicatorShadowPad.toPx() }
    // 刷新中 / 松手就绪时圆圈停留的位置：顶栏下沿完整露出整个圆圈（含顶部阴影不被裁掉）
    val visibleTarget = indicatorPx + hideExtraPx + shadowPadPx
    val maxPx = thresholdPx * 1.8f
    val onRefresh = state.onRefresh
    // 指示器回位动画与列表 fling 解耦：在独立协程里跑，避免挂起的 onPreFling 阻塞 fling 启动
    val scope = rememberCoroutineScope()

    // 手指是否按下：用来判断"松手"，从而决定何时解除列表滚动锁定
    var pointerDown by remember { mutableStateOf(false) }
    // 本次拖拽中是否拉出过圆圈：一旦为 true，列表滚动就被禁用，直到松手才解除
    // （即使圆圈被推回 pull=0，同一次拖拽内列表也不会跟着滚动）
    var dragLocked by remember { mutableStateOf(false) }

    LaunchedEffect(pointerDown) {
        if (!pointerDown) dragLocked = false
    }

    LaunchedEffect(state.refreshing) {
        val target = if (state.refreshing) visibleTarget else 0f
        if (state.pull != target) {
            Animatable(state.pull).animateTo(target, tween(220)) { state.pull = value }
        }
    }

    val connection = remember(onRefresh) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.Drag) return Offset.Zero
                // 拖拽中只要拉出过圆圈（dragLocked），上滑整段都吞掉：先回缩圆圈，
                // 多余的位移也不传给列表，保证列表在松手前完全不动。
                if (available.y < 0f && (state.pull > 0f || dragLocked)) {
                    if (state.pull > 0f) dragLocked = true
                    val reduce = minOf(state.pull, -available.y)
                    state.pull = (state.pull - reduce).coerceAtLeast(0f)
                    state.armed = state.pull >= thresholdPx
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (state.refreshing || source != NestedScrollSource.Drag) return Offset.Zero
                if (available.y > 0f) {
                    state.pull = (state.pull + available.y * 0.5f).coerceAtMost(maxPx)
                    state.armed = state.pull >= thresholdPx
                    return Offset(0f, available.y) // 列表保持不动
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                // 松手（fling 意味着拖拽结束）：解除滚动锁定
                dragLocked = false
                val wasArmed = state.armed
                state.armed = false
                // 指示器的回位/停留动画放到独立协程异步执行：onPreFling 是挂起回调，会被列表
                // 等待完成后才开始 fling，若在此同步跑 220ms 动画会让惯性延迟启动，表现为
                // 松手瞬间卡顿。动画与 fling 并行，互不影响。
                if (wasArmed && !state.refreshing) {
                    scope.launch {
                        Animatable(state.pull).animateTo(visibleTarget, tween(220)) {
                            state.pull = value
                        }
                    }
                    onRefresh?.invoke()
                } else if (!state.refreshing && state.pull > 0f) {
                    scope.launch {
                        Animatable(state.pull).animateTo(0f, tween(220)) { state.pull = value }
                    }
                }
                // 不消费任何 fling 速度：remaining = available - 0，列表得以保留惯性继续滚动。
                // （此前返回 available 会把速度全部吃掉，导致列表没有惯性。）
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = modifier
            .nestedScroll(connection)
            // 只观察（Initial pass、不 consume），用于感知按下/松手，不影响内容滚动手势
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pointerDown = true
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.none { it.pressed }) break
                        }
                    } finally {
                        pointerDown = false
                    }
                }
            },
        content = content,
    )
}

/**
 * 白色圆圈指示器：未下拉时完全隐藏在 [topAnchor] 之上（外层裁剪 + 额外上移一段把阴影也藏掉），
 * 下拉时从顶栏下方逐渐露出；松手前内部为静止的转圈圈图标，
 * 松手触发刷新后图标旋转。
 */
@Composable
fun PullRefreshIndicator(
    state: PullRefreshState,
    topAnchor: Dp,
    modifier: Modifier = Modifier,
    indicatorSize: Dp = 36.dp,
    threshold: Dp = 64.dp,
) {
    val density = LocalDensity.current
    val topAnchorPx = with(density) { topAnchor.toPx() }
    val indicatorPx = with(density) { indicatorSize.toPx() }
    val hideExtraPx = with(density) { IndicatorHideExtra.toPx() }
    val shadowPad = IndicatorShadowPad
    val translate = state.pull

    // 外层从 topAnchor 开始并裁剪：静止时圆圈（含阴影）整体位于裁剪区之上完全不可见，
    // 随下拉量增大才从顶栏下方露出。裁剪区四周比圆圈多出 shadowPad，避免 6dp 阴影溢出
    // 被矩形裁边切成"方块"。
    Box(
        modifier = modifier
            .offset { IntOffset(0, topAnchorPx.roundToInt()) }
            .size(
                width = indicatorSize + shadowPad * 2,
                height = indicatorSize + threshold * 1.8f + shadowPad,
            )
            .clipToBounds(),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(indicatorSize)
                .offset { IntOffset(0, (translate - indicatorPx - hideExtraPx).roundToInt()) }
                .shadow(6.dp, CircleShape)
                .background(Color.White, CircleShape),
        ) {
            when {
                state.refreshing -> CircularProgressIndicator(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(9.dp),
                    strokeWidth = 2.5.dp,
                )
                translate > hideExtraPx -> Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(9.dp),
                ) {
                    // 静止的转圈圈图标（不旋转），松手后切换为上方旋转动画
                    drawArc(
                        color = Color(0xFF8A8A8A),
                        startAngle = -90f,
                        sweepAngle = 300f,
                        useCenter = false,
                        style = Stroke(
                            width = size.minDimension * 0.16f,
                            cap = StrokeCap.Round,
                        ),
                    )
                }
            }
        }
    }
}
