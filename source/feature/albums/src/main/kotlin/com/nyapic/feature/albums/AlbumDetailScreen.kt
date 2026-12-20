package com.nyapic.feature.albums

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.nyapic.core.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import com.nyapic.core.model.AlbumInfo
import com.nyapic.core.model.AlbumSourceInfo
import com.nyapic.core.model.MediaItem
import com.nyapic.core.model.MediaType
import com.nyapic.core.model.SortField
import com.nyapic.core.model.SortSpec
import com.nyapic.core.model.TagInfo
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.DeleteConfirmDialog
import com.nyapic.core.ui.deleteSelectedDialogSpec
import com.nyapic.core.ui.BottomBarHeight
import com.nyapic.core.ui.AlbumDetailState
import com.nyapic.core.ui.EditBarState
import com.nyapic.core.ui.EditBarStyle
import com.nyapic.core.ui.EditBottomBar
import com.nyapic.core.ui.EmptyState
import com.nyapic.core.ui.ErrorState
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.LocalTopBarScrimActive
import com.nyapic.core.ui.MediaGrid
import com.nyapic.core.ui.MediaGroupBy
import com.nyapic.core.ui.NyaIcons
import com.nyapic.core.ui.NameInputDialog
import com.nyapic.core.ui.NyaFilterSheet
import com.nyapic.core.ui.NyaMenuDivider
import com.nyapic.core.ui.NyaPopupMenu
import com.nyapic.core.ui.NyaSubMenu
import com.nyapic.core.ui.NyaTagBar
import com.nyapic.core.ui.groupedMediaItems
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.MediaClipMode
import com.nyapic.core.ui.MediaClipboard
import com.nyapic.core.ui.TagClipboard
import com.nyapic.core.ui.NyaTagSheet
import com.nyapic.core.ui.PullRefreshBox
import com.nyapic.core.ui.PullRefreshIndicator
import com.nyapic.core.ui.TopBarIcon
import com.nyapic.core.ui.TopBarScrim
import com.nyapic.core.ui.DeleteRunner
import com.nyapic.core.ui.ShareCacheRunner
import com.nyapic.core.ui.TransferProgressSheet
import com.nyapic.core.ui.TransferRequest
import com.nyapic.core.ui.ViewerQuery
import com.nyapic.core.ui.ViewerSource
import com.nyapic.core.ui.rememberMediaPager
import com.nyapic.core.ui.rememberPullRefreshState
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.chromeSurface
import com.nyapic.core.ui.theme.warningSurface
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 相册详情（二级页面，隐藏底部导航）：合并展示该相册所有来源的媒体。
 */
@Composable
fun AlbumDetailScreen(
    albumId: Long,
    dataVersion: Int = 0,
    state: AlbumDetailState,
    onOpenTransferPicker: () -> Unit,
    onOpenRefCopy: () -> Unit,
    onBack: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenCoverPicker: () -> Unit = {},
    onOpenViewer: (Long, ViewerQuery) -> Unit,
    onDataChanged: () -> Unit,
    onSortChange: (SortSpec) -> Unit = {},
    initialGroupBy: MediaGroupBy = MediaGroupBy.None,
    onGroupByChange: (MediaGroupBy) -> Unit = {},
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val topBarScrimActive = LocalTopBarScrimActive.current
    val context = LocalContext.current

    var editMode by state.editMode
    var selected by state.selected
    val editBar = remember { EditBarState() }
    var showTagEdit by remember { mutableStateOf(false) }
    var showDeleteSelected by remember { mutableStateOf(false) }
    var tagList by remember { mutableStateOf<List<TagInfo>>(emptyList()) }
    var tagInitial by remember { mutableStateOf<Set<Long>>(emptySet()) }

    var album by remember { mutableStateOf<AlbumInfo?>(null) }
    var showMore by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var groupMenuExpanded by remember { mutableStateOf(false) }
    var scanMenuExpanded by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var showFilter by remember { mutableStateOf(false) }
    var filterTags by remember { mutableStateOf<List<TagInfo>>(emptyList()) }
    var groupBy by remember { mutableStateOf(initialGroupBy) }
    // 持久化值是异步读取的：用户主动修改前，跟随初始值更新
    var groupByTouched by remember { mutableStateOf(false) }
    LaunchedEffect(initialGroupBy) {
        if (!groupByTouched) groupBy = initialGroupBy
    }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    // 编辑模式下重命名单个选中的媒体
    var renameTarget by remember { mutableStateOf<MediaItem?>(null) }
    var itemRenameText by remember { mutableStateOf("") }
    // 当前相册的所有来源（多源相册下拉刷新时逐一扫描）
    var sources by remember { mutableStateOf<List<AlbumSourceInfo>>(emptyList()) }
    // 媒体墙与屏幕边缘的间距为 2 物理像素
    val edgeGap = with(LocalDensity.current) { 2.toDp() }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var atTop by remember { mutableStateOf(true) }
    // 黑色渐变未生效时，亮色主题用深色图标，其余情况用浅色图标
    val barTint = if (atTop && !LocalDarkTheme.current) {
        Color(0xFF1B1B1B)
    } else {
        Color.White
    }
    SideEffect { topBarScrimActive.value = !atTop }

    val pager = rememberMediaPager("$root|album:$albumId|${settings.sort}") { offset, limit ->
        repository.albumMedia(root, albumId, settings.sort, offset, limit)
    }

    LaunchedEffect(root, albumId, dataVersion) {
        album = runCatching { repository.albumList(root).firstOrNull { it.id == albumId } }
            .onFailure { snackbar?.showSnackbar(it.message ?: "加载相册失败") }
            .getOrNull()
    }
    // 加载当前相册的所有来源（多源相册下拉刷新时逐一扫描）
    LaunchedEffect(root, albumId, dataVersion) {
        sources = runCatching { repository.albumSources(root, albumId) }
            .getOrDefault(emptyList())
    }
    // 数据变动（手动下拉 / 静默脏刷新 / 整库扫描）后重载当前相册。
    // 关键：在同一个 effect 内 collect tick，让 tick 只是恢复协程去调用 refresh，
    // 而不是把 tick 放进 LaunchedEffect 的 key —— 后者会在每个 tick 重启 effect 并
    // 取消正在进行的多页加载，竞态下 loaded 永远置不上，界面永久停在“加载中”。
    // pager.refresh 内部有 if (loading) return 守卫，不会并发重复加载。
    LaunchedEffect(pager, dataVersion) {
        pager.refresh(dataVersion)
        repository.dataRefreshTicks.collect {
            pager.refresh(dataVersion)
        }
    }

    // Tag 栏：范围是该相册的来源；选中标签后平铺展示匹配媒体
    var tagBarItems by remember { mutableStateOf<List<Pair<TagInfo, Int>>>(emptyList()) }
    var tagBarLoaded by remember { mutableStateOf(false) }
    var selectedTagIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var selectedMonths by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var selectedTypes by remember { mutableStateOf<Set<String>>(emptySet()) }
    val tagViewActive = selectedTagIds.isNotEmpty() ||
        selectedMonths.isNotEmpty() || selectedTypes.isNotEmpty()
    val tagPager = rememberMediaPager(
        "$root|album-tags:$albumId|${selectedTagIds.sorted()}|" +
            "${selectedMonths.sorted()}|${selectedTypes.sorted()}|${settings.sort}",
    ) { offset, limit ->
        repository.taggedMedia(
            root = root,
            scopeId = null,
            tagIds = selectedTagIds.sorted(),
            matchAll = true,
            sort = settings.sort,
            offset = offset,
            limit = limit,
            albumId = albumId,
            months = selectedMonths.sorted(),
            extensions = selectedTypes.sorted(),
        )
    }
    LaunchedEffect(root, showFilter) {
        if (showFilter) {
            filterTags = runCatching { repository.tags(root) }.getOrDefault(emptyList())
        }
    }
    LaunchedEffect(showMore) {
        if (!showMore) {
            sortMenuExpanded = false
            groupMenuExpanded = false
            scanMenuExpanded = false
        }
    }
    // Tag 栏：统计该相册来源内的媒体标签及数量
    LaunchedEffect(root, albumId, dataVersion) {
        if (root.isBlank()) return@LaunchedEffect
        tagBarLoaded = false
        tagBarItems = runCatching { repository.albumTagCounts(root, albumId) }
            .getOrDefault(emptyList())
            .map { it to it.count.toInt() }
        tagBarLoaded = true
    }
    // 标签视图同理：tick 驱动重载但不取消正在进行的加载
    LaunchedEffect(tagPager, tagViewActive, dataVersion) {
        if (tagViewActive) {
            tagPager.refresh(dataVersion)
            repository.dataRefreshTicks.collect {
                tagPager.refresh(dataVersion)
            }
        }
    }

    fun notify(message: String) {
        scope.launch { snackbar?.showSnackbar(message) }
    }
    // 下拉手动刷新：逐一增量扫描当前相册的所有来源目录（非递归），完成后转圈圈消失
    var refreshAction: (() -> Unit)? = null
    val pullState = rememberPullRefreshState { refreshAction?.invoke() }
    refreshAction = {
        scope.launch {
            pullState.refreshing = true
            try {
                for (src in sources) {
                    runCatching { repository.scanDirectory(root, src.nodeId) }
                        .onFailure {
                            if (it !is CancellationException) {
                                notify(it.message ?: "刷新失败")
                            }
                        }
                }
                sources = runCatching { repository.albumSources(root, albumId) }
                    .getOrDefault(sources)
                onDataChanged()
            } catch (failure: Throwable) {
                if (failure !is CancellationException) {
                    notify(failure.message ?: "刷新失败")
                }
            } finally {
                pullState.refreshing = false
            }
        }
    }
    // 当前相册的来源目录被标记脏时静默刷新：进入时检查一次，之后监听脏标记变化
    LaunchedEffect(repository, root, albumId, sources) {
        suspend fun refreshDirtySources() {
            for (src in sources) {
                if (repository.isDirty(root, src.nodeId)) {
                    runCatching { repository.scanDirectory(root, src.nodeId) }
                }
            }
        }
        refreshDirtySources()
        repository.dirtyTicks.collect { refreshDirtySources() }
    }

    fun exitEdit() {
        editMode = false
        selected = emptyMap()
    }

    LaunchedEffect(DeleteRunner.finished) {
        if (!DeleteRunner.finished) return@LaunchedEffect
        delay(250)
        val cancelled = DeleteRunner.cancelled
        val failed = DeleteRunner.failed
        val items = DeleteRunner.items
        val trashed = DeleteRunner.trashed
        val permanent = DeleteRunner.permanent
        DeleteRunner.consumeFinished()
        exitEdit()
        onDataChanged()
        notify(
            when {
                cancelled -> "操作已取消"
                failed > 0 -> "删除失败"
                trashed > 0 && permanent > 0 -> "已移入回收站 $trashed 项，永久删除 $permanent 项"
                permanent > 0 -> "已永久删除 $permanent 项"
                trashed > 0 -> "已删除 $trashed 项"
                else -> "已删除 $items 项"
            },
        )
    }

    fun enterEdit(item: MediaItem) {
        editMode = true
        selected = mapOf(item.nodeId to item)
    }

    fun toggle(item: MediaItem) {
        selected = if (item.nodeId in selected) {
            selected - item.nodeId
        } else {
            selected + (item.nodeId to item)
        }
    }

    // 相册选择器完成复制/剪切后：刷新内容、退出编辑并提示
    val transferOutcome = state.transferOutcome.value
    LaunchedEffect(transferOutcome) {
        if (transferOutcome == null) return@LaunchedEffect
        state.transferOutcome.value = null
        val count = state.transferRequest.value?.nodeIds?.size ?: 0
        state.transferRequest.value = null
        onDataChanged()
        exitEdit()
        notify(
            when {
                transferOutcome.cancelled -> "操作已取消"
                transferOutcome.failed > 0 -> "操作失败"
                transferOutcome.cut -> "已剪切 $count 项"
                else -> "已复制 $count 项"
            },
        )
    }

    // 相册选择器完成复制引用后：刷新内容、退出编辑并提示
    val refCopyOutcome = state.refCopyOutcome.value
    LaunchedEffect(refCopyOutcome) {
        if (refCopyOutcome == null) return@LaunchedEffect
        state.refCopyOutcome.value = null
        val total = state.refCopyEntries.value.size
        state.refCopyEntries.value = emptyList()
        onDataChanged()
        exitEdit()
        notify(
            if (refCopyOutcome.failed > 0) {
                "已复制 ${refCopyOutcome.done} 个引用，${refCopyOutcome.failed} 个失败"
            } else {
                "已复制 $total 个引用"
            },
        )
    }

    BackHandler(enabled = editMode) { exitEdit() }

    SideEffect {
        editBar.style = EditBarStyle.Media
        val hasFolder = selected.values.any { it.kind.isFolder }
        editBar.tagEnabled = selected.isNotEmpty() && !hasFolder && selected.values.all { it.kind.isMedia }
        editBar.shareEnabled = selected.isNotEmpty() && !hasFolder &&
            selected.values.any { it.kind.isMedia && !it.missing }
        editBar.onTag = {
            val media = selected.values.filter { it.kind.isMedia }
            if (media.isNotEmpty()) {
                scope.launch {
                    tagList = runCatching { repository.tags(root) }.getOrDefault(emptyList())
                    tagInitial = if (media.size == 1) {
                        runCatching {
                            repository.tagsForNode(root, media.first().nodeId)
                                .map { it.id }
                                .toSet()
                        }.getOrDefault(emptySet())
                    } else {
                        emptySet()
                    }
                    showTagEdit = true
                }
            }
        }
        editBar.onShare = {
            val media = selected.values.filter { it.kind.isMedia && !it.missing }
            if (media.isEmpty()) {
                notify("没有可分享的媒体")
            } else {
                ShareCacheRunner.startMedia(context, repository, root, media, ::notify)
            }
        }
        // 复制/剪切不做 missing 过滤：缺失标记可能只是上一次扫描的残留，
        // 过滤掉会让"多选 N 个却只传了 1 个"，且用户看不到任何提示
        val movable = selected.values.filter { it.kind.isMedia }
        editBar.copyEnabled = movable.isNotEmpty()
        editBar.moveEnabled = movable.isNotEmpty()
        editBar.deleteEnabled = movable.isNotEmpty()
        editBar.moreEnabled = selected.isNotEmpty()
        editBar.onCopy = {
            // 点击时实时读取，避免回调捕获到进入编辑模式时的旧快照
            val current = selected.values.filter { it.kind.isMedia }
            if (current.isNotEmpty()) {
                state.transferRequest.value = TransferRequest(
                    nodeIds = current.map { it.nodeId },
                    cut = false,
                )
                onOpenTransferPicker()
            }
        }
        editBar.onMove = {
            val current = selected.values.filter { it.kind.isMedia }
            if (current.isNotEmpty()) {
                state.transferRequest.value = TransferRequest(
                    nodeIds = current.map { it.nodeId },
                    cut = true,
                )
                onOpenTransferPicker()
            }
        }
        editBar.onDelete = {
            if (selected.values.any { it.kind.isMedia }) showDeleteSelected = true
        }
        // ---- 更多菜单 ----
        editBar.copyClipboardEnabled = movable.isNotEmpty()
        editBar.onCopyClipboard = {
            val current = selected.values.filter { it.kind.isMedia }
            if (current.isNotEmpty()) {
                MediaClipboard.put(
                    MediaClipMode.Copy,
                    root,
                    current.map { it.nodeId to it.name },
                )
                notify("已复制 ${current.size} 项，可在浏览页粘贴")
                exitEdit()
            }
        }
        editBar.renameEnabled = selected.size == 1
        editBar.onRename = {
            val item = selected.values.firstOrNull()
            if (item != null) {
                renameTarget = item
                itemRenameText = item.name
            }
        }
        editBar.copyTagsEnabled = movable.isNotEmpty()
        editBar.onCopyTags = {
            val media = selected.values.filter { it.kind.isMedia }
            if (media.isNotEmpty()) {
                scope.launch {
                    // 多选时取各条目标签的并集；没有标签也允许复制，粘贴相当于清空目标标签
                    val union = linkedSetOf<Long>()
                    media.forEach { item ->
                        runCatching { repository.tagsForNode(root, item.nodeId) }
                            .getOrDefault(emptyList())
                            .forEach { union += it.id }
                    }
                    val result = union.toList()
                    TagClipboard.put(result)
                    notify(
                        if (result.isEmpty()) {
                            "已复制空标签，粘贴将清空目标标签"
                        } else {
                            "已复制 ${result.size} 个标签"
                        },
                    )
                }
            }
        }
        editBar.copySelfEnabled = selected.isNotEmpty()
        editBar.onCopySelf = {
            val current = selected.values.toList()
            if (current.isNotEmpty()) {
                scope.launch {
                    val targets = mutableListOf<Long>()
                    var unresolved = 0
                    current.forEach { item ->
                        if (item.isRefRoot) {
                            // 引用复制其指向的源文件，而不是引用本身
                            val target = runCatching {
                                repository.refTargetNodeId(root, item.nodeId)
                            }.getOrNull()
                            if (target != null) targets += target else unresolved += 1
                        } else {
                            targets += item.nodeId
                        }
                    }
                    if (targets.isEmpty()) {
                        notify("引用指向的源文件不在当前媒体库内")
                    } else {
                        state.transferRequest.value = TransferRequest(targets, false)
                        onOpenTransferPicker()
                        if (unresolved > 0) {
                            notify("$unresolved 个引用无法解析源文件，已跳过")
                        }
                    }
                }
            }
        }
        editBar.copyRefEnabled = selected.isNotEmpty()
        editBar.onCopyRef = {
            val current = selected.values.toList()
            if (current.isNotEmpty()) {
                state.refCopyEntries.value = current.map { it.nodeId to it.isRefRoot }
                onOpenRefCopy()
            }
        }
        editBar.pasteTagsEnabled = !TagClipboard.isEmpty &&
            selected.values.any { it.kind.isMedia }
        editBar.onPasteTags = {
            val ids = TagClipboard.tagIds
            val media = selected.values.filter { it.kind.isMedia }
            if (media.isNotEmpty()) {
                scope.launch {
                    var ok = 0
                    media.forEach { item ->
                        runCatching {
                            // 格式刷语义：直接用剪贴板内容覆盖目标标签
                            repository.setTagsForNode(root, item.nodeId, ids)
                        }.onSuccess { ok += 1 }
                    }
                    // 重新加载相册媒体与标签栏，使标签数量/颜色立即更新
                    if (ok > 0) onDataChanged()
                    notify(if (ok > 0) "已粘贴标签到 $ok 个条目" else "粘贴标签失败")
                }
            }
        }
    }

    fun chooseSort(field: SortField) {
        val next = if (settings.sort.field == field) {
            SortSpec(field, !settings.sort.ascending)
        } else {
            SortSpec(field, true)
        }
        onSortChange(next)
    }

    Box(modifier = Modifier.fillMaxSize().background(chromeSurface())) {
        val gridItems = if (tagViewActive) tagPager.items else pager.items
        val grouped = groupedMediaItems(gridItems, groupBy)
        val gridLoaded = if (tagViewActive) tagPager.loaded else pager.loaded
        val gridError = if (tagViewActive) tagPager.error else pager.error
        PullRefreshBox(
            state = pullState,
            modifier = Modifier.fillMaxSize(),
        ) {
        when {
            gridItems.isEmpty() && gridError != null -> ErrorState(
                message = gridError,
                onRetry = {
                    scope.launch {
                        if (tagViewActive) tagPager.refresh(dataVersion)
                        else pager.refresh(dataVersion)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            gridItems.isEmpty() && gridLoaded -> EmptyState(
                Icons.Outlined.PhotoLibrary,
                if (tagViewActive) {
                    "没有同时含所选标签的媒体"
                } else {
                    "此相册还没有内容\n添加来源文件夹或媒体后再来看看"
                },
                modifier = Modifier.fillMaxSize(),
            )
            gridItems.isEmpty() -> EmptyState(
                Icons.Outlined.PhotoLibrary,
                "加载中…",
                modifier = Modifier.fillMaxSize(),
            )
            else -> MediaGrid(
                items = gridItems,
                modifier = Modifier.fillMaxSize(),
                selectedIds = selected.keys,
                editing = editMode,
                groups = grouped,
                contentPadding = PaddingValues(
                    start = edgeGap,
                    end = edgeGap,
                    top = topInset + 54.dp + 48.dp + edgeGap,
                    bottom = if (editMode) {
                        BottomBarHeight +
                            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    } else {
                        edgeGap
                    },
                ),
                onClick = { item ->
                    when {
                        editMode -> toggle(item)
                        item.missing && item.isRef ->
                            scope.launch { snackbar?.showSnackbar("此引用未就绪") }
                        else -> {
                            // 与网格一致：标签视图限定到该相册，否则展示相册全部来源的媒体
                            val source = if (tagViewActive) {
                                ViewerSource.Filter(
                                    scopeId = null,
                                    tagIds = selectedTagIds.sorted(),
                                    matchAll = true,
                                    albumId = albumId,
                                    months = selectedMonths.sorted(),
                                    types = selectedTypes.sorted(),
                                )
                            } else {
                                ViewerSource.Album(albumId)
                            }
                            onOpenViewer(item.nodeId, ViewerQuery(source, settings.sort, groupBy))
                        }
                    }
                },
                onLongClick = { item -> enterEdit(item) },
                onNearEnd = {
                    scope.launch {
                        if (tagViewActive) tagPager.loadMore() else pager.loadMore()
                    }
                },
                onAtTopChange = { atTop = it },
            )
        }
        }

        if (editMode) {
            Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                EditBottomBar(state = editBar)
            }
        }

        Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
            TopBarScrim(visible = !atTop)
            NyaTagBar(
                items = tagBarItems,
                loaded = tagBarLoaded,
                selected = selectedTagIds,
                iconTint = barTint,
                onToggle = { id ->
                    selectedTagIds = if (id in selectedTagIds) {
                        selectedTagIds - id
                    } else {
                        selectedTagIds + id
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topInset + 54.dp)
                    .zIndex(1f),
            )
            PullRefreshIndicator(
                state = pullState,
                topAnchor = topInset + 54.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(1.5f),
            )
            if (editMode) {
                ScreenTopBar(
                    modifier = Modifier.zIndex(2f),
                    overlay = true,
                    overlayForeground = barTint,
                    left = {
                        TopBarIcon(Icons.Filled.Close, "退出编辑", tint = barTint) { exitEdit() }
                    },
                    title = "已选 ${selected.size} 项",
                    right = {
                        val allIds = gridItems.map { it.nodeId }
                        val allSelected = allIds.isNotEmpty() && allIds.all { it in selected }
                        TextButton(
                            colors = ButtonDefaults.textButtonColors(contentColor = barTint),
                            onClick = {
                                selected = if (allSelected) {
                                    emptyMap()
                                } else {
                                    gridItems.associateBy { it.nodeId }
                                }
                            },
                        ) { Text(if (allSelected) "取消全选" else "全选") }
                    },
                )
            } else {
            ScreenTopBar(
                modifier = Modifier.zIndex(2f),
                overlay = true,
                overlayForeground = barTint,
                showBack = true,
                onBack = onBack,
                title = album?.name ?: "相册",
                right = {
                    TopBarIcon(
                        NyaIcons.Filter,
                        "筛选",
                        tint = if (tagViewActive) Color(0xFF2F80ED) else barTint,
                    ) { showFilter = true }
                    Box {
                        TopBarIcon(Icons.Filled.MoreVert, "更多", tint = barTint) {
                            showMore = true
                        }
                        NyaPopupMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                            NyaSubMenu(
                                label = "排序",
                                expanded = sortMenuExpanded,
                                onToggle = { sortMenuExpanded = !sortMenuExpanded },
                            ) {
                                SortField.entries.forEach { field ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                sortLabel(field) + if (field == settings.sort.field) {
                                                    if (settings.sort.ascending) " ↑" else " ↓"
                                                } else {
                                                    ""
                                                }
                                            )
                                        },
                                        onClick = { chooseSort(field) },
                                    )
                                }
                            }
                            DropdownMenuItem(
                                text = { Text("筛选") },
                                onClick = {
                                    showMore = false
                                    showFilter = true
                                },
                            )
                            NyaSubMenu(
                                label = "分组依据",
                                expanded = groupMenuExpanded,
                                onToggle = { groupMenuExpanded = !groupMenuExpanded },
                            ) {
                                listOf(
                                    MediaGroupBy.Time to "时间",
                                    MediaGroupBy.Type to "类型",
                                    MediaGroupBy.Location to "位置",
                                ).forEach { (mode, label) ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(if (groupBy == mode) "✓ $label" else label)
                                        },
                                        onClick = {
                                            val next = if (groupBy == mode) {
                                                MediaGroupBy.None
                                            } else {
                                                mode
                                            }
                                            groupBy = next
                                            groupByTouched = true
                                            onGroupByChange(next)
                                            showMore = false
                                        },
                                    )
                                }
                            }
                            NyaMenuDivider()
                            DropdownMenuItem(
                                text = { Text("重命名") },
                                onClick = {
                                    showMore = false
                                    renameText = album?.name.orEmpty()
                                    showRename = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("来源管理") },
                                onClick = {
                                    showMore = false
                                    onOpenSources()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("更换封面") },
                                onClick = {
                                    showMore = false
                                    onOpenCoverPicker()
                                },
                            )
                            NyaMenuDivider()
                            NyaSubMenu(
                                label = "扫描",
                                expanded = scanMenuExpanded,
                                enabled = !scanning,
                                onToggle = { scanMenuExpanded = !scanMenuExpanded },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(if (scanning) "扫描中…" else "增量扫描") },
                                    enabled = !scanning,
                                    onClick = {
                                        showMore = false
                                        if (!scanning) {
                                            scanning = true
                                            scope.launch {
                                                try {
                                                    // 与下拉刷新一致：逐一增量扫描当前相册的来源目录
                                                    for (src in sources) {
                                                        runCatching {
                                                            repository.scanDirectory(root, src.nodeId)
                                                        }
                                                    }
                                                    sources = runCatching {
                                                        repository.albumSources(root, albumId)
                                                    }.getOrDefault(sources)
                                                    pager.refresh(dataVersion)
                                                    onDataChanged()
                                                    notify("扫描完成")
                                                } catch (failure: Exception) {
                                                    notify(failure.message ?: "扫描失败")
                                                } finally {
                                                    scanning = false
                                                }
                                            }
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("全量扫描") },
                                    enabled = !scanning,
                                    onClick = {
                                        showMore = false
                                        if (!scanning) {
                                            scanning = true
                                            scope.launch {
                                                try {
                                                    val summary = repository.scan(root, true)
                                                    pager.refresh(dataVersion)
                                                    onDataChanged()
                                                    notify(
                                                        "全量扫描完成：扫描 ${summary.scanned} 项"
                                                    )
                                                } catch (failure: Exception) {
                                                    notify(failure.message ?: "扫描失败")
                                                } finally {
                                                    scanning = false
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                            NyaMenuDivider()
                            DropdownMenuItem(
                                text = { Text("解散相册") },
                                onClick = {
                                    showMore = false
                                    showDelete = true
                                },
                            )
                        }
                    }
                },
            )
            }
        }
    }

    // 空相册时在页面中央提供添加入口
    if (!tagViewActive && pager.loaded && pager.items.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            TextButton(onClick = onOpenSources, modifier = Modifier.padding(bottom = 48.dp)) {
                Text("添加来源")
            }
        }
    }

    if (showFilter) {
        NyaFilterSheet(
            tags = filterTags,
            selectedMonths = selectedMonths,
            onMonthsChange = { selectedMonths = it },
            selectedTypes = selectedTypes,
            onTypesChange = { selectedTypes = it },
            selectedTagIds = selectedTagIds,
            onTagIdsChange = { selectedTagIds = it },
            onDismiss = { showFilter = false },
        )
    }

    if (showRename) {
        NameInputDialog(
            title = "重命名相册",
            value = renameText,
            onValueChange = { renameText = it },
            placeholder = "相册名称",
            confirmLabel = "确定",
            onConfirm = {
                val name = renameText.trim()
                showRename = false
                if (name.isNotBlank()) {
                    scope.launch {
                        runCatching { repository.renameAlbum(root, albumId, name) }
                            .onSuccess {
                                album = it
                                onDataChanged()
                                snackbar?.showSnackbar("已重命名")
                            }
                            .onFailure { snackbar?.showSnackbar(it.message ?: "重命名失败") }
                    }
                }
            },
            onDismiss = { showRename = false },
        )
    }

    if (showDelete) {
        AlertDialog(
            containerColor = warningSurface(),
            onDismissRequest = { showDelete = false },
            title = { Text("解散相册") },
            text = {
                Text(
                    "仅解散相册本身，来源文件夹和媒体文件不会被删除。",
                    textAlign = TextAlign.Start,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDelete = false
                        scope.launch {
                            runCatching { repository.deleteAlbum(root, albumId) }
                                .onSuccess {
                                    onDataChanged()
                                    onBack()
                                }
                                .onFailure { snackbar?.showSnackbar(it.message ?: "删除失败") }
                        }
                    },
                ) { Text("解散") }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text("取消") }
            },
        )
    }

    if (showTagEdit) {
        val media = selected.values.filter { it.kind.isMedia }
        NyaTagSheet(
            tags = tagList,
            initialSelected = tagInitial,
            onDismiss = {
                showTagEdit = false
                exitEdit()
            },
            onConfirm = { tagIds, name, color ->
                showTagEdit = false
                scope.launch {
                    try {
                        val finalIds = tagIds.toMutableSet()
                        if (name.isNotBlank()) {
                            val existing = tagList.firstOrNull {
                                it.name.equals(name, ignoreCase = true)
                            }
                            val created = existing ?: repository.createTag(root, name, color)
                            created?.let { finalIds += it.id }
                        }
                        media.forEach { item ->
                            repository.setTagsForNode(root, item.nodeId, finalIds.toList())
                        }
                        onDataChanged()
                        exitEdit()
                        notify("标签已更新")
                    } catch (failure: Exception) {
                        notify(failure.message ?: "标签更新失败")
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
    if (DeleteRunner.visible) {
        TransferProgressSheet(
            done = DeleteRunner.done,
            total = DeleteRunner.total,
            onCancel = { DeleteRunner.requestCancel() },
            log = DeleteRunner.log,
        )
    }

    if (showDeleteSelected) {
        val targets = selected.values.filter { it.kind.isMedia }
        val permanentCount = targets.count { it.outsideLibrary && !it.isRefRoot }
        val singleIsRef = targets.size == 1 && (targets[0].isRefRoot || targets[0].isRef)
        DeleteConfirmDialog(
            spec = deleteSelectedDialogSpec(
                total = targets.size,
                permanentCount = permanentCount,
                singleIsRef = singleIsRef,
            ),
            onDismiss = { showDeleteSelected = false },
            onConfirm = {
                showDeleteSelected = false
                DeleteRunner.start(
                    repository = repository,
                    root = root,
                    nodeIds = targets.map { it.nodeId },
                    sort = settings.sort,
                )
            },
        )
    }

    // 编辑模式下重命名选中的媒体（与浏览页同款弹窗）
    val renameItem = renameTarget
    if (renameItem != null) {
        NameInputDialog(
            title = "重命名",
            value = itemRenameText,
            onValueChange = { itemRenameText = it },
            placeholder = "名称",
            confirmLabel = "确定",
            onConfirm = {
                val newName = itemRenameText.trim()
                renameTarget = null
                if (newName.isNotBlank() && newName != renameItem.name) {
                    scope.launch {
                        try {
                            repository.renameNode(root, renameItem.nodeId, newName)
                            onDataChanged()
                            exitEdit()
                            notify("已重命名")
                        } catch (failure: Exception) {
                            notify(failure.message ?: "重命名失败")
                        }
                    }
                }
            },
            onDismiss = { renameTarget = null },
        )
    }

    BackHandler(enabled = showMore || showRename || showDelete) {
        showMore = false
        showRename = false
        showDelete = false
    }
}
