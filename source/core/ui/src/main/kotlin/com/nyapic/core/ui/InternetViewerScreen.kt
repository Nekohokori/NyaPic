package com.nyapic.core.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.AddToPhotos
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nyapic.core.data.DriverPlugins
import com.nyapic.core.data.InternetDownload
import com.nyapic.core.model.InternetMedia
import com.nyapic.core.ui.theme.viewerSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val PanelTextColor = Color(0xFF1B1B1B)
private val DetailTextColor = Color(0xFF8E8E93)

/**
 * Internet 媒体查看页：点击网络搜索结果后以统一二级页面过渡打开。
 * 顶部白色安全区 + 中间图片区域（灰色底）+ 下方白色详情区与工具栏。
 */
@Composable
fun InternetViewerScreen(
    media: InternetMedia,
    searchQuery: String = "",
    onGalleryLoaded: (List<String>) -> Unit = {},
    onCurrentImageChanged: (String) -> Unit = {},
    onBack: () -> Unit,
    onCopy: () -> Unit,
    onAddTo: () -> Unit,
    onDownloadAll: () -> Unit = {},
) {
    val context = LocalContext.current
    val pluginManager = remember(context) { DriverPlugins.get(context) }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var galleryUrls by remember(media) { mutableStateOf<List<String>>(emptyList()) }
    var loadingGallery by remember(media) {
        mutableStateOf(
            !media.articleId.isNullOrBlank() && pluginManager.hasGallery(media.pluginId),
        )
    }

    // 进入查看页后异步补齐插件提供的完整图集，不阻塞页面打开
    LaunchedEffect(media) {
        val articleId = media.articleId?.takeIf { it.isNotBlank() }
        if (articleId == null || !pluginManager.hasGallery(media.pluginId)) {
            loadingGallery = false
            return@LaunchedEffect
        }
        val gallery = try {
            pluginManager.fetchGallery(media.pluginId, articleId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            emptyList()
        }
        loadingGallery = false
        if (gallery.isNotEmpty()) {
            galleryUrls = gallery
            onGalleryLoaded(gallery)
        }
    }

    val pages = remember(media, galleryUrls) {
        val ordered = buildList {
            if (galleryUrls.isNotEmpty()) {
                galleryUrls.forEach { url ->
                    val trimmed = url.trim()
                    if (trimmed.isNotEmpty()) add(trimmed)
                }
            } else {
                media.imageUrl.trim().takeIf { it.isNotEmpty() }?.let(::add)
                media.imageUrls.forEach { url ->
                    val trimmed = url.trim()
                    if (trimmed.isNotEmpty()) add(trimmed)
                }
            }
        }.distinct()
        if (ordered.isEmpty()) listOf(media.imageUrl) else ordered
    }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val currentPage = pagerState.currentPage.coerceIn(0, pages.lastIndex)
    val currentImageUrl = pages.getOrElse(currentPage) { media.imageUrl }
    LaunchedEffect(currentImageUrl) {
        if (currentImageUrl.isNotBlank()) onCurrentImageChanged(currentImageUrl)
    }

    // 翻页指示器窗口：最多显示 5 个圆球，当前页尽量保持在中间位置（第 2～4 个）。
    // 带滞回：当前页位于第 3 个时，翻到第 2/4 个先不换球，再翻页才平移并渐隐/渐显。
    var indicatorStart by remember(pages.size) { mutableIntStateOf(0) }
    LaunchedEffect(currentPage, pages.size) {
        val total = pages.size
        if (total <= 5) {
            indicatorStart = 0
            return@LaunchedEffect
        }
        val maxStart = total - 5
        var start = indicatorStart.coerceIn(0, maxStart)
        val slot = currentPage - start
        when {
            slot < 1 -> start = (currentPage - 1).coerceIn(0, maxStart)
            slot > 3 -> start = (currentPage - 3).coerceIn(0, maxStart)
        }
        indicatorStart = start
    }
    val animatedStart by animateFloatAsState(
        targetValue = indicatorStart.toFloat(),
        animationSpec = tween(durationMillis = 240),
        label = "indicatorWindowStart",
    )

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

    fun shareUrl() {
        try {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, currentImageUrl)
            }
            context.startActivity(Intent.createChooser(send, "分享链接"))
        } catch (failure: Throwable) {
            notify(failure.message ?: "无法打开分享菜单")
        }
    }

    fun downloadImage() {
        if (downloading) return
        downloading = true
        scope.launch {
            val resolver = context.contentResolver
            val temp = java.io.File(context.cacheDir, "internet_download_${System.currentTimeMillis()}.tmp")
            var uri: android.net.Uri? = null
            try {
                // 先尝试高清原图，失败后回退到放大参数的代理图/缩略图
                val pageMedia = if (currentImageUrl == media.imageUrl) {
                    media
                } else {
                    media.copy(imageUrl = currentImageUrl, downloadUrl = null)
                }
                val actualUrl = InternetDownload.downloadBest(pageMedia, temp)
                val name = InternetDownload.suggestedFileName(media.title, actualUrl)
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

    val titleText = media.title?.trim().orEmpty().ifBlank { "无法解析" }
    val imageUrlText = currentImageUrl.trim().ifBlank { "无法解析" }
    val pageUrlText = media.pageUrl?.trim().orEmpty().ifBlank { "无法解析" }
    val resolutionText = if (media.width != null && media.height != null) {
        "${media.width} × ${media.height}"
    } else {
        "无法解析"
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color.White)) {
        val screenHeight = maxHeight
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val topHeight = statusBarTop + 54.dp
        val bottomHeight = screenHeight / 3
        val imageHeight = screenHeight - topHeight - bottomHeight

        // 顶部白色安全区：高度与普通顶栏一致（状态栏 + 54dp）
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
                        tint = PanelTextColor,
                        modifier = Modifier.size(33.6.dp),
                    )
                }
                // 搜索该条目时的搜索词：样式、字号与普通媒体查看页顶栏文件名一致
                Text(
                    text = searchQuery,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = PanelTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
            }
        }

        // 图片显示区域：灰色底与普通媒体查看页背景一致，图片不能铺到处露出灰色
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = topHeight)
                .height(if (imageHeight > 0.dp) imageHeight else 0.dp)
                .background(viewerSurface()),
            contentAlignment = Alignment.Center,
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = pages.size > 1,
                modifier = Modifier.fillMaxSize(),
            ) { pageIndex ->
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = pages.getOrElse(pageIndex) { currentImageUrl },
                        contentDescription = titleText,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            if (loadingGallery) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(36.dp),
                        strokeWidth = 3.dp,
                        color = Color.White,
                    )
                }
            }
        }

        // 下方白色信息区：高度为屏幕自下而上的 1/3
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(bottomHeight)
                .background(Color.White),
        ) {
            if (pages.size > 1) {
                // 翻页指示：位于图片显示区下方的白色区域内，
                // 所有圆球随翻页平移，使当前页对应的圆球始终位于水平中央
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .height(22.dp),
                ) {
                    val total = pages.size
                    if (total <= 1) return@Canvas
                    val centerX = size.width / 2f
                    val centerY = size.height / 2f
                    val spacing = 8.dp.toPx()
                    val normalRadius = 2.6.dp.toPx()
                    val edgeRadius = 2.0.dp.toPx()
                    val activeColor = Color(0xFF2196F3)
                    val inactiveColor = Color(0xFFBDBDBD)
                    val activePage = currentPage.coerceIn(0, total - 1)
                    if (total <= 5) {
                        for (slot in 0 until total) {
                            val x = centerX + (slot - (total - 1) / 2f) * spacing
                            drawCircle(
                                color = if (slot == activePage) activeColor else inactiveColor,
                                radius = normalRadius,
                                center = Offset(x, centerY),
                            )
                        }
                        return@Canvas
                    }
                    // 使用动画中的窗口起点，使旧球平移并渐隐、新球渐显
                    val start = animatedStart
                    val windowEnd = indicatorStart + 4
                    val firstPage = kotlin.math.floor(start).toInt() - 1
                    val lastPage = kotlin.math.ceil(start).toInt() + 5
                    for (page in firstPage..lastPage) {
                        if (page < 0 || page >= total) continue
                        val slot = page - start
                        if (slot < -1f || slot > 5f) continue
                        val outside = when {
                            slot < 0f -> -slot
                            slot > 4f -> slot - 4f
                            else -> 0f
                        }
                        val alpha = (1f - outside).coerceIn(0f, 1f)
                        if (alpha <= 0.01f) continue
                        val inTargetWindow = page in indicatorStart..windowEnd
                        val isEdgeInTarget = inTargetWindow && (
                            (page == indicatorStart && indicatorStart > 0) ||
                                (page == windowEnd && windowEnd < total - 1)
                            )
                        val radius = if (!inTargetWindow || isEdgeInTarget) edgeRadius else normalRadius
                        val color = (if (page == activePage) activeColor else inactiveColor)
                            .copy(alpha = alpha)
                        drawCircle(
                            color = color,
                            radius = radius,
                            center = Offset(centerX + (slot - 2f) * spacing, centerY),
                        )
                    }
                }
            }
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
                    color = PanelTextColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable {
                            copyDetail(
                                "标题",
                                media.title?.trim().orEmpty().ifBlank { "无法解析" },
                            )
                        },
                )
                DetailDivider()
                DetailField("资源链接", imageUrlText) { copyDetail("资源链接", imageUrlText) }
                DetailDivider()
                DetailField("原站链接", pageUrlText) { copyDetail("原站链接", pageUrlText) }
                DetailDivider()
                DetailField("分辨率", resolutionText) { copyDetail("分辨率", resolutionText) }
                if (!loadingGallery && pages.size > 1) {
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .align(Alignment.Start)
                            .clip(CircleShape)
                            .border(1.dp, Color(0xFF2196F3), CircleShape)
                            .clickable(onClick = onDownloadAll)
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "全部下载",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF2196F3),
                        )
                    }
                }
            }
            InternetViewerBottomBar(
                downloading = downloading,
                onShare = { shareUrl() },
                onDownload = { downloadImage() },
                onCopy = onCopy,
                onAddTo = onAddTo,
            )
        }
    }
}

/** 不延伸到屏幕边缘的灰色细分隔线（位于详情区内边距之内）。 */
@Composable
private fun DetailDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = DetailTextColor.copy(alpha = 0.4f),
    )
}

@Composable
private fun DetailField(label: String, value: String, onClick: () -> Unit) {
    Text(
        text = "$label：$value",
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = DetailTextColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
    )
}

/** 工具栏：布局、图标与文字尺寸与普通媒体查看页的工具栏保持一致。 */
@Composable
private fun InternetViewerBottomBar(
    downloading: Boolean,
    onShare: () -> Unit,
    onDownload: () -> Unit,
    onCopy: () -> Unit,
    onAddTo: () -> Unit,
) {
    Surface(
        color = Color.White,
        contentColor = PanelTextColor,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InternetViewerBarAction(
                    Icons.Outlined.Share,
                    "分享",
                    enabled = true,
                    onClick = onShare,
                )
                InternetViewerBarAction(
                    Icons.Outlined.Download,
                    "下载",
                    enabled = !downloading,
                    onClick = onDownload,
                )
                InternetViewerBarAction(
                    Icons.Outlined.ContentCopy,
                    "复制",
                    enabled = true,
                    onClick = onCopy,
                )
                InternetViewerBarAction(
                    Icons.Outlined.AddToPhotos,
                    "添加到",
                    enabled = true,
                    onClick = onAddTo,
                )
            }
        }
    }
}

@Composable
private fun InternetViewerBarAction(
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
