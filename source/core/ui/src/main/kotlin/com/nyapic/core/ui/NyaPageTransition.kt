package com.nyapic.core.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.nyapic.core.ui.theme.chromeSurface

/** 二级页面统一的过渡时长。 */
const val PageTransitionMillis = 400

/** 被覆盖页面保留的亮度比例：越小遮罩越深。 */
const val PageDimAlpha = 0.72f

/**
 * 全应用统一的二级页面过渡：
 * 新页面从右侧滑入，下层页面（含底部栏）向左平移 30% 并叠加压暗遮罩；
 * 返回时反向播放。所有页面共用同一套时长与位移，避免各处各写一份。
 */
object NyaPageTransition {
    /** 被覆盖页面向左平移的比例（3/10 屏）。 */
    private const val CoveredShift = 3
    private const val CoveredShiftBase = 10

    /** 新页面从右侧整屏滑入。 */
    fun enter(): EnterTransition = slideInHorizontally(
        animationSpec = tween(PageTransitionMillis),
        initialOffsetX = { width -> width },
    )

    /** 被覆盖页面向左平移到 30% 处。 */
    fun exit(): ExitTransition = slideOutHorizontally(
        animationSpec = tween(PageTransitionMillis),
        targetOffsetX = { width -> -(width * CoveredShift) / CoveredShiftBase },
    )

    /** 返回时下层页面从左侧 30% 处滑回原位。 */
    fun popEnter(): EnterTransition = slideInHorizontally(
        animationSpec = tween(PageTransitionMillis),
        initialOffsetX = { width -> -(width * CoveredShift) / CoveredShiftBase },
    )

    /** 返回时上层页面向右滑出。 */
    fun popExit(): ExitTransition = slideOutHorizontally(
        animationSpec = tween(PageTransitionMillis),
        targetOffsetX = { width -> width },
    )

    /** 覆盖层叠压暗遮罩的颜色，progress 为 0..1。 */
    fun dimColor(progress: Float): Color =
        Color.Black.copy(alpha = (1f - PageDimAlpha) * progress)
}

/**
 * 没有自身背景的二级页面统一铺上主题页面底色，避免切换时露出黑色空档；
 * dimmed 为 true 时叠加与过渡同步的压暗遮罩。
 */
@Composable
fun PageSurface(dimmed: Boolean = false, content: @Composable () -> Unit) {
    val scrim by animateFloatAsState(
        targetValue = if (dimmed) 1f else 0f,
        animationSpec = tween(PageTransitionMillis),
        label = "pageScrim",
    )
    Box(modifier = Modifier.fillMaxSize().background(chromeSurface())) {
        content()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NyaPageTransition.dimColor(scrim)),
        )
    }
}
