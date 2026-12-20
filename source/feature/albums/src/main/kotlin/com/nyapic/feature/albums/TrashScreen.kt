package com.nyapic.feature.albums

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import com.nyapic.core.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.nyapic.core.model.SortSpec
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.model.TrashEntry
import com.nyapic.core.model.itemId
import com.nyapic.core.model.toMediaItem
import com.nyapic.core.ui.BottomBarHeight
import com.nyapic.core.ui.DeleteConfirmDialog
import com.nyapic.core.ui.deletePurgeDialogSpec
import com.nyapic.core.ui.EditBarStyle
import com.nyapic.core.ui.EditBottomBar
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.MediaGrid
import com.nyapic.core.ui.NyaPopupMenu
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.TopBarIcon
import com.nyapic.core.ui.TransferProgressSheet
import com.nyapic.core.ui.ViewerQuery
import com.nyapic.core.ui.ViewerSource
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.chromeSurface
import com.nyapic.core.ui.theme.warningSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 回收站强调色：珊瑚红。 */
internal val CoralRed = Color(0xFFFF6F61)

/**
 * 回收站：与普通相册相同的照片墙样式；无标签栏和筛选入口。
 * 长按进入编辑模式，底部工具栏提供“还原”和“彻底删除”。
 */
@Composable
fun TrashScreen(
    dataVersion: Int = 0,
    editBar: com.nyapic.core.ui.EditBarState,
    onEditModeChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onDataChanged: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenViewer: (Long, ViewerQuery) -> Unit = { _, _ -> },
) {
    val repository = LocalRepository.current
    val root = com.nyapic.core.ui.LocalLibraryRoot.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val edgeGap = with(LocalDensity.current) { 2.toDp() }

    var entries by remember { mutableStateOf<List<TrashEntry>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableStateOf(0) }
    var editMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var purgeTargets by remember { mutableStateOf<List<TrashEntry>?>(null) }
    var purgeRunning by remember { mutableStateOf(false) }
    var purgeVisible by remember { mutableStateOf(false) }
    var purgeDone by remember { mutableStateOf(0) }
    var purgeTotal by remember { mutableStateOf(1) }
    var purgeCancelRequested by remember { mutableStateOf(false) }
    val purgeLog = remember { mutableStateListOf<String>() }
    var showMoreMenu by remember { mutableStateOf(false) }
    // 与其它相册页一致：浅色主题用深色前景
    val barTint = if (!LocalDarkTheme.current) {
        Color(0xFF1B1B1B)
    } else {
        Color.White
    }

    LaunchedEffect(root, dataVersion, refreshKey) {
        if (root.isBlank()) return@LaunchedEffect
        entries = runCatching { repository.trashList(root) }
            .onFailure { snackbar?.showSnackbar(it.message ?: "加载回收站失败") }
            .getOrDefault(emptyList())
        loaded = true
    }
    // 查看页里恢复/彻底删除后会发出全局数据变更通知，这里同步刷新列表
    LaunchedEffect(root) {
        repository.dataRefreshTicks.collect { refreshKey += 1 }
    }

    fun exitEdit() {
        editMode = false
        selectedIds = emptySet()
        onEditModeChange(false)
    }

    fun enterEdit(entry: TrashEntry) {
        editMode = true
        selectedIds = setOf(entry.id)
        onEditModeChange(true)
    }

    fun toggle(entry: TrashEntry) {
        selectedIds = if (entry.id in selectedIds) {
            selectedIds - entry.id
        } else {
            selectedIds + entry.id
        }
    }

    val selectedEntries = entries.filter { it.id in selectedIds }
    val selectedItemIds = remember(entries, selectedIds) {
        selectedEntries.mapTo(mutableSetOf()) { it.itemId }
    }

    SideEffect {
        editBar.style = EditBarStyle.Trash
        editBar.restoreEnabled = selectedEntries.isNotEmpty()
        editBar.purgeEnabled = selectedEntries.isNotEmpty()
        editBar.onRestore = {
            val ids = selectedEntries.map { it.id }
            scope.launch {
                val count = runCatching { repository.restoreTrash(root, ids) }
                    .getOrDefault(0)
                exitEdit()
                refreshKey += 1
                if (count > 0) onDataChanged()
                snackbar?.showSnackbar(
                    if (count == ids.size) "已还原 $count 项" else "已还原 $count 项，部分条目还原失败",
                )
            }
        }
        editBar.onPurge = {
            if (selectedEntries.isNotEmpty()) purgeTargets = selectedEntries
        }
    }
    DisposableEffect(Unit) { onDispose { editBar.clear() } }
    BackHandler(enabled = editMode) { exitEdit() }
    val mediaItems = remember(entries) { entries.map { it.toMediaItem(root) } }
    val refFolderIds = remember(entries) {
        entries.filter { it.isRef && (it.kind == 1 || it.kind == 3) }.map { it.itemId }.toSet()
    }

    Box(modifier = Modifier.fillMaxSize().background(chromeSurface())) {
        if (loaded && entries.isEmpty()) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                androidx.compose.material3.Icon(
                    Icons.Outlined.Delete,
                    contentDescription = null,
                    tint = CoralRed.copy(alpha = 0.7f),
                    modifier = Modifier.padding(bottom = 12.dp).then(Modifier),
                )
                Text(
                    "回收站为空\n删除的文件会在这里保留 30 天",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        } else if (loaded) {
            MediaGrid(
                items = mediaItems,
                modifier = Modifier.fillMaxSize(),
                showNames = false,
                selectedIds = selectedItemIds,
                editing = editMode,
                contentPadding = PaddingValues(
                    start = edgeGap,
                    end = edgeGap,
                    top = topInset + 54.dp + edgeGap,
                    bottom = if (editMode) {
                        BottomBarHeight +
                            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    } else {
                        edgeGap
                    },
                ),
                refFolderIds = refFolderIds,
                refFolderLabel = "引用目录",
                onClick = { item ->
                    val entry = entries.firstOrNull { it.itemId == item.nodeId } ?: return@MediaGrid
                    if (editMode) {
                        toggle(entry)
                    } else {
                        onOpenViewer(entry.itemId, ViewerQuery(ViewerSource.Trash, SortSpec()))
                    }
                },
                onLongClick = { item ->
                    val entry = entries.firstOrNull { it.itemId == item.nodeId } ?: return@MediaGrid
                    enterEdit(entry)
                },
            )
        }

        if (editMode) {
            ScreenTopBar(
                containerColor = chromeSurface(),
                left = {
                    TopBarIcon(Icons.Filled.Close, "退出编辑", tint = barTint) { exitEdit() }
                },
                title = "已选 ${selectedEntries.size} 项",
                right = {
                    TextButton(
                        colors = ButtonDefaults.textButtonColors(contentColor = barTint),
                        onClick = {
                            selectedIds = if (selectedIds.size == entries.size) {
                                emptySet()
                            } else {
                                entries.map { it.id }.toSet()
                            }
                        },
                    ) { Text(if (selectedIds.size == entries.size) "取消全选" else "全选", color = barTint) }
                },
            )
            Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxSize()) {
                Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                    EditBottomBar(state = editBar)
                }
            }
        } else {
            ScreenTopBar(
                showBack = true,
                onBack = onBack,
                title = "回收站",
                containerColor = chromeSurface(),
                right = {
                    Box {
                        TopBarIcon(Icons.Filled.MoreVert, "更多") { showMoreMenu = true }
                        NyaPopupMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                        ) {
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

    purgeTargets?.let { targets ->
        DeleteConfirmDialog(
            spec = deletePurgeDialogSpec(targets.size),
            title = "删除",
            confirmLabel = "彻底删除",
            onDismiss = { purgeTargets = null },
            onConfirm = {
                purgeTargets = null
                scope.launch {
                    purgeRunning = true
                    purgeVisible = false
                    purgeDone = 0
                    purgeTotal = targets.size.coerceAtLeast(1)
                    purgeCancelRequested = false
                    purgeLog.clear()
                    var failureMessage: String? = null
                    val showJob = launch {
                        delay(400)
                        if (purgeRunning) purgeVisible = true
                    }
                    try {
                        withContext(Dispatchers.IO) {
                            repository.purgeTrash(
                                root = root,
                                entries = targets,
                                isCancelled = { purgeCancelRequested },
                                onProgress = { done, total, entry ->
                                    withContext(Dispatchers.Main.immediate) {
                                        purgeDone = done
                                        purgeTotal = total
                                        purgeLog.add("已彻底删除“${entry.name}”")
                                        if (purgeLog.size > 200) purgeLog.removeAt(0)
                                    }
                                },
                            )
                        }
                    } catch (failure: Exception) {
                        failureMessage = failure.message ?: "彻底删除失败"
                    } finally {
                        showJob.cancel()
                        purgeRunning = false
                        purgeVisible = false
                        exitEdit()
                        refreshKey += 1
                        onDataChanged()
                        snackbar?.showSnackbar(
                            failureMessage ?: if (purgeCancelRequested) {
                                "操作已取消"
                            } else {
                                "已彻底删除 ${targets.size} 项"
                            },
                        )
                    }
                }
            },
        )
    }

    if (purgeVisible) {
        TransferProgressSheet(
            done = purgeDone,
            total = purgeTotal,
            onCancel = { purgeCancelRequested = true },
            log = purgeLog,
        )
    }
}

