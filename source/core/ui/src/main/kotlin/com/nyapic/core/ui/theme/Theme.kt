package com.nyapic.core.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nyapic.core.model.ThemeMode

/** 当前主题是否为暗色，供纯色界面元素使用。 */
val LocalDarkTheme = staticCompositionLocalOf { false }

/**
 * 相册 Tab / 浏览 Tab 的背景与底部栏颜色：亮色纯白，暗色使用主题 surface。
 * 暗色不能直接用 Color.Black，否则 Material 组件无法从背景色推导出浅色前景，
 * 文字和图标会保持默认深色而看不清。
 */
@Composable
fun chromeSurface(): Color = if (LocalDarkTheme.current) MaterialTheme.colorScheme.surface else Color.White

/** 查看页背景与上下栏颜色：亮色 F8F8F8，暗色取反亮度为 070707。 */
@Composable
fun viewerSurface(): Color = if (LocalDarkTheme.current) Color(0xFF070707) else Color(0xFFF8F8F8)

/** 删除等警告弹窗的背景色：亮色主题下统一为纯白。 */
@Composable
fun warningSurface(): Color = if (LocalDarkTheme.current) MaterialTheme.colorScheme.surface else Color.White

/** 查看页顶栏/底栏上的图标与文字颜色。 */
@Composable
fun viewerContentColor(): Color = if (LocalDarkTheme.current) Color.White else Color(0xFF1B1B1B)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF2F6FED),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = Color(0xFF0B2B66),
    secondary = Color(0xFF55606F),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF17191C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF17191C),
    surfaceVariant = Color(0xFFEDEFF3),
    onSurfaceVariant = Color(0xFF5A6068),
    outline = Color(0xFFC5CAD2),
    error = Color(0xFFD33A2C),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF9CBFFF),
    onPrimary = Color(0xFF0A2A5E),
    primaryContainer = Color(0xFF1E3A66),
    onPrimaryContainer = Color(0xFFD9E6FF),
    secondary = Color(0xFFB3BCC9),
    background = Color(0xFF121317),
    onBackground = Color(0xFFE7E9ED),
    surface = Color(0xFF1A1C21),
    onSurface = Color(0xFFE7E9ED),
    surfaceVariant = Color(0xFF262930),
    onSurfaceVariant = Color(0xFFADB4BE),
    outline = Color(0xFF4A505A),
    error = Color(0xFFFF7A6E),
)

@Composable
fun NyaPicTheme(
    mode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val resolvedDark = when (mode) {
        ThemeMode.System -> systemDark
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val scheme = if (resolvedDark) DarkScheme else LightScheme
    CompositionLocalProvider(LocalDarkTheme provides resolvedDark) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography(),
            shapes = Shapes(
                extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
                small = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                medium = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                large = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
            ),
            content = content,
        )
    }
}

@Composable
fun NyaPicBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        content()
    }
}
