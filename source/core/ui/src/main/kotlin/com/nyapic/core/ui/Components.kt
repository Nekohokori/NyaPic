package com.nyapic.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nyapic.core.data.ThumbnailService
import com.nyapic.core.data.VideoThumbnailService
import com.nyapic.core.data.WebDavUrls
import com.nyapic.core.model.AlbumCard
import com.nyapic.core.model.BrowseItem
import com.nyapic.core.model.MediaItem
import com.nyapic.core.model.NodeKind
import java.io.File
import kotlinx.coroutines.withTimeoutOrNull

private const val LONG_PRESS_MILLIS = 600L

fun Modifier.tapOrLongPress(
    key: Any? = null,
    onTap: () -> Unit,
    onLongPress: () -> Unit = {},
): Modifier = pointerInput(key) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        val releasedWithinThreshold = withTimeoutOrNull(LONG_PRESS_MILLIS) {
            waitForUpOrCancellation() != null
        }
        when (releasedWithinThreshold) {
            null -> onLongPress()
            true -> onTap()
            false -> Unit
        }
    }
}

val TagPalette: List<Long> = listOf(
    0xFFE53935,
    0xFFFB8C00,
    0xFFFDD835,
    0xFF43A047,
    0xFF00ACC1,
    0xFF1E88E5,
    0xFF8E24AA,
    0xFFD81B60,
    0xFF6D4C41,
    0xFF546E7A,
)

fun colorOf(value: Long): Color = Color(value.toInt())

@Composable
fun ScreenTopBar(
    modifier: Modifier = Modifier,
    title: String? = null,
    /** 标题独占剩余宽度并以省略号截断，用于文件名等可能很长的标题，避免挤掉右侧按钮 */
    titleFill: Boolean = false,
    showBack: Boolean = false,
    onBack: () -> Unit = {},
    fillLeft: Boolean = false,
    overlay: Boolean = false,
    overlayForeground: Color = Color.White,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = LocalContentColor.current,
    left: (@Composable RowScope.() -> Unit)? = null,
    center: (@Composable RowScope.() -> Unit)? = null,
    right: (@Composable RowScope.() -> Unit)? = null,
    /** 固定顶部内边距；为 null 时跟随系统状态栏内边距。用于状态栏隐藏时保持栏位不跳动。 */
    topInset: Dp? = null,
) {
    val foreground = if (overlay) overlayForeground else contentColor
    Surface(
        color = if (overlay) Color.Transparent else containerColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (topInset != null) {
                        Modifier.padding(top = topInset)
                    } else {
                        Modifier.statusBarsPadding()
                    },
                )
                .height(54.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "返回",
                        tint = foreground,
                        modifier = Modifier.size(33.6.dp),
                    )
                }
            }
            if (fillLeft && left != null) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    left.invoke(this)
                }
            } else {
                left?.invoke(this)
            }
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = (if (titleFill) Modifier.weight(1f) else Modifier)
                        .padding(horizontal = 8.dp),
                )
            }
            center?.invoke(this)
            if (!fillLeft && !titleFill) {
                Spacer(Modifier.weight(1f))
            }
            right?.invoke(this)
        }
    }
}

@Composable
fun TopBarIcon(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    tint: Color = LocalContentColor.current,
    iconSize: Dp = 24.dp,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** 顶栏黑色渐变是否生效，用于同步状态栏图标的明暗。 */
val LocalTopBarScrimActive = staticCompositionLocalOf<MutableState<Boolean>> {
    mutableStateOf(false)
}

/** 查看页是否处于沉浸模式（黑色背景），用于同步状态栏图标的明暗。 */
val LocalViewerImmersive = staticCompositionLocalOf<MutableState<Boolean>> {
    mutableStateOf(false)
}

/** 沉浸式顶栏的黑色渐变遮罩，高度包含状态栏、顶栏与 Tag 栏。 */
@Composable
fun TopBarScrim(modifier: Modifier = Modifier, visible: Boolean = true) {
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(320),
        label = "topBarScrim",
    )
    Box(
        modifier
            .fillMaxWidth()
            .height(statusBar + 134.dp)
            .alpha(alpha)
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.68f),
                    0.55f to Color.Black.copy(alpha = 0.30f),
                    1f to Color.Transparent,
                )
            )
    )
}

/** 监听网格是否滚动到顶部（首项偏移小于 20 物理像素），用于控制顶栏渐变。 */
@Composable
private fun TrackGridAtTop(
    state: LazyGridState,
    onChange: ((Boolean) -> Unit)?,
) {
    if (onChange == null) return
    val atTop by remember(state) {
        derivedStateOf {
            state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset < 20
        }
    }
    LaunchedEffect(atTop) { onChange(atTop) }
}

/** 扁平文件夹图标：无背景，主体浅蓝、左上标签页深蓝，右缘斜切过渡。 */
@Composable
fun FolderGlyph(modifier: Modifier = Modifier) {
    val body = Color(0xFF68B4FF)
    val flap = Color(0xFF469FFC)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val corner = w * 0.080f
        val bodyTop = h * 0.128f

        // 主体：左上角为方角，与标签页左缘连成一体
        val bodyPath = Path().apply {
            moveTo(0f, bodyTop)
            lineTo(w - corner, bodyTop)
            quadraticTo(w, bodyTop, w, bodyTop + corner)
            lineTo(w, h - corner)
            quadraticTo(w, h, w - corner, h)
            lineTo(corner, h)
            quadraticTo(0f, h, 0f, h - corner)
            close()
        }
        drawPath(bodyPath, body)

        // 标签页：左上圆角，右缘斜向下并入主体上沿
        val flapCorner = minOf(w * 0.080f, bodyTop * 0.45f)
        val flapPath = Path().apply {
            moveTo(0f, bodyTop)
            lineTo(0f, flapCorner)
            quadraticTo(0f, 0f, flapCorner, 0f)
            lineTo(w * 0.355f, 0f)
            quadraticTo(w * 0.455f, h * 0.052f, w * 0.470f, bodyTop)
            close()
        }
        drawPath(flapPath, flap)
    }
}

@Composable
fun TagDot(colors: List<Long>, size: Dp = 8.dp) {
    if (colors.isEmpty()) return
    androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
        if (colors.size == 1) {
            drawCircle(colorOf(colors.first()))
        } else {
            val sweep = 360f / colors.size
            colors.forEachIndexed { index, color ->
                drawArc(
                    color = colorOf(color),
                    startAngle = index * sweep - 90f,
                    sweepAngle = sweep,
                    useCenter = true,
                )
            }
        }
    }
}

/** 引用角标：使用设计稿 SVG，颜色由 tint 决定。 */
@Composable
fun RefArrowBadge(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
) {
    Icon(
        imageVector = NyaIcons.RefBadge,
        contentDescription = null,
        tint = color,
        modifier = modifier.size(size),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThumbnailImage(
    path: String,
    isVideo: Boolean,
    isRef: Boolean,
    missing: Boolean,
    modifier: Modifier = Modifier,
    badgeSize: Dp = 18.dp,
    rounded: Boolean = true,
    size: Long = 0L,
    /** WebDAV 库中，仅当前目录的媒体加载缩略图，子目录媒体（展开模式）不加载以节省流量。 */
    inCurrentFolder: Boolean = true,
) {
    val libraryRoot = LocalLibraryRoot.current
    // 引用节点的 real_path 是完整 http(s) 地址时也要走网络加载（本地库里的 WebDAV 引用）
    val useWebDavLoad = WebDavUrls.needsRemoteLoad(path, libraryRoot)
    // WebDAV 过大文件、视频、以及非当前目录的媒体不在列表中自动加载缩略图，避免网络占用爆炸
    val skipWebDavLoad = useWebDavLoad && (isVideo || size > 10L * 1024 * 1024 || !inCurrentFolder)
    var thumbPath by remember(path, isVideo) {
        mutableStateOf(
            if (isVideo) VideoThumbnailService.cached(path) else ThumbnailService.cached(path),
        )
    }
    var useOriginal by remember(path) { mutableStateOf(false) }
    LaunchedEffect(path, isVideo, libraryRoot) {
        if (useWebDavLoad) return@LaunchedEffect
        if (isVideo) {
            // 视频统一由后台服务解码关键帧；生成失败时保持占位，不再让 Coil 去解码整个视频
            thumbPath = VideoThumbnailService.resolve(path, libraryRoot)
        } else if (thumbPath == null) {
            val generated = ThumbnailService.resolve(path, libraryRoot)
            if (generated != null) {
                thumbPath = generated
            } else {
                // 生成失败时回退到原文件，避免缩略图位置一直空白
                useOriginal = true
            }
        }
    }
    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clip(if (rounded) RoundedCornerShape(2.dp) else RectangleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (missing) {
            Icon(
                Icons.Filled.BrokenImage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        } else if (useWebDavLoad) {
            if (!skipWebDavLoad) {
                AsyncImage(
                    model = WebDavUrls.withAuth(path, libraryRoot),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (isVideo) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(26.dp)
                        .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            val model = when {
                thumbPath != null -> thumbPath
                // 视频缩略图未生成时保持占位：直接交给 Coil 解码视频既慢又容易失败
                isVideo -> null
                useOriginal || !ThumbnailService.canGenerate(path) -> path
                else -> null
            }
            if (model != null) {
                AsyncImage(
                    model = File(model),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (isVideo) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(26.dp)
                        .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        if (isRef) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .size(badgeSize),
                contentAlignment = Alignment.Center,
            ) {
                RefArrowBadge(
                    color = if (missing) Color(0xFFE74C3C) else Color(0xFF3D82F0),
                    size = 14.dp,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaGrid(
    items: List<MediaItem>,
    modifier: Modifier = Modifier,
    showNames: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    /** 编辑模式：未选中的条目右上角显示空的线性方框。 */
    editing: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    header: (LazyGridScope.() -> Unit)? = null,
    /** 分组展示：每组的标题与条目；非空时忽略 [items] 的平铺顺序，按组渲染。 */
    groups: List<Pair<String, List<MediaItem>>>? = null,
    /** 变化时触发条目逐行出现动画（与 BrowseGrid 的目录切换动画一致）。 */
    revealKey: Any? = null,
    /** 是否播放入场动画。 */
    animateReveal: Boolean = false,
    /** 回收站引用目录：用灰底文件夹图标代替缩略图。 */
    refFolderIds: Set<Long> = emptySet(),
    refFolderLabel: String = "引用目录",
    onClick: (MediaItem) -> Unit,
    onLongClick: (MediaItem) -> Unit = {},
    onNearEnd: () -> Unit = {},
    onAtTopChange: ((Boolean) -> Unit)? = null,
) {
    val gridState = rememberLazyGridState()
    // 媒体墙间隙为 2 物理像素
    val mediaGap = with(LocalDensity.current) { 2.toDp() }
    TrackGridAtTop(gridState, onAtTopChange)
    val shouldLoadMore by androidx.compose.runtime.remember(items.size) {
        androidx.compose.runtime.derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            items.isNotEmpty() && last >= items.size - 16
        }
    }
    androidx.compose.runtime.LaunchedEffect(shouldLoadMore, items.size) {
        if (shouldLoadMore) onNearEnd()
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(mediaGap),
        verticalArrangement = Arrangement.spacedBy(if (showNames) 6.dp else mediaGap),
    ) {
        header?.invoke(this)
        if (groups == null) {
            itemsIndexed(
                items,
                key = { _, item -> item.nodeId },
                contentType = { _, item -> item.mediaType },
            ) { index, item ->
                MediaGridCell(
                    item = item,
                    selected = item.nodeId in selectedIds,
                    editing = editing,
                    showNames = showNames,
                    revealKey = revealKey,
                    animateReveal = animateReveal,
                    index = index,
                    refFolderIds = refFolderIds,
                    refFolderLabel = refFolderLabel,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
            }
        } else {
            groups.forEachIndexed { groupIndex, (label, groupItems) ->
                item(
                    key = "group:$label",
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    Text(
                        text = label,
                        fontSize = 20.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(
                            start = 6.dp,
                            top = if (groupIndex == 0) 10.dp else 36.dp,
                            bottom = 6.dp,
                        ),
                    )
                }
                itemsIndexed(
                    groupItems,
                    key = { _, item -> item.nodeId },
                    contentType = { _, item -> item.mediaType },
                ) { index, item ->
                    MediaGridCell(
                        item = item,
                        selected = item.nodeId in selectedIds,
                        editing = editing,
                        showNames = showNames,
                        revealKey = revealKey,
                        animateReveal = animateReveal,
                        index = index,
                        refFolderIds = refFolderIds,
                        refFolderLabel = refFolderLabel,
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaGridCell(
    item: MediaItem,
    selected: Boolean,
    editing: Boolean,
    showNames: Boolean,
    revealKey: Any?,
    animateReveal: Boolean,
    index: Int,
    refFolderIds: Set<Long> = emptySet(),
    refFolderLabel: String = "引用目录",
    onClick: (MediaItem) -> Unit,
    onLongClick: (MediaItem) -> Unit,
) {
    // 与 BrowseGrid 一致的自上而下入场动画
    val reveal = remember(item.nodeId, revealKey) {
        Animatable(if (animateReveal) 0f else 1f)
    }
    LaunchedEffect(revealKey) {
        if (animateReveal) {
            reveal.snapTo(0f)
            reveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 250,
                    delayMillis = minOf(index, 12) * 12,
                    easing = FastOutSlowInEasing,
                ),
            )
        }
    }
    Column(
        modifier = Modifier.graphicsLayer {
            alpha = reveal.value
            translationY = -(1f - reveal.value) * 18.dp.toPx()
        },
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            val tapModifier = Modifier
                .fillMaxSize()
                .tapOrLongPress(
                    key = item.nodeId,
                    onTap = { onClick(item) },
                    onLongPress = { onLongClick(item) },
                )
            if (item.nodeId in refFolderIds) {
                RefFolderTile(label = refFolderLabel, modifier = tapModifier)
            } else {
                ThumbnailImage(
                    path = item.physicalPath,
                    isVideo = item.mediaType == com.nyapic.core.model.MediaType.Video,
                    isRef = item.isRef,
                    missing = item.missing,
                    size = item.size,
                    rounded = false,
                    modifier = tapModifier,
                )
            }
            if (selected) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xFFDDE5F0).copy(alpha = 0.55f))
                )
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(18.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                        .padding(3.dp),
                )
            } else if (editing) {
                // 编辑模式下未选中的条目：右上角空心的线性方框
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(18.dp)
                        .background(Color.Black.copy(alpha = 0.18f), RoundedCornerShape(4.dp))
                        .border(1.5.dp, Color.White, RoundedCornerShape(4.dp)),
                )
            }
            if (item.tagColors.isNotEmpty()) {
                // 左上角标签胶囊：左侧颜色圆点 + 右侧标签数量
                // 固定较矮的高度并去掉字体内边距，避免文字行高把胶囊撑成圆形
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(3.dp)
                        .height(11.dp)
                        .background(
                            Color.Black.copy(alpha = 0.45f),
                            RoundedCornerShape(50),
                        )
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TagDot(item.tagColors, 5.dp)
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = item.tagColors.size.toString(),
                        style = TextStyle(
                            fontSize = 8.sp,
                            lineHeight = 8.sp,
                            color = Color.White,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                }
            }
        }
        if (showNames) {
            Text(
                text = item.name,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun RefFolderTile(
    label: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Filled.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // 与 ThumbnailImage / BrowseGrid 引用条目一致：右下角箭头角标
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(3.dp)
                .size(18.dp),
            contentAlignment = Alignment.Center,
        ) {
            RefArrowBadge(color = Color(0xFF3D82F0), size = 14.dp)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowseGrid(
    items: List<BrowseItem>,
    modifier: Modifier = Modifier,
    showNames: Boolean = true,
    selectedIds: Set<Long> = emptySet(),
    /** 编辑模式：未选中的条目右上角显示空的线性方框。 */
    editing: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    /** 当前目录 ID；WebDAV 库中仅该目录的直接媒体加载缩略图。 */
    currentFolderId: Long? = null,
    /** 目录切换时变化，用于触发条目逐行出现的动画。 */
    revealKey: Any? = null,
    /** 是否播放入场动画；仅在目录确实切换时为 true。 */
    animateReveal: Boolean = false,
    onClick: (BrowseItem) -> Unit,
    onLongClick: (BrowseItem) -> Unit = {},
    onNearEnd: () -> Unit = {},
    onAtTopChange: ((Boolean) -> Unit)? = null,
) {
    val gridState = rememberLazyGridState()
    TrackGridAtTop(gridState, onAtTopChange)
    val shouldLoadMore by androidx.compose.runtime.remember(items.size) {
        androidx.compose.runtime.derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            items.isNotEmpty() && last >= items.size - 16
        }
    }
    androidx.compose.runtime.LaunchedEffect(shouldLoadMore, items.size) {
        if (shouldLoadMore) onNearEnd()
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(items, key = { _, item -> item.nodeId }) { index, item ->
            val selected = item.nodeId in selectedIds
            val isFolder = item.kind.isFolder
            val showLabel = isFolder || showNames
            // 只有目录切换时，条目才自上而下依次滑入
            val reveal = remember(item.nodeId, revealKey) {
                Animatable(if (animateReveal) 0f else 1f)
            }
            LaunchedEffect(revealKey) {
                if (animateReveal) {
                    reveal.snapTo(0f)
                    reveal.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = 250,
                            delayMillis = minOf(index, 12) * 12,
                            easing = FastOutSlowInEasing,
                        ),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = reveal.value
                        translationY = -(1f - reveal.value) * 18.dp.toPx()
                    }
                    .tapOrLongPress(
                        key = item.nodeId,
                        onTap = { onClick(item) },
                        onLongPress = { onLongClick(item) },
                    ),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isFolder) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.64f)
                                .aspectRatio(1.194f),
                        ) {
                            FolderGlyph(modifier = Modifier.fillMaxSize())
                        }
                        // 与文件缩略图一致：角标固定在整个条目区域的右下角，
                        // 而不是跟着文件夹图标内部的右下角。
                        if (item.isRef) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(3.dp)
                                    .size(18.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                RefArrowBadge(
                                    color = if (item.missing) {
                                        Color(0xFFE74C3C)
                                    } else {
                                        Color(0xFF3D82F0)
                                    },
                                    size = 14.dp,
                                )
                            }
                        }
                    } else {
                        ThumbnailImage(
                            path = item.physicalPath,
                            isVideo = item.mediaType == com.nyapic.core.model.MediaType.Video,
                            isRef = item.isRef,
                            missing = item.missing,
                            size = item.size,
                            inCurrentFolder = item.parentId == currentFolderId,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (selected) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color(0xFFDDE5F0).copy(alpha = 0.55f))
                        )
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(18.dp)
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                                .padding(3.dp),
                        )
                    } else if (editing) {
                        // 编辑模式下未选中的条目：右上角空心的线性方框
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(18.dp)
                                .background(
                                    Color.Black.copy(alpha = 0.18f),
                                    RoundedCornerShape(4.dp),
                                )
                                .border(1.5.dp, Color.White, RoundedCornerShape(4.dp)),
                        )
                    }
                }
                if (showLabel) {
                    if (isFolder) {
                        Text(
                            text = item.name,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 1.dp),
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (item.tagColors.isNotEmpty()) {
                                TagDot(item.tagColors, 6.dp)
                                Spacer(Modifier.width(3.dp))
                            }
                            Text(
                                text = item.name,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumCardsGrid(
    albums: List<AlbumCard>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    onClick: (AlbumCard) -> Unit,
    onAtTopChange: ((Boolean) -> Unit)? = null,
) {
    val gridState = rememberLazyGridState()
    TrackGridAtTop(gridState, onAtTopChange)
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(albums, key = { it.nodeId }) { album ->
            Column(
                modifier = Modifier.tapOrLongPress(
                    key = album.nodeId,
                    onTap = { onClick(album) },
                ),
            ) {
                Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
                    if (album.coverPath.isNotEmpty()) {
                        ThumbnailImage(
                            path = album.coverPath,
                            isVideo = album.coverMediaType == com.nyapic.core.model.MediaType.Video,
                            isRef = album.isRef,
                            missing = album.coverMissing,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    RoundedCornerShape(4.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = album.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${album.count} 项",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(46.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * 加载失败占位：展示错误原因，可选提供重试入口。用于 Pager 加载出错时替代永久“加载中…”。
 */
@Composable
fun ErrorState(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.BrokenImage,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(46.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text("加载失败", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (message.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                message,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 32.dp),
            )
        }
        if (onRetry != null) {
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onRetry) { Text("重试") }
        }
    }
}

@Composable
fun GridHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 8.dp),
    )
}

val GridSpanAll: (LazyGridScope.() -> Unit) = {
    item(span = { GridItemSpan(maxLineSpan) }) {
        Spacer(Modifier.height(0.dp))
    }
}
