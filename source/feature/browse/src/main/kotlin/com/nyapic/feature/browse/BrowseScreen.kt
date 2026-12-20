package com.nyapic.feature.browse

import android.content.ClipData
import android.content.Intent
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import com.nyapic.core.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import com.nyapic.core.data.NyaPicRepository
import com.nyapic.core.data.RefSource
import com.nyapic.core.data.StoragePaths
import com.nyapic.core.data.WebDavUrls
import com.nyapic.core.model.BrowseItem
import com.nyapic.core.model.InternetMedia
import com.nyapic.core.model.LibraryEntry
import com.nyapic.core.model.MediaItem
import com.nyapic.core.model.MediaType
import com.nyapic.core.model.SortField
import com.nyapic.core.model.SortSpec
import com.nyapic.core.model.TagInfo
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.AddLibraryAction
import com.nyapic.core.ui.BrowseCrumb
import com.nyapic.core.ui.BrowseGrid
import com.nyapic.core.ui.BrowseTabState
import com.nyapic.core.ui.ViewerQuery
import com.nyapic.core.ui.ViewerSource
import com.nyapic.core.ui.TransferRequest
import com.nyapic.core.ui.ShareCacheRunner
import com.nyapic.core.ui.DeleteRunner
import com.nyapic.core.ui.TransferProgressSheet
import com.nyapic.core.ui.TransferRunner
import com.nyapic.core.ui.InternetImportRunner
import com.nyapic.core.ui.EmptyState
import com.nyapic.core.ui.EditBarState
import com.nyapic.core.ui.EditBarStyle
import com.nyapic.core.ui.TagClipboard
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.LocalTopBarScrimActive
import com.nyapic.core.ui.NyaIcons
import com.nyapic.core.ui.NameInputDialog
import com.nyapic.core.ui.NyaMenuDivider
import com.nyapic.core.ui.NyaPopupMenu
import com.nyapic.core.ui.NyaSubMenu
import com.nyapic.core.ui.NyaTagBar
import com.nyapic.core.ui.TagDot
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.chromeSurface
import com.nyapic.core.ui.theme.warningSurface
import com.nyapic.core.ui.MediaGrid
import com.nyapic.core.ui.MediaPagerState
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.MediaClipMode
import com.nyapic.core.ui.DeleteConfirmDialog
import com.nyapic.core.ui.PickerCapsuleButton
import com.nyapic.core.ui.MediaClipboard
import com.nyapic.core.ui.deleteSelectedDialogSpec
import com.nyapic.core.ui.NyaTagSheet
import com.nyapic.core.ui.NyaFilterSheet
import com.nyapic.core.ui.TopBarIcon
import com.nyapic.core.ui.TopBarScrim
import com.nyapic.core.ui.PullRefreshBox
import com.nyapic.core.ui.PullRefreshIndicator
import com.nyapic.core.ui.rememberPullRefreshState
import com.nyapic.core.ui.rememberMediaPager
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun MediaItem.toBrowseItem(): BrowseItem = BrowseItem(
    nodeId = nodeId,
    parentId = parentId,
    name = name,
    kind = kind,
    mediaType = mediaType,
    physicalPath = physicalPath,
    isRef = isRef,
    isRefRoot = isRefRoot,
    outsideLibrary = outsideLibrary,
    missing = missing,
    size = size,
    mtime = mtime,
    dateTaken = dateTaken,
)

/**
 * 浏览 Tab：文件夹视图。从媒体库根目录开始逐级展示文件夹与媒体。
 * 相册视图已迁移到独立的「相册」Tab。
 */
@Composable
fun BrowseTabScreen(
    libraryName: String,
    libraries: List<LibraryEntry>,
    bottomPadding: Dp = 0.dp,
    state: BrowseTabState,
    onSwitchLibrary: (String) -> Unit,
    onAddLibrary: (AddLibraryAction) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTagManager: () -> Unit,
    onSearch: (Long?) -> Unit,
    onTagFilter: (Long?, List<Long>, Boolean) -> Unit,
    onOpenViewer: (Long, ViewerQuery) -> Unit,
    onSortChange: (SortSpec) -> Unit,
    onEditModeChange: (Boolean) -> Unit,
    editBar: EditBarState,
    dataVersion: Int = 0,
    onOpenTransferPicker: () -> Unit,
    onOpenRefPicker: () -> Unit,
    onOpenAddToAlbum: () -> Unit,
    onOpenRefCopy: () -> Unit,
    expandedFolders: Set<String>,
    onToggleExpandedFolder: (String) -> Unit,
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val topBarScrimActive = LocalTopBarScrimActive.current

    var crumbs by state.crumbs
    var sort by state.sort
    var items by state.items
    var loading by remember { mutableStateOf(false) }
    var refreshKey by state.refreshKey
    var atTop by remember { mutableStateOf(true) }
    // 黑色渐变未生效时，亮色主题用深色图标，其余情况用浅色图标
    val barTint = if (atTop && !LocalDarkTheme.current) {
        Color(0xFF1B1B1B)
    } else {
        Color.White
    }

    var editMode by state.editMode
    var selected by state.selected

    var showLibraryMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showFilter by remember { mutableStateOf(false) }
    var filterTags by remember { mutableStateOf<List<TagInfo>>(emptyList()) }

    // Tag 栏：当前目录（含子文件夹）下有媒体的标签及其数量（持久化在 Tab 状态中）
    var tagBarItems by state.tagBarItems
    // 标签统计是否完成（完成前 Tag 栏不显示"无标签"）
    var tagBarLoaded by state.tagBarLoaded
    // 按目录缓存的 Tag 统计，切目录/切 Tab 回来时可命中
    var tagBarCache by state.tagStatsCache
    // 选中的标签；非空时进入标签视图（多标签为交集），切 Tab 后保持
    var selectedTagIds by state.selectedTagIds
    // 筛选面板中的月份与类型条件，与标签共同构成筛选视图
    var selectedMonths by state.selectedMonths
    var selectedTypes by state.selectedTypes
    val tagViewActive = selectedTagIds.isNotEmpty() ||
        selectedMonths.isNotEmpty() || selectedTypes.isNotEmpty()

    var showTagEdit by remember { mutableStateOf(false) }
    var tagList by remember { mutableStateOf<List<TagInfo>>(emptyList()) }
    var tagInitial by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showDeleteSelected by remember { mutableStateOf(false) }
    // 重命名采用乐观更新：系统改名大目录可能耗时数秒，界面先显示新名字并禁用该条目，完成后再刷新
    var pendingRenames by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }

    var showRefManage by remember { mutableStateOf(false) }
    var libraryAddExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(showLibraryMenu) {
        if (!showLibraryMenu) libraryAddExpanded = false
    }
    // 远端引用在后台拉取完成后自动刷新当前目录（进入目录不等网络）
    LaunchedEffect(repository) {
        repository.remoteIndexTicks.collect { refreshKey += 1 }
    }
    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<BrowseItem?>(null) }
    var renameText by remember { mutableStateOf("") }

    // 引用创建：先选来源（库内/本地文件/本地目录/WebDAV），再输入引用名
    var showRefCreate by remember { mutableStateOf(false) }
    var refDraft by remember { mutableStateOf<RefDraft?>(null) }
    var refNameText by remember { mutableStateOf("") }
    var showWebDavRef by remember { mutableStateOf(false) }
    var webdavBusy by remember { mutableStateOf(false) }

    val current = crumbs.last()
    val currentFolderId = current.id

    fun notify(message: String) {
        scope.launch { snackbar?.showSnackbar(message) }
    }

    // 当前浏览目录的节点 id：根目录在库中没有实体节点，约定用 0 表示库根
    fun currentDirNodeId(): Long = currentFolderId ?: 0L
    // “展开子文件夹”只作用于当前文件夹（而非全局），并跨会话记忆；key = "$root|$folderId"
    val expandedFolderKey = "$root|${currentDirNodeId()}"
    val expanded = expandedFolders.contains(expandedFolderKey)

    // 构造与当前网格完全一致的查看页查询：标签/筛选视图用 taggedMedia，
    // 否则按是否展开子文件夹决定递归或仅当前目录直接子项（不含子文件夹）
    fun viewerQuery(): ViewerQuery {
        val source = when {
            tagViewActive -> ViewerSource.Filter(
                scopeId = currentFolderId,
                tagIds = selectedTagIds.sorted(),
                matchAll = true,
                months = selectedMonths.sorted(),
                types = selectedTypes.sorted(),
            )
            expanded -> ViewerSource.FolderRecursive(currentFolderId)
            else -> ViewerSource.FolderDirect(currentFolderId)
        }
        return ViewerQuery(source, sort)
    }

    // 下拉手动刷新：当前目录单目录增量扫描（非递归）
    var refreshAction: (() -> Unit)? = null
    val pullState = rememberPullRefreshState { refreshAction?.invoke() }
    refreshAction = {
        scope.launch {
            pullState.refreshing = true
            try {
                repository.scanDirectory(root, currentDirNodeId())
            } catch (failure: Throwable) {
                if (failure !is kotlinx.coroutines.CancellationException) {
                    notify(failure.message ?: "刷新失败")
                }
            } finally {
                pullState.refreshing = false
            }
        }
    }
    // 任意目录数据变动后重载当前列表（手动/静默刷新、整库扫描都会触发）
    LaunchedEffect(repository) {
        repository.dataRefreshTicks.collect { refreshKey += 1 }
    }
    // 当前目录被标记脏时静默刷新：进入时检查一次，之后监听脏标记变化
    LaunchedEffect(repository, root, currentFolderId) {
        suspend fun checkAndRefresh() {
            val id = currentDirNodeId()
            if (repository.isDirty(root, id)) {
                runCatching { repository.scanDirectory(root, id) }
            }
        }
        checkAndRefresh()
        repository.dirtyTicks.collect { checkAndRefresh() }
    }

    fun exitEdit() {
        editMode = false
        selected = emptyMap()
    }

    fun enterEdit(item: BrowseItem) {
        if (pendingRenames.containsKey(item.nodeId)) {
            notify("正在重命名，请稍候")
            return
        }
        editMode = true
        selected = mapOf(item.nodeId to item)
    }

    fun toggle(item: BrowseItem) {
        selected = if (item.nodeId in selected) {
            selected - item.nodeId
        } else {
            selected + (item.nodeId to item)
        }
    }

    // 远端引用拉取失败时提示具体原因
    LaunchedEffect(repository) {
        repository.remoteIndexError.collect { message ->
            if (message != null) {
                notify(message)
                repository.remoteIndexError.value = null
            }
        }
    }

    // 删除完成（或被取消）后统一收尾：退出编辑模式并刷新列表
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
        refreshKey += 1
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

    fun openItem(item: BrowseItem) {
        if (pendingRenames.containsKey(item.nodeId)) {
            notify("正在重命名，请稍候")
            return
        }
        if (editMode) {
            toggle(item)
            return
        }
        if (item.missing && item.isRef) {
            notify("此引用未就绪")
            return
        }
        if (item.kind.isFolder) {
            exitEdit()
            crumbs = crumbs + BrowseCrumb(item.nodeId, item.name)
        } else {
            onOpenViewer(item.nodeId, viewerQuery())
        }
    }

    fun goBack() {
        when {
            editMode -> exitEdit()
            tagViewActive -> {
                selectedTagIds = emptySet()
                // 退出标签视图时条目播放入场动画（与目录切换一致）
                state.folderTick.value += 1
            }
            crumbs.size > 1 -> crumbs = crumbs.dropLast(1)
        }
    }

    fun chooseSort(field: SortField) {
        val next = if (sort.field == field) {
            SortSpec(field, !sort.ascending)
        } else {
            SortSpec(field, true)
        }
        sort = next
        onSortChange(next)
    }

    fun createReference(source: RefSource, name: String) {
        val parentId = crumbs.last().id
        scope.launch {
            try {
                repository.createReference(root, parentId, name, source)
                refreshKey += 1
                notify("添加成功")
            } catch (failure: Exception) {
                notify(failure.message ?: "创建引用失败")
            }
        }
    }

    // 库内引用选择器返回后：预填引用名，进入命名弹窗
    val picked = state.refPickResult.value
    LaunchedEffect(picked) {
        if (picked == null) return@LaunchedEffect
        state.refPickResult.value = null
        refNameText = picked.name
        refDraft = RefDraft(RefSource.Library(picked.nodeId))
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val path = StoragePaths.treeUriToPath(context, uri)
            if (path.isNullOrBlank()) {
                notify("无法解析所选位置")
            } else {
                refNameText = File(path).name
                refDraft = RefDraft(RefSource.Local(path))
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val path = StoragePaths.documentUriToPath(context, uri)
            if (path.isNullOrBlank()) {
                notify("无法解析所选位置")
            } else {
                refNameText = File(path).name
                refDraft = RefDraft(RefSource.Local(path))
            }
        }
    }

    LaunchedEffect(root, currentFolderId, sort, expanded, refreshKey, dataVersion) {
        if (root.isBlank()) return@LaunchedEffect
        loading = true
        try {
            val loaded = if (expanded) {
                repository.descendants(root, currentFolderId, sort)
            } else {
                repository.children(root, currentFolderId, sort)
            }
            // 重命名尚未落盘时保持乐观名称，避免刷新把旧名字盖回来
            items = loaded.map { item ->
                val pendingName = pendingRenames[item.nodeId]
                if (pendingName != null) item.copy(name = pendingName) else item
            }
        } catch (cancel: CancellationException) {
            // 页面离开组合导致的取消不是错误，不能当作加载失败提示
            throw cancel
        } catch (failure: Exception) {
            notify(failure.message ?: "加载失败")
        } finally {
            loading = false
        }
        // 仅当目录（而非媒体库、排序等）变化时触发条目入场动画
        if (state.hasLoadedOnce &&
            state.loadedFolderId != currentFolderId &&
            state.loadedRoot == root
        ) {
            state.folderTick.value += 1
        }
        state.hasLoadedOnce = true
        state.loadedRoot = root
        state.loadedFolderId = currentFolderId
    }

    LaunchedEffect(root, currentFolderId) {
        showMoreMenu = false
        atTop = true
        // 仅当目录真正变化时退出编辑与标签视图；从二级页面（如复制/剪切选择器）返回时保持编辑状态
        val folderKey = "$root|$currentFolderId"
        if (state.lastFolderKey != null && state.lastFolderKey != folderKey) {
            exitEdit()
            selectedTagIds = emptySet()
        }
        state.lastFolderKey = folderKey
    }

    // 标签栏只统计当前目录（含子目录）内有媒体的标签及数量，并按目录缓存。
    // 缓存键包含 dataVersion/refreshKey，扫描、删除、标签编辑等数据变化后自然失效。
    LaunchedEffect(root, currentFolderId, dataVersion, refreshKey) {
        if (root.isBlank()) return@LaunchedEffect
        val scopeId = currentFolderId ?: 0L
        val key = "$root|$scopeId|$dataVersion|$refreshKey"
        val cached = tagBarCache[key]
        if (cached != null) {
            tagBarItems = cached
            tagBarLoaded = true
            Log.i("NyaPicTagBar", "scope=$scopeId hit=true tags=${cached.size}")
            return@LaunchedEffect
        }
        tagBarLoaded = false
        val started = System.nanoTime()
        val loaded = runCatching { repository.scopedTags(root, scopeId) }
            .getOrDefault(emptyList())
            .map { it to it.count.toInt() }
        // 最多缓存 32 个目录，按插入顺序淘汰最早的键
        tagBarCache = (tagBarCache + (key to loaded)).let {
            if (it.size > 32) it - it.keys.first() else it
        }
        tagBarItems = loaded
        tagBarLoaded = true
        Log.i(
            "NyaPicTagBar",
            "scope=$scopeId hit=false cost_ms=${(System.nanoTime() - started) / 1_000_000} " +
                "tags=${loaded.size}",
        )
    }

    // 标签视图：平面化展示当前目录下同时满足标签、月份、类型条件的媒体
    val tagViewKey = "$root|browse-tagview|$currentFolderId|" +
        "${selectedTagIds.sorted().joinToString(",")}|" +
        "${selectedMonths.sorted().joinToString(",")}|${selectedTypes.sorted().joinToString(",")}|$sort"
    val tagPager = rememberMediaPager(tagViewKey) { offset, limit ->
        repository.taggedMedia(
            root = root,
            scopeId = currentFolderId,
            tagIds = selectedTagIds.sorted(),
            matchAll = true,
            sort = sort,
            offset = offset,
            limit = limit,
            months = selectedMonths.sorted(),
            extensions = selectedTypes.sorted(),
        )
    }
    LaunchedEffect(tagPager, tagViewActive, dataVersion) {
        if (tagViewActive) tagPager.refresh(dataVersion)
    }

    // 标签视图的数据异步到达，等条目就绪后再触发入场动画；
    // 同一标签组合（如切 Tab 返回）不重播
    LaunchedEffect(tagPager, tagViewActive) {
        if (!tagViewActive) return@LaunchedEffect
        if (state.tagRevealKey == tagViewKey) return@LaunchedEffect
        snapshotFlow { tagPager.items.isNotEmpty() }.first { it }
        state.tagRevealKey = tagViewKey
        state.folderTick.value += 1
    }

    LaunchedEffect(editMode) { onEditModeChange(editMode) }
    SideEffect { topBarScrimActive.value = !atTop }

    LaunchedEffect(showFilter) {
        if (showFilter) {
            filterTags = runCatching { repository.tags(root) }.getOrDefault(emptyList())
        }
    }

    BackHandler(enabled = editMode || tagViewActive || crumbs.size > 1) {
        goBack()
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(modifier = Modifier.fillMaxSize().background(chromeSurface())) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .zIndex(2f),
        ) {
            TopBarScrim(visible = !atTop)
            when {
                editMode -> ScreenTopBar(
                    overlay = true,
                    overlayForeground = barTint,
                left = {
                    TopBarIcon(Icons.Filled.Close, "退出编辑", tint = barTint) { exitEdit() }
                    Text(
                        text = "已选 ${selected.size} 项",
                        style = MaterialTheme.typography.titleMedium,
                        color = barTint,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                },
                right = {
                    TextButton(
                        colors = ButtonDefaults.textButtonColors(contentColor = barTint),
                        onClick = {
                            selected = if (tagViewActive) {
                                tagPager.items.map { it.toBrowseItem() }.associateBy { it.nodeId }
                            } else {
                                items.associateBy { it.nodeId }
                            }
                        },
                    ) { Text("全选") }
                },
            )

            else -> ScreenTopBar(
                overlay = true,
                overlayForeground = barTint,
                fillLeft = true,
                left = {
                    if (crumbs.size > 1) {
                        TopBarIcon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            "返回",
                            tint = barTint,
                            iconSize = 33.6.dp,
                        ) { goBack() }
                    } else {
                        Box {
                            TextButton(
                                colors = ButtonDefaults.textButtonColors(contentColor = barTint),
                                onClick = { showLibraryMenu = true },
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = libraryName.ifBlank { "媒体库" },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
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
                    }
                    TopBarIcon(
                        NyaIcons.Filter,
                        "筛选",
                        tint = if (tagViewActive) Color(0xFF2F80ED) else barTint,
                    ) { showFilter = true }
                    if (crumbs.size > 1) {
                        Breadcrumb(crumbs, tint = barTint) { index ->
                            exitEdit()
                            crumbs = crumbs.take(index + 1)
                        }
                    }
                },
                right = {
                    TopBarIcon(Icons.Filled.Search, "搜索", tint = barTint) {
                        onSearch(currentFolderId)
                    }
                    Box {
                        TopBarIcon(Icons.Filled.MoreVert, "更多", tint = barTint) {
                            showMoreMenu = true
                        }
                        MoreMenu(
                            expanded = showMoreMenu,
                            sort = sort,
                            expandedFolders = expanded,
                            scanning = false,
                            onDismiss = { showMoreMenu = false },
                            onToggleExpanded = {
                                onToggleExpandedFolder(expandedFolderKey)
                                showMoreMenu = false
                            },
                            onSort = { field ->
                                chooseSort(field)
                                showMoreMenu = false
                            },
                            onFilter = {
                                showMoreMenu = false
                                showFilter = true
                            },
                            pasteCount = if (
                                MediaClipboard.entries.isNotEmpty() &&
                                MediaClipboard.entries.first().root == root
                            ) {
                                MediaClipboard.entries.size
                            } else {
                                0
                            },
                            onPaste = {
                                showMoreMenu = false
                                val entries = MediaClipboard.entries
                                val cut = MediaClipboard.mode == MediaClipMode.Cut
                                if (entries.isNotEmpty()) {
                                    scope.launch {
                                        try {
                                            val count = repository.transferMedia(
                                                root,
                                                currentFolderId,
                                                entries.map { it.nodeId },
                                                cut,
                                            )
                                            refreshKey += 1
                                            if (cut) MediaClipboard.clear()
                                            val unfinished = entries.size - count
                                            notify(
                                                (if (cut) "已移动 $count 项" else "已复制 $count 项") +
                                                    if (unfinished > 0) "，$unfinished 项未完成" else "",
                                            )
                                        } catch (failure: Exception) {
                                            notify(failure.message ?: "粘贴失败")
                                        }
                                    }
                                }
                            },
                            onNewFolder = {
                                showMoreMenu = false
                                newFolderName = ""
                                showNewFolder = true
                            },
                            onReference = {
                                showMoreMenu = false
                                showRefCreate = true
                            },
                            onTagManager = {
                                showMoreMenu = false
                                onOpenTagManager()
                            },
                            onIncrementalScan = {
                                showMoreMenu = false
                                scope.launch {
                                    try {
                                        val summary = repository.scan(root, false)
                                        refreshKey += 1
                                        notify("扫描完成：新增 ${summary.added}，更新 ${summary.updated}，移除 ${summary.removed}")
                                    } catch (failure: Exception) {
                                        notify(failure.message ?: "扫描失败")
                                    }
                                }
                            },
                            onFullScan = {
                                showMoreMenu = false
                                scope.launch {
                                    try {
                                        val summary = repository.scan(root, true)
                                        refreshKey += 1
                                        notify("全量扫描完成：扫描 ${summary.scanned} 项")
                                    } catch (failure: Exception) {
                                        notify(failure.message ?: "扫描失败")
                                    }
                                }
                            },
                            onSettings = {
                                showMoreMenu = false
                                onOpenSettings()
                            },
                        )
                    }
                },
            )
        }
        }

        // Tag 栏常驻显示，为内容预留固定高度，无高度动画
        val tagBarSpace = 48.dp

        // Tag 栏：顶栏下方，无背景；左侧为筛选图标，右侧水平排列标签胶囊
        NyaTagBar(
            items = tagBarItems,
            loaded = tagBarLoaded,
            selected = selectedTagIds,
            iconTint = barTint,
            onToggle = { id ->
                val next = if (id in selectedTagIds) {
                    selectedTagIds - id
                } else {
                    selectedTagIds + id
                }
                selectedTagIds = next
                // 退出标签视图回到普通网格时，条目已就绪，立即播放入场动画；
                // 进入标签视图的动画由数据就绪后的 effect 触发
                if (next.isEmpty() && selectedMonths.isEmpty() && selectedTypes.isEmpty()) {
                    state.tagRevealKey = null
                    state.folderTick.value += 1
                }
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topInset + 54.dp)
                .zIndex(1f),
        )

        val animateReveal = state.folderTick.value != state.animatedTick
        if (animateReveal) state.animatedTick = state.folderTick.value
        PullRefreshIndicator(
            state = pullState,
            topAnchor = topInset + 54.dp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(1.5f),
        )
        PullRefreshBox(
            state = pullState,
            modifier = Modifier.fillMaxSize(),
        ) {
            val contentModifier = Modifier.fillMaxSize()
            when {
            tagViewActive -> when {
                !tagPager.loaded && tagPager.items.isEmpty() -> LoadingBox(contentModifier)
                tagPager.items.isEmpty() -> EmptyState(
                    Icons.Outlined.LocalOffer,
                    "没有匹配的媒体",
                    modifier = contentModifier,
                )
                else -> BrowseGrid(
                    items = tagPager.items.map { it.toBrowseItem() },
                    modifier = contentModifier,
                    showNames = settings.showMediaNames,
                    selectedIds = selected.keys,
                    editing = editMode,
                    currentFolderId = currentFolderId,
                    contentPadding = PaddingValues(
                        start = 3.dp,
                        end = 3.dp,
                        top = topInset + 54.dp + 8.dp + tagBarSpace,
                        bottom = bottomPadding + 8.dp,
                    ),
                    revealKey = state.folderTick.value,
                    animateReveal = animateReveal,
                    onClick = { item ->
                        if (editMode) {
                            toggle(item)
                        } else {
                            onOpenViewer(item.nodeId, viewerQuery())
                        }
                    },
                    onLongClick = { item -> enterEdit(item) },
                    onNearEnd = { scope.launch { tagPager.loadMore() } },
                    onAtTopChange = { atTop = it },
                )
            }
            loading && items.isEmpty() -> {
                LoadingBox(contentModifier)
            }
            items.isEmpty() -> {
                EmptyState(
                    Icons.Outlined.Folder,
                    "此文件夹为空",
                    modifier = contentModifier,
                )
            }
            else -> {
                BrowseGrid(
                    items = items,
                    modifier = contentModifier,
                    showNames = settings.showMediaNames,
                    selectedIds = selected.keys,
                    editing = editMode,
                    currentFolderId = currentFolderId,
                    contentPadding = PaddingValues(
                        start = 3.dp,
                        end = 3.dp,
                        top = topInset + 54.dp + 8.dp + tagBarSpace,
                        bottom = bottomPadding + 8.dp,
                    ),
                    revealKey = state.folderTick.value,
                    animateReveal = animateReveal,
                    onClick = { openItem(it) },
                    onLongClick = { enterEdit(it) },
                    onAtTopChange = { atTop = it },
                )
            }
        }
        }

        // 用 snapshotFlow 监听选择集变化，确保分享/标签按钮随选中内容实时置灰或恢复
        LaunchedEffect(editBar, state) {
            snapshotFlow {
                val items = state.selected.value.values
                val hasFolder = items.any { it.kind.isFolder }
                Pair(
                    items.isNotEmpty() && !hasFolder && items.all { it.kind.isMedia },
                    items.isNotEmpty() && !hasFolder &&
                        items.any { it.kind.isMedia && !it.missing },
                )
            }.collect { (tagEnabled, shareEnabled) ->
                editBar.tagEnabled = tagEnabled
                editBar.shareEnabled = shareEnabled
            }
        }

        SideEffect {
            editBar.style = EditBarStyle.Browse
            editBar.onTag = {
                val media = state.selected.value.values.filter { it.kind.isMedia }
                if (media.isNotEmpty()) {
                    scope.launch {
                        tagList = runCatching { repository.tags(root) }
                            .getOrDefault(emptyList())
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
                val media = state.selected.value.values.filter { it.kind.isMedia && !it.missing }
                if (media.isEmpty()) {
                    notify("没有可分享的媒体")
                } else {
                    ShareCacheRunner.startBrowse(context, repository, root, media, ::notify)
                }
            }
            // 复制/移动不做 missing 过滤：缺失标记可能只是上一次扫描的残留，
            // 过滤掉会让"多选 N 个却只传了 1 个"，且用户看不到任何提示
            editBar.copyEnabled = selected.isNotEmpty()
            editBar.addEnabled = selected.isNotEmpty()
            editBar.moveEnabled = selected.isNotEmpty()
            editBar.deleteEnabled = selected.isNotEmpty()
            editBar.moreEnabled = selected.isNotEmpty()
            editBar.onCopy = {
                // 必须在点击时实时读取选择集：底栏回调可能被缓存，
                // 捕获进入编辑模式时的快照会导致"选 3 项只发起 1 项"
                val current = selected.values.toList()
                if (current.isNotEmpty()) {
                    state.transferRequest.value =
                        TransferRequest(current.map { it.nodeId }, false)
                    onOpenTransferPicker()
                }
            }
            editBar.onAdd = {
                val current = selected.values.toList()
                if (current.isNotEmpty()) {
                    state.addToAlbumNodeIds.value = current.map { it.nodeId }
                    onOpenAddToAlbum()
                }
            }
            editBar.onMove = {
                val current = selected.values.toList()
                if (current.isNotEmpty()) {
                    state.transferRequest.value =
                        TransferRequest(current.map { it.nodeId }, true)
                    onOpenTransferPicker()
                }
            }
            editBar.onDelete = {
                if (selected.isNotEmpty()) showDeleteSelected = true
            }
            // ---- 更多菜单 ----
            editBar.renameEnabled = selected.size == 1
            editBar.onRename = {
                val item = selected.values.firstOrNull()
                if (item != null) {
                    renameTarget = item
                    renameText = item.name
                }
            }
            editBar.copyTagsEnabled = selected.values.any { it.kind.isMedia }
            editBar.onCopyTags = {
                val media = selected.values.filter { it.kind.isMedia }
                if (media.isNotEmpty()) {
                    scope.launch {
                        // 多选时取各条目标签的并集；没有标签也允许复制，
                        // 此时粘贴相当于清空目标标签。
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
            editBar.copyRefEnabled = selected.isNotEmpty()
            editBar.onCopyRef = {
                // 引用子树内的普通条目按实际文件对待，也可以创建引用；
                // 只有嵌套的引用根本身走“复制引用”。
                val current = selected.values.toList()
                if (current.isNotEmpty()) {
                    state.refCopyEntries.value =
                        current.map { it.nodeId to it.isRefRoot }
                    onOpenRefCopy()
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
                        // 重新加载当前目录与标签栏，使标签数量/颜色立即更新
                        if (ok > 0) refreshKey += 1
                        notify(if (ok > 0) "已粘贴标签到 $ok 个条目" else "粘贴标签失败")
                    }
                }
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
            onTagIdsChange = { next ->
                val closing = next.isEmpty() && selectedMonths.isEmpty() && selectedTypes.isEmpty()
                selectedTagIds = next
                if (closing) {
                    state.tagRevealKey = null
                    state.folderTick.value += 1
                }
            },
            onDismiss = { showFilter = false },
        )
    }

    if (showTagEdit) {
        val media = selected.values.filter { it.kind.isMedia }
        NyaTagSheet(
            tags = tagList,
            initialSelected = tagInitial,
            onDismiss = { showTagEdit = false },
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
                        media.forEach { item ->
                            repository.setTagsForNode(root, item.nodeId, finalIds.toList())
                        }
                        refreshKey += 1
                        exitEdit()
                        notify("标签已更新")
                    } catch (failure: Exception) {
                        notify(failure.message ?: "标签更新失败")
                    }
                }
            },
        )
    }

    if (showDeleteSelected) {
        // 引用未就绪时仍允许删除（只移除引用记录，源文件不受影响）
        val targets = selected.values.filter { !it.missing || it.isRef }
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

    // 删除进行中：超过 0.4 秒仍未完成才显示进度抽屉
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

    // 复制/剪切执行完成后：刷新列表、退出编辑并提示
    val outcome = state.transferOutcome.value
    LaunchedEffect(outcome) {
        if (outcome == null) return@LaunchedEffect
        state.transferOutcome.value = null
        refreshKey += 1
        exitEdit()
        notify(
            when {
                outcome.cancelled -> "操作已取消"
                outcome.failed > 0 ->
                    "完成 ${outcome.done}/${outcome.total} 项，${outcome.failed} 项失败"
                outcome.cut -> "已移动 ${outcome.done} 项"
                else -> "已复制 ${outcome.done} 项"
            }
        )
    }

    if (showNewFolder) {
        NewFolderDialog(
            value = newFolderName,
            onValueChange = { newFolderName = it },
            onConfirm = {
                val name = newFolderName.trim()
                showNewFolder = false
                scope.launch {
                    try {
                        repository.createFolder(root, currentFolderId, name)
                        refreshKey += 1
                        notify("已创建文件夹")
                    } catch (failure: Exception) {
                        notify(failure.message ?: "创建文件夹失败")
                    }
                }
            },
            onDismiss = { showNewFolder = false },
        )
    }

    if (showRefCreate) {
        RefSourceDialog(
            onPickLibrary = {
                showRefCreate = false
                onOpenRefPicker()
            },
            onPickLocalFile = {
                showRefCreate = false
                filePicker.launch(arrayOf("image/*", "video/*"))
            },
            onPickLocalFolder = {
                showRefCreate = false
                folderPicker.launch(null)
            },
            onPickWebDav = {
                showRefCreate = false
                showWebDavRef = true
            },
            onDismiss = { showRefCreate = false },
        )
    }

    refDraft?.let { draft ->
        RefNameDialog(
            value = refNameText,
            onValueChange = { refNameText = it },
            onConfirm = {
                refDraft = null
                createReference(draft.source, refNameText.trim())
            },
            onDismiss = { refDraft = null },
        )
    }

    if (showWebDavRef) {
        WebDavRefDialog(
            busy = webdavBusy,
            onConfirm = { name, url, user, pass, isDir ->
                webdavBusy = true
                scope.launch {
                    try {
                        val cleanUrl = url.trim().trimEnd('/')
                        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
                            notify("地址需以 http:// 或 https:// 开头")
                            return@launch
                        }
                        val credentialed = WebDavUrls.withCredentials(
                            cleanUrl,
                            user.trim(),
                            pass,
                        )
                        // 连接并创建成功后才关闭弹窗，期间转圈等待
                        repository.createReference(
                            root,
                            currentFolderId,
                            name.trim(),
                            RefSource.WebDav(credentialed, isDir),
                        )
                        refreshKey += 1
                        showWebDavRef = false
                        notify("添加成功")
                    } catch (failure: Exception) {
                        notify(failure.message ?: "创建引用失败")
                    } finally {
                        webdavBusy = false
                    }
                }
            },
            onDismiss = { showWebDavRef = false },
        )
    }

    if (showRefManage) {
        ReferenceManageDialog(
            refs = selected.values.filter { it.isRefRoot },
            onRename = { item ->
                showRefManage = false
                renameTarget = item
                renameText = item.name
            },
            onDelete = { refs ->
                scope.launch {
                    try {
                        refs.forEach { repository.deleteReference(root, it.nodeId) }
                        showRefManage = false
                        exitEdit()
                        refreshKey += 1
                        notify("已删除引用")
                    } catch (failure: Exception) {
                        notify(failure.message ?: "删除引用失败")
                    }
                }
            },
            onRescan = { refs ->
                scope.launch {
                    try {
                        refs.forEach { repository.rescanReference(root, it.nodeId) }
                        showRefManage = false
                        refreshKey += 1
                        notify("引用已重新扫描")
                    } catch (failure: Exception) {
                        notify(failure.message ?: "重新扫描失败")
                    }
                }
            },
            onDismiss = { showRefManage = false },
        )
    }

    val target = renameTarget
    if (target != null) {
        NameInputDialog(
            title = "重命名",
            value = renameText,
            onValueChange = { renameText = it },
            placeholder = "名称",
            confirmLabel = "确定",
            onConfirm = {
                val name = renameText.trim()
                renameTarget = null
                if (name.isBlank()) return@NameInputDialog
                val nodeId = target.nodeId
                // 乐观更新：立即退出编辑、显示新名称，系统改名在后台完成
                pendingRenames = pendingRenames + (nodeId to name)
                items = items.map {
                    if (it.nodeId == nodeId) it.copy(name = name) else it
                }
                exitEdit()
                scope.launch {
                    try {
                        repository.renameNode(root, nodeId, name)
                        pendingRenames = pendingRenames - nodeId
                        refreshKey += 1
                        notify("已重命名")
                    } catch (failure: Exception) {
                        pendingRenames = pendingRenames - nodeId
                        refreshKey += 1
                        notify(failure.message ?: "重命名失败")
                    }
                }
            },
            onDismiss = { renameTarget = null },
        )
    }
}

@Composable
private fun Breadcrumb(
    crumbs: List<BrowseCrumb>,
    tint: Color = LocalContentColor.current,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        crumbs.forEachIndexed { index, crumb ->
            if (index > 0) {
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = tint.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = crumb.name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                color = if (index == crumbs.lastIndex) tint else tint.copy(alpha = 0.85f),
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { onSelect(index) }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun LoadingBox(modifier: Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun MoreMenu(
    expanded: Boolean,
    sort: SortSpec,
    expandedFolders: Boolean,
    scanning: Boolean,
    onDismiss: () -> Unit,
    onToggleExpanded: () -> Unit,
    onSort: (SortField) -> Unit,
    onFilter: () -> Unit,
    pasteCount: Int,
    onPaste: () -> Unit,
    onNewFolder: () -> Unit,
    onReference: () -> Unit,
    onTagManager: () -> Unit,
    onIncrementalScan: () -> Unit,
    onFullScan: () -> Unit,
    onSettings: () -> Unit,
) {
    var sortExpanded by remember { mutableStateOf(false) }
    var createExpanded by remember { mutableStateOf(false) }
    var scanExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (!expanded) {
            sortExpanded = false
            createExpanded = false
            scanExpanded = false
        }
    }
    NyaPopupMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = {
                Text(if (expandedFolders) "✓ 展开子文件夹" else "展开子文件夹")
            },
            onClick = onToggleExpanded,
        )
        NyaMenuDivider()
        NyaSubMenu(
            label = "排序",
            expanded = sortExpanded,
            onToggle = { sortExpanded = !sortExpanded },
        ) {
            SortField.entries.forEach { field ->
                DropdownMenuItem(
                    text = { Text(sortLabel(field) + sortMark(field, sort)) },
                    onClick = { onSort(field) },
                )
            }
        }
        DropdownMenuItem(text = { Text("筛选") }, onClick = onFilter)
        NyaMenuDivider()
        NyaSubMenu(
            label = "新建",
            expanded = createExpanded,
            onToggle = { createExpanded = !createExpanded },
        ) {
            DropdownMenuItem(text = { Text("文件夹") }, onClick = onNewFolder)
            DropdownMenuItem(text = { Text("引用") }, onClick = onReference)
        }
        DropdownMenuItem(
            text = { Text(if (pasteCount > 0) "粘贴 $pasteCount 项" else "粘贴") },
            enabled = pasteCount > 0,
            onClick = onPaste,
        )
        DropdownMenuItem(text = { Text("标签管理") }, onClick = onTagManager)
        NyaMenuDivider()
        NyaSubMenu(
            label = "扫描",
            expanded = scanExpanded,
            enabled = !scanning,
            onToggle = { scanExpanded = !scanExpanded },
        ) {
            DropdownMenuItem(
                text = { Text(if (scanning) "扫描中…" else "增量扫描") },
                enabled = !scanning,
                onClick = onIncrementalScan,
            )
            DropdownMenuItem(
                text = { Text("全量扫描") },
                enabled = !scanning,
                onClick = onFullScan,
            )
        }
        NyaMenuDivider()
        DropdownMenuItem(text = { Text("设置") }, onClick = onSettings)
    }
}

/** 当前排序字段的标记后缀。 */
private fun sortMark(field: SortField, sort: SortSpec): String = when {
    field != sort.field -> ""
    sort.ascending -> " ↑"
    else -> " ↓"
}

@Composable
private fun ReferenceManageDialog(
    refs: List<BrowseItem>,
    onRename: (BrowseItem) -> Unit,
    onDelete: (List<BrowseItem>) -> Unit,
    onRescan: (List<BrowseItem>) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("引用") },
        text = {
            Column {
                if (refs.isEmpty()) {
                    Text(
                        "选中项中没有引用。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    refs.forEach { ref ->
                        Text(
                            text = ref.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (refs.size == 1) {
                        TextButton(onClick = { onRename(refs.first()) }) { Text("重命名") }
                    }
                    TextButton(onClick = { onRescan(refs) }) { Text("重新扫描") }
                    TextButton(onClick = { onDelete(refs) }) {
                        Text("删除引用", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

private fun sortLabel(field: SortField): String = when (field) {
    SortField.Name -> "名称"
    SortField.Time -> "时间"
    SortField.Size -> "大小"
    SortField.Type -> "类型"
}

/** 文件夹复制/剪切的目录选择器：目录样式与 Tab3 的文件夹视图一致。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderPickerScreen(
    root: String,
    cut: Boolean,
    nodeIds: List<Long>,
    onBack: () -> Unit,
    onFinished: (done: Int, total: Int, cancelled: Boolean, failed: Int) -> Unit,
    /** 非空时表示复制 Internet 搜索结果图片，而非复制库内节点。 */
    internetMedia: InternetMedia? = null,
) {
    val repository = LocalRepository.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val light = !LocalDarkTheme.current
    var crumbs by remember {
        mutableStateOf(listOf<Pair<Long?, String>>(null to "媒体库"))
    }
    var folders by remember { mutableStateOf<List<BrowseItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    // 新建文件夹后自增，触发目录列表重新加载
    var refreshKey by remember { mutableStateOf(0) }
    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    val currentId = crumbs.last().first
    val sort = remember { SortSpec(SortField.Name, true) }

    // 执行中系统返回键视为取消，避免中途退出丢失进度反馈
    BackHandler {
        when {
            TransferRunner.running -> TransferRunner.requestCancel()
            InternetImportRunner.running -> InternetImportRunner.requestCancel()
            else -> onBack()
        }
    }

    LaunchedEffect(currentId, root, sort, refreshKey) {
        loading = true
        folders = runCatching { repository.children(root, currentId, sort) }
            .getOrDefault(emptyList())
            .filter { it.kind.isFolder && !it.missing }
        loading = false
    }

    // 执行完成后等进度条走满并停留一瞬，再返回上一页
    LaunchedEffect(TransferRunner.finished) {
        if (!TransferRunner.finished) return@LaunchedEffect
        delay(250)
        val done = TransferRunner.done
        val total = TransferRunner.total
        val cancelled = TransferRunner.cancelled
        val failed = TransferRunner.failed
        TransferRunner.consumeFinished()
        onFinished(done, total, cancelled, failed)
    }

    LaunchedEffect(InternetImportRunner.finished) {
        if (!InternetImportRunner.finished) return@LaunchedEffect
        delay(250)
        val done = InternetImportRunner.done
        val total = InternetImportRunner.total
        val cancelled = InternetImportRunner.cancelled
        val failed = InternetImportRunner.failed
        InternetImportRunner.consumeFinished()
        onFinished(done, total, cancelled, failed)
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
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onBack) { Text("取消") }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (cut) "剪切到" else "复制到",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        enabled = !TransferRunner.running && !InternetImportRunner.running,
                        onClick = {
                            newFolderName = ""
                            showNewFolder = true
                        },
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = "新建文件夹",
                            tint = if (light) Color(0xFF1B1B1B) else Color.White,
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    crumbs.forEachIndexed { index, crumb ->
                        if (index > 0) {
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = crumb.second,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            modifier = Modifier
                                .clickable { crumbs = crumbs.take(index + 1) }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                        )
                    }
                }
                when {
                    loading -> Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                    folders.isEmpty() -> EmptyState(
                        Icons.Outlined.Folder,
                        "没有子文件夹，可直接选择当前目录",
                        modifier = Modifier.weight(1f),
                    )
                    else -> BrowseGrid(
                        items = folders,
                        modifier = Modifier.weight(1f),
                        showNames = settings.showMediaNames,
                        contentPadding = PaddingValues(12.dp),
                        onClick = { crumbs = crumbs + (it.nodeId to it.name) },
                    )
                }
                PickerCapsuleButton(
                    text = if (cut) "剪切" else "复制",
                    enabled = !TransferRunner.running && !InternetImportRunner.running,
                    onClick = {
                        if (internetMedia != null) {
                            InternetImportRunner.start(
                                repository = repository,
                                root = root,
                                targetId = crumbs.last().first,
                                media = internetMedia,
                            )
                        } else {
                            TransferRunner.start(
                                repository = repository,
                                root = root,
                                targetId = crumbs.last().first,
                                nodeIds = nodeIds,
                                cut = cut,
                                sort = sort,
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
                        .height(50.dp),
                )
            }
        }

    if (showNewFolder) {
        NewFolderDialog(
            value = newFolderName,
            onValueChange = { newFolderName = it },
            onConfirm = {
                val name = newFolderName.trim()
                showNewFolder = false
                scope.launch {
                    try {
                        repository.createFolder(root, crumbs.last().first, name)
                        refreshKey += 1
                    } catch (failure: Exception) {
                        snackbar?.showSnackbar(failure.message ?: "创建文件夹失败")
                    }
                }
            },
            onDismiss = { showNewFolder = false },
        )
    }

    if (TransferRunner.running) {
        TransferProgressSheet(
            done = TransferRunner.done,
            total = TransferRunner.total,
            onCancel = { TransferRunner.requestCancel() },
            log = TransferRunner.log,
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
}

/** 新建文件夹弹窗：白色窗口 + 长胶囊名称输入框，Tab3 与目录选择器共用。 */
@Composable
private fun NewFolderDialog(
    value: String,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    NameInputDialog(
        title = "新建文件夹",
        value = value,
        onValueChange = onValueChange,
        placeholder = "文件夹名称",
        confirmLabel = "创建",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/** 待创建的引用来源。 */
private data class RefDraft(val source: RefSource)

/** 引用来源选择（白色对话框，四项单选）。 */
@Composable
private fun RefSourceDialog(
    onPickLibrary: () -> Unit,
    onPickLocalFile: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onPickWebDav: () -> Unit,
    onDismiss: () -> Unit,
) {
    val light = !LocalDarkTheme.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = if (light) Color.White else MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(vertical = 18.dp)) {
                Text(
                    text = "新建引用",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(8.dp))
                RefDivider(light)
                RefSourceRow("库内引用", onPickLibrary)
                RefDivider(light)
                RefSourceRow("本地文件", onPickLocalFile)
                RefDivider(light)
                RefSourceRow("本地目录", onPickLocalFolder)
                RefDivider(light)
                RefSourceRow("WebDAV", onPickWebDav)
                RefDivider(light)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                }
            }
        }
    }
}

@Composable
private fun RefSourceRow(title: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
    }
}

/** 弹窗内从最左到最右的细分割线。 */
@Composable
private fun RefDivider(light: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(
                if (light) Color(0x1A000000) else Color(0x1AFFFFFF),
            ),
    )
}

/** 引用命名弹窗。 */
@Composable
private fun RefNameDialog(
    value: String,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val light = !LocalDarkTheme.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = if (light) Color.White else MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "引用名称",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(14.dp))
                RefCapsuleField(
                    value = value,
                    onValueChange = onValueChange,
                    hint = "引用名称",
                    light = light,
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = onConfirm,
                        enabled = value.isNotBlank(),
                    ) { Text("确定") }
                }
            }
        }
    }
}

/** WebDAV 网络引用：引用名 + 地址 + 账号 + 密码 + 目录/媒体类型。 */
@Composable
private fun WebDavRefDialog(
    busy: Boolean,
    onConfirm: (name: String, url: String, user: String, pass: String, isDir: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val light = !LocalDarkTheme.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(dismissOnClickOutside = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = if (light) Color.White else MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(vertical = 20.dp)) {
                Text(
                    text = "WebDAV 引用",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(14.dp))
                RefRectField(name, { name = it }, "引用名称", light)
                RefRectField(url, { url = it }, "地址（https://…）", light)
                RefRectField(user, { user = it }, "用户名（可选）", light)
                RefRectField(pass, { pass = it }, "密码（可选）", light, secret = true)
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                    }
                    TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = { onConfirm(name, url, user, pass, false) },
                        enabled = !busy && url.isNotBlank(),
                    ) { Text("引用文件") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = { onConfirm(name, url, user, pass, true) },
                        enabled = !busy && url.isNotBlank(),
                    ) { Text("引用目录") }
                }
            }
        }
    }
}

/** 长方形通栏输入框：从弹窗最左到最右，上下有描边。 */
@Composable
private fun RefRectField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    light: Boolean,
    secret: Boolean = false,
) {
    Column {
        RefDivider(light)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                visualTransformation = if (secret) {
                    androidx.compose.ui.text.input.PasswordVisualTransformation()
                } else {
                    androidx.compose.ui.text.input.VisualTransformation.None
                },
                textStyle = TextStyle(
                    color = if (light) Color(0xFF1B1B1B) else MaterialTheme.colorScheme.onSurface,
                    fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    }
                },
            )
        }
        RefDivider(light)
    }
}

/** 胶囊输入框（与新建文件夹弹窗保持一致）。 */
@Composable
private fun RefCapsuleField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    light: Boolean,
    secret: Boolean = false,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(
                if (light) Color(0xFFF5F5F5) else MaterialTheme.colorScheme.surfaceVariant,
                CircleShape,
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = if (secret) {
                androidx.compose.ui.text.input.PasswordVisualTransformation()
            } else {
                androidx.compose.ui.text.input.VisualTransformation.None
            },
            textStyle = TextStyle(
                color = if (light) Color(0xFF1B1B1B) else MaterialTheme.colorScheme.onSurface,
                fontSize = MaterialTheme.typography.bodyLarge.fontSize,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    inner()
                }
            },
        )
    }
}
