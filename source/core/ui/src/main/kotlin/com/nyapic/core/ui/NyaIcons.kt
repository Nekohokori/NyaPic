package com.nyapic.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * 应用内固定的自定义图标。
 *
 * 图形取自设计提供的 SVG（viewBox 0 0 1024 1024），统一用单色填充，
 * 实际显示颜色由 Icon 的 tint 决定，便于随主题/状态（如激活态）同步变色。
 */
object NyaIcons {

    /** 过滤器（漏斗）图标。 */
    val Filter: ImageVector by lazy {
        ImageVector.Builder(
            name = "Filter",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 1024f,
            viewportHeight = 1024f,
        ).addPath(
            pathData = addPathNodes(
                "M833.088 128a64 64 0 0 1 48.128 106.176l-225.536 257.472a64 64 0 0 0-15.872 42.176v203.008" +
                    "a64 64 0 0 1-26.368 51.712l-127.872 92.992a64 64 0 0 1-101.632-51.776V535.168" +
                    "a64 64 0 0 0-15.616-41.92l-224.64-259.328A64 64 0 0 1 192 128h641.088z" +
                    "m-0.128 64H192l224.64 259.392A128 128 0 0 1 448 535.104v294.592l127.872-92.928V533.76" +
                    "a128 128 0 0 1 31.744-84.352L832.96 192z",
            ),
            fill = SolidColor(Color.Black),
        ).build()
    }

    /** 引用角标（设计稿 SVG，viewBox 0 0 1024 1024）。 */
    val RefBadge: ImageVector by lazy {
        ImageVector.Builder(
            name = "RefBadge",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 1024f,
            viewportHeight = 1024f,
        ).addPath(
            pathData = addPathNodes(
                "M781.312 243.6096l0.512 220.9792 0.3072 210.7392-158.5152-173.056-12.288-13.312" +
                    "s-20.6848 2.56-48.7424 13.312c-43.8272 16.9984-105.472 54.0672-134.9632 133.0176" +
                    "-42.496 135.7824 73.4208 219.136 115.8144 237.2608 0 0-234.1888 10.5472" +
                    "-293.9904-205.824-48.3328-236.544 147.6608-345.8048 195.2768-358.4L300.2368 151.3472" +
                    "h480.9728l0.2048 92.16z",
            ),
            fill = SolidColor(Color.Black),
        ).build()
    }
}
