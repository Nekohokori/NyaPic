package com.nyapic.feature.albums

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Delete
import com.nyapic.core.ui.NameInputDialog
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.nyapic.core.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import com.nyapic.core.model.AlbumInfo
import com.nyapic.core.model.LibraryEntry
import com.nyapic.core.model.TagInfo
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.AddLibraryAction
import com.nyapic.core.ui.EditBarState
import com.nyapic.core.ui.EditBarStyle
import com.nyapic.core.ui.EmptyState
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.LocalTopBarScrimActive
import com.nyapic.core.ui.NyaMenuDivider
import com.nyapic.core.ui.NyaPopupMenu
import com.nyapic.core.ui.NyaSubMenu
import com.nyapic.core.ui.NyaTagBar
import com.nyapic.core.ui.MediaGrid
import com.nyapic.core.ui.rememberMediaPager
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.ThumbnailImage
import com.nyapic.core.ui.TopBarIcon
import com.nyapic.core.ui.ViewerQuery
import com.nyapic.core.ui.ViewerSource
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.chromeSurface
import com.nyapic.core.ui.theme.warningSurface
import kotlinx.coroutines.launch

/**
 * 相册 Tab：用户手动创建的相册列表。每个相册可拥有多个来源文件夹/媒体。
 */
@Composable
fun AlbumsListScreen(
    libraryName: String,
    libraries: List<LibraryEntry>,
    bottomPadding: Dp = 0.dp,
    dataVersion: Int = 0,
    onSwitchLibrary: (String) -> Unit,
    onAddLibrary: (AddLibraryAction) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenSystemAlbums: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenViewer: (Long, ViewerQuery) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTagManager: () -> Unit,
    onDataChanged: () -> Unit,
    editBar: EditBarState,
    onEditModeChange: (Boolean) -> Unit,
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val topBarScrimActive = LocalTopBarScrimActive.current
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 媒体墙与屏幕边缘的间距为 2 物理像素
    val edgeGap = with(LocalDensity.current) { 2.toDp() }
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    // 三列封面：左右各留 albumGap，列间也有两个 albumGap
    val albumGap = screenWidth * 0.052f
    val coverSize = (screenWidth - albumGap * 4) / 3

    var albums by remember { mutableStateOf<List<AlbumInfo>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var trashCount by remember { mutableStateOf(0) }
    var refreshKey by remember { mutableStateOf(0) }
    var showLibraryMenu by remember { mutableStateOf(false) }
    var libraryAddExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(showLibraryMenu) {
        if (!showLibraryMenu) libraryAddExpanded = false
    }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var atTop by remember { mutableStateOf(true) }
    val gridState = rememberLazyGridState()
    var editMode by remember { mutableStateOf(false) }
    var selectedAlbumIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var renameAlbum by remember { mutableStateOf<AlbumInfo?>(null) }
    var albumRenameText by remember { mutableStateOf("") }
    var showDissolveAlbums by remember { mutableStateOf(false) }
    var draggingAlbumId by remember { mutableStateOf<Long?>(null) }
    var dragPointer by remember { mutableStateOf(Offset.Zero) }
    var dragGrab by remember { mutableStateOf(Offset.Zero) }
    var reorderDirty by remember { mutableStateOf(false) }
    // 每个相册卡片的实际布局区域（相对网格容器），用于精确命中与跟手浮层定位
    val tileBounds = remember { mutableMapOf<Long, Rect>() }
    val containerOrigin = remember { arrayOf(Offset.Zero) }

    val barTint = if (atTop && !LocalDarkTheme.current) {
        Color(0xFF1B1B1B)
    } else {
        Color.White
    }

    val isAtTop by remember(gridState) {
        derivedStateOf {
            gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset < 20
        }
    }

    LaunchedEffect(root, dataVersion, refreshKey) {
        if (root.isBlank()) return@LaunchedEffect
        val latest = runCatching { repository.albumList(root) }
            .onFailure { snackbar?.showSnackbar(it.message ?: "加载相册失败") }
            .getOrDefault(emptyList())
        // 拖动排序期间不要用旧数据覆盖本地顺序
        if (draggingAlbumId == null) albums = latest
        trashCount = runCatching { repository.trashList(root).size }.getOrDefault(0)
        loaded = true
    }

    fun notify(message: String) {
        scope.launch { snackbar?.showSnackbar(message) }
    }

    fun persistOrder() {
        if (!reorderDirty) return
        reorderDirty = false
        val orderedIds = albums.map { it.id }
        scope.launch {
            runCatching { repository.reorderAlbums(root, orderedIds) }
                .onFailure {
                    notify(it.message ?: "保存排序失败")
                    refreshKey += 1
                }
        }
    }

    fun exitEdit() {
        persistOrder()
        editMode = false
        selectedAlbumIds = emptySet()
        draggingAlbumId = null
    }

    fun enterEdit(album: AlbumInfo) {
        editMode = true
        selectedAlbumIds = setOf(album.id)
    }

    fun toggleAlbum(album: AlbumInfo) {
        selectedAlbumIds = if (album.id in selectedAlbumIds) {
            selectedAlbumIds - album.id
        } else {
            selectedAlbumIds + album.id
        }
    }

    fun startDragAt(position: Offset) {
        val albumIds = albums.mapTo(mutableSetOf()) { it.id }
        val hit = tileBounds.entries.firstOrNull { (id, rect) ->
            id in albumIds && rect.contains(position)
        } ?: return
        val id = hit.key
        val rect = hit.value
        draggingAlbumId = id
        dragPointer = position
        dragGrab = Offset(position.x - rect.left, position.y - rect.top)
    }

    fun dragBy(delta: Offset) {
        val id = draggingAlbumId ?: return
        dragPointer += delta
        val albumIds = albums.mapTo(mutableSetOf()) { it.id }
        val targetId = tileBounds.entries.firstOrNull { (candidateId, rect) ->
            candidateId != id && candidateId in albumIds && rect.contains(dragPointer)
        }?.key ?: return
        val from = albums.indexOfFirst { it.id == id }
        val to = albums.indexOfFirst { it.id == targetId }
        if (from >= 0 && to >= 0 && from != to) {
            val mutable = albums.toMutableList()
            val item = mutable.removeAt(from)
            mutable.add(to, item)
            albums = mutable
            reorderDirty = true
        }
    }

    fun finishDrag() {
        draggingAlbumId = null
        persistOrder()
    }

    LaunchedEffect(editMode) { onEditModeChange(editMode) }
    LaunchedEffect(albums, editMode) {
        if (!editMode) return@LaunchedEffect
        val ids = albums.mapTo(mutableSetOf()) { it.id }
        val next = selectedAlbumIds.intersect(ids)
        if (next.isEmpty()) {
            exitEdit()
        } else if (next != selectedAlbumIds) {
            selectedAlbumIds = next
        }
    }
    SideEffect {
        editBar.style = EditBarStyle.Albums
        editBar.renameEnabled = editMode && selectedAlbumIds.size == 1
        editBar.onRename = {
            val album = albums.firstOrNull { it.id in selectedAlbumIds }
            if (album != null) {
                albumRenameText = album.name
                renameAlbum = album
            }
        }
        editBar.dissolveEnabled = editMode && selectedAlbumIds.isNotEmpty()
        editBar.onDissolve = {
            if (selectedAlbumIds.isNotEmpty()) showDissolveAlbums = true
        }
    }
    DisposableEffect(Unit) { onDispose { editBar.clear() } }
    BackHandler(enabled = editMode) { exitEdit() }

    // Tag 栏：范围是所有相册的来源（而非整个库）；选中标签后平铺展示匹配媒体
    var tagBarItems by remember { mutableStateOf<List<Pair<TagInfo, Int>>>(emptyList()) }
    var tagBarLoaded by remember { mutableStateOf(false) }
    var selectedTagIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val tagViewActive = selectedTagIds.isNotEmpty()
    val tagPager = rememberMediaPager(
        "$root|albums-tags|${selectedTagIds.sorted()}|${settings.sort}",
    ) { offset, limit ->
        repository.taggedMedia(
            root = root,
            scopeId = null,
            tagIds = selectedTagIds.sorted(),
            matchAll = true,
            sort = settings.sort,
            offset = offset,
            limit = limit,
            inAnyAlbum = true,
        )
    }
    // Tag 栏：统计所有相册来源内的媒体标签及数量
    LaunchedEffect(root, dataVersion, refreshKey) {
        if (root.isBlank()) return@LaunchedEffect
        tagBarLoaded = false
        tagBarItems = runCatching { repository.albumTagCounts(root, null) }
            .getOrDefault(emptyList())
            .map { it to it.count.toInt() }
        tagBarLoaded = true
    }
    LaunchedEffect(tagPager, tagViewActive, dataVersion) {
        if (tagViewActive) tagPager.refresh(dataVersion)
    }
    SideEffect {
        // 标签视图不使用相册网格的滚动状态，避免互相覆盖
        if (!tagViewActive) atTop = isAtTop
        topBarScrimActive.value = !atTop
    }

    Box(modifier = Modifier.fillMaxSize().background(chromeSurface())) {
        if (tagViewActive && !editMode) {
            // 标签视图：平铺展示所有相册来源中同时含所选标签的媒体
            MediaGrid(
                items = tagPager.items,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = edgeGap,
                    end = edgeGap,
                    top = topInset + 54.dp + 48.dp,
                    bottom = bottomPadding + 8.dp,
                ),
                onClick = { item ->
                    if (item.missing && item.isRef) {
                        scope.launch { snackbar?.showSnackbar("此引用未就绪") }
                    } else {
                        // 相册 Tab 的标签视图：范围是所有相册来源（inAnyAlbum），与网格的 tagPager 一致
                        val query = ViewerQuery(
                            source = ViewerSource.Filter(
                                scopeId = null,
                                tagIds = selectedTagIds.sorted(),
                                matchAll = true,
                                inAnyAlbum = true,
                            ),
                            sort = settings.sort,
                        )
                        onOpenViewer(item.nodeId, query)
                    }
                },
                onNearEnd = { scope.launch { tagPager.loadMore() } },
                onAtTopChange = { atTop = it },
            )
        } else if (loaded && albums.isEmpty()) {
            Column(modifier = Modifier.fillMaxSize()) {
                EmptyState(
                    Icons.Outlined.PhotoLibrary,
                    "还没有相册\n点击右上角 + 新建相册，并添加来源文件夹",
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                SystemAlbumsEntry(
                    iconSize = coverSize * 0.25f,
                    modifier = Modifier.padding(
                        start = albumGap,
                        end = albumGap,
                    ),
                    onOpen = onOpenSystemAlbums,
                )
                TrashEntry(
                    iconSize = coverSize * 0.25f,
                    count = trashCount,
                    modifier = Modifier.padding(
                        start = albumGap,
                        end = albumGap,
                        bottom = bottomPadding + 12.dp,
                    ),
                    onOpen = onOpenTrash,
                )
            }
        } else {
            // 三列，封面约为上一版的 1.1 倍；四周留白与相册间距同为屏幕宽度的 5.2%
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (editMode) {
                            // 拖动检测放在容器层，条目换位时手势不会被打断
                            Modifier.pointerInput(editMode) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset -> startDragAt(offset) },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragBy(dragAmount)
                                    },
                                    onDragEnd = { finishDrag() },
                                    onDragCancel = { finishDrag() },
                                )
                            }
                        } else {
                            Modifier
                        },
                    )
                    .onGloballyPositioned { containerOrigin[0] = it.positionInRoot() },
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = albumGap,
                        end = albumGap,
                        top = topInset + 54.dp + 10.dp + 48.dp,
                        bottom = bottomPadding + 12.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(albumGap),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(albums, key = { it.id }) { album ->
                        val dragging = draggingAlbumId == album.id
                        Box(
                            modifier = Modifier
                                .then(
                                    if (dragging) {
                                        Modifier
                                            .zIndex(2f)
                                            .graphicsLayer { alpha = 0f }
                                    } else {
                                        Modifier.animateItem()
                                    },
                                )
                                .onGloballyPositioned { coords ->
                                    val origin = containerOrigin[0]
                                    val pos = coords.positionInRoot() - origin
                                    tileBounds[album.id] = Rect(
                                        left = pos.x,
                                        top = pos.y,
                                        right = pos.x + coords.size.width,
                                        bottom = pos.y + coords.size.height,
                                    )
                                },
                        ) {
                            AlbumCardTile(
                                album = album,
                                editing = editMode,
                                selected = album.id in selectedAlbumIds,
                                onClick = {
                                    if (editMode) toggleAlbum(album) else onOpenAlbum(album.id)
                                },
                                onLongClick = { enterEdit(album) },
                            )
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SystemAlbumsEntry(
                            iconSize = coverSize * 0.25f,
                            modifier = Modifier.padding(top = 4.dp),
                            onOpen = onOpenSystemAlbums,
                        )
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        TrashEntry(
                            iconSize = coverSize * 0.25f,
                            count = trashCount,
                            modifier = Modifier.padding(bottom = 8.dp),
                            onOpen = onOpenTrash,
                        )
                    }
                }

                // 拖动中的跟手浮层：覆盖在网格上方，原位置保留隐形占位，其他相册平滑让位
                val draggingAlbum = draggingAlbumId?.let { id -> albums.firstOrNull { it.id == id } }
                if (draggingAlbum != null) {
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (dragPointer.x - dragGrab.x).roundToInt(),
                                    (dragPointer.y - dragGrab.y).roundToInt(),
                                )
                            }
                            .zIndex(3f)
                            .width(coverSize)
                            .graphicsLayer {
                                scaleX = 1.05f
                                scaleY = 1.05f
                                alpha = 0.95f
                                shadowElevation = 8.dp.toPx()
                            },
                    ) {
                        AlbumCardTile(
                            album = draggingAlbum,
                            editing = true,
                            selected = draggingAlbum.id in selectedAlbumIds,
                            onClick = {},
                            onLongClick = {},
                            interactive = false,
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
            com.nyapic.core.ui.TopBarScrim(visible = !atTop)
            NyaTagBar(
                items = tagBarItems,
                loaded = tagBarLoaded,
                selected = selectedTagIds,
                iconTint = barTint,
                onToggle = { id ->
                    if (!editMode) {
                        selectedTagIds = if (id in selectedTagIds) {
                            selectedTagIds - id
                        } else {
                            selectedTagIds + id
                        }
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
                    title = "已选 ${selectedAlbumIds.size} 项",
                    right = {
                        val allIds = albums.map { it.id }
                        val allSelected = allIds.isNotEmpty() && allIds.all { it in selectedAlbumIds }
                        TextButton(
                            colors = ButtonDefaults.textButtonColors(contentColor = barTint),
                            onClick = {
                                selectedAlbumIds = if (allSelected) {
                                    emptySet()
                                } else {
                                    allIds.toSet()
                                }
                            },
                        ) { Text(if (allSelected) "取消全选" else "全选") }
                    },
                )
            } else {
            ScreenTopBar(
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
                    TopBarIcon(Icons.Filled.Add, "新建相册", tint = barTint) {
                        newName = ""
                        showCreate = true
                    }
                    Box {
                        TopBarIcon(Icons.Filled.MoreVert, "更多", tint = barTint) {
                            showMoreMenu = true
                        }
                        NyaPopupMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("标签管理") },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenTagManager()
                                },
                            )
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

    if (showCreate) {
        NameInputDialog(
            title = "新建相册",
            value = newName,
            onValueChange = { newName = it },
            placeholder = "相册名称",
            confirmLabel = "创建",
            onConfirm = {
                val name = newName.trim()
                showCreate = false
                if (name.isNotBlank()) {
                    scope.launch {
                        runCatching { repository.createAlbum(root, name) }
                            .onSuccess { album ->
                                refreshKey += 1
                                onDataChanged()
                                onOpenAlbum(album.id)
                            }
                            .onFailure { snackbar?.showSnackbar(it.message ?: "创建相册失败") }
                    }
                }
            },
            onDismiss = { showCreate = false },
        )
    }

    renameAlbum?.let { target ->
        NameInputDialog(
            title = "重命名",
            value = albumRenameText,
            onValueChange = { albumRenameText = it },
            placeholder = "相册名称",
            confirmLabel = "确定",
            onConfirm = {
                val name = albumRenameText.trim()
                renameAlbum = null
                if (name.isNotBlank()) {
                    scope.launch {
                        runCatching { repository.renameAlbum(root, target.id, name) }
                            .onSuccess {
                                refreshKey += 1
                                onDataChanged()
                                exitEdit()
                                notify("已重命名")
                            }
                            .onFailure { notify(it.message ?: "重命名失败") }
                    }
                }
            },
            onDismiss = { renameAlbum = null },
        )
    }

    if (showDissolveAlbums) {
        val count = selectedAlbumIds.size
        AlertDialog(
            containerColor = warningSurface(),
            onDismissRequest = { showDissolveAlbums = false },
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
                        showDissolveAlbums = false
                        val ids = selectedAlbumIds.toList()
                        scope.launch {
                            var failed = 0
                            ids.forEach { id ->
                                runCatching { repository.deleteAlbum(root, id) }
                                    .onFailure { failed += 1 }
                            }
                            exitEdit()
                            refreshKey += 1
                            onDataChanged()
                            notify(
                                if (failed == 0) "已解散 $count 个相册" else "部分相册解散失败",
                            )
                        }
                    },
                ) { Text("解散") }
            },
            dismissButton = {
                TextButton(onClick = { showDissolveAlbums = false }) { Text("取消") }
            },
        )
    }

    BackHandler(enabled = showMoreMenu || showLibraryMenu) {
        showMoreMenu = false
        showLibraryMenu = false
    }
}

@Composable
private fun AlbumCardTile(
    album: AlbumInfo,
    editing: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    interactive: Boolean = true,
) {
    AlbumTile(
        name = album.name,
        coverPath = album.coverPath,
        coverIsVideo = album.coverMediaType == com.nyapic.core.model.MediaType.Video,
        coverMissing = album.coverMissing,
        count = album.count,
        onClick = onClick,
        editing = editing,
        selected = selected,
        onLongClick = onLongClick,
        interactive = interactive,
    )
}

/** 相册封面卡片；普通相册与系统相册共用同一套样式。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AlbumTile(
    name: String,
    coverPath: String,
    coverIsVideo: Boolean,
    coverMissing: Boolean,
    count: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    editing: Boolean = false,
    selected: Boolean = false,
    onLongClick: () -> Unit = {},
    interactive: Boolean = true,
) {
    val corner = 14.4.dp
    val borderColor = Color(0xFFEBEBEB)
    val gesture = when {
        !interactive -> Modifier
        editing -> Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        )
        else -> Modifier.combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick,
        )
    }
    // 圆角裁剪只作用于封面，文字区域完整显示，不被卡片圆角切掉
    // 点击/长按/选中时都不显示水波纹背景
    Column(modifier = modifier.then(gesture)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(corner))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    width = if (editing && selected) 2.dp else with(LocalDensity.current) { 1.toDp() },
                    color = if (editing && selected) Color(0xFF2F80ED) else borderColor,
                    shape = RoundedCornerShape(corner),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (coverPath.isNotBlank()) {
                ThumbnailImage(
                    path = coverPath,
                    isVideo = coverIsVideo,
                    isRef = false,
                    missing = coverMissing,
                    modifier = Modifier.fillMaxSize(),
                    rounded = false,
                )
            } else {
                Icon(
                    Icons.Outlined.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp),
                )
            }
            if (editing) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) Color(0xFF2F80ED) else Color.Black.copy(alpha = 0.25f),
                        )
                        .border(1.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = name,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "$count 项",
            fontSize = 11.sp,
            lineHeight = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
        )
        Spacer(Modifier.height(2.dp))
    }
}

/**
 * “回收站”入口：位于系统相册入口下方，珊瑚红图标与文字。
 * 物理位置为媒体库根目录下的 `.bin`，浏览页不可见。
 */
@Composable
private fun TrashEntry(
    iconSize: Dp,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int = 0,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpen,
                )
                .padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = null,
                tint = CoralRed,
                modifier = Modifier.size(iconSize),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "回收站",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = count.toString(),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
@Composable
private fun SystemAlbumsEntry(
    iconSize: Dp,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpen,
                )
                .padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                tint = Color(0xFFF2B01E),
                modifier = Modifier.size(iconSize),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "系统相册",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
