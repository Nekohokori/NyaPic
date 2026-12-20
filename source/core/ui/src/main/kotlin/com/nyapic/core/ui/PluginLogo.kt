package com.nyapic.core.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.caverock.androidsvg.SVG
import kotlin.math.max
import kotlin.math.roundToInt

/** 解码插件图标：按内嵌 SVG 代码渲染。 */
fun decodePluginLogo(logo: String?): ImageBitmap? {
    val raw = logo?.trim().orEmpty()
    if (raw.isEmpty() || !raw.contains("<svg", ignoreCase = true)) return null
    return decodeSvgLogo(raw)
}

private fun decodeSvgLogo(raw: String): ImageBitmap? = runCatching {
    val cleaned = raw
        .replace(Regex("<\\?xml[^>]*\\?>", RegexOption.IGNORE_CASE), "")
        .replace(Regex("<!DOCTYPE[^>]*>", RegexOption.IGNORE_CASE), "")
        .trim()
    val svg = SVG.getFromString(cleaned)
    var docWidth = svg.documentWidth
    var docHeight = svg.documentHeight
    if (docWidth <= 0f || docHeight <= 0f) {
        val viewBox = parseViewBox(cleaned)
        if (viewBox != null) {
            docWidth = viewBox.first
            docHeight = viewBox.second
        } else {
            docWidth = 1024f
            docHeight = 1024f
        }
    }
    val scale = 256f / max(docWidth, docHeight)
    val width = max(1, (docWidth * scale).roundToInt())
    val height = max(1, (docHeight * scale).roundToInt())
    svg.setDocumentWidth(width.toFloat())
    svg.setDocumentHeight(height.toFloat())
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    svg.renderToCanvas(Canvas(bitmap))
    bitmap.asImageBitmap()
}.getOrNull()

private fun parseViewBox(svg: String): Pair<Float, Float>? {
    val match = Regex(
        "viewBox\\s*=\\s*[\"']\\s*[-0-9.eE]+[,\\s]+[-0-9.eE]+[,\\s]+([-0-9.eE]+)[,\\s]+([-0-9.eE]+)\\s*[\"']",
        RegexOption.IGNORE_CASE,
    ).find(svg) ?: return null
    val width = match.groupValues[1].toFloatOrNull() ?: return null
    val height = match.groupValues[2].toFloatOrNull() ?: return null
    if (width <= 0f || height <= 0f) return null
    return width to height
}

@Composable
fun rememberPluginLogo(logo: String?): ImageBitmap? = remember(logo) { decodePluginLogo(logo) }
