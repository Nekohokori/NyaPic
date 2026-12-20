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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import com.nyapic.core.model.MediaType
import com.nyapic.core.model.NodeKind
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.chromeSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 相册目标选择器的操作类型：复制/剪切到相册，或在相册来源内复制引用。 */
sealed interface AlbumTargetAction {
    data class Transfer(val cut: Boolean) : AlbumTargetAction
    data object CopyReference : AlbumTargetAction
}

/**
 * 相册目标选择器：平铺库内全部相册，一行一个。
 * 相册有多个来源时可展开选择具体来源；只选相册时使用其"主来源"（第一个来源）。
 * [AlbumTargetAction.Transfer] 完成复制/剪切，[AlbumTargetAction.CopyReference] 为每个条目
 * 在目标来源内创建引用，完成后回调 [onFinished]，供各调用页面刷新与提示。
 */
/**
 * 选择器底部蓝色胶囊确认按钮：相册选择器、文件夹选择器、复制引用选择器共用，
 * 保证字体、字号、加粗与胶囊尺寸完全一致。
 */
@Composable
fun PickerCapsuleButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        enabled = enabled,
        onClick = onClick,
        modifier = modifier,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF3478F6),
            contentColor = Color.White,
            disabledContainerColor = Color(0xFF3478F6).copy(alpha = 0.4f),
            disabledContentColor = Color.White.copy(alpha = 0.75f),
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumTargetPickerScreen(
    nodeIds: List<Long>,
    action: AlbumTargetAction,
    onBack: () -> Unit,
    onFinished: (TransferOutcome) -> Unit,
    refEntries: List<Pair<Long, Boolean>> = emptyList(),
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val light = !LocalDarkTheme.current
    val cut = (action as? AlbumTargetAction.Transfer)?.cut ?: false

    var albums by remember { mutableStateOf<List<AlbumInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    var sources by remember { mutableStateOf<Map<Long, List<AlbumSourceInfo>>>(emptyMap()) }
    var selectedAlbumId by remember { mutableStateOf<Long?>(null) }
    var selectedSourceId by remember { mutableStateOf<Long?>(null) }
    // 确认后解析目标来源的短暂等待，避免重复点击
    var resolving by remember { mutableStateOf(false) }

    // 系统相册模式：直接平铺“包含媒体的文件夹”，一行一个
    var systemMode by remember { mutableStateOf(false) }
    var systemAlbums by remember { mutableStateOf<List<AlbumCard>>(emptyList()) }
    var systemLoading by remember { mutableStateOf(true) }
    var selectedSystemId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(root) {
        loading = true
        // 只有包含文件夹来源的相册才能作为复制/剪切目标；纯媒体来源的相册不参与选择
        albums = runCatching {
            repository.albumList(root).filter { it.folderSourceCount > 0 }
        }.getOrDefault(emptyList())
        loading = false
    }

    // 展开相册时加载其来源
    LaunchedEffect(expandedId, root) {
        val albumId = expandedId ?: return@LaunchedEffect
        if (sources.containsKey(albumId)) return@LaunchedEffect
        val list = runCatching { repository.albumSources(root, albumId) }
            .getOrDefault(emptyList())
            .filter { it.isFolderSource() }
        sources = sources + (albumId to list)
    }

    // 进入系统相册模式时加载全机系统相册（与“系统相册”入口范围一致）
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

    // 确定时执行的操作：复制引用，或复制/剪切到目标文件夹
    suspend fun executeTarget(target: Long, fromSystemAlbums: Boolean = false) {
        when (action) {
            is AlbumTargetAction.CopyReference -> ReferenceRunner.start(
                repository = repository,
                root = root,
                targetId = target,
                entries = refEntries,
            )

            is AlbumTargetAction.Transfer -> {
                // 系统相册不包含引用：目标是系统相册时跳过引用类条目。
                // “复制本体”已在调用前把引用解析为源文件，因此不会在这里被跳过。
                val ids = if (fromSystemAlbums) {
                    nodeIds.filterNot { id ->
                        runCatching { repository.nodeIsRef(root, id) }.getOrDefault(false)
                    }
                } else {
                    nodeIds
                }
                if (ids.isEmpty()) {
                    snackbar?.showSnackbar("引用条目已跳过")
                } else if (fromSystemAlbums) {
                    val resolved = repository.resolveSystemAlbumTarget(root, target)
                    if (resolved == null) {
                        snackbar?.showSnackbar("无法定位该本地相册")
                    } else {
                        TransferRunner.start(
                            repository = repository,
                            root = root,
                            targetId = resolved.first,
                            nodeIds = ids,
                            cut = action.cut,
                            sort = settings.sort,
                            targetFolderPath = resolved.second,
                        )
                    }
                } else {
                    TransferRunner.start(
                        repository = repository,
                        root = root,
                        targetId = target,
                        nodeIds = ids,
                        cut = action.cut,
                        sort = settings.sort,
                    )
                }
            }
        }
    }

    // 执行中系统返回键视为取消
    BackHandler {
        when {
            TransferRunner.running -> TransferRunner.requestCancel()
            ReferenceRunner.running -> ReferenceRunner.requestCancel()
            else -> onBack()
        }
    }

    LaunchedEffect(TransferRunner.finished) {
        if (!TransferRunner.finished) return@LaunchedEffect
        delay(250)
        val outcome = TransferOutcome(
            done = TransferRunner.done,
            total = TransferRunner.total,
            cancelled = TransferRunner.cancelled,
            failed = TransferRunner.failed,
            cut = cut,
        )
        TransferRunner.consumeFinished()
        onFinished(outcome)
    }

    LaunchedEffect(ReferenceRunner.finished) {
        if (action !is AlbumTargetAction.CopyReference) return@LaunchedEffect
        if (!ReferenceRunner.finished) return@LaunchedEffect
        delay(250)
        val outcome = TransferOutcome(
            done = ReferenceRunner.done,
            total = ReferenceRunner.total,
            cancelled = ReferenceRunner.cancelled,
            failed = ReferenceRunner.failed,
            cut = false,
        )
        ReferenceRunner.consumeFinished()
        onFinished(outcome)
    }

    // 选择器内的所有操作都不显示水波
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
                    text = "选择相册",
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
                        val selected = selectedAlbumId == album.id
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedAlbumId = album.id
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
                                    // 树形竖线：从相册封面中心向下贯穿所有来源。
                                    // 直接在 Column 上绘制，高度等于来源列表本身，无需 matchParentSize。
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
                                                        // 选中高亮从树形竖线（48.76dp）开始，延伸到屏幕最右侧
                                                        .padding(start = 48.76.dp)
                                                        .clickable {
                                                            selectedAlbumId = album.id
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

            // 列表与切换按钮之间用不延伸至屏幕边缘的细线分隔
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
            )
            TextButton(
                // 复制引用不能切换到系统相册（系统相册不包含引用条目）
                enabled = action !is AlbumTargetAction.CopyReference,
                onClick = {
                    systemMode = !systemMode
                    selectedAlbumId = null
                    selectedSourceId = null
                    expandedId = null
                    selectedSystemId = null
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

            PickerCapsuleButton(
                text = when {
                    action is AlbumTargetAction.CopyReference -> "复制"
                    cut -> "剪切"
                    else -> "复制"
                },
                enabled = (if (systemMode) selectedSystemId != null else selectedAlbumId != null) &&
                    !TransferRunner.running && !ReferenceRunner.running && !resolving,
                onClick = {
                    if (systemMode) {
                        val target = selectedSystemId ?: return@PickerCapsuleButton
                        scope.launch { executeTarget(target, fromSystemAlbums = true) }
                    } else {
                        val albumId = selectedAlbumId ?: return@PickerCapsuleButton
                        scope.launch {
                            resolving = true
                            // 选择相册本身时使用主来源（第一个文件夹来源）
                            val list = sources[albumId]
                                ?: runCatching { repository.albumSources(root, albumId) }
                                    .getOrDefault(emptyList())
                                    .filter { it.isFolderSource() }
                                    .also { sources = sources + (albumId to it) }
                            // 选择相册本身时使用主来源；未指派主来源则默认第一个来源
                            val target = selectedSourceId
                                ?: (list.firstOrNull { it.isPrimary } ?: list.firstOrNull())?.nodeId
                            resolving = false
                            if (target == null) {
                                snackbar?.showSnackbar("该相册没有来源文件夹")
                                return@launch
                            }
                            executeTarget(target)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
                    .height(50.dp),
            )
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
    }
}

/** 只有文件夹来源可以作为复制/剪切目标，纯媒体来源不展示。 */
private fun AlbumSourceInfo.isFolderSource(): Boolean =
    kind == NodeKind.RealFolder || kind == NodeKind.RefFolder
