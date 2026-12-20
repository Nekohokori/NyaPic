package com.nyapic.feature.viewer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AddToPhotos
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.nyapic.core.data.DriverPlugins
import com.nyapic.core.data.InternetDownload
import com.nyapic.core.data.InternetVideoCollection
import com.nyapic.core.data.InternetVideoEpisode
import com.nyapic.core.data.InternetVideoPlaybackInfo
import com.nyapic.core.data.InternetVideoResolver
import com.nyapic.core.model.InternetMedia
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.net.URL

private const val VIDEO_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

private val VideoPanelTextColor = Color(0xFF1B1B1B)
private val VideoDetailTextColor = Color(0xFF8E8E93)

/**
 * Internet 视频播放页：
 * 上方白色顶栏（返回 + 搜索词），中间黑色视频播放区（最大到屏幕自下而上 1/3 处），
 * 下方白色标题/详细信息区与工具栏，样式与 Internet 媒体查看页保持一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InternetVideoScreen(
    media: InternetMedia,
    searchQuery: String = "",
    onBack: () -> Unit,
    onCopy: () -> Unit,
    onAddTo: () -> Unit,
    onCurrentMediaChanged: (InternetMedia) -> Unit = {},
    onDownloadSelected: (List<InternetMedia>) -> Unit = {},
) {
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val pluginManager = remember(context) { DriverPlugins.get(context) }
    val mediaKey = media.videoUrl ?: media.bvid ?: media.pageUrl ?: media.imageUrl
    var playback by remember(mediaKey) { mutableStateOf<InternetVideoPlaybackInfo?>(null) }
    var collection by remember(mediaKey) { mutableStateOf<InternetVideoCollection?>(null) }
    var activeEpisode by remember(mediaKey) { mutableStateOf(-1) }
    var switchingEpisode by remember(mediaKey) { mutableStateOf(false) }
    var error by remember(mediaKey) { mutableStateOf<String?>(null) }
    var retryToken by remember(mediaKey) { mutableStateOf(0) }
    var downloading by remember { mutableStateOf(false) }
    var showCollectionSheet by remember(mediaKey) { mutableStateOf(false) }
    var batchMode by remember(mediaKey) { mutableStateOf(false) }
    var selectedEpisodes by remember(mediaKey) { mutableStateOf<Set<Int>>(emptySet()) }

    LaunchedEffect(mediaKey, retryToken) {
        error = null
        playback = null
        collection = null
        activeEpisode = -1
        try {
            val info = InternetVideoResolver.resolve(media, pluginManager)
            playback = info
            var resolvedCollection = info.collection
            if (resolvedCollection == null) {
                resolvedCollection = try {
                    pluginManager.fetchVideoCollection(media.pluginId, media)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    null
                }
            }
            collection = resolvedCollection
            activeEpisode = resolvedCollection?.activeIndex ?: -1
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            error = failure.message ?: "视频加载失败"
        }
    }

    fun mediaOfEpisode(episode: InternetVideoEpisode): InternetMedia = media.copy(
        title = episode.title.takeIf { it.isNotBlank() } ?: media.title,
        bvid = episode.bvid ?: media.bvid,
        videoCid = episode.cid ?: media.videoCid,
        pageUrl = episode.pageUrl ?: media.pageUrl,
        videoUrl = episode.videoUrl ?: media.videoUrl,
        durationSeconds = episode.durationSeconds ?: media.durationSeconds,
    )

    fun loadEpisode(index: Int) {
        val episode = collection?.episodes?.getOrNull(index) ?: return
        if (switchingEpisode) return
        activeEpisode = index
        switchingEpisode = true
        error = null
        playback = null
        scope.launch {
            try {
                playback = InternetVideoResolver.resolve(mediaOfEpisode(episode), pluginManager)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                error = failure.message ?: "视频加载失败"
            } finally {
                switchingEpisode = false
            }
        }
    }

    fun notify(message: String) {
        scope.launch { snackbar?.showSnackbar(message) }
    }

    fun copyDetail(label: String, value: String) {
        if (value == "无法解析") {
            notify("无法解析，无法复制")
            return
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
        notify("已复制$label")
    }

    fun dismissCollectionSheet() {
        showCollectionSheet = false
        batchMode = false
        selectedEpisodes = emptySet()
    }

    val currentEpisode = collection?.episodes?.getOrNull(activeEpisode)
    val activeMedia = if (currentEpisode != null) mediaOfEpisode(currentEpisode) else media
    LaunchedEffect(activeMedia) { onCurrentMediaChanged(activeMedia) }
    val titleText = activeMedia.title?.trim().orEmpty().ifBlank { "视频" }
    val resourceUrlText = playback?.url?.trim().orEmpty().ifBlank { "无法解析" }
    val pageUrlText = activeMedia.pageUrl?.trim().orEmpty().ifBlank {
        activeMedia.bvid?.takeIf { it.isNotBlank() }?.let { "https://www.bilibili.com/video/$it" } ?: "无法解析"
    }
    val resolutionText = playback?.let { info ->
        if (info.width != null && info.height != null) "${info.width} × ${info.height}" else null
    } ?: "无法解析"

    fun shareVideo() {
        try {
            val target = if (pageUrlText != "无法解析") {
                pageUrlText
            } else if (resourceUrlText != "无法解析") {
                resourceUrlText
            } else {
                media.imageUrl
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, target)
            }
            context.startActivity(Intent.createChooser(send, "分享链接"))
        } catch (failure: Throwable) {
            notify(failure.message ?: "无法打开分享菜单")
        }
    }

    fun downloadVideo() {
        if (downloading) return
        downloading = true
        scope.launch {
            val resolver = context.contentResolver
            val temp = java.io.File(context.cacheDir, "internet_video_${System.currentTimeMillis()}.tmp")
            var uri: android.net.Uri? = null
            try {
                val resolvedUrl = playback?.url?.trim().orEmpty()
                val downloadMedia = if (resolvedUrl.startsWith("http")) {
                    activeMedia.copy(videoUrl = resolvedUrl, downloadUrl = null)
                } else {
                    activeMedia
                }
                InternetDownload.downloadBest(downloadMedia, temp)
                val name = InternetDownload.suggestedVideoFileName(
                    downloadMedia.title,
                    downloadMedia.videoUrl ?: downloadMedia.downloadUrl ?: downloadMedia.pageUrl,
                )
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, InternetDownload.mimeTypeOf(name))
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("无法创建下载文件")
                val output = resolver.openOutputStream(uri) ?: error("无法写入下载文件")
                output.use { out ->
                    temp.inputStream().use { input -> input.copyTo(out) }
                }
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                notify("已下载到 Download 文件夹")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                runCatching { uri?.let { resolver.delete(it, null, null) } }
                notify(failure.message ?: "下载失败")
            } finally {
                temp.delete()
                downloading = false
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color.White)) {
        val screenHeight = maxHeight
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val topHeight = statusBarTop + 54.dp
        val bottomHeight = screenHeight / 3
        val videoHeight = screenHeight - topHeight - bottomHeight

        // 顶部白色顶栏：返回键 + 搜索该条目时的搜索词
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(topHeight)
                .background(Color.White),
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(54.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "返回",
                        tint = VideoPanelTextColor,
                        modifier = Modifier.size(33.6.dp),
                    )
                }
                Text(
                    text = searchQuery,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = VideoPanelTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
            }
        }

        // 视频播放区：自动填满顶栏与下方信息区之间的高度，最低到屏幕自下而上 1/3 处
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = topHeight)
                .height(if (videoHeight > 0.dp) videoHeight else 0.dp)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val current = playback
            when {
                current != null -> InternetVideoPlayer(
                    url = current.url,
                    referer = videoPageReferer(activeMedia, current.url),
                    modifier = Modifier.fillMaxSize(),
                    onError = { message ->
                        playback = null
                        error = message
                    },
                )

                error != null -> Column(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(text = error.orEmpty(), color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        val currentCollection = collection
                        if (currentCollection != null && activeEpisode in currentCollection.episodes.indices) {
                            loadEpisode(activeEpisode)
                        } else {
                            retryToken += 1
                        }
                    }) { Text("重试") }
                }

                else -> CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.size(32.dp),
                )
            }
        }

        // 下方白色信息区：高度为屏幕自下而上的 1/3，样式与 Internet 媒体查看页一致
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(bottomHeight)
                .background(Color.White),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = titleText,
                    fontSize = 21.6.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = VideoPanelTextColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable {
                            copyDetail(
                                "标题",
                                activeMedia.title?.trim().orEmpty().ifBlank { "无法解析" },
                            )
                        },
                )
                VideoDetailDivider()
                VideoDetailField("资源链接", resourceUrlText) { copyDetail("资源链接", resourceUrlText) }
                VideoDetailDivider()
                VideoDetailField("原站链接", pageUrlText) { copyDetail("原站链接", pageUrlText) }
                VideoDetailDivider()
                VideoDetailField("分辨率", resolutionText) { copyDetail("分辨率", resolutionText) }
                val currentCollection = collection
                if (currentCollection != null && currentCollection.episodes.size > 1) {
                    VideoDetailDivider()
                    Text(
                        text = "集合",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = VideoPanelTextColor,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    VideoEpisodeStrip(
                        episodes = currentCollection.episodes,
                        activeIndex = activeEpisode,
                        enabled = !switchingEpisode,
                        onSelect = { index ->
                            if (index != activeEpisode || playback == null) loadEpisode(index)
                        },
                        onOpenSheet = { showCollectionSheet = true },
                    )
                }
            }
            VideoBottomBar(
                downloading = downloading,
                onShare = { shareVideo() },
                onDownload = { downloadVideo() },
                onCopy = onCopy,
                onAddTo = onAddTo,
            )
        }
    }

    val collectionForSheet = collection
    if (showCollectionSheet && collectionForSheet != null) {
        ModalBottomSheet(
            onDismissRequest = { dismissCollectionSheet() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color.White,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(top = 4.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    collectionForSheet.episodes.chunked(2).forEachIndexed { rowIndex, pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            pair.forEachIndexed { column, episode ->
                                val index = rowIndex * 2 + column
                                VideoEpisodeTile(
                                    episode = episode,
                                    selected = index == activeEpisode,
                                    enabled = batchMode || !switchingEpisode,
                                    batchMode = batchMode,
                                    checked = index in selectedEpisodes,
                                    onClick = {
                                        if (batchMode) {
                                            selectedEpisodes = if (index in selectedEpisodes) {
                                                selectedEpisodes - index
                                            } else {
                                                selectedEpisodes + index
                                            }
                                        } else {
                                            dismissCollectionSheet()
                                            if (index != activeEpisode || playback == null) loadEpisode(index)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp),
                                )
                            }
                            if (pair.size < 2) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = Color(0xFFE1E1E5),
                )
                if (!batchMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(start = 16.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = "批量下载",
                            fontSize = 14.sp,
                            color = Color.Black,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    batchMode = true
                                    selectedEpisodes = emptySet()
                                }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                        )
                    }
                } else {
                    val allSelected = selectedEpisodes.size == collectionForSheet.episodes.size
                    val hasSelected = selectedEpisodes.isNotEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "取消",
                                tint = Color.Black,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        batchMode = false
                                        selectedEpisodes = emptySet()
                                    },
                            )
                            Text(
                                text = if (allSelected) "取消全选" else "全选",
                                fontSize = 13.sp,
                                color = Color.Black,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable {
                                        selectedEpisodes = if (allSelected) {
                                            emptySet()
                                        } else {
                                            collectionForSheet.episodes.indices.toSet()
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                            )
                        }
                        val capsuleColor = if (hasSelected) {
                            Color(0xFF2196F3)
                        } else {
                            Color(0xFF2196F3).copy(alpha = 0.4f)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .border(1.dp, capsuleColor, CircleShape)
                                .clickable(enabled = hasSelected) {
                                    val selectedList = selectedEpisodes.sorted()
                                        .mapNotNull { idx ->
                                            collectionForSheet.episodes.getOrNull(idx)?.let { episode ->
                                                mediaOfEpisode(episode)
                                            }
                                        }
                                    if (selectedList.isNotEmpty()) {
                                        dismissCollectionSheet()
                                        onDownloadSelected(selectedList)
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = "批量下载",
                                fontSize = 13.sp,
                                color = capsuleColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoDetailDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = VideoDetailTextColor.copy(alpha = 0.4f),
    )
}

@Composable
private fun VideoEpisodeStrip(
    episodes: List<InternetVideoEpisode>,
    activeIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    onOpenSheet: () -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex, episodes.size) {
        if (activeIndex in episodes.indices) {
            val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == activeIndex }
            if (!visible) listState.animateScrollToItem(activeIndex)
        }
    }
    Box(
        modifier = Modifier.fillMaxWidth(),
    ) {
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 76.dp),
        ) {
            itemsIndexed(episodes) { index, episode ->
                VideoEpisodeTile(
                    episode = episode,
                    selected = index == activeIndex,
                    enabled = enabled,
                    onClick = { onSelect(index) },
                    modifier = Modifier
                        .width(132.dp)
                        .height(54.dp),
                )
            }
        }
        // 右侧仅对与箭头重合的部分做渐变隐藏，不改变选集按钮本身
        Box(
            modifier = Modifier.matchParentSize(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .offset(x = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .fillMaxHeight()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, Color.White),
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(32.dp)
                        .background(Color.White)
                        .clickable(onClick = onOpenSheet),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = "展开集合",
                        tint = Color(0xFF3A3A3C),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoEpisodeTile(
    episode: InternetVideoEpisode,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    batchMode: Boolean = false,
    checked: Boolean = false,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFFF2F2F4))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = episode.title,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                color = if (selected) Color(0xFF2196F3) else Color(0xFF1B1B1B),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (batchMode) {
                if (checked) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(Color.Black.copy(alpha = 0.18f), RoundedCornerShape(4.dp))
                            .border(1.5.dp, Color.White, RoundedCornerShape(4.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoDetailField(label: String, value: String, onClick: () -> Unit) {
    Text(
        text = "$label：$value",
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = VideoDetailTextColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
    )
}

@Composable
private fun VideoBottomBar(
    downloading: Boolean,
    onShare: () -> Unit,
    onDownload: () -> Unit,
    onCopy: () -> Unit,
    onAddTo: () -> Unit,
) {
    Surface(
        color = Color.White,
        contentColor = VideoPanelTextColor,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VideoBarAction(Icons.Outlined.Share, "分享", enabled = true, onClick = onShare)
                VideoBarAction(Icons.Outlined.Download, "下载", enabled = !downloading, onClick = onDownload)
                VideoBarAction(Icons.Outlined.ContentCopy, "复制", enabled = true, onClick = onCopy)
                VideoBarAction(Icons.Outlined.AddToPhotos, "添加到", enabled = true, onClick = onAddTo)
            }
        }
    }
}

@Composable
private fun VideoBarAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val baseTint = LocalContentColor.current
    val tint = if (enabled) baseTint else baseTint.copy(alpha = 0.35f)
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

@Composable
private fun InternetVideoPlayer(
    url: String,
    referer: String,
    modifier: Modifier,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val player = remember { ExoPlayer.Builder(context).build() }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                onError(error.message ?: "视频播放失败")
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(url, referer, player) {
        val headers = buildMap {
            put("User-Agent", VIDEO_UA)
            if (referer.isNotBlank()) put("Referer", referer)
        }
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(headers)
        val source = ProgressiveMediaSource.Factory(dataSourceFactory)
            .createMediaSource(ExoMediaItem.fromUri(url))
        player.setMediaSource(source)
        player.prepare()
        player.playWhenReady = true
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = true
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                keepScreenOn = true
                this.player = player
            }
        },
        update = { view ->
            if (view.player !== player) view.player = player
        },
        modifier = modifier,
    )
}

/** 根据视频来源生成播放请求所需的 Referer。 */
private fun videoPageReferer(media: InternetMedia, resolvedUrl: String): String {
    val page = media.pageUrl.orEmpty()
    if (!media.bvid.isNullOrBlank() || page.contains("bilibili.com") || resolvedUrl.contains("bilibili")) {
        return "https://www.bilibili.com/"
    }
    val source = page.takeIf { it.startsWith("http") } ?: resolvedUrl
    return runCatching {
        val parsed = URL(source)
        "${parsed.protocol}://${parsed.host}/"
    }.getOrDefault("")
}


