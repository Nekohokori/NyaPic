package com.nyapic.feature.albums

import android.content.ClipData
import android.content.Intent
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.nyapic.core.model.MediaItem
import com.nyapic.core.model.MediaType
import com.nyapic.core.model.SortField
import com.nyapic.core.model.SortSpec
import com.nyapic.core.model.TagInfo
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.DeleteConfirmDialog
import com.nyapic.core.ui.deleteSelectedDialogSpec
import com.nyapic.core.ui.AlbumDetailState
import com.nyapic.core.ui.BottomBarHeight
import com.nyapic.core.ui.EditBarState
import com.nyapic.core.ui.EditBarStyle
import com.nyapic.core.ui.EditBottomBar
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.LocalTopBarScrimActive
import com.nyapic.core.ui.MediaClipboard
import com.nyapic.core.ui.MediaClipMode
import com.nyapic.core.ui.MediaGrid
import com.nyapic.core.ui.MediaGroupBy
import com.nyapic.core.ui.NameInputDialog
import com.nyapic.core.ui.NyaFilterSheet
import com.nyapic.core.ui.NyaIcons
import com.nyapic.core.ui.NyaMenuDivider
import com.nyapic.core.ui.NyaPopupMenu
import com.nyapic.core.ui.NyaSubMenu
import com.nyapic.core.ui.NyaTagBar
import com.nyapic.core.ui.NyaTagSheet
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.TagClipboard
import com.nyapic.core.ui.TopBarIcon
import com.nyapic.core.ui.TopBarScrim
import com.nyapic.core.ui.ShareCacheRunner
import com.nyapic.core.ui.TransferProgressSheet
import com.nyapic.core.ui.TransferRequest
import com.nyapic.core.ui.ViewerQuery
import com.nyapic.core.ui.ViewerSource
import com.nyapic.core.ui.groupedMediaItems
import com.nyapic.core.ui.rememberMediaPager
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.chromeSurface
import com.nyapic.core.ui.theme.warningSurface
import java.io.File
import kotlinx.coroutines.launch

/**
 * 系统相册详情：展示一个“含媒体的文件夹”直接包含的媒体。
 * 版式与编辑能力都和普通相册详情一致。
 */
@Composable
fun SystemAlbumDetailScreen(
    scopeId: Long,
    albumName: String,
    dataVersion: Int = 0,
    state: AlbumDetailState,
    onOpenTransferPicker: () -> Unit,
    onOpenRefCopy: () -> Unit,
    onBack: () -> Unit,
    onOpenViewer: (Long, ViewerQuery) -> Unit,
    onDataChanged: () -> Unit,
    initialSort: SortSpec? = null,
    onSortChange: (SortSpec) -> Unit = {},
    initialGroupBy: MediaGroupBy = MediaGroupBy.None,
    onGroupByChange: (MediaGroupBy) -> Unit = {},
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val topBarScrimActive = LocalTopBarScrimActive.current
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 媒体墙与屏幕边缘的间距为 2 物理像素
    val edgeGap = with(LocalDensity.current) { 2.toDp() }

    var titleName by remember(albumName) { mutableStateOf(albumName) }
    var editMode by state.editMode
    var selected by state.selected
    val editBar = remember { EditBarState() }
    var showTagEdit by remember { mutableStateOf(false) }
    var showDeleteSelected by remember { mutableStateOf(false) }
    var tagList by remember { mutableStateOf<List<TagInfo>>(emptyList()) }
    var tagInitial by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var renameTarget by remember { mutableStateOf<MediaItem?>(null) }
    var itemRenameText by remember { mutableStateOf("") }

    var showMore by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var groupMenuExpanded by remember { mutableStateOf(false) }
    var scanMenuExpanded by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var showFilter by remember { mutableStateOf(false) }
    var filterTags by remember { mutableStateOf<List<TagInfo>>(emptyList()) }
    var groupBy by remember { mutableStateOf(initialGroupBy) }
    var groupByTouched by remember { mutableStateOf(false) }
    LaunchedEffect(initialGroupBy) {
        if (!groupByTouched) groupBy = initialGroupBy
    }
    // 系统相册的排序与分组各自独立持久化；本地状态先使用传入值，避免首帧显示全局排序。
    var sort by remember { mutableStateOf(initialSort ?: settings.sort) }
    var sortTouched by remember { mutableStateOf(false) }
    LaunchedEffect(initialSort) {
        val value = initialSort ?: return@LaunchedEffect
        if (!sortTouched) sort = value
    }
    var showRenameFolder by remember { mutableStateOf(false) }
    var renameFolderText by remember { mutableStateOf("") }

    var atTop by remember { mutableStateOf(true) }

    val barTint = if (atTop && !LocalDarkTheme.current) {
        Color(0xFF1B1B1B)
    } else {
        Color.White
    }
    SideEffect { topBarScrimActive.value = !atTop }

    // 系统相册只包含该文件夹的直接普通媒体，不递归子文件夹，也不显示引用
    val pager = rememberMediaPager("$root|sys-album:$scopeId|${sort}") { offset, limit ->
        repository.systemDirectMedia(root, scopeId, sort, offset, limit)
    }
    LaunchedEffect(pager, dataVersion) {
        pager.refresh(dataVersion)
        repository.dataRefreshTicks.collect { pager.refresh(dataVersion) }
    }

    // 标签栏：范围仅限当前文件夹的直接媒体，不包含子文件夹
    var tagBarItems by remember { mutableStateOf<List<Pair<TagInfo, Int>>>(emptyList()) }
    var tagBarLoaded by remember { mutableStateOf(false) }
    var selectedTagIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var selectedMonths by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var selectedTypes by remember { mutableStateOf<Set<String>>(emptySet()) }
    val tagViewActive = selectedTagIds.isNotEmpty() ||
        selectedMonths.isNotEmpty() || selectedTypes.isNotEmpty()
    val tagPager = rememberMediaPager(
        "$root|sys-album-tags:$scopeId|${selectedTagIds.sorted()}|" +
            "${selectedMonths.sorted()}|${selectedTypes.sorted()}|${sort}",
    ) { offset, limit ->
        repository.systemTaggedMedia(
            root = root,
            scopeId = scopeId,
            tagIds = selectedTagIds.sorted(),
            matchAll = true,
            sort = sort,
            offset = offset,
            limit = limit,
            months = selectedMonths.sorted(),
            extensions = selectedTypes.sorted(),
        )
    }
    // 只统计当前系统文件夹直接包含的媒体标签及数量（不递归）
    LaunchedEffect(root, scopeId, dataVersion) {
        if (root.isBlank()) return@LaunchedEffect
        tagBarLoaded = false
        val started = System.nanoTime()
        tagBarItems = runCatching { repository.systemScopedTags(root, scopeId) }
            .getOrDefault(emptyList())
            .map { it to it.count.toInt() }
        tagBarLoaded = true
        Log.i(
            "NyaPicTagBar",
            "system scope=$scopeId cost_ms=${(System.nanoTime() - started) / 1_000_000} " +
                "tags=${tagBarItems.size}",
        )
    }
    LaunchedEffect(tagPager, tagViewActive, dataVersion) {
        if (tagViewActive) {
            tagPager.refresh(dataVersion)
            repository.dataRefreshTicks.collect {
                tagPager.refresh(dataVersion)
            }
        }
    }
    LaunchedEffect(showFilter) {
        if (showFilter) {
            filterTags = runCatching { repository.systemTags(root) }.getOrDefault(emptyList())
        }
    }
    LaunchedEffect(showMore) {
        if (!showMore) {
            sortMenuExpanded = false
            groupMenuExpanded = false
            scanMenuExpanded = false
        }
    }

    fun notify(message: String) {
        scope.launch { snackbar?.showSnackbar(message) }
    }

    fun exitEdit() {
        editMode = false
        selected = emptyMap()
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
                    tagList = runCatching { repository.systemTags(root) }.getOrDefault(emptyList())
                    tagInitial = if (media.size == 1) {
                        runCatching {
                            repository.systemTagsForNode(root, media.first().nodeId)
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
        val movable = selected.values.filter { it.kind.isMedia }
        editBar.copyEnabled = movable.isNotEmpty()
        editBar.moveEnabled = movable.isNotEmpty()
        editBar.deleteEnabled = movable.isNotEmpty()
        editBar.moreEnabled = selected.isNotEmpty()
        editBar.onCopy = {
            val current = selected.values.filter { it.kind.isMedia }
            if (current.isNotEmpty()) {
                scope.launch {
                    val ids = current.mapNotNull { item ->
                        val internal = com.nyapic.core.data.StoragePaths.internalRoot()
                        val relative = item.physicalPath.removePrefix("$internal/")
                        runCatching { repository.nodeByPath(root, relative)?.id }.getOrNull()
                    }
                    if (ids.isNotEmpty()) {
                        state.transferRequest.value = TransferRequest(ids, false)
                        onOpenTransferPicker()
                    } else {
                        notify("当前媒体库中没有这些文件，请先将其所在文件夹加入媒体库")
                    }
                }
            }
        }
        editBar.onMove = {
            val current = selected.values.filter { it.kind.isMedia }
            if (current.isNotEmpty()) {
                scope.launch {
                    val ids = current.mapNotNull { item ->
                        val internal = com.nyapic.core.data.StoragePaths.internalRoot()
                        val relative = item.physicalPath.removePrefix("$internal/")
                        runCatching { repository.nodeByPath(root, relative)?.id }.getOrNull()
                    }
                    if (ids.isNotEmpty()) {
                        state.transferRequest.value = TransferRequest(ids, true)
                        onOpenTransferPicker()
                    } else {
                        notify("当前媒体库中没有这些文件，请先将其所在文件夹加入媒体库")
                    }
                }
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
                        runCatching { repository.systemTagsForNode(root, item.nodeId) }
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
                            // 系统相册节点属于全机索引库，复制到当前媒体库前先映射为当前库节点
                            val localId = runCatching {
                                val internal = com.nyapic.core.data.StoragePaths.internalRoot()
                                val relative = item.physicalPath.removePrefix("$internal/")
                                repository.nodeByPath(root, relative)?.id
                            }.getOrNull()
                            if (localId != null) {
                                targets += localId
                            } else {
                                unresolved += 1
                            }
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
                            repository.setSystemTagsForNode(root, item.nodeId, ids)
                        }.onSuccess { ok += 1 }
                    }
                    // 重新加载媒体与标签栏，使标签数量/颜色立即更新
                    if (ok > 0) onDataChanged()
                    notify(if (ok > 0) "已粘贴标签到 $ok 个条目" else "粘贴标签失败")
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(chromeSurface())) {
        val gridItems = if (tagViewActive) tagPager.items else pager.items
        val grouped = groupedMediaItems(gridItems, groupBy)
        MediaGrid(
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
                        // 标签视图与网格保持一致，限定到当前文件夹的直接媒体
                        val source = if (tagViewActive) {
                            ViewerSource.Filter(
                                scopeId = scopeId,
                                tagIds = selectedTagIds.sorted(),
                                matchAll = true,
                                months = selectedMonths.sorted(),
                                types = selectedTypes.sorted(),
                                directOnly = true,
                                systemScope = true,
                            )
                        } else {
                            ViewerSource.SystemFolderDirect(scopeId)
                        }
                        onOpenViewer(item.nodeId, ViewerQuery(source, sort, groupBy))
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
                    .padding(top = topInset + 54.dp),
            )
            if (editMode) {
                ScreenTopBar(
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
                    overlay = true,
                    overlayForeground = barTint,
                    showBack = true,
                    onBack = onBack,
                    title = titleName.ifBlank { "系统相册" },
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
                            NyaPopupMenu(
                                expanded = showMore,
                                onDismissRequest = { showMore = false },
                            ) {
                                NyaSubMenu(
                                    label = "排序",
                                    expanded = sortMenuExpanded,
                                    onToggle = { sortMenuExpanded = !sortMenuExpanded },
                                ) {
                                    SortField.entries.forEach { field ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    sortLabel(field) +
                                                        if (field == sort.field) {
                                                            if (sort.ascending) " ↑" else " ↓"
                                                        } else {
                                                            ""
                                                        }
                                                )
                                            },
                                            onClick = {
                                                val next = if (sort.field == field) {
                                                    SortSpec(field, !sort.ascending)
                                                } else {
                                                    SortSpec(field, true)
                                                }
                                                sort = next
                                                sortTouched = true
                                                onSortChange(next)
                                            },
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
                                        renameFolderText = titleName
                                        showRenameFolder = true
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
                                                        repository.scanSystemDirectory(root, scopeId)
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
                            }
                        }
                    },
                )
            }
        }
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
                            val created = existing ?: repository.createSystemTag(root, name, color)
                            created?.let { finalIds += it.id }
                        }
                        media.forEach { item ->
                            repository.setSystemTagsForNode(root, item.nodeId, finalIds.toList())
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
                scope.launch {
                    try {
                        targets.forEach { repository.deleteSystemMedia(root, it.nodeId) }
                        exitEdit()
                        onDataChanged()
                        notify("已删除 ${targets.size} 项")
                    } catch (failure: Exception) {
                        notify(failure.message ?: "删除失败")
                    }
                }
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
                            repository.renameSystemNode(root, renameItem.nodeId, newName)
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

    // 重命名当前系统相册所处的文件夹
    if (showRenameFolder) {
        NameInputDialog(
            title = "重命名文件夹",
            value = renameFolderText,
            onValueChange = { renameFolderText = it },
            placeholder = "文件夹名称",
            confirmLabel = "确定",
            onConfirm = {
                val name = renameFolderText.trim()
                showRenameFolder = false
                if (name.isNotBlank() && name != titleName) {
                    val previousTitle = titleName
                    // 乐观更新标题，系统改名（大目录可能数秒）在后台完成
                    titleName = name
                    scope.launch {
                        try {
                            repository.renameSystemNode(root, scopeId, name)
                            onDataChanged()
                            notify("已重命名")
                        } catch (failure: Exception) {
                            titleName = previousTitle
                            notify(failure.message ?: "重命名失败")
                        }
                    }
                }
            },
            onDismiss = { showRenameFolder = false },
        )
    }

    BackHandler(
        enabled = showTagEdit || showDeleteSelected || renameTarget != null ||
            showMore || showFilter || showRenameFolder,
    ) {
        showTagEdit = false
        showDeleteSelected = false
        renameTarget = null
        showMore = false
        showFilter = false
        showRenameFolder = false
    }
}
