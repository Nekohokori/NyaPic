package com.nyapic.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyapic.core.model.AlbumCard
import com.nyapic.core.model.AlbumInfo
import com.nyapic.core.model.AlbumSourceInfo
import com.nyapic.core.model.InternetMedia
import com.nyapic.core.model.MediaType
import com.nyapic.core.model.NodeKind
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.chromeSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 相册选择器：为给定的节点（文件夹、文件或引用）选择要添加为来源的相册。
 *
 * - 默认“添加为源”：将节点添加为所选相册的来源（无论选中的是相册还是来源）。
 * - 右侧箭头菜单可选择“引用到此 / 剪切到此 / 复制到此”：选中的是来源则处理到该来源，
 *   选中的是相册则处理到该相册的主来源。
 * - 底部可切换到系统相册模式：此时胶囊分为“剪切 / 复制”，直接把节点处理到所选文件夹。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumSourcePickerScreen(
    nodeIds: List<Long>,
    onBack: () -> Unit,
    onFinished: () -> Unit,
    /** 非空时表示复制 Internet 搜索结果图片，胶囊仅保留“复制”。 */
    internetMedia: InternetMedia? = null,
    /** 为 true 时保存该图文图集中的全部图片，并按序号命名。 */
    importAll: Boolean = false,
    /** 非空时按列表批量保存（如视频选集批量下载），并按序号命名。 */
    batchMediaList: List<InternetMedia>? = null,
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val light = !LocalDarkTheme.current

    var albums by remember { mutableStateOf<List<AlbumInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    var sources by remember { mutableStateOf<Map<Long, List<AlbumSourceInfo>>>(emptyMap()) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var selectedSourceId by remember { mutableStateOf<Long?>(null) }
    var saving by remember { mutableStateOf(false) }
    var referring by remember { mutableStateOf(false) }
    var actionMenuExpanded by remember { mutableStateOf(false) }

    // 系统相册模式：直接平铺“包含媒体的文件夹”
    var systemMode by remember { mutableStateOf(false) }
    var systemAlbums by remember { mutableStateOf<List<AlbumCard>>(emptyList()) }
    var systemLoading by remember { mutableStateOf(true) }
    var selectedSystemId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(root) {
        loading = true
        albums = runCatching { repository.albumList(root) }.getOrDefault(emptyList())
        loading = false
    }

    // 展开相册时加载其来源（仅文件夹来源，文件来源不展示）
    LaunchedEffect(expandedId, root) {
        val albumId = expandedId ?: return@LaunchedEffect
        if (sources.containsKey(albumId)) return@LaunchedEffect
        val list = runCatching { repository.albumSources(root, albumId) }
            .getOrDefault(emptyList())
            .filter { it.kind == NodeKind.RealFolder || it.kind == NodeKind.RefFolder }
        sources = sources + (albumId to list)
    }

    LaunchedEffect(systemMode, root) {
        if (!systemMode) return@LaunchedEffect
        systemLoading = true
        var list = runCatching { repository.systemAlbums(root) }.getOrDefault(emptyList())
        if (list.isEmpty()) {
            runCatching { repository.scanSystemAlbums(root, false) }
            list = runCatching { repository.systemAlbums(root) }.getOrDefault(emptyList())
        }
        systemAlbums = list
        systemLoading = false
    }

    // 执行中的系统返回键视为取消
    BackHandler {
        when {
            TransferRunner.running -> TransferRunner.requestCancel()
            ReferenceRunner.running -> ReferenceRunner.requestCancel()
            InternetImportRunner.running -> InternetImportRunner.requestCancel()
            else -> onBack()
        }
    }

    LaunchedEffect(TransferRunner.finished) {
        if (!TransferRunner.finished) return@LaunchedEffect
        delay(250)
        TransferRunner.consumeFinished()
        onFinished()
    }

    LaunchedEffect(InternetImportRunner.finished) {
        if (!InternetImportRunner.finished) return@LaunchedEffect
        delay(250)
        InternetImportRunner.consumeFinished()
        onFinished()
    }

    LaunchedEffect(ReferenceRunner.finished) {
        if (!referring || !ReferenceRunner.finished) return@LaunchedEffect
        delay(250)
        ReferenceRunner.consumeFinished()
        referring = false
        onFinished()
    }

    suspend fun resolveAlbumTarget(albumId: Long): Long? {
        val list = sources[albumId]
            ?: runCatching { repository.albumSources(root, albumId) }
                .getOrDefault(emptyList())
                .filter { it.kind == NodeKind.RealFolder || it.kind == NodeKind.RefFolder }
                .also { sources = sources + (albumId to it) }
        return list.firstOrNull { it.isPrimary }?.nodeId ?: list.firstOrNull()?.nodeId
    }

    // 相册不包含子文件夹：文件操作前把文件夹递归摊平为媒体文件列表
    suspend fun flattenToFiles(ids: List<Long>): List<Long> {
        val out = ArrayList<Long>(ids.size)
        for (id in ids) {
            val info = runCatching { repository.nodeNameAndIsMedia(root, id) }.getOrNull()
            if (info == null || info.second) {
                // 文件（或无法判断类型）直接保留
                out += id
                continue
            }
            val children = runCatching { repository.descendants(root, id, settings.sort) }
                .getOrDefault(emptyList())
            children.forEach { out += it.nodeId }
        }
        return out
    }

    fun hasSelection(): Boolean =
        if (systemMode) selectedSystemId != null else selectedId != null

    fun runTransfer(cut: Boolean) {
        if (systemMode) {
            val systemAlbumId = selectedSystemId ?: return
            scope.launch {
                val target = repository.resolveSystemAlbumTarget(root, systemAlbumId)
                if (target == null) {
                    snackbar?.showSnackbar("无法定位该本地相册")
                    return@launch
                }
                val flat = flattenToFiles(nodeIds)
                if (flat.isEmpty()) return@launch
                TransferRunner.start(
                    repository,
                    root,
                    target.first,
                    flat,
                    cut,
                    settings.sort,
                    targetFolderPath = target.second,
                )
            }
            return
        }
        val albumId = selectedId ?: return
        val sourceId = selectedSourceId
        scope.launch {
            val target = sourceId ?: resolveAlbumTarget(albumId)
            if (target == null) {
                snackbar?.showSnackbar("该相册没有来源文件夹")
                return@launch
            }
            val flat = flattenToFiles(nodeIds)
            if (flat.isEmpty()) return@launch
            TransferRunner.start(repository, root, target, flat, cut, settings.sort)
        }
    }

    fun runReference() {
        val albumId = selectedId ?: return
        val sourceId = selectedSourceId
        scope.launch {
            val target = sourceId ?: resolveAlbumTarget(albumId)
            if (target == null) {
                snackbar?.showSnackbar("该相册没有来源文件夹")
                return@launch
            }
            // 只对摊平后的单个文件建立引用，避免把文件夹引用进相册
            val flat = flattenToFiles(nodeIds)
            if (flat.isEmpty()) return@launch
            referring = true
            ReferenceRunner.start(repository, root, target, flat.map { it to false })
        }
    }

    fun runAddSource() {
        val albumId = selectedId ?: return
        saving = true
        scope.launch {
            runCatching {
                repository.addAlbumSources(root, albumId, nodeIds)
            }
                .onSuccess {
                    // 成功后立即退出选择器；snackbar 是挂起调用，
                    // 等它超时消失会把返回拖后数秒。
                    onFinished()
                }
                .onFailure {
                    saving = false
                    snackbar?.showSnackbar(it.message ?: "添加失败")
                }
        }
    }

    fun runInternetCopy() {
        val media = internetMedia ?: batchMediaList?.firstOrNull() ?: return
        val explicitBatch = batchMediaList
        val batch = !explicitBatch.isNullOrEmpty() || importAll
        val mediaList: List<InternetMedia> = when {
            explicitBatch != null && explicitBatch.isNotEmpty() -> explicitBatch
            importAll -> {
                val urls = media.imageUrls.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    .ifEmpty { listOf(media.imageUrl) }
                urls.map { url -> media.copy(imageUrl = url, downloadUrl = null) }
            }
            else -> listOf(media)
        }
        fun launchImport(targetId: Long?, targetFolderPath: String? = null) {
            if (batch) {
                InternetImportRunner.start(
                    repository = repository,
                    root = root,
                    targetId = targetId,
                    mediaList = mediaList,
                    targetFolderPath = targetFolderPath,
                    numbered = true,
                )
            } else {
                InternetImportRunner.start(
                    repository = repository,
                    root = root,
                    targetId = targetId,
                    media = mediaList.first(),
                    targetFolderPath = targetFolderPath,
                )
            }
        }
        if (systemMode) {
            val systemAlbumId = selectedSystemId ?: return
            scope.launch {
                val target = repository.resolveSystemAlbumTarget(root, systemAlbumId)
                if (target == null) {
                    snackbar?.showSnackbar("无法定位该本地相册")
                    return@launch
                }
                launchImport(target.first, target.second)
            }
            return
        }
        val albumId = selectedId ?: return
        val sourceId = selectedSourceId
        scope.launch {
            val target = sourceId ?: resolveAlbumTarget(albumId)
            if (target == null) {
                snackbar?.showSnackbar("该相册没有来源文件夹")
                return@launch
            }
            launchImport(target)
        }
    }

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        Surface(modifier = Modifier.fillMaxSize(), color = chromeSurface()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "返回",
                            tint = if (light) Color(0xFF1B1B1B) else Color.White,
                            modifier = Modifier.size(33.6.dp),
                        )
                    }
                    Text(
                        text = "添加到相册",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }

                when {
                    (if (systemMode) systemLoading else loading) -> Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }

                    systemMode && systemAlbums.isEmpty() -> EmptyState(
                        Icons.Outlined.PhotoLibrary,
                        "没有系统相册",
                        modifier = Modifier.weight(1f),
                    )

                    !systemMode && albums.isEmpty() -> EmptyState(
                        Icons.Outlined.PhotoLibrary,
                        "还没有相册",
                        modifier = Modifier.weight(1f),
                    )

                    systemMode -> LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        items(systemAlbums, key = { it.nodeId }) { album ->
                            val selected = selectedSystemId == album.nodeId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedSystemId = album.nodeId }
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                        } else {
                                            Color.Transparent
                                        },
                                    )
                                    .padding(horizontal = 16.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(65.52.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                ) {
                                    if (album.coverPath.isNotBlank()) {
                                        ThumbnailImage(
                                            path = album.coverPath,
                                            isVideo = album.coverMediaType == MediaType.Video,
                                            isRef = false,
                                            missing = album.coverMissing,
                                            modifier = Modifier.fillMaxSize(),
                                            rounded = true,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = album.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontSize = 18.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${album.count} 项",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }

                    else -> LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        items(albums, key = { it.id }) { album ->
                            val selected = selectedId == album.id
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedId = album.id
                                            selectedSourceId = null
                                        }
                                        .background(
                                            if (selected) {
                                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                            } else {
                                                Color.Transparent
                                            },
                                        )
                                        .padding(horizontal = 16.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(65.52.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                    ) {
                                        if (album.coverPath.isNotBlank()) {
                                            ThumbnailImage(
                                                path = album.coverPath,
                                                isVideo = album.coverMediaType == MediaType.Video,
                                                isRef = false,
                                                missing = album.coverMissing,
                                                modifier = Modifier.fillMaxSize(),
                                                rounded = true,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Text(
                                        text = album.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontSize = 18.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (selected) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    if (album.folderSourceCount > 1) {
                                        IconButton(
                                            onClick = {
                                                expandedId = if (expandedId == album.id) null else album.id
                                            },
                                        ) {
                                            Icon(
                                                Icons.Filled.ExpandMore,
                                                contentDescription = "展开来源",
                                                modifier = Modifier.rotate(
                                                    if (expandedId == album.id) 180f else 0f,
                                                ),
                                            )
                                        }
                                    }
                                }
                                AnimatedVisibility(
                                    visible = expandedId == album.id,
                                    enter = expandVertically(animationSpec = tween(250)) +
                                        slideInVertically(
                                            animationSpec = tween(250),
                                            initialOffsetY = { fullHeight -> -fullHeight / 4 },
                                        ),
                                    exit = shrinkVertically(animationSpec = tween(250)) +
                                        slideOutVertically(
                                            animationSpec = tween(250),
                                            targetOffsetY = { fullHeight -> -fullHeight / 4 },
                                        ),
                                ) {
                                    val list = sources[album.id].orEmpty()
                                    if (list.isEmpty()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 68.26.dp, top = 4.dp, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "没有来源",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    } else {
                                        // 树形竖线：从相册封面中心向下贯穿所有来源，与 tab2 一致
                                        val lineColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            .copy(alpha = 0.2f)
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .drawBehind {
                                                    val lineX = 48.76.dp.toPx()
                                                    drawRect(
                                                        color = lineColor,
                                                        topLeft = Offset(lineX, 0f),
                                                        size = Size(1.dp.toPx(), size.height),
                                                    )
                                                },
                                        ) {
                                            list.forEach { source ->
                                                val sourceSelected =
                                                    selectedSourceId == source.nodeId
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = 48.76.dp)
                                                        .clickable {
                                                            selectedId = album.id
                                                            selectedSourceId = source.nodeId
                                                        }
                                                        .background(
                                                            if (sourceSelected) {
                                                                MaterialTheme.colorScheme.onSurface
                                                                    .copy(alpha = 0.08f)
                                                            } else {
                                                                Color.Transparent
                                                            },
                                                        )
                                                        .padding(
                                                            start = 19.5.dp,
                                                            end = 16.dp,
                                                            top = 12.dp,
                                                            bottom = 12.dp,
                                                        ),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    FolderGlyph(
                                                        Modifier.size(width = 24.dp, height = 20.dp),
                                                    )
                                                    Spacer(Modifier.width(12.dp))
                                                    Text(
                                                        text = source.name,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontSize = 14.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    if (source.isPrimary) {
                                                        Text(
                                                            text = "主来源",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary,
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                    }
                                                    if (sourceSelected) {
                                                        Icon(
                                                            Icons.Filled.Check,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp),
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
                }

                // 与相册选择器一致：不延伸至屏幕边缘的细线 + 系统相册切换
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
                )
                TextButton(
                    onClick = {
                        systemMode = !systemMode
                        selectedId = null
                        selectedSourceId = null
                        expandedId = null
                        selectedSystemId = null
                        actionMenuExpanded = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                ) {
                    Text(
                        text = if (systemMode) "选择聚合相册" else "选择系统相册",
                        fontSize = 15.sp,
                    )
                }

                val enabled = hasSelection() && !saving &&
                    !TransferRunner.running && !ReferenceRunner.running &&
                    !InternetImportRunner.running
                val capsuleColor = if (enabled) {
                    Color(0xFF3478F6)
                } else {
                    Color(0xFF3478F6).copy(alpha = 0.4f)
                }
                val contentColor = if (enabled) Color.White else Color.White.copy(alpha = 0.75f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
                        .height(50.dp)
                        .clip(CircleShape)
                        .background(capsuleColor),
                ) {
                    if (internetMedia != null) {
                        // Internet 图片只能复制：胶囊仅保留“复制”
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(enabled = enabled) { runInternetCopy() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "复制",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = contentColor,
                            )
                        }
                    } else if (systemMode) {
                        // 系统相册模式：均分为“剪切 / 复制”
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(enabled = enabled) { runTransfer(true) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "剪切",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = contentColor,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(24.dp)
                                    .background(Color.White.copy(alpha = 0.9f)),
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(enabled = enabled) { runTransfer(false) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "复制",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = contentColor,
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(enabled = enabled) { runAddSource() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "添加为源",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = contentColor,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(24.dp)
                                    .background(Color.White.copy(alpha = 0.9f)),
                            )
                            Box(
                                modifier = Modifier
                                    .width(78.dp)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clickable(enabled = enabled) { actionMenuExpanded = true },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.ArrowDropUp,
                                        contentDescription = "更多操作",
                                        tint = contentColor,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                                NyaPopupMenu(
                                    expanded = actionMenuExpanded,
                                    onDismissRequest = { actionMenuExpanded = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("引用到此") },
                                        onClick = {
                                            actionMenuExpanded = false
                                            runReference()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("剪切到此") },
                                        onClick = {
                                            actionMenuExpanded = false
                                            runTransfer(true)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("复制到此") },
                                        onClick = {
                                            actionMenuExpanded = false
                                            runTransfer(false)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (TransferRunner.running) {
        TransferProgressSheet(
            done = TransferRunner.done,
            total = TransferRunner.total,
            onCancel = { TransferRunner.requestCancel() },
            log = TransferRunner.log,
        )
    }

    if (ReferenceRunner.running) {
        TransferProgressSheet(
            done = ReferenceRunner.done,
            total = ReferenceRunner.total,
            onCancel = { ReferenceRunner.requestCancel() },
            log = ReferenceRunner.log,
        )
    }

    if (InternetImportRunner.running) {
        TransferProgressSheet(
            done = InternetImportRunner.done,
            total = InternetImportRunner.total,
            onCancel = { InternetImportRunner.requestCancel() },
            log = InternetImportRunner.log,
        )
    }
}
