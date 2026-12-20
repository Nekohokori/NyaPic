package com.nyapic.core.ui

import android.graphics.BlurMaskFilter
import android.graphics.RectF
import android.view.View
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val MenuShape = RoundedCornerShape(14.dp)
private val ShadowPad = 16.dp
private val AnchorGap = 4.dp
private const val AnimInMs = 170
private const val AnimOutMs = 130

/** 菜单相对锚点的方位，用于动画变换原点。 */
private class MenuPlacement {
    var below by mutableStateOf(true)
    var startAligned by mutableStateOf(true)
}

/**
 * 全局统一样式的弹出菜单：圆角、柔和投影、分组分割线、展开/收起动画。
 * 位于触发按钮的上方或下方（空间不足时自动翻转，绝不遮挡按钮）。
 * 宽度按条目内容自适应，最小为屏幕宽的 1/3。
 * 内容与原生 DropdownMenu 一致，直接包裹 [androidx.compose.material3.DropdownMenuItem]。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NyaPopupMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    properties: PopupProperties = PopupProperties(focusable = true),
    /** 作为二级菜单显示在锚点左侧或右侧，顶边与锚点顶边对齐。 */
    sideBySide: Boolean = false,
    /** 二级菜单展开方向：true 向右（以左上角为缩放基准），false 向左（以右上角为基准）。 */
    openRight: Boolean = true,
    /** 二级菜单锚点（被点击选项）的屏幕坐标，用于绝对定位与自校正。 */
    anchorScreen: Rect? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!expanded) return
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val placement = remember { MenuPlacement() }
    val visibleState = remember { MutableTransitionState(false) }
    LaunchedEffect(Unit) { visibleState.targetState = true }

    // 点击外部/返回：先播收起动画，再真正关闭
    val animatedDismiss: () -> Unit = remember(onDismissRequest) {
        {
            scope.launch {
                visibleState.targetState = false
                delay(AnimOutMs.toLong())
                onDismissRequest()
            }
        }
    }

    val padPx = with(density) { ShadowPad.roundToPx() }
    val gapPx = with(density) { AnchorGap.roundToPx() }
    val offsetPx = with(density) { IntOffset(offset.x.roundToPx(), offset.y.roundToPx()) }

    val transition = updateTransition(visibleState, label = "menu")
    val scale by transition.animateFloat(
        label = "scale",
        transitionSpec = {
            if (false isTransitioningTo true) {
                tween(AnimInMs, easing = FastOutSlowInEasing)
            } else {
                tween(AnimOutMs)
            }
        },
    ) { if (it) 1f else 0.8f }
    val alpha by transition.animateFloat(
        label = "alpha",
        transitionSpec = { tween(if (false isTransitioningTo true) AnimInMs else AnimOutMs) },
    ) { if (it) 1f else 0f }

    // 二级菜单：以锚点的屏幕绝对坐标定位；首帧后用弹窗窗口内的原生探测视图测量真实屏幕
    // 位置并自动补偿，不依赖嵌套弹窗内部的坐标系实现。
    val probe = remember { mutableStateOf<View?>(null) }
    val correction = remember { mutableStateOf(IntOffset.Zero) }
    var contentSize by remember { mutableStateOf(IntSize.Zero) }
    var calibrated by remember { mutableStateOf(anchorScreen == null || !sideBySide) }

    LaunchedEffect(sideBySide, anchorScreen, openRight) {
        if (!sideBySide || anchorScreen == null) {
            calibrated = true
            return@LaunchedEffect
        }
        for (i in 0 until 5) {
            withFrameNanos { }
            val probeView = probe.value
            if (probeView == null || contentSize.width <= 0) continue
            val location = IntArray(2).also { probeView.getLocationOnScreen(it) }
            val desiredX = if (openRight) {
                anchorScreen.right.roundToInt() + gapPx - padPx
            } else {
                anchorScreen.left.roundToInt() - gapPx - contentSize.width + padPx
            }
            val desiredY = anchorScreen.top.roundToInt() - padPx
            val dx = desiredX - location[0]
            val dy = desiredY - location[1]
            if (abs(dx) <= 1 && abs(dy) <= 1) break
            correction.value = IntOffset(correction.value.x + dx, correction.value.y + dy)
        }
        calibrated = true
    }

    Popup(
        popupPositionProvider = remember(padPx, gapPx, offsetPx, placement, sideBySide, openRight, anchorScreen) {
            if (sideBySide && anchorScreen != null) {
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect,
                        windowSize: IntSize,
                        layoutDirection: LayoutDirection,
                        popupContentSize: IntSize,
                    ): IntOffset {
                        val x = if (openRight) {
                            anchorScreen.right.roundToInt() + gapPx - padPx
                        } else {
                            anchorScreen.left.roundToInt() - gapPx - popupContentSize.width + padPx
                        }
                        return IntOffset(
                            x + correction.value.x,
                            anchorScreen.top.roundToInt() - padPx + correction.value.y,
                        )
                    }
                }
            } else if (sideBySide) {
                SideMenuPositionProvider(padPx, gapPx, openRight)
            } else {
                MenuPositionProvider(padPx, gapPx, offsetPx, placement)
            }
        },
        onDismissRequest = animatedDismiss,
        properties = properties,
    ) {
        Box {
            // 探测视图：位于弹窗内容左上角，用于读取该弹窗窗口的真实屏幕位置
            AndroidView(
                factory = { context ->
                    View(context).also { probe.value = it }
                },
                modifier = Modifier.size(1.dp),
            )
            Box(
                modifier = modifier
                    .onSizeChanged { contentSize = it }
                .graphicsLayer {
                    this.alpha = if (calibrated) alpha else 0f
                    scaleX = scale
                    scaleY = scale
                    // 缩放原点需扣除阴影内边距，对齐到菜单实体（内层表面）的角
                    val shadowPadPx = ShadowPad.toPx()
                    val originX = if (sideBySide) {
                        if (openRight) {
                            if (size.width > 0f) shadowPadPx / size.width else 0f
                        } else {
                            if (size.width > 0f) 1f - shadowPadPx / size.width else 1f
                        }
                    } else if (placement.startAligned) {
                        if (size.width > 0f) shadowPadPx / size.width else 0f
                    } else {
                        if (size.width > 0f) 1f - shadowPadPx / size.width else 1f
                    }
                    val originY = if (sideBySide || placement.below) {
                        if (size.height > 0f) shadowPadPx / size.height else 0f
                    } else {
                        if (size.height > 0f) 1f - shadowPadPx / size.height else 1f
                    }
                    transformOrigin = TransformOrigin(originX, originY)
                }
                .blurShadow(
                    inset = ShadowPad,
                    blur = 12.dp,
                    offsetY = 3.dp,
                    corner = 14.dp,
                ),
        ) {
            // 内层：圆角不透明底色，宽度按条目内容自适应，最小为屏幕宽的 1/3
            Box(
                modifier = Modifier
                    .padding(ShadowPad)
                    .clip(MenuShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .widthIn(min = screenWidth / 3, max = screenWidth * 0.75f)
                    .width(IntrinsicSize.Max),
            ) {
                // 菜单选项不显示水波特效；内容撑满菜单宽度，分割线可延伸至菜单左右边缘
                CompositionLocalProvider(LocalRippleConfiguration provides null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        content = content,
                    )
                }
            }
        }
    }
}
}

/**
 * 定位：优先锚点正下方并与锚点左对齐；下方放不下且上方更宽裕时翻到上方；
 * 水平方向越界时改为与锚点右对齐。任何情况下菜单都不遮挡锚点按钮。
 */
private class MenuPositionProvider(
    private val padPx: Int,
    private val gapPx: Int,
    private val offsetPx: IntOffset,
    private val placement: MenuPlacement,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        // 水平：视觉左缘对齐锚点左缘（popup 含 pad，需减去）
        var x = anchorBounds.left - padPx + offsetPx.x
        var startAligned = true
        if (x + popupContentSize.width > windowSize.width) {
            // 改为视觉右缘对齐锚点右缘
            x = anchorBounds.right - popupContentSize.width + padPx + offsetPx.x
            startAligned = false
        }
        x = x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))

        // 垂直：视觉顶缘距锚点底缘 gapPx；不足则翻到上方（视觉底缘距锚点顶缘 gapPx）
        val belowY = anchorBounds.bottom + gapPx - padPx + offsetPx.y
        val aboveY = anchorBounds.top - gapPx - popupContentSize.height + padPx + offsetPx.y
        val spaceBelow = windowSize.height - anchorBounds.bottom - gapPx
        val spaceAbove = anchorBounds.top - gapPx
        val visualHeight = popupContentSize.height - padPx * 2
        val below = when {
            visualHeight <= spaceBelow -> true
            visualHeight <= spaceAbove -> false
            else -> spaceBelow >= spaceAbove
        }
        val y = if (below) {
            belowY.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
        } else {
            aboveY.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
        }

        placement.below = below
        placement.startAligned = startAligned
        return IntOffset(x, y)
    }
}

/**
 * 二级菜单定位：贴齐锚点（选项）顶边，在其右侧或左侧展开。
 * 不依赖传入的 windowSize（嵌套弹窗时它是父弹窗尺寸，会导致错位）。
 */
private class SideMenuPositionProvider(
    private val padPx: Int,
    private val gapPx: Int,
    private val openRight: Boolean,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = if (openRight) {
            anchorBounds.right + gapPx - padPx
        } else {
            anchorBounds.left - gapPx - popupContentSize.width + padPx
        }
        return IntOffset(x, anchorBounds.top - padPx)
    }
}

/**
 * 菜单内的二级菜单项：点击后在条目左侧或右侧弹出独立的二级菜单。
 * 一级菜单在左半屏时向右展开（左上角为缩放基准），在右半屏时向左展开（右上角为缩放基准）。
 */
@Composable
fun NyaSubMenu(
    label: String,
    expanded: Boolean,
    enabled: Boolean = true,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val view = LocalView.current
    val probe = remember { mutableStateOf<View?>(null) }
    var anchorSize by remember { mutableStateOf(IntSize.Zero) }
    var anchorScreen by remember { mutableStateOf<Rect?>(null) }
    var openRight by remember { mutableStateOf(true) }

    // 二级菜单的 Popup 放在条目 Box 内部，锚点即为该条目
    Box(modifier = Modifier.onSizeChanged { anchorSize = it }) {
        DropdownMenuItem(
            text = { Text(label) },
            enabled = enabled,
            trailingIcon = {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            },
            onClick = {
                // 通过探测视图取得选项在屏幕上的绝对坐标
                val probeView = probe.value
                val location = IntArray(2).also {
                    if (probeView != null) {
                        probeView.getLocationOnScreen(it)
                    } else {
                        // 兜底：父窗口在屏幕上的位置 + 条目在窗口内的偏移
                        view.getLocationOnScreen(it)
                    }
                }
                val rect = Rect(
                    offset = Offset(location[0].toFloat(), location[1].toFloat()),
                    size = Size(anchorSize.width.toFloat(), anchorSize.height.toFloat()),
                )
                anchorScreen = rect
                openRight = rect.right + screenWidthPx / 3f <= screenWidthPx
                onToggle()
            },
        )

        // 探测视图贴在条目左上角（不影响布局）
        AndroidView(
            factory = { context ->
                View(context).also { probe.value = it }
            },
            modifier = Modifier.size(1.dp),
        )

        // 右侧至少能容纳 1/3 屏宽时向右展开，否则向左
        NyaPopupMenu(
            expanded = expanded,
            onDismissRequest = onToggle,
            sideBySide = true,
            openRight = openRight,
            anchorScreen = anchorScreen,
        ) {
            content()
        }
    }
}

/** 菜单内的分组分割线：细线，与菜单等宽并水平居中。 */
@Composable
fun NyaMenuDivider() {
    HorizontalDivider(
        modifier = Modifier.fillMaxWidth(),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
    )
}

/**
 * 用 BlurMaskFilter 在自身边界内绘制高斯模糊投影：
 * 投影圆角矩形内缩 [inset]，模糊向外扩散到预留区，菜单底色随后覆盖其内侧部分。
 */
private fun Modifier.blurShadow(
    inset: Dp,
    blur: Dp,
    offsetY: Dp,
    corner: Dp,
    color: Color = Color.Black.copy(alpha = 0.32f),
): Modifier = this.drawBehind {
    val insetPx = inset.toPx()
    val offsetYPx = offsetY.toPx()
    val rect = RectF(
        insetPx,
        insetPx + offsetYPx,
        size.width - insetPx,
        size.height - insetPx + offsetYPx,
    )
    if (rect.width() <= 0f || rect.height() <= 0f) return@drawBehind
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toArgb()
        maskFilter = BlurMaskFilter(blur.toPx(), BlurMaskFilter.Blur.NORMAL)
    }
    val cornerPx = corner.toPx()
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.drawRoundRect(rect, cornerPx, cornerPx, paint)
    }
}
