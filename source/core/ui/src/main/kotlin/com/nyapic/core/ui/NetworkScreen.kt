package com.nyapic.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed as listItemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nyapic.core.data.DriverPluginInfo
import com.nyapic.core.data.DriverPlugins
import com.nyapic.core.model.InternetMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch



/** 搜索结果的展示视图。 */
enum class SearchResultView(val label: String) {
    Wall("媒体墙"),
    List("列表"),
}

/** 搜索框高度：原 52dp 的 3/4。 */
private val SearchBoxHeight = 39.dp

private fun lerpDp(start: Dp, end: Dp, fraction: Float): Dp =
    start + (end - start) * fraction.coerceIn(0f, 1f)

private fun defaultViewOf(plugin: DriverPluginInfo?): SearchResultView =
    if (plugin?.defaultView.equals("list", ignoreCase = true)) SearchResultView.List else SearchResultView.Wall

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkTabScreen(
    bottomPadding: Dp,
    state: NetworkTabState,
    pluginVersion: Int = 0,
    onOpenViewer: (InternetMedia) -> Unit = {},
    onOpenPlugins: () -> Unit = {},
) {
    val scope = state.scope
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val pluginManager = remember(context) { DriverPlugins.get(context) }
    val plugins = remember(pluginVersion, pluginManager) { pluginManager.listPlugins() }
    var driverId by state.driverId
    val driver: DriverPluginInfo? = plugins.firstOrNull { it.id == driverId } ?: plugins.firstOrNull()
    var viewMode by state.viewMode
    LaunchedEffect(plugins, driverId) {
        val current = driver ?: return@LaunchedEffect
        if (!state.viewModeInitialized) {
            state.viewModeInitialized = true
            viewMode = defaultViewOf(current)
        }
        if (current.id != driverId) {
            driverId = current.id
            pluginManager.setSelectedDriverId(current.id)
            viewMode = defaultViewOf(current)
        }
    }
    var query by state.query
    var submitted by state.submittedQuery
    var inResults by state.inResults
    var loading by state.loading
    var loadingMore by state.loadingMore
    var loadMoreFailed by state.loadMoreFailed
    var hasMore by state.hasMore
    var error by state.error
    var results by state.results
    var nextPage by state.nextPage
    var showDriverMenu by remember { mutableStateOf(false) }
    var showViewMenu by remember { mutableStateOf(false) }

    fun exitResults() {
        showViewMenu = false
        focusManager.clearFocus()
        inResults = false
    }

    /** 立即进入查看器，图集的完整图片由查看器异步加载。 */
    fun openMedia(media: InternetMedia) {
        onOpenViewer(media)
    }

    fun loadMore() {
        if (loading || loadingMore || loadMoreFailed || !hasMore || !inResults) return
        val keyword = submitted
        if (keyword.isBlank()) return
        val page = nextPage
        val seq = state.searchSeq.value
        val searchDriverId = driver?.id ?: run {
            loadMoreFailed = true
            return
        }
        loadMoreFailed = false
        loadingMore = true
        scope.launch {
            try {
                val urls = pluginManager.search(searchDriverId, keyword, page)
                if (seq != state.searchSeq.value) return@launch
                if (urls.isEmpty()) {
                    hasMore = false
                } else {
                    val merged = LinkedHashMap<String, InternetMedia>()
                    results.forEach { merged[it.imageUrl] = it }
                    val before = merged.size
                    urls.forEach { merged.putIfAbsent(it.imageUrl, it) }
                    if (merged.size > before) {
                        results = merged.values.toList()
                        nextPage = page + 1
                    } else {
                        hasMore = false
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                if (seq == state.searchSeq.value) loadMoreFailed = true
            } finally {
                if (seq == state.searchSeq.value) loadingMore = false
            }
        }
    }

    fun submitSearch(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return
        showDriverMenu = false
        showViewMenu = false
        focusManager.clearFocus()
        submitted = trimmed
        inResults = true
        loading = true
        loadingMore = false
        loadMoreFailed = false
        hasMore = true
        nextPage = 1
        error = null
        results = emptyList()
        state.searchSeq.value += 1
        val seq = state.searchSeq.value
        val searchDriverId = driver?.id
        scope.launch {
            try {
                if (searchDriverId == null) error("暂无可用驱动插件，请点击右上角添加插件")
                val urls = pluginManager.search(searchDriverId, trimmed, 0)
                if (seq == state.searchSeq.value) {
                    results = urls
                    hasMore = urls.isNotEmpty()
                    error = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                if (seq == state.searchSeq.value) {
                    error = failure.message ?: "搜索失败，请检查网络连接后重试"
                }
            } finally {
                if (seq == state.searchSeq.value) loading = false
            }
        }
    }

    BackHandler(enabled = inResults) { exitResults() }

    val transition = updateTransition(targetState = inResults, label = "networkTransition")
    val progress by transition.animateFloat(
        transitionSpec = { tween(durationMillis = 340, easing = FastOutSlowInEasing) },
        label = "networkProgress",
    ) { if (it) 1f else 0f }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val density = LocalDensity.current
    val mediaGap = with(density) { 2.toDp() }
    var driverHeight by remember { mutableStateOf(48.dp) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().clipToBounds()) {
        val maxWidth = this.maxWidth
        val maxHeight = this.maxHeight
        // 顶部标题：与浏览 Tab 顶栏库名的垂直位置、字号和粗细保持一致，进入结果时渐隐
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(y = statusBarTop)
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 16.dp)
                .alpha((1f - progress).coerceIn(0f, 1f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "internet搜索",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            IconButton(
                onClick = onOpenPlugins,
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Extension,
                    contentDescription = "插件管理",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        // 搜索框：初始位于屏幕垂直中央，进入结果后移动到顶部状态栏下方
        val resultSearchTop = statusBarTop + 8.dp
        val searchTop = lerpDp(maxHeight / 2 - SearchBoxHeight / 2, resultSearchTop, progress)
        // 进入结果时左右两侧收缩，为返回按钮与更多按钮让出位置
        val horizontalInset = lerpDp(24.dp, 52.dp, progress)
        // 驱动 logo 与搜索框的距离为原来的 2 倍
        val driverGap = 24.dp
        val driverTop = searchTop - driverHeight - driverGap

        // 搜索结果层：位于搜索框下方，从下方平移渐显；滚动区域裁剪在自身范围内，不会盖住搜索框
        val resultsTop = resultSearchTop + SearchBoxHeight + 12.dp
        val showResultsLayer = inResults || progress > 0.001f
        if (showResultsLayer) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = resultsTop)
                    .graphicsLayer {
                        alpha = progress.coerceIn(0f, 1f)
                        translationY = (1f - progress.coerceIn(0f, 1f)) * 96.dp.toPx()
                    },
            ) {
                when {
                    loading -> Box(
                        modifier = Modifier.fillMaxSize().padding(bottom = bottomPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }

                    error != null -> Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = bottomPadding, start = 32.dp, end = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = error ?: "搜索失败",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = { submitSearch(submitted) }) { Text("重试") }
                    }

                    results.isEmpty() -> EmptyState(
                        icon = Icons.Filled.ImageSearch,
                        text = "没有找到相关图片",
                        modifier = Modifier.padding(bottom = bottomPadding),
                    )

                    else -> {
                        val gridState = state.gridState
                        val listState = state.listState
                        val list = results
                        val nearEnd by remember(list.size, viewMode) {
                            derivedStateOf {
                                val last = when (viewMode) {
                                    SearchResultView.Wall ->
                                        gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                    SearchResultView.List ->
                                        listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                }
                                list.isNotEmpty() && last >= list.size - 8
                            }
                        }
                        LaunchedEffect(nearEnd, list.size, loadingMore, loadMoreFailed, hasMore, loading) {
                            if (nearEnd && !loadingMore && !loadMoreFailed && hasMore && !loading && inResults) {
                                loadMore()
                            }
                        }
                        LaunchedEffect(state.searchSeq.value) {
                            if (state.lastScrolledSeq != state.searchSeq.value) {
                                state.lastScrolledSeq = state.searchSeq.value
                                if (viewMode == SearchResultView.List) {
                                    listState.scrollToItem(0)
                                } else {
                                    gridState.scrollToItem(0)
                                }
                            }
                        }
                        val showFooter = loadMoreFailed || loadingMore || !hasMore
                        val retryLoadMore: () -> Unit = {
                            loadMoreFailed = false
                            loadMore()
                        }
                        when (viewMode) {
                            SearchResultView.Wall -> LazyVerticalGrid(
                                columns = GridCells.Fixed(4),
                                state = gridState,
                                modifier = Modifier.fillMaxSize().clipToBounds(),
                                contentPadding = PaddingValues(
                                    start = mediaGap,
                                    top = mediaGap,
                                    end = mediaGap,
                                    bottom = bottomPadding + mediaGap,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(mediaGap),
                                verticalArrangement = Arrangement.spacedBy(mediaGap),
                            ) {
                                itemsIndexed(
                                    items = list,
                                    key = { index, media -> "$index:${media.imageUrl}" },
                                ) { _, media ->
                                    Box(
                                        modifier = Modifier
                                            .aspectRatio(1f)
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .clickable { openMedia(media) },
                                    ) {
                                        AsyncImage(
                                            model = media.imageUrl,
                                            contentDescription = media.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        if (media.isVideo) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.Center)
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.35f)),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.PlayArrow,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                            media.durationSeconds?.let { seconds ->
                                                Text(
                                                    text = formatVideoDuration(seconds),
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(2.dp)
                                                        .background(
                                                            Color.Black.copy(alpha = 0.55f),
                                                            RoundedCornerShape(3.dp),
                                                        )
                                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                                if (showFooter) {
                                    item(
                                        key = "search-footer",
                                        span = { GridItemSpan(maxLineSpan) },
                                    ) {
                                        SearchResultFooter(
                                            loadMoreFailed = loadMoreFailed,
                                            loadingMore = loadingMore,
                                            hasMore = hasMore,
                                            onRetry = retryLoadMore,
                                        )
                                    }
                                }
                            }

                            SearchResultView.List -> {
                                val horizontalPadding = 16.dp
                                val thumbnailWidth = 120.dp
                                val thumbnailGap = 12.dp
                                val dividerStart = horizontalPadding + thumbnailWidth + thumbnailGap
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize().clipToBounds(),
                                    contentPadding = PaddingValues(
                                        top = 4.dp,
                                        bottom = bottomPadding + 8.dp,
                                    ),
                                ) {
                                    listItemsIndexed(
                                        items = list,
                                        key = { index, media -> "list:$index:${media.imageUrl}" },
                                    ) { index, media ->
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { openMedia(media) }
                                                    .padding(horizontal = horizontalPadding, vertical = 10.dp),
                                                verticalAlignment = Alignment.Top,
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(thumbnailWidth)
                                                        .aspectRatio(1.618f)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                                ) {
                                                    AsyncImage(
                                                        model = media.imageUrl,
                                                        contentDescription = media.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                    if (media.isVideo) {
                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.Center)
                                                                .size(30.dp)
                                                                .clip(CircleShape)
                                                                .background(Color.Black.copy(alpha = 0.35f)),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Filled.PlayArrow,
                                                                contentDescription = null,
                                                                tint = Color.White,
                                                                modifier = Modifier.size(20.dp),
                                                            )
                                                        }
                                                    }
                                                }
                                                Spacer(Modifier.width(thumbnailGap))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = media.title?.takeIf { it.isNotBlank() } ?: "解析失败",
                                                        fontSize = 15.sp,
                                                        lineHeight = 20.sp,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 3,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Spacer(Modifier.height(6.dp))
                                                    val meta = when {
                                                        media.isVideo -> media.durationSeconds
                                                            ?.let { formatVideoDuration(it) } ?: "无法解析"
                                                        media.width != null && media.height != null ->
                                                            "${media.width} × ${media.height}"
                                                        else -> "无法解析"
                                                    }
                                                    Text(
                                                        text = meta,
                                                        fontSize = 12.sp,
                                                        lineHeight = 15.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.outline,
                                                        modifier = Modifier
                                                            .border(
                                                                1.dp,
                                                                MaterialTheme.colorScheme.outline,
                                                                RoundedCornerShape(3.dp),
                                                            )
                                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                                    )
                                                }
                                            }
                                            if (index < list.lastIndex) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(
                                                        start = dividerStart,
                                                        end = horizontalPadding,
                                                    ),
                                                    thickness = 0.5.dp,
                                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                                )
                                            }
                                        }
                                    }
                                    if (showFooter) {
                                        item(key = "list-search-footer") {
                                            SearchResultFooter(
                                                loadMoreFailed = loadMoreFailed,
                                                loadingMore = loadingMore,
                                                hasMore = hasMore,
                                                onRetry = retryLoadMore,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 搜索驱动 logo：仅显示驱动 logo，无点击水波；进入结果时随搜索框上移并渐隐
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = driverTop)
                .padding(horizontal = 12.dp)
                .onSizeChanged { driverHeight = with(density) { it.height.toDp() } }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !inResults,
                ) { showDriverMenu = true }
                .alpha((1f - progress).coerceIn(0f, 1f)),
        ) {
            val logoBitmap = rememberPluginLogo(driver?.logo)
            if (logoBitmap != null) {
                val logoScale = driver?.logoScale ?: 1f
                val aspect = logoBitmap.width.toFloat() / logoBitmap.height.coerceAtLeast(1)
                val side = 64.dp * logoScale
                val logoModifier = if (aspect >= 1f) {
                    Modifier.size(width = side, height = side / aspect)
                } else {
                    Modifier.size(width = side * aspect, height = side)
                }
                Image(
                    bitmap = logoBitmap,
                    contentDescription = driver?.name ?: "",
                    contentScale = ContentScale.Fit,
                    modifier = logoModifier,
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Extension,
                    contentDescription = driver?.name ?: "暂无驱动插件",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(48.dp),
                )
            }
            NyaPopupMenu(
                expanded = showDriverMenu,
                onDismissRequest = { showDriverMenu = false },
            ) {
                if (plugins.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text("暂无驱动插件，点击添加") },
                        onClick = {
                            showDriverMenu = false
                            onOpenPlugins()
                        },
                    )
                } else {
                    plugins.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(if (item.id == driver?.id) "✓ ${item.name}" else item.name) },
                            onClick = {
                                driverId = item.id
                                viewMode = defaultViewOf(item)
                                state.viewModeInitialized = true
                                pluginManager.setSelectedDriverId(item.id)
                                showDriverMenu = false
                            },
                        )
                    }
                }
            }
        }

        // 长胶囊搜索框：灰色描边，右侧内置无背景搜索按钮
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = horizontalInset, y = searchTop)
                .width(maxWidth - horizontalInset * 2)
                .height(SearchBoxHeight)
                .clip(RoundedCornerShape(SearchBoxHeight / 2))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(SearchBoxHeight / 2))
                .padding(start = 18.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch(query) }),
                modifier = Modifier.weight(1f),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = "搜索图片",
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            val searchEnabled = query.isNotBlank()
            Box(
                modifier = Modifier
                    .size(35.dp)
                    .clip(CircleShape)
                    .clickable(enabled = searchEnabled) { submitSearch(query) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "搜索",
                    tint = if (searchEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // 返回按钮：从屏幕左边缘平移出现
        if (progress > 0.001f) {
            val buttonSize = 48.dp
            val buttonTop = searchTop + (SearchBoxHeight - buttonSize) / 2
            val buttonAlpha = progress.coerceIn(0f, 1f)
            val backX = lerpDp(-buttonSize, 0.dp, progress)
            IconButton(
                onClick = { exitResults() },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = backX, y = buttonTop)
                    .alpha(buttonAlpha),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(33.6.dp),
                )
            }

            // 更多按钮：从右侧平移出现，打开显示视图菜单
            val moreX = lerpDp(maxWidth, maxWidth - buttonSize, progress)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = moreX, y = buttonTop)
                    .alpha(buttonAlpha),
            ) {
                IconButton(onClick = { showViewMenu = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "更多",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                NyaPopupMenu(
                    expanded = showViewMenu,
                    onDismissRequest = { showViewMenu = false },
                ) {
                    SearchResultView.entries.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(if (viewMode == item) "✓ ${item.label}" else item.label) },
                            onClick = {
                                viewMode = item
                                state.viewModeInitialized = true
                                showViewMenu = false
                            },
                        )
                    }
                }
            }
        }

    }
}

@Composable
private fun SearchResultFooter(
    loadMoreFailed: Boolean,
    loadingMore: Boolean,
    hasMore: Boolean,
    onRetry: () -> Unit,
) {
    when {
        loadMoreFailed -> TextButton(
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("加载失败，点击重试") }

        loadingMore -> Box(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                strokeWidth = 2.5.dp,
            )
        }

        !hasMore -> Text(
            text = "没有更多了",
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            fontSize = 13.sp,
        )
    }
}

private fun formatVideoDuration(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val secs = safe % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, secs)
    } else {
        "%d:%02d".format(minutes, secs)
    }
}
