package com.nyapic.feature.albums

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.nyapic.core.model.LibraryEntry
import com.nyapic.core.model.MediaItem
import com.nyapic.core.model.MediaType
import com.nyapic.core.model.SortField
import com.nyapic.core.model.SortSpec
import com.nyapic.core.model.TagInfo
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.AddLibraryAction
import com.nyapic.core.ui.GlobalTabState
import com.nyapic.core.ui.EditBarState
import com.nyapic.core.ui.EditBarStyle
import com.nyapic.core.ui.EmptyState
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.PullRefreshBox
import com.nyapic.core.ui.PullRefreshIndicator
import com.nyapic.core.ui.rememberPullRefreshState
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.LocalTopBarScrimActive
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.chromeSurface
import com.nyapic.core.ui.theme.warningSurface
import com.nyapic.core.ui.MediaGrid
import com.nyapic.core.ui.NyaIcons
import com.nyapic.core.ui.NyaMenuDivider
import com.nyapic.core.ui.NyaPopupMenu
import com.nyapic.core.ui.NyaSubMenu
import com.nyapic.core.ui.NyaTagBar
import com.nyapic.core.ui.MediaPagerState
import com.nyapic.core.ui.rememberMediaPager
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.MediaClipMode
import com.nyapic.core.ui.MediaClipboard
import com.nyapic.core.ui.DeleteConfirmDialog
import com.nyapic.core.ui.NameInputDialog
import com.nyapic.core.ui.deleteSelectedDialogSpec
import com.nyapic.core.ui.TagClipboard
import com.nyapic.core.ui.ShareCacheRunner
import com.nyapic.core.ui.DeleteRunner
import com.nyapic.core.ui.TransferProgressSheet
import com.nyapic.core.ui.TransferRequest
import com.nyapic.core.ui.NyaTagSheet
import com.nyapic.core.ui.MediaGroupBy
import com.nyapic.core.ui.NyaFilterSheet
import com.nyapic.core.ui.TopBarIcon
import com.nyapic.core.ui.TopBarScrim
import com.nyapic.core.ui.groupedMediaItems
import com.nyapic.core.ui.ViewerQuery
import com.nyapic.core.ui.ViewerSource
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 全局 Tab：显示当前媒体库内的所有媒体（包含引用），遵循相册视图的媒体墙样式。 */
@Composable
fun GlobalTabScreen(
    libraryName: String,
    libraries: List<LibraryEntry>,
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    state: GlobalTabState,
    pager: MediaPagerState,
    onSwitchLibrary: (String) -> Unit,
    onAddLibrary: (AddLibraryAction) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTagManager: () -> Unit,
    onSearch: (Long?) -> Unit,
    onTagFilter: (List<Long>, Boolean) -> Unit,
    onOpenViewer: (Long, ViewerQuery) -> Unit,
    onSortChange: (SortSpec) -> Unit,
    onGroupByChange: (MediaGroupBy) -> Unit = {},
    onOpenTransferPicker: () -> Unit,
    onOpenRefCopy: () -> Unit,
    onEditModeChange: (Boolean) -> Unit,
    editBar: EditBarState,
    onDataChanged: () -> Unit = {},
    dataVersion: Int = 0,
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val topBarScrimActive = LocalTopBarScrimActive.current

    var sort by state.sort
    var groupBy by state.groupBy
    var showLibraryMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var groupMenuExpanded by remember { mutableStateOf(false) }
    var scanMenuExpanded by remember { mutableStateOf(false) }
    var libraryAddExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(showLibraryMenu) {
        if (!showLibraryMenu) libraryAddExpanded = false
    }
    LaunchedEffect(showMoreMenu) {
        if (!showMoreMenu) {
            sortMenuExpanded = false
            groupMenuExpanded = false
            scanMenuExpanded = false
        }
    }
    var showFilter by remember { mutableStateOf(false) }
    var tags by remember { mutableStateOf<List<TagInfo>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var atTop by remember { mutableStateOf(true) }
    // 黑色渐变未生效时，亮色主题用深色图标，其余情况用浅色图标
    val barTint = if (atTop && !LocalDarkTheme.current) {
        Color(0xFF1B1B1B)
    } else {
        Color.White
    }

    var editMode by state.editMode
    var selected by state.selected
    var showTagEdit by remember { mutableStateOf(false) }
    var showDeleteSelected by remember { mutableStateOf(false) }
    var tagList by remember { mutableStateOf<List<TagInfo>>(emptyList()) }
    var tagInitial by remember { mutableStateOf<Set<Long>>(emptySet()) }
    // 编辑模式下重命名单个选中的媒体
    var renameTarget by remember { mutableStateOf<MediaItem?>(null) }
    var itemRenameText by remember { mutableStateOf("") }

    // Tag 栏：范围是整个媒体库；选中标签或筛选条件后平铺展示匹配媒体
    var tagBarItems by remember { mutableStateOf<List<Pair<TagInfo, Int>>>(emptyList()) }
    var tagBarLoaded by remember { mutableStateOf(false) }
    var selectedTagIds by state.selectedTagIds
    var selectedMonths by state.selectedMonths
    var selectedTypes by state.selectedTypes
    val tagViewActive = selectedTagIds.isNotEmpty() ||
        selectedMonths.isNotEmpty() || selectedTypes.isNotEmpty()
    val tagPager = rememberMediaPager(
        "$root|global-tags|${selectedTagIds.sorted()}|" +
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
            months = selectedMonths.sorted(),
            extensions = selectedTypes.sorted(),
        )
    }
    // 全局 Tab 的范围就是整个库，统计所有有媒体的标签及数量
    LaunchedEffect(root, dataVersion) {
        if (root.isBlank()) return@LaunchedEffect
        tagBarLoaded = false
        tagBarItems = runCatching { repository.scopedTags(root, 0) }
            .getOrDefault(emptyList())
            .map { it to it.count.toInt() }
        tagBarLoaded = true
    }
    LaunchedEffect(tagPager, tagViewActive, dataVersion) {
        if (tagViewActive) tagPager.refresh(dataVersion)
    }

    val pagerVersion = dataVersion

    LaunchedEffect(pager, pagerVersion) {
        if (pager.needsRefresh(pagerVersion)) pager.refresh(pagerVersion)
    }
    // 下拉刷新：整库增量扫描
    var refreshAction: (() -> Unit)? = null
    val pullState = rememberPullRefreshState { refreshAction?.invoke() }
    refreshAction = {
        scope.launch {
            pullState.refreshing = true
            try {
                repository.scan(root, false)
                pager.refresh(pagerVersion)
                tagPager.refresh(pagerVersion)
                onDataChanged()
            } catch (failure: Throwable) {
                if (failure !is kotlinx.coroutines.CancellationException) {
                    snackbar?.showSnackbar(failure.message ?: "扫描失败")
                }
            } finally {
                pullState.refreshing = false
            }
        }
    }
    LaunchedEffect(root, showFilter) {
        if (showFilter) {
            tags = runCatching { repository.tags(root) }.getOrDefault(emptyList())
        }
    }
    LaunchedEffect(editMode) { onEditModeChange(editMode) }
    LaunchedEffect(root) { atTop = true }
    SideEffect { topBarScrimActive.value = !atTop }

    fun exitEdit() {
        editMode = false
        selected = emptyMap()
    }

    fun toggle(item: MediaItem) {
        selected = if (item.nodeId in selected) {
            selected - item.nodeId
        } else {
            selected + (item.nodeId to item)
        }
    }

    fun notify(message: String) {
        scope.launch { snackbar?.showSnackbar(message) }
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
        pager.refresh(pagerVersion)
        tagPager.refresh(pagerVersion)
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

    // 文件夹选择器完成复制/剪切后：刷新内容、退出编辑并提示
    val transferOutcome = state.transferOutcome.value
    LaunchedEffect(transferOutcome) {
        if (transferOutcome == null) return@LaunchedEffect
        state.transferOutcome.value = null
        val count = state.transferRequest.value?.nodeIds?.size ?: 0
        state.transferRequest.value = null
        pager.refresh(pagerVersion)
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

    // 复制引用选择器完成后：刷新内容、退出编辑并提示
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
        // 过滤掉会让"多选 N 个却只复制 1 个"，且用户看不到任何提示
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
            // 引用子树内的条目不能再次被引用，只处理普通条目与引用根
            val current = selected.values.filter { !it.isRef || it.isRefRoot }
            if (current.isEmpty()) {
                notify("引用内的条目无法再创建引用")
            } else {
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
                    // 重新加载媒体与标签栏，使标签数量/颜色立即更新
                    if (ok > 0) onDataChanged()
                    notify(if (ok > 0) "已粘贴标签到 $ok 个条目" else "粘贴标签失败")
                }
            }
        }
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 媒体墙与屏幕边缘的间距为 2 物理像素
    val edgeGap = with(LocalDensity.current) { 2.toDp() }

    Box(modifier = Modifier.fillMaxSize().background(chromeSurface())) {
        // 标签视图下改用标签分页结果
        val gridItems = if (tagViewActive) tagPager.items else pager.items
        val gridLoaded = if (tagViewActive) tagPager.loaded else pager.loaded
        // 分组依据：时间 / 类型 / 位置；与查看页 filmstrip 共用同一份分组逻辑，保证顺序一致
        val grouped: List<Pair<String, List<MediaItem>>>? = remember(gridItems, groupBy) {
            groupedMediaItems(gridItems, groupBy)
        }
        PullRefreshBox(
            state = pullState,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                when {
                    gridItems.isEmpty() && gridLoaded -> EmptyState(
                    Icons.Outlined.PhotoLibrary,
                    if (tagViewActive) "没有匹配的媒体" else "媒体库中还没有媒体",
                    modifier = Modifier.weight(1f),
                )
                else -> MediaGrid(
                    items = gridItems,
                    modifier = Modifier.weight(1f),
                    selectedIds = selected.keys,
                    editing = editMode,
                    groups = grouped,
                    contentPadding = PaddingValues(
                        start = edgeGap,
                        end = edgeGap,
                        top = topInset + 54.dp + 8.dp + 48.dp,
                        bottom = bottomPadding + 8.dp,
                    ),
                    onClick = { item ->
                        when {
                            editMode -> toggle(item)
                            item.missing && item.isRef ->
                                scope.launch { snackbar?.showSnackbar("此引用未就绪") }
                            else -> {
                                // 重建与网格完全一致的查询：标签/筛选视图用 taggedMedia，否则全库；
                                // 分组依据一并带上，保证 filmstrip 顺序与网格一致
                                val source = if (tagViewActive) {
                                    ViewerSource.Filter(
                                        scopeId = null,
                                        tagIds = selectedTagIds.sorted(),
                                        matchAll = true,
                                        months = selectedMonths.sorted(),
                                        types = selectedTypes.sorted(),
                                    )
                                } else {
                                    ViewerSource.Global
                                }
                                onOpenViewer(item.nodeId, ViewerQuery(source, settings.sort, groupBy))
                            }
                        }
                    },
                    onLongClick = { item ->
                        editMode = true
                        selected = mapOf(item.nodeId to item)
                    },
                    onNearEnd = {
                        scope.launch {
                            if (tagViewActive) tagPager.loadMore() else pager.loadMore()
                        }
                    },
                    onAtTopChange = { atTop = it },
                )
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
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
                        val allItems = if (tagViewActive) tagPager.items else pager.items
                        val allIds = allItems.map { it.nodeId }
                        val allSelected = allIds.isNotEmpty() && allIds.all { it in selected }
                        TextButton(
                            colors = ButtonDefaults.textButtonColors(contentColor = barTint),
                            onClick = {
                                selected = if (allSelected) {
                                    emptyMap()
                                } else {
                                    allItems.associateBy { it.nodeId }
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
                    left = {
                        Box {
                            TextButton(
                                colors = ButtonDefaults.textButtonColors(contentColor = barTint),
                                onClick = { showLibraryMenu = true },
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        libraryName.ifBlank { "媒体库" },
                                        maxLines = 1,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Icon(
                                        Icons.Filled.ArrowDropDown,
                                        contentDescription = "切换媒体库",
                                        tint = barTint,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            NyaPopupMenu(
                                expanded = showLibraryMenu,
                                onDismissRequest = { showLibraryMenu = false },
                            ) {
                                libraries.forEach { entry ->
                                    DropdownMenuItem(
                                        text = { Text(entry.displayName) },
                                        onClick = {
                                            showLibraryMenu = false
                                            onSwitchLibrary(entry.rootPath)
                                        },
                                    )
                                }
                                NyaMenuDivider()
                                NyaSubMenu(
                                    label = "添加媒体库",
                                    expanded = libraryAddExpanded,
                                    onToggle = { libraryAddExpanded = !libraryAddExpanded },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("创建媒体库") },
                                        onClick = {
                                            showLibraryMenu = false
                                            onAddLibrary(AddLibraryAction.Create)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("打开媒体库") },
                                        onClick = {
                                            showLibraryMenu = false
                                            onAddLibrary(AddLibraryAction.Open)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("连接媒体库") },
                                        onClick = {
                                            showLibraryMenu = false
                                            onAddLibrary(AddLibraryAction.Connect)
                                        },
                                    )
                                }
                            }
                        }
                    },
                    right = {
                        TopBarIcon(
                            NyaIcons.Filter,
                            "筛选",
                            tint = if (tagViewActive) Color(0xFF2F80ED) else barTint,
                        ) { showFilter = true }
                        TopBarIcon(Icons.Filled.Search, "搜索", tint = barTint) { onSearch(null) }
                        Box {
                            TopBarIcon(Icons.Filled.MoreVert, "更多", tint = barTint) { showMoreMenu = true }
                            NyaPopupMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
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
                                                sortLabel(field) + if (field == sort.field) {
                                                    if (sort.ascending) " ↑" else " ↓"
                                                } else {
                                                    ""
                                                }
                                            )
                                        },
                                        onClick = {
                                            val ascending = if (sort.field == field) {
                                                !sort.ascending
                                            } else {
                                                true
                                            }
                                            sort = SortSpec(field, ascending)
                                            onSortChange(sort)
                                        },
                                    )
                                }
                            }
                            DropdownMenuItem(
                                text = { Text("筛选") },
                                onClick = {
                                    showMoreMenu = false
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
                                            onGroupByChange(next)
                                            showMoreMenu = false
                                        },
                                    )
                                }
                            }
                            NyaMenuDivider()
                            DropdownMenuItem(
                                text = { Text("标签管理") },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenTagManager()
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
                                        showMoreMenu = false
                                        if (!scanning) {
                                            scanning = true
                                            scope.launch {
                                                try {
                                                    val summary = repository.scan(root, false)
                                                    pager.refresh(pagerVersion)
                                                    snackbar?.showSnackbar(
                                                        "扫描完成：新增 ${summary.added}，更新 ${summary.updated}，移除 ${summary.removed}"
                                                    )
                                                } catch (failure: Exception) {
                                                    snackbar?.showSnackbar(failure.message ?: "扫描失败")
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
                                        showMoreMenu = false
                                        if (!scanning) {
                                            scanning = true
                                            scope.launch {
                                                try {
                                                    val summary = repository.scan(root, true)
                                                    pager.refresh(pagerVersion)
                                                    snackbar?.showSnackbar(
                                                        "全量扫描完成：扫描 ${summary.scanned} 项"
                                                    )
                                                } catch (failure: Exception) {
                                                    snackbar?.showSnackbar(failure.message ?: "扫描失败")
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
                                text = { Text("设置") },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenSettings()
                                },
                            )
                            }
                        }
                    },
                )
            }
        }
    }

    if (showTagEdit) {
        NyaTagSheet(
            tags = tagList,
            initialSelected = tagInitial,
            onDismiss = {
                showTagEdit = false
                exitEdit()
            },
            onConfirm = { ids, name, color ->
                showTagEdit = false
                scope.launch {
                    try {
                        val finalIds = ids.toMutableSet()
                        if (name.isNotBlank()) {
                            val existing = tagList.firstOrNull {
                                it.name.equals(name, ignoreCase = true)
                            }
                            val created = existing ?: repository.createTag(root, name, color)
                            created?.let { finalIds += it.id }
                        }
                        selected.keys.forEach { nodeId ->
                            repository.setTagsForNode(root, nodeId, finalIds.toList())
                        }
                        pager.refresh(pagerVersion)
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
                            pager.refresh(pagerVersion)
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
            tags = tags,
            selectedMonths = selectedMonths,
            onMonthsChange = { selectedMonths = it },
            selectedTypes = selectedTypes,
            onTypesChange = { selectedTypes = it },
            selectedTagIds = selectedTagIds,
            onTagIdsChange = { selectedTagIds = it },
            onDismiss = { showFilter = false },
        )
    }
}

fun sortLabel(field: SortField): String = when (field) {
    SortField.Name -> "名称"
    SortField.Time -> "时间"
    SortField.Size -> "大小"
    SortField.Type -> "类型"
}
