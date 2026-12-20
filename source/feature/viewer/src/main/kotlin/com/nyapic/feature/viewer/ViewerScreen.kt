package com.nyapic.feature.viewer

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.AlertDialog
import com.nyapic.core.ui.DeleteConfirmDialog
import com.nyapic.core.ui.NameInputDialog
import com.nyapic.core.ui.deletePurgeDialogSpec
import com.nyapic.core.ui.deleteSingleDialogSpec
import com.nyapic.core.ui.NyaMenuDivider
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import com.nyapic.core.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import androidx.compose.ui.graphics.painter.Painter
import com.nyapic.core.data.VideoThumbnailService
import com.nyapic.core.data.WebDavUrls
import com.nyapic.core.model.MediaDetail
import com.nyapic.core.model.MediaItem
import com.nyapic.core.model.MediaType
import com.nyapic.core.model.Page
import com.nyapic.core.model.TagInfo
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.model.TrashEntry
import com.nyapic.core.model.itemId
import com.nyapic.core.model.toMediaItem
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.NyaPopupMenu
import com.nyapic.core.ui.NyaTagSheet
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.ShareCacheRunner
import com.nyapic.core.ui.TagPalette
import com.nyapic.core.ui.TransferProgressSheet
import com.nyapic.core.ui.TopBarIcon
import com.nyapic.core.ui.LocalViewerImmersive
import com.nyapic.core.ui.ViewerQuery
import com.nyapic.core.ui.ViewerSource
import com.nyapic.core.ui.orderedMediaItems
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.viewerContentColor
import com.nyapic.core.ui.theme.viewerSurface
import com.nyapic.core.ui.theme.warningSurface
import com.nyapic.core.ui.colorOf
import com.nyapic.core.ui.formatBytes
import com.nyapic.core.ui.formatDate
import com.nyapic.core.ui.formatDuration
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    nodeId: Long,
    query: ViewerQuery,
    closing: Boolean = false,
    onBack: () -> Unit,
    onTagsChanged: () -> Unit = {},
    // 复制到/剪切到与添加到复用浏览页的选择器，由调用方在查看页覆盖层之上展示
    onOpenTransferPicker: (cut: Boolean, nodeId: Long) -> Unit = { _, _ -> },
    onOpenAddToAlbum: (nodeIds: List<Long>) -> Unit = {},
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val settings = LocalSettings.current
    // 系统相册查看页的节点属于全机索引库，详情/标签/重命名需走 system.* 接口
    val viewerSource = query.source
    val systemScope = viewerSource is ViewerSource.SystemFolderDirect ||
        (viewerSource is ViewerSource.Filter && viewerSource.systemScope)
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    // 删除需要在显示页关闭后继续执行，因此使用不随组合销毁而取消的作用域
    val deleteScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    val context = LocalContext.current

    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var initialPage by remember { mutableStateOf(0) }
    var loaded by remember { mutableStateOf(false) }
    var pagerEnabled by remember { mutableStateOf(true) }
    var showDetails by remember { mutableStateOf(false) }
    var showTagEdit by remember { mutableStateOf(false) }
    var tagList by remember { mutableStateOf<List<TagInfo>>(emptyList()) }
    var tagInitial by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showRename by remember { mutableStateOf(false) }
    var renameValue by remember { mutableStateOf("") }
    // 回收站条目：nodeId 使用 TrashEntry.itemId，操作时反查原始条目
    var trashEntries by remember { mutableStateOf<Map<Long, TrashEntry>>(emptyMap()) }
    var showPurgeConfirm by remember { mutableStateOf(false) }

    fun notify(message: String) {
        scope.launch { snackbar?.showSnackbar(message) }
    }

    LaunchedEffect(root, nodeId, query) {
        // 每次请求变化都从干净状态重新加载，避免残留上一次的媒体列表与页码
        items = emptyList()
        initialPage = 0
        loaded = false
        if (root.isBlank()) {
            loaded = true
            return@LaunchedEffect
        }
        val sort = query.sort
        val groupBy = query.groupBy

        // 按发起网格的数据来源分派到对应的 RPC，保证与网格完全一致的范围、筛选与排序
        suspend fun fetch(offset: Int) = when (val source = query.source) {
            ViewerSource.Global -> repository.allMedia(root, sort, offset, 200)
            is ViewerSource.FolderDirect -> repository.directMedia(
                root,
                source.parentId,
                sort,
                offset,
                200,
                excludeRefs = source.excludeRefs,
            )
            is ViewerSource.FolderRecursive -> repository.media(root, source.scopeId, sort, offset, 200)
            is ViewerSource.SystemFolderDirect -> repository.systemDirectMedia(
                root,
                source.parentId,
                sort,
                offset,
                200,
            )
            is ViewerSource.Album -> repository.albumMedia(root, source.albumId, sort, offset, 200)
            ViewerSource.Trash -> {
                val all = repository.trashList(root)
                trashEntries = all.associateBy { it.itemId }
                val media = all.map { it.toMediaItem(root) }
                Page(
                    items = media.drop(offset).take(200),
                    total = media.size.toLong(),
                    offset = offset.toLong(),
                    limit = 200,
                    hasMore = offset + 200 < media.size,
                )
            }
            is ViewerSource.Search -> repository.search(root, source.scopeId, source.text, sort, offset, 200)
            is ViewerSource.Filter -> {
                val systemScopeId = source.scopeId
                if (source.systemScope && systemScopeId != null) {
                    repository.systemTaggedMedia(
                        root = root,
                        scopeId = systemScopeId,
                        tagIds = source.tagIds,
                        matchAll = source.matchAll,
                        sort = sort,
                        offset = offset,
                        limit = 200,
                        months = source.months,
                        extensions = source.types,
                    )
                } else {
                    repository.taggedMedia(
                        root = root,
                        scopeId = source.scopeId,
                        tagIds = source.tagIds,
                        matchAll = source.matchAll,
                        sort = sort,
                        offset = offset,
                        limit = 200,
                        albumId = source.albumId,
                        inAnyAlbum = source.inAnyAlbum,
                        months = source.months,
                        extensions = source.types,
                        directOnly = source.directOnly,
                    )
                }
            }
        }

        try {
            val raw = mutableListOf<MediaItem>()
            var offset = 0
            var found = -1
            while (true) {
                val page = fetch(offset)
                if (page.items.isEmpty()) break
                raw += page.items
                // 与网格一致：按分组依据重排（不分组时直接返回当前列表的副本）
                val display = orderedMediaItems(raw, groupBy)
                if (found < 0) {
                    val idx = display.indexOfFirst { it.nodeId == nodeId }
                    if (idx >= 0) {
                        found = idx
                        initialPage = idx
                        items = display
                        loaded = true
                    }
                } else {
                    items = display
                }
                // 定位到当前项后仍继续加载后续页，保证 filmstrip 可以向前/向后任意滑动
                if (!page.hasMore) break
                offset += page.items.size
            }
            // 理论上不会走到这里：若始终未定位到当前项，用最终列表兜底，避免停在加载态
            if (found < 0) items = orderedMediaItems(raw, groupBy)
        } catch (cancel: CancellationException) {
            // 离开显示页导致的取消不是错误，不能当作加载失败提示
            throw cancel
        } catch (failure: Exception) {
            notify(failure.message ?: "加载失败")
        } finally {
            loaded = true
        }
    }

    val pagerState = key(loaded, nodeId) {
        rememberPagerState(
            initialPage = initialPage.coerceIn(0, maxOf(0, items.lastIndex)),
        ) { items.size }
    }
    val current = items.getOrNull(pagerState.currentPage)
    val currentIsVideo = current?.mediaType == MediaType.Video
    var immersive by remember { mutableStateOf(false) }
    var filmstrip by remember { mutableStateOf(false) }
    var playerControls by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState.currentPage) {
        pagerEnabled = true
        // 播放器控件属于当前媒体，切换页面后自动退出
        playerControls = false
        // 切入视频页时恢复上下栏，避免一进入就变成黑底
        if (items.getOrNull(pagerState.currentPage)?.mediaType == MediaType.Video) {
            immersive = false
        }
    }
    // 用户是否正在主动拖拽 Pager：用于区分"纯平移动画"（惯性/吸附）与用户拖拽
    var pagerUserDragging by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> pagerUserDragging = true
                is DragInteraction.Stop, is DragInteraction.Cancel -> pagerUserDragging = false
            }
        }
    }
    // 平移动画进行中且非用户拖拽时，屏蔽媒体区触摸，避免动画被打断
    val settleBlocking = pagerState.isScrollInProgress && !pagerUserDragging
    // 接管翻页动画的手动拖拽进行中（接管期间覆盖层需保持显示）
    var takeoverActive by remember { mutableStateOf(false) }
    // 各页面缩放容器的手势句柄：平移动画期间的双指捏拉转发给目标页
    val zoomGestureHandles = remember { mutableStateMapOf<String, ZoomableGestureHandle>() }
    // Filmstrip 惯性衰减：指数衰减 + 较低摩擦系数，滑行距离更长、减速更柔和
    val filmstripDecay = remember { exponentialDecay<Float>(frictionMultiplier = 0.5f) }
    val defaultDecay = rememberSplineBasedDecay<Float>()
    // 视频页也可通过点按/双指缩放进入沉浸黑底
    val effectiveImmersive = immersive
    val effectivePlayerControls = playerControls && currentIsVideo
    // 沉浸 / Filmstrip / 播放器控件模式都会隐藏上下栏并改用黑色背景
    val chromeHidden = effectiveImmersive || filmstrip || effectivePlayerControls
    // Filmstrip 的左右留白与页间距做动画：相邻媒体从两侧平移进入/离开
    val filmstripEdge by animateDpAsState(
        targetValue = if (filmstrip) 40.dp else 0.dp,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "filmstripEdge",
    )
    val filmstripGap by animateDpAsState(
        targetValue = if (filmstrip) 12.dp else 0.dp,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "filmstripGap",
    )
    LaunchedEffect(filmstrip) {
        if (filmstrip) playerControls = false
    }
    // 首次显示时让顶栏/底栏执行入场动画（顶栏向下、底栏向上）
    var chromeReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { chromeReady = true }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    // 关闭动画一开始就恢复系统状态栏：一级页面的状态栏内边距在覆盖层还完全遮住时归位，
    // 避免返回一级页面后才恢复造成的高短暂错位
    val hideSystemBars = chromeHidden && !closing
    // 播放器控件模式会隐藏状态栏；预存高度，避免左上角返回键随状态栏消失而瞬移
    val statusBarInsets = WindowInsets.statusBars
    var fixedStatusBarInset by remember { mutableStateOf(24.dp) }
    val density = LocalDensity.current
    LaunchedEffect(statusBarInsets, density) {
        val top = with(density) { statusBarInsets.getTop(this).toDp() }
        // 状态栏隐藏时读到的内边距为 0，保留上一次可见时的高度
        if (top > 0.dp) fixedStatusBarInset = top
    }
    val viewerImmersiveState = LocalViewerImmersive.current
    SideEffect { viewerImmersiveState.value = hideSystemBars }
    DisposableEffect(Unit) {
        onDispose { viewerImmersiveState.value = false }
    }
    val animatedBackground by animateColorAsState(
        targetValue = if (chromeHidden) Color.Black else viewerSurface(),
        animationSpec = tween(176),
        label = "viewerBackground",
    )
    // 视频页始终使用显示页原本的背景色，避免切入视频时出现黑底过渡或首帧黑闪
    val background = if (currentIsVideo && !chromeHidden) viewerSurface() else animatedBackground
    // 沉浸 / Filmstrip / 播放器控件模式下隐藏系统状态栏，退出时恢复
    val view = LocalView.current
    DisposableEffect(hideSystemBars) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null) {
            if (hideSystemBars) {
                controller.hide(WindowInsetsCompat.Type.statusBars())
            } else {
                controller.show(WindowInsetsCompat.Type.statusBars())
            }
        }
        onDispose {
            if (hideSystemBars) controller?.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    fun shareMedia(target: MediaItem) {
        // 本地库 WebDAV 引用内、或 WebDAV 库的远端条目：先缓存到本地（带进度抽屉）再分享
        ShareCacheRunner.startMedia(context, repository, root, listOf(target), ::notify)
    }

    fun openTagEditor(target: MediaItem) {
        scope.launch {
            tagList = runCatching {
                if (systemScope) repository.systemTags(root) else repository.tags(root)
            }.getOrDefault(emptyList())
            tagInitial = runCatching {
                if (systemScope) {
                    repository.systemTagsForNode(root, target.nodeId)
                } else {
                    repository.tagsForNode(root, target.nodeId)
                }.map { it.id }.toSet()
            }.getOrDefault(emptySet())
            showTagEdit = true
        }
    }

    fun copyPath(target: MediaItem) {
        // 本地库复制绝对路径；WebDAV 库拼出可直接访问的 URL
        val text = when {
            target.physicalPath.startsWith("/") -> target.physicalPath
            target.physicalPath.startsWith("http") -> target.physicalPath
            else -> {
                val cfg = WebDavUrls.config(root)
                if (cfg != null) {
                    "${cfg.baseUrl.trimEnd('/')}/${WebDavUrls.encodePath(target.physicalPath)}"
                } else {
                    File(root, target.physicalPath).absolutePath
                }
            }
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("path", text))
        notify("路径已复制")
    }

    // 手动接管拖拽结束后的吸附：以接管时即将翻到的目标页为锚点，
    // 无速度松手始终完成翻向锚点页；带速度松手按方向/模式跨越
    fun settleAfterTakeover(velocity: Float, anchor: Int) {
        val maxPage = items.lastIndex
        if (maxPage <= 0) return
        scope.launch {
            val fractional = pagerState.currentPage + pagerState.currentPageOffsetFraction
            val threshold = 400f
            val target = when {
                velocity < -threshold ->
                    if (fractional <= anchor) anchor
                    else anchor + if (filmstrip) ((-velocity) / 2000f).toInt().coerceIn(1, 8) else 1
                velocity > threshold ->
                    if (fractional >= anchor) anchor
                    else anchor - if (filmstrip) (velocity / 2000f).toInt().coerceIn(1, 8) else 1
                else ->
                    if (abs(fractional - anchor) <= 0.5f) anchor else fractional.roundToInt()
            }.coerceIn(0, maxPage)
            pagerState.animateScrollToPage(
                target,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(background)) {
        // 媒体入场：仅淡入，不做纵向位移。
        // 之前媒体从上方滑入（translationY）并被外层 clipToBounds 裁剪，打开瞬间填满屏高的图片
        // 顶部会被裁掉一截、随动画下移逐渐露出，可见高度从「屏高−位移」长到「屏高」，
        // 看起来就像图片高度被异常拉伸。改为纯 alpha 淡入后，图片自始至终是完整高度。
        var mediaEntered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { mediaEntered = true }
        val mediaOffset by animateFloatAsState(
            targetValue = if (mediaEntered && !closing) 0f else 1f,
            animationSpec = tween(durationMillis = 256, easing = FastOutSlowInEasing),
            label = "viewerMediaEnter",
        )
        // 媒体始终占满全屏，切换沉浸模式时位置保持不变
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .graphicsLayer {
                    alpha = 1f - mediaOffset * 0.6f
                },
        ) {
            when {
                !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("无法打开此媒体", color = MaterialTheme.colorScheme.onSurface)
                }
                else -> HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = (pagerEnabled || filmstrip) && !closing && !effectivePlayerControls,
                    contentPadding = PaddingValues(horizontal = filmstripEdge),
                    pageSpacing = filmstripGap,
                    // Filmstrip 下不限制单次跨越的媒体数量，保留完整惯性；几乎停下时再柔和地吸附
                    flingBehavior = PagerDefaults.flingBehavior(
                        state = pagerState,
                        pagerSnapDistance = PagerSnapDistance.atMost(if (filmstrip) Int.MAX_VALUE else 1),
                        decayAnimationSpec = if (filmstrip) filmstripDecay else defaultDecay,
                        snapAnimationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessLow,
                        ),
                    ),
                    modifier = Modifier
                        .fillMaxSize()
                        .filmstripExitGestures(
                            enabled = filmstrip,
                            isScrolling = { pagerState.isScrollInProgress },
                            onExit = { filmstrip = false },
                        ),
                ) { index ->
                    val item = items[index]
                    val active = index == pagerState.settledPage
                    val interactive = !closing && !filmstrip
                    val trashEntry = trashEntries[item.nodeId]
                    val isRefFolderEntry = trashEntry != null && trashEntry.isRef &&
                        (trashEntry.kind == 1 || trashEntry.kind == 3)
                    if (isRefFolderEntry) {
                        RefFolderViewerPlaceholder()
                    } else if (item.missing && item.isRef) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "此引用未就绪",
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    } else if (item.mediaType == MediaType.Video) {
                        VideoPlayerPage(
                            path = item.physicalPath,
                            active = active,
                            controlsVisible = active && effectivePlayerControls && !filmstrip,
                            interactive = interactive,
                            onEnterFilmstrip = {
                                if (!filmstrip) {
                                    immersive = false
                                    filmstrip = true
                                }
                            },
                            onZoomChange = { zoomed ->
                                if (active) pagerEnabled = !zoomed
                            },
                            onTap = { immersive = !immersive },
                            onInteract = { immersive = true },
                            onGestureHandle = { handle ->
                                if (handle == null) {
                                    zoomGestureHandles.remove(item.physicalPath)
                                } else {
                                    zoomGestureHandles[item.physicalPath] = handle
                                }
                            },
                        )
                    } else {
                        ZoomableFrame(
                            key = item.physicalPath,
                            interactive = interactive,
                            onEnterFilmstrip = {
                                if (!filmstrip) {
                                    immersive = false
                                    filmstrip = true
                                }
                            },
                            onZoomChange = { zoomed ->
                                if (active) pagerEnabled = !zoomed
                            },
                            onTap = { immersive = !immersive },
                            onInteract = { immersive = true },
                            onGestureHandle = { handle ->
                                if (handle == null) {
                                    zoomGestureHandles.remove(item.physicalPath)
                                } else {
                                    zoomGestureHandles[item.physicalPath] = handle
                                }
                            },
                            content = { s, o -> ImageContent(item.physicalPath, s, o) },
                        )
                    }
                }
            }
        }

        // 翻页平移动画（惯性/吸附）进行中盖住媒体区：
        // 点击/按住不会再打断平移；水平拖动接管翻页可继续切换媒体；
        // 双指捏拉转发给将要切换到的目标页缩放。顶栏/底栏在覆盖层之上，保持可点击。
        if (settleBlocking || takeoverActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        val slop = viewConfiguration.touchSlop
                        val tapTimeout = viewConfiguration.longPressTimeoutMillis
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var dragged = false
                            var multiTouch = false
                            var dragStarted = false
                            var pinchStarted = false
                            var pinchHandle: ZoomableGestureHandle? = null
                            var lastUptime = down.uptimeMillis
                            var prevPos = down.position
                            var takeoverAnchor = 0
                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(down.uptimeMillis, down.position)
                            while (true) {
                                val event = awaitPointerEvent()
                                lastUptime = event.changes.maxOf { it.uptimeMillis }
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount > 1) multiTouch = true
                                if (multiTouch && !dragStarted) {
                                    // 双指捏拉：转发给将要切换到的目标页的缩放容器
                                    if (!pinchStarted) {
                                        pinchStarted = true
                                        val targetPath = items
                                            .getOrNull(pagerState.targetPage)
                                            ?.physicalPath
                                        pinchHandle = targetPath?.let { zoomGestureHandles[it] }
                                        pinchHandle?.onGestureStart?.invoke()
                                    }
                                    if (pressedCount >= 2) {
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        if (zoom != 1f || pan != Offset.Zero) {
                                            pinchHandle?.onTransform?.invoke(zoom, pan)
                                        }
                                    }
                                } else if (!pinchStarted) {
                                    val change = event.changes.first()
                                    velocityTracker.addPosition(
                                        change.uptimeMillis, change.position,
                                    )
                                    val total = change.position - down.position
                                    if (!dragStarted && total.getDistance() > slop) {
                                        if (abs(total.x) > abs(total.y)) {
                                            // 水平拖动：接管翻页，取消吸附动画后手动驱动；
                                            // 以即将翻到的目标页作为本次接管的锚点
                                            dragStarted = true
                                            takeoverActive = true
                                            takeoverAnchor = pagerState.targetPage
                                            scope.launch {
                                                pagerState.scroll(MutatePriority.UserInput) {}
                                            }
                                        } else {
                                            dragged = true
                                        }
                                    }
                                    if (dragStarted) {
                                        val dx = change.position.x - prevPos.x
                                        if (dx != 0f) pagerState.dispatchRawDelta(-dx)
                                    }
                                    prevPos = change.position
                                }
                                if (event.changes.all { !it.pressed }) break
                            }
                            if (pinchStarted) pinchHandle?.onGestureEnd?.invoke()
                            if (dragStarted) {
                                val velocity = velocityTracker.calculateVelocity().x
                                takeoverActive = false
                                settleAfterTakeover(velocity, takeoverAnchor)
                            } else if (!dragged && !multiTouch &&
                                lastUptime - down.uptimeMillis < tapTimeout
                            ) {
                                if (!filmstrip) immersive = !immersive
                            }
                        }
                    },
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        ) {
            AnimatedVisibility(
                visible = chromeReady && !chromeHidden && !closing,
                enter = fadeIn(tween(144)) + slideInVertically(tween(176)) { -it },
                exit = fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it },
            ) {
                ScreenTopBar(
                    showBack = true,
                    onBack = onBack,
                    title = current?.name,
                    titleFill = true,
                    containerColor = viewerSurface().copy(alpha = 0.85f),
                    contentColor = viewerContentColor(),
                    right = {
                        if (current != null) {
                            if (current.mediaType == MediaType.Video) {
                                TopBarIcon(Icons.Outlined.SmartDisplay, "播放器控件") {
                                    immersive = false
                                    playerControls = true
                                }
                            }
                            TopBarIcon(Icons.Outlined.Info, "详情") { showDetails = true }
                        }
                    },
                )
            }
        }

        // 播放器控件模式：仅保留左上角返回，用于退出控件模式（不退出显示页）
        if (effectivePlayerControls) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            ) {
                ScreenTopBar(
                    showBack = true,
                    onBack = { playerControls = false },
                    overlay = true,
                    overlayForeground = Color.White,
                    topInset = fixedStatusBarInset,
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            AnimatedVisibility(
                visible = chromeReady && !chromeHidden && !closing,
                enter = fadeIn(tween(144)) + slideInVertically(tween(176)) { it },
                exit = fadeOut(tween(120)) + slideOutVertically(tween(160)) { it },
            ) {
                ViewerBottomBar(
                    hasMedia = current != null,
                    missing = current?.missing == true,
                    trashMode = viewerSource is ViewerSource.Trash,
                    onRestore = {
                        val entry = current?.let { trashEntries[it.nodeId] }
                        if (entry != null) {
                            // 先返回回收站列表，再在独立作用域完成还原与刷新
                            onBack()
                            deleteScope.launch {
                                val count = runCatching {
                                    repository.restoreTrash(root, listOf(entry.id))
                                }.getOrDefault(0)
                                if (count > 0) {
                                    snackbar?.showSnackbar("已恢复 1 项")
                                    onTagsChanged()
                                } else {
                                    snackbar?.showSnackbar("恢复失败")
                                }
                            }
                        }
                    },
                    onPurge = { showPurgeConfirm = true },
                    onShare = { current?.let { shareMedia(it) } },
                    onTag = { current?.let { openTagEditor(it) } },
                    onDelete = { showDeleteConfirm = true },
                    onRename = {
                        current?.let {
                            renameValue = it.name
                            showRename = true
                        }
                    },
                    onCopyTo = { current?.let { onOpenTransferPicker(false, it.nodeId) } },
                    onCutTo = { current?.let { onOpenTransferPicker(true, it.nodeId) } },
                    onAddToAlbum = { current?.let { onOpenAddToAlbum(listOf(it.nodeId)) } },
                    onCopyPath = { current?.let { copyPath(it) } },
                )
            }
        }
    }

    if (showDetails && current != null) {
        ModalBottomSheet(
            onDismissRequest = { showDetails = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = if (!LocalDarkTheme.current) {
                Color.White
            } else {
                MaterialTheme.colorScheme.surface
            },
        ) {
            DetailSheet(
                nodeId = current.nodeId,
                systemScope = systemScope,
            )
        }
    }

    if (showTagEdit) {
        val target = current
        NyaTagSheet(
            tags = tagList,
            initialSelected = tagInitial,
            onDismiss = { showTagEdit = false },
            onConfirm = { ids, name, color ->
                showTagEdit = false
                if (target != null) {
                    scope.launch {
                        try {
                            val finalIds = ids.toMutableSet()
                            if (name.isNotBlank()) {
                                val existing = tagList.firstOrNull {
                                    it.name.equals(name, ignoreCase = true)
                                }
                                val created = existing ?: if (systemScope) {
                                    repository.createSystemTag(root, name, color)
                                } else {
                                    repository.createTag(root, name, color)
                                }
                                created?.let { finalIds += it.id }
                            }
                            if (systemScope) {
                                repository.setSystemTagsForNode(root, target.nodeId, finalIds.toList())
                            } else {
                                repository.setTagsForNode(root, target.nodeId, finalIds.toList())
                            }
                            onTagsChanged()
                            notify("标签已更新")
                        } catch (failure: Exception) {
                            notify(failure.message ?: "标签更新失败")
                        }
                    }
                }
            },
        )
    }

    if (showDeleteConfirm && current != null) {
        val target = current
        val isRef = target.isRef
        val outside = target.outsideLibrary
        val permanent = outside && !isRef
        DeleteConfirmDialog(
            spec = deleteSingleDialogSpec(isRef = isRef, permanent = permanent),
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                val nodeId = target.nodeId
                // 先关闭显示页，避免播放器/解码器继续持有已删除的文件
                onBack()
                deleteScope.launch {
                    val message = try {
                        if (systemScope) {
                            repository.deleteSystemMedia(root, nodeId)
                        } else {
                            repository.deleteMedia(root, nodeId)
                        }
                        onTagsChanged()
                        when {
                            isRef -> "已移除引用"
                            outside -> "已永久删除"
                            else -> "已删除"
                        }
                    } catch (failure: Throwable) {
                        failure.message ?: "删除失败"
                    }
                    snackbar?.showSnackbar(message)
                }
            },
        )
    }

    if (showPurgeConfirm && current != null) {
        val entry = trashEntries[current.nodeId]
        DeleteConfirmDialog(
            spec = deletePurgeDialogSpec(1),
            title = "删除",
            confirmLabel = "彻底删除",
            onDismiss = { showPurgeConfirm = false },
            onConfirm = {
                showPurgeConfirm = false
                if (entry != null) {
                    onBack()
                    deleteScope.launch {
                        val message = try {
                            repository.purgeTrash(root, listOf(entry))
                            onTagsChanged()
                            "已彻底删除"
                        } catch (failure: Throwable) {
                            failure.message ?: "彻底删除失败"
                        }
                        snackbar?.showSnackbar(message)
                    }
                }
            },
        )
    }

    if (ShareCacheRunner.running) {
        TransferProgressSheet(
            done = ShareCacheRunner.done,
            total = ShareCacheRunner.total,
            onCancel = { ShareCacheRunner.requestCancel() },
            log = ShareCacheRunner.log,
        )
    }

    if (showRename && current != null) {
        val target = current
        // 与浏览页的重命名弹窗保持一致
        NameInputDialog(
            title = "重命名",
            value = renameValue,
            onValueChange = { renameValue = it },
            placeholder = "名称",
            confirmLabel = "确定",
            onConfirm = {
                val newName = renameValue.trim()
                showRename = false
                if (newName.isNotBlank() && newName != target.name) {
                    scope.launch {
                        try {
                            if (systemScope) {
                                repository.renameSystemNode(root, target.nodeId, newName)
                            } else {
                                repository.renameNode(root, target.nodeId, newName)
                            }
                            items = items.map {
                                if (it.nodeId == target.nodeId) {
                                    it.copy(name = newName)
                                } else {
                                    it
                                }
                            }
                            notify("已重命名")
                        } catch (failure: Exception) {
                            notify(failure.message ?: "重命名失败")
                        }
                    }
                }
            },
            onDismiss = { showRename = false },
        )
    }
}

@Composable
private fun ViewerBottomBar(
    hasMedia: Boolean,
    missing: Boolean,
    trashMode: Boolean = false,
    onRestore: () -> Unit = {},
    onPurge: () -> Unit = {},
    onShare: () -> Unit,
    onTag: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onCopyTo: () -> Unit,
    onCutTo: () -> Unit,
    onAddToAlbum: () -> Unit,
    onCopyPath: () -> Unit,
) {
    var showMore by remember { mutableStateOf(false) }
    Surface(
        color = viewerSurface().copy(alpha = 0.85f),
        contentColor = viewerContentColor(),
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (trashMode) {
                    ViewerBarAction(
                        Icons.Outlined.Restore,
                        "恢复",
                        enabled = hasMedia,
                        onClick = onRestore,
                    )
                    ViewerBarAction(
                        Icons.Outlined.DeleteForever,
                        "删除",
                        enabled = hasMedia,
                        onClick = onPurge,
                    )
                } else {
                ViewerBarAction(
                    Icons.Outlined.Share,
                    "分享",
                    enabled = hasMedia && !missing,
                    onClick = onShare,
                )
                ViewerBarAction(
                    Icons.Outlined.LocalOffer,
                    "标签",
                    enabled = hasMedia && !missing,
                    onClick = onTag,
                )
                ViewerBarAction(
                    Icons.Outlined.Delete,
                    "删除",
                    enabled = hasMedia,
                    onClick = onDelete,
                )
                Box {
                    ViewerBarAction(
                        Icons.Outlined.MoreVert,
                        "更多",
                        enabled = hasMedia,
                        onClick = { showMore = true },
                    )
                    NyaPopupMenu(
                        expanded = showMore,
                        onDismissRequest = { showMore = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("重命名") },
                            enabled = hasMedia && !missing,
                            onClick = {
                                showMore = false
                                onRename()
                            },
                        )
                        NyaMenuDivider()
                        DropdownMenuItem(
                            text = { Text("复制到") },
                            enabled = hasMedia && !missing,
                            onClick = {
                                showMore = false
                                onCopyTo()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("剪切到") },
                            enabled = hasMedia && !missing,
                            onClick = {
                                showMore = false
                                onCutTo()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("添加到") },
                            enabled = hasMedia && !missing,
                            onClick = {
                                showMore = false
                                onAddToAlbum()
                            },
                        )
                        NyaMenuDivider()
                        DropdownMenuItem(
                            text = { Text("复制路径") },
                            enabled = hasMedia,
                            onClick = {
                                showMore = false
                                onCopyPath()
                            },
                        )
                    }
                }
            }
            }
        }
    }
}

/** 回收站中的引用文件夹：不渲染缩略图，用灰底文件夹图标与说明代替。 */
@Composable
private fun RefFolderViewerPlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Outlined.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(72.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "引用目录",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun ViewerBarAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val baseTint = LocalContentColor.current
    val tint = if (enabled) {
        baseTint
    } else {
        baseTint.copy(alpha = 0.35f)
    }
    Column(
        modifier = Modifier
            .width(84.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.5.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 10.3.sp, color = tint)
    }
}

/**
 * Filmstrip 模式的退出手势：单击退出（单指滑动/拖动不退出，保证可以滑动切换），双指外扩退出。
 * 挂在 Pager 上而不是覆盖层上，避免盖住分页滚动。
 */
private fun Modifier.filmstripExitGestures(
    enabled: Boolean,
    isScrolling: () -> Boolean,
    onExit: () -> Unit,
): Modifier {
    if (!enabled) return this
    return this
        .pointerInput(Unit) {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var dragged = false
                var multiTouch = false
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.count { it.pressed } > 1) multiTouch = true
                    if (event.changes.any { (it.position - down.position).getDistance() > slop }) {
                        dragged = true
                    }
                    if (event.changes.all { !it.pressed }) break
                }
                // 正在惯性滑动/吸附时忽略单击，避免打断切换动画
                if (!dragged && !multiTouch && !isScrolling()) onExit()
            }
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                var zoomAccumulated = 1f
                var shouldExit = false
                while (!shouldExit) {
                    val event = awaitPointerEvent()
                    if (event.changes.count { it.pressed } >= 2) {
                        zoomAccumulated *= event.calculateZoom()
                        if (zoomAccumulated > 1.06f) shouldExit = true
                    }
                    if (event.changes.all { !it.pressed }) break
                }
                if (shouldExit) onExit()
            }
        }
}

/**
 * 通用的缩放/平移容器：内容按 [scale]/[offset] 自行绘制，手势由上层透明层统一处理，
 * 因此对图片和视频（AndroidView）都适用。
 */
/** 外部手势转发句柄：翻页平移动画期间，覆盖层把捏拉手势转发给目标页面的缩放容器。 */
private class ZoomableGestureHandle(
    val onGestureStart: () -> Unit,
    val onTransform: (zoomChange: Float, panChange: Offset) -> Unit,
    val onGestureEnd: () -> Unit,
)

@Composable
private fun ZoomableFrame(
    key: Any?,
    interactive: Boolean,
    onEnterFilmstrip: () -> Unit,
    onZoomChange: (Boolean) -> Unit,
    onTap: () -> Unit,
    onInteract: () -> Unit,
    onGestureHandle: ((ZoomableGestureHandle?) -> Unit)? = null,
    content: @Composable (scale: Float, offset: Offset) -> Unit,
) {
    var scale by remember(key) { mutableFloatStateOf(1f) }
    var offset by remember(key) { mutableStateOf(Offset.Zero) }
    var boxSize by remember(key) { mutableStateOf(IntSize.Zero) }
    var gestureActive by remember(key) { mutableStateOf(false) }
    var gestureFromRestored by remember(key) { mutableStateOf(true) }
    var enteredFilmstrip by remember(key) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var animationJob by remember(key) { mutableStateOf<Job?>(null) }

    fun clampOffset(value: Offset, nextScale: Float): Offset {
        val maxX = (boxSize.width * (nextScale - 1f) / 2f).coerceAtLeast(0f)
        val maxY = (boxSize.height * (nextScale - 1f) / 2f).coerceAtLeast(0f)
        return Offset(
            value.x.coerceIn(-maxX, maxX),
            value.y.coerceIn(-maxY, maxY),
        )
    }

    // 平滑还原到原始大小与位置（松手或进入 Filmstrip 时使用）
    fun animateToFit() {
        if (scale >= 1f && offset == Offset.Zero) return
        animationJob?.cancel()
        val startScale = scale
        val startOffset = offset
        animationJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            ) { progress, _ ->
                scale = startScale + (1f - startScale) * progress
                offset = Offset(
                    startOffset.x * (1f - progress),
                    startOffset.y * (1f - progress),
                )
            }
        }
    }

    // 双击：以点击位置为中心渐变放大；已放大时渐变还原
    fun zoomAt(position: Offset) {
        animationJob?.cancel()
        val startScale = scale
        val startOffset = offset
        val targetScale = if (startScale > 1f) 1f else DOUBLE_TAP_ZOOM
        val targetOffset = if (targetScale <= 1f) {
            Offset.Zero
        } else {
            val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
            clampOffset(
                position - center - (position - center - startOffset) * (targetScale / startScale),
                targetScale,
            )
        }
        animationJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            ) { progress, _ ->
                scale = startScale + (targetScale - startScale) * progress
                offset = Offset(
                    startOffset.x + (targetOffset.x - startOffset.x) * progress,
                    startOffset.y + (targetOffset.y - startOffset.y) * progress,
                )
            }
        }
    }

    // 统一的手势变换逻辑：真实手势与外部转发（翻页平移动画期间的捏拉）共用
    fun applyTransform(zoomChange: Float, panChange: Offset) {
        // 已进入 Filmstrip：忽略同一次手势的后续变换，
        // 否则每次变换都会 cancel 掉刚启动的"还原到合适大小"动画，导致还原时灵时不灵
        if (enteredFilmstrip) return
        // 新手势优先：中断进行中的双击/还原动画，避免动画与手势同时写入造成缩放突跳
        animationJob?.cancel()
        onInteract()
        // 单帧缩放倍率做保护，避免极端手势值造成瞬间放大失控
        val next = (scale * zoomChange.coerceIn(0.5f, 2f)).coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (!enteredFilmstrip && gestureFromRestored && next < FILMSTRIP_ENTER_ZOOM) {
            // 捏合缩小超过 70% 时直接进入 Filmstrip，并把当前媒体渐变还原到原始大小
            enteredFilmstrip = true
            scale = next
            offset = Offset.Zero
            gestureActive = false
            onEnterFilmstrip()
            onZoomChange(false)
        } else if (next <= 1f) {
            scale = next
            offset = Offset.Zero
        } else {
            // 手势层与内容层同级且未被缩放，panChange 已是屏幕像素，直接 1:1 跟随手指
            scale = next
            offset = clampOffset(offset + panChange, next)
        }
    }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        applyTransform(zoomChange, panChange)
    }
    // 供外部（翻页平移动画覆盖层）转发捏拉手势的句柄，行为与真实手势一致
    val gestureHandle = remember(key) {
        ZoomableGestureHandle(
            onGestureStart = {
                animationJob?.cancel()
                gestureFromRestored = scale <= 1.001f && offset == Offset.Zero
                enteredFilmstrip = false
                gestureActive = true
            },
            onTransform = { zoomChange, panChange -> applyTransform(zoomChange, panChange) },
            onGestureEnd = { gestureActive = false },
        )
    }
    DisposableEffect(key) {
        onGestureHandle?.invoke(gestureHandle)
        onDispose { onGestureHandle?.invoke(null) }
    }

    LaunchedEffect(scale) { onZoomChange(scale > 1f) }

    // 只有缩小状态才在松手后平滑还原；放大状态保持当前大小与位置，由双击还原
    LaunchedEffect(gestureActive) {
        if (!gestureActive && scale < 1f) animateToFit()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it },
    ) {
        content(scale, offset)

        if (interactive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .transformable(state = transformState, canPan = { scale > 1f })
                    .pointerInput(key) {
                        detectTapGestures(
                            onTap = { onTap() },
                            onDoubleTap = { position ->
                                onInteract()
                                zoomAt(position)
                            },
                        )
                    }
                    .pointerInput(key) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            // 中途重新落指时取消还原/双击动画，避免两者叠加
                            animationJob?.cancel()
                            gestureFromRestored = scale <= 1.001f && offset == Offset.Zero
                            enteredFilmstrip = false
                            gestureActive = true
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.all { !it.pressed }) break
                            }
                            gestureActive = false
                        }
                    },
            )
        }
    }
}

/**
 * 图片内容：按当前缩放选择解码分辨率，减少放大后的锯齿。
 */
@Composable
private fun ImageContent(path: String, scale: Float, offset: Offset) {
    val context = LocalContext.current
    val libraryRoot = LocalLibraryRoot.current
    val isWebDav = WebDavUrls.needsRemoteLoad(path, libraryRoot)
    val imageData = if (isWebDav) WebDavUrls.withAuth(path, libraryRoot) else File(path)
    var boxSize by remember(path) { mutableStateOf(IntSize.Zero) }
    val resolutionBucket = when {
        scale >= 3f -> 4
        scale >= 1.5f -> 2
        else -> 1
    }
    var resolution by remember(path) { mutableIntStateOf(1) }
    LaunchedEffect(resolutionBucket) {
        // 只提升不降低，避免缩放过程中反复重新解码造成卡顿
        if (resolutionBucket > resolution) resolution = resolutionBucket
    }
    // 解码尺寸按 256px 取整：Filmstrip 布局动画时尺寸连续变化也不会每帧重新请求
    val requestWidth = if (resolution > 1 && boxSize.width > 0) {
        (((boxSize.width * resolution) + 255) / 256) * 256
    } else {
        0
    }
    val requestHeight = if (resolution > 1 && boxSize.height > 0) {
        (((boxSize.height * resolution) + 255) / 256) * 256
    } else {
        0
    }
    val imageRequest = remember(path, requestWidth, requestHeight, isWebDav) {
        ImageRequest.Builder(context)
            .data(imageData)
            .apply {
                if (requestWidth > 0 && requestHeight > 0) {
                    size(
                        requestWidth.coerceAtMost(MAX_DECODE_SIDE),
                        requestHeight.coerceAtMost(MAX_DECODE_SIDE),
                    )
                }
            }
            .build()
    }

    val painter = rememberAsyncImagePainter(model = imageRequest)
    // 放大时会以更高分辨率重新解码：保留上一次成功加载的画面，避免新请求加载期间
    // （painter 处于 Loading、无 placeholder）闪一下空白。切换图片时按 path 重置。
    var lastSuccessPainter by remember(path) { mutableStateOf<Painter?>(null) }
    LaunchedEffect(painter) {
        snapshotFlow { painter.state }.collect { state ->
            if (state is AsyncImagePainter.State.Success) {
                lastSuccessPainter = state.painter
            }
        }
    }
    // 当前可绘制的成功画面：优先读实时的 painter.state，避免 lastSuccessPainter 晚一帧。
    val displayPainter = (painter.state as? AsyncImagePainter.State.Success)?.painter
        ?: lastSuccessPainter
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().onSizeChanged { boxSize = it },
        contentAlignment = Alignment.Center,
    ) {
        if (displayPainter == null) {
            // 还没有可显示的画面。注意这里仍要真正调用 AsyncImagePainter 的绘制：
            // Coil 只有在 onDraw 拿到画布尺寸后才会开始/继续加载（内部用 drawSize 作为 sizeResolver），
            // 若完全不绘制会永久卡在 Loading。用 alpha=0 隐藏，避免未就绪的尺寸被画出来。
            Image(
                painter = painter,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0f },
            )
            return@BoxWithConstraints
        }
        // 自己按图片真实宽高比算出适配尺寸再交给 Image。
        // 这样即使 Compose 的 PainterModifier 在 intrinsicSize 判定上走了"按整个区域绘制"的分支，
        // 容器比例本身已经是正确的，图片也不会被拉伸变形。
        val intrinsic = displayPainter.intrinsicSize
        val hasIntrinsic = intrinsic.width.isFinite() && intrinsic.height.isFinite() &&
            intrinsic.width > 0f && intrinsic.height > 0f
        val imageModifier = if (hasIntrinsic) {
            val intrinsicWidth = with(density) { intrinsic.width.toDp() }
            val intrinsicHeight = with(density) { intrinsic.height.toDp() }
            val fitFactor = minOf(
                maxWidth.value / intrinsicWidth.value,
                maxHeight.value / intrinsicHeight.value,
            )
            Modifier.size(intrinsicWidth * fitFactor, intrinsicHeight * fitFactor)
        } else {
            Modifier.fillMaxSize()
        }
        Image(
            painter = displayPainter,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = imageModifier.graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offset.x,
                translationY = offset.y,
            ),
        )
    }
}

/** 缩放范围：允许缩小到 0.2 倍（可捏合到 0.3 以下触发 Filmstrip），最大 6 倍。 */
private const val MIN_ZOOM = 0.2f
private const val MAX_ZOOM = 6f

/** 双击放大倍率。 */
private const val DOUBLE_TAP_ZOOM = 2.5f

/** 单个方向解码尺寸上限，避免超大图占用过多内存。 */
private const val MAX_DECODE_SIDE = 4096

/** Filmstrip 判定阈值：捏合缩小到 0.65 倍时直接进入。 */
private const val FILMSTRIP_ENTER_ZOOM = 0.65f

@Composable
private fun VideoPlayerPage(
    path: String,
    active: Boolean,
    controlsVisible: Boolean,
    interactive: Boolean,
    onEnterFilmstrip: () -> Unit,
    onZoomChange: (Boolean) -> Unit,
    onTap: () -> Unit,
    onInteract: () -> Unit,
    onGestureHandle: ((ZoomableGestureHandle?) -> Unit)? = null,
) {
    val libraryRoot = LocalLibraryRoot.current
    val preview = rememberVideoPreview(path, libraryRoot)
    if (!active) {
        // 非当前页只绘制静态缩略图：不挂播放器，避免相邻视频在 Filmstrip 布局动画中反复重排/拉伸
        VideoPreviewFrame(path = preview.posterPath, modifier = Modifier.fillMaxSize())
        return
    }

    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val coroutineScope = rememberCoroutineScope()
    // 硬解出现「有声无画」后改用软解重建；重建前记录进度，重建后从原位置继续
    var preferSoftware by remember(path) { mutableStateOf(false) }
    var resumePosition by remember(path) { mutableLongStateOf(0L) }
    var retryStage by remember(path) { mutableIntStateOf(0) }
    val renderedFirstFrame = remember(path, preferSoftware) { mutableStateOf(false) }
    // 播放器上报的真实宽高比。首帧可能在 videoSize 到达前就画到 Surface 上，
    // 此时 AspectRatioFrameLayout 还按全屏尺寸计算，画面会被竖直拉伸一帧。
    var playerAspect by remember(path) { mutableFloatStateOf(0f) }
    val displayAspect = if (playerAspect > 0f) playerAspect else preview.aspect

    val player = remember(path, preferSoftware) {
        buildVideoPlayer(context, preferSoftware).apply {
            setUpMedia(path, libraryRoot)
            if (resumePosition > 0L) seekTo(resumePosition)
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                renderedFirstFrame.value = true
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                // width * pixelWidthHeightRatio / height 即为显示宽高比
                if (videoSize.height > 0) {
                    val ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                    if (ratio > 0f) playerAspect = ratio
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                // 解码器初始化/解码失败时立即尝试一次软解，无需等待画面超时
                if (retryStage == 0 && error.isDecoderFailure()) {
                    resumePosition = player.currentPosition
                    retryStage = 1
                    preferSoftware = true
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    // 「有声无画」兜底：真正开始播放后仍迟迟没有渲染出画面，就切换软解重试一次
    LaunchedEffect(player) {
        if (retryStage >= 2) return@LaunchedEffect
        val start = SystemClock.elapsedRealtime()
        // 等待缓冲完成；期间一旦出画立即结束
        while (SystemClock.elapsedRealtime() - start < 15_000L) {
            if (renderedFirstFrame.value) return@LaunchedEffect
            if (player.isPlaying) break
            delay(300)
        }
        delay(if (retryStage == 0) 6_000L else 8_000L)
        if (renderedFirstFrame.value || !player.isPlaying) return@LaunchedEffect
        val groups = player.currentTracks.groups
        val hasVideoTrack = groups.any { it.type == C.TRACK_TYPE_VIDEO }
        val audioSelected = groups.any { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        if (!hasVideoTrack || !audioSelected) return@LaunchedEffect
        if (retryStage == 0) {
            resumePosition = player.currentPosition
            retryStage = 1
            preferSoftware = true
        } else {
            retryStage = 2
            coroutineScope.launch {
                snackbar?.showSnackbar("该视频的编码或分辨率超出设备解码能力，画面无法显示")
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        ZoomableFrame(
            key = path,
            interactive = interactive,
            onEnterFilmstrip = onEnterFilmstrip,
            onZoomChange = onZoomChange,
            onTap = onTap,
            onInteract = onInteract,
            onGestureHandle = onGestureHandle,
        ) { scale, offset ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            ) {
                // 静态缩略图作为底图：播放器首帧出现前不露黑块
                VideoPreviewFrame(path = preview.posterPath, modifier = Modifier.fillMaxSize())
                // 立即挂载播放器 Surface：不再等待首帧解码完成，
                // 否则大视频解码慢时会出现「声音已经播放、画面迟迟不出现」。
                AndroidView(
                    factory = { ctx ->
                        // 布局使用 TextureView + 透明背景，避免视频首帧出现前背景短暂变黑
                        (LayoutInflater.from(ctx).inflate(R.layout.viewer_video_player, null) as PlayerView).apply {
                            this.player = player
                        }
                    },
                    update = { view ->
                        // 软解重试会重建播放器，需要把新的 player 绑定到已有视图
                        if (view.player !== player) {
                            view.player = player
                        }
                        // 宽高比：本地视频来自缩略图，WebDAV 来自 onVideoSizeChanged
                        if (displayAspect > 0f) {
                            view.findAspectRatioFrame()?.setAspectRatio(displayAspect)
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        // 宽高比未知时先隐藏画面：此时 AspectRatioFrameLayout 按全屏计算，
                        // 首帧会被竖直拉伸一帧再恢复（WebDAV 没有本地缩略图，更易出现）。
                        .graphicsLayer { alpha = if (displayAspect > 0f) 1f else 0f },
                )
            }
        }
        if (controlsVisible) {
            VideoControls(
                player = player,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/** 视频静态占位：缩略图路径与显示比例（0 表示未知）。 */
private class VideoPreview(
    val posterPath: String?,
    val aspect: Float,
)

@Composable
private fun rememberVideoPreview(path: String, libraryRoot: String): VideoPreview {
    var preview by remember(path, libraryRoot) { mutableStateOf(VideoPreview(null, 0f)) }
    LaunchedEffect(path, libraryRoot) {
        // WebDAV 视频不提取首帧（需下载整个文件），仅在激活页由 ExoPlayer 流式播放
        if (WebDavUrls.needsRemoteLoad(path, libraryRoot)) {
            preview = VideoPreview(null, 0f)
            return@LaunchedEffect
        }
        // 直接复用列表里已经生成好的关键帧，避免在显示页再次整帧解码：
        // 大视频首帧解码既慢，又会与刚启动的播放器抢系统解码器。
        val poster = withContext(Dispatchers.IO) {
            val generated = VideoThumbnailService.resolve(path, libraryRoot)
            generated to (generated?.let { imageAspect(it) } ?: 0f)
        }
        preview = VideoPreview(poster.first, poster.second)
    }
    return preview
}

/** 只读图片文件头获取宽高比，不实际解码像素，开销可以忽略。 */
private fun imageAspect(path: String): Float = runCatching {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, options)
    if (options.outWidth > 0 && options.outHeight > 0) {
        options.outWidth.toFloat() / options.outHeight
    } else {
        0f
    }
}.getOrDefault(0f)

@Composable
private fun VideoPreviewFrame(path: String?, modifier: Modifier = Modifier) {
    if (path != null) {
        AsyncImage(
            model = File(path),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = modifier,
        )
    }
}

/**
 * 解码器选择器：正常播放跟随系统（优先硬解）；软解重试时把软解排到最前。
 * 只在视频轨上调整，音频仍使用默认选择，避免无谓地切换音频解码器。
 */
private class VideoCodecSelector(private val preferSoftware: Boolean) : MediaCodecSelector {
    override fun getDecoderInfos(
        mimeType: String,
        requiresSecureDecoder: Boolean,
        requiresTunnelingDecoder: Boolean,
    ): List<MediaCodecInfo> {
        val base = if (preferSoftware && MimeTypes.isVideo(mimeType)) {
            MediaCodecSelector.PREFER_SOFTWARE
        } else {
            MediaCodecSelector.DEFAULT
        }
        return base.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
    }
}

/** 构建播放器：开启解码器回退，硬解初始化失败时由 ExoPlayer 自动尝试其他解码器。 */
private fun buildVideoPlayer(context: Context, preferSoftware: Boolean): ExoPlayer {
    val renderers = DefaultRenderersFactory(context)
        .setEnableDecoderFallback(true)
        .setMediaCodecSelector(VideoCodecSelector(preferSoftware))
    return ExoPlayer.Builder(context, renderers).build()
}

/** 本地文件直接播放；WebDAV 地址需要手动补上 Basic auth。 */
private fun ExoPlayer.setUpMedia(path: String, libraryRoot: String) {
    if (WebDavUrls.needsRemoteLoad(path, libraryRoot)) {
        // ExoPlayer 不会自动从 URL 的 user:pass@ 发送 Authorization 头，
        // 需手动剥离凭证并给数据源设置 Basic auth。
        val credentialed = WebDavUrls.withAuth(path, libraryRoot)
        val (cleanUrl, authHeader) = WebDavUrls.splitAuth(credentialed)
        val dataSourceFactory = androidx.media3.datasource.DefaultHttpDataSource.Factory()
        if (authHeader != null) {
            dataSourceFactory.setDefaultRequestProperties(mapOf("Authorization" to authHeader))
        }
        val mediaSource = androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(
            dataSourceFactory,
        ).createMediaSource(ExoMediaItem.fromUri(cleanUrl))
        setMediaSource(mediaSource)
    } else {
        setMediaItem(ExoMediaItem.fromUri(Uri.fromFile(File(path))))
    }
}

/** 是否为解码器初始化/解码失败（这类错误切换到软解有意义）。 */
private fun PlaybackException.isDecoderFailure(): Boolean = when (errorCode) {
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
    -> true
    else -> false
}

/** 找到 PlayerView 内部的画面容器，用于在 videoSize 回调到达前先锁定比例。 */
private fun View.findAspectRatioFrame(): AspectRatioFrameLayout? {
    if (this is AspectRatioFrameLayout) return this
    if (this is ViewGroup) {
        for (index in 0 until childCount) {
            getChildAt(index).findAspectRatioFrame()?.let { return it }
        }
    }
    return null
}

/**
 * 播放器控件模式下的控制条：仅提供播放/暂停、进度条与时间，不在画面中央显示任何按钮。
 */
@Composable
private fun VideoControls(
    player: ExoPlayer,
    modifier: Modifier = Modifier,
) {
    var isPlaying by remember(player) { mutableStateOf(player.isPlaying) }
    var position by remember(player) { mutableLongStateOf(0L) }
    var duration by remember(player) { mutableLongStateOf(0L) }
    LaunchedEffect(player) {
        while (true) {
            isPlaying = player.isPlaying
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.coerceAtLeast(0L)
            delay(250)
        }
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = 0.55f),
        contentColor = Color.White,
    ) {
        Row(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    when {
                        player.isPlaying -> player.pause()
                        player.playbackState == Player.STATE_ENDED ||
                            (player.duration > 0L &&
                                player.currentPosition >= player.duration - 250) -> {
                            // 播放到结尾后重新播放：先回到开头
                            player.seekTo(0L)
                            position = 0L
                            player.play()
                        }
                        else -> player.play()
                    }
                },
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "暂停" else "播放",
                )
            }
            Text(formatDuration(position), fontSize = 12.sp)
            LinearVideoProgress(
                fraction = if (duration > 0L) {
                    (position.toFloat() / duration).coerceIn(0f, 1f)
                } else {
                    0f
                },
                onSeek = { fraction ->
                    if (duration > 0L) {
                        val target = (fraction * duration).toLong()
                        player.seekTo(target)
                        position = target
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
            )
            Text(formatDuration(duration), fontSize = 12.sp)
        }
    }
}

/** 线性播放进度条：细轨道 + 小圆点，支持点按与横向拖动定位。 */
@Composable
private fun LinearVideoProgress(
    fraction: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val shown = if (dragging) dragFraction else fraction.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .height(26.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (size.width > 0) {
                        onSeek((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragFraction = if (size.width > 0) {
                            (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                    },
                    onDragEnd = {
                        if (dragging) onSeek(dragFraction)
                        dragging = false
                    },
                    onDragCancel = { dragging = false },
                ) { change, _ ->
                    change.consume()
                    if (size.width > 0) {
                        dragFraction =
                            (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(26.dp)) {
            val centerY = size.height / 2f
            val stroke = 2.dp.toPx()
            val progressX = size.width * shown
            drawLine(
                color = Color.White.copy(alpha = 0.28f),
                start = Offset(0f, centerY),
                end = Offset(size.width, centerY),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            if (progressX > 0f) {
                drawLine(
                    color = Color(0xFF3478F6),
                    start = Offset(0f, centerY),
                    end = Offset(progressX, centerY),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
            drawCircle(
                color = Color.White,
                radius = 4.dp.toPx(),
                center = Offset(progressX, centerY),
            )
        }
    }
}

@Composable
private fun DetailSheet(nodeId: Long, systemScope: Boolean = false) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    var detail by remember(nodeId) { mutableStateOf<MediaDetail?>(null) }

    LaunchedEffect(nodeId, root, systemScope) {
        detail = runCatching {
            if (systemScope) {
                repository.systemMediaDetail(root, nodeId)
            } else {
                repository.mediaDetail(root, nodeId)
            }
        }.getOrNull()
    }

    val value = detail
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 4.dp),
    ) {
        Text(
            text = value?.item?.name ?: "加载中…",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(12.dp))
        if (value != null) {
            DetailRow("位置", "${value.parentPath}/${value.item.name}")
            DetailRow(
                "类型",
                if (value.item.mediaType == MediaType.Video) "视频" else "图片",
            )
            DetailRow("格式", value.item.extension.uppercase())
            DetailRow("大小", formatBytes(value.item.size))
            if (value.item.width != null && value.item.height != null) {
                DetailRow("尺寸", "${value.item.width} × ${value.item.height}")
            }
            if (value.item.mediaType == MediaType.Video) {
                DetailRow("时长", formatDuration(value.item.durationMs))
            }
            DetailRow("拍摄时间", formatDate(value.item.dateTaken))
            DetailRow("修改时间", formatDate(value.item.mtime))
            if (value.item.isRef) {
                DetailRow("引用", if (value.item.missing) "未就绪" else "正常")
            }
            Spacer(Modifier.height(8.dp))
            Text("标签", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            if (value.tags.isEmpty()) {
                Text(
                    "暂无标签",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    value.tags.forEach { tag ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    CircleShape,
                                )
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .background(colorOf(tag.color), CircleShape)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(tag.name, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
