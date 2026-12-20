package com.nyapic.feature.albums

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.DropdownMenuItem
import com.nyapic.core.ui.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.nyapic.core.model.AlbumCard
import com.nyapic.core.model.MediaType
import com.nyapic.core.ui.EmptyState
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.NyaMenuDivider
import com.nyapic.core.ui.NyaPopupMenu
import com.nyapic.core.ui.NyaSubMenu
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.TopBarIcon
import com.nyapic.core.ui.theme.chromeSurface
import kotlinx.coroutines.launch

/**
 * 系统相册：当前媒体库内所有包含媒体的文件夹（由扫描结果自动归类）。
 * 与用户相册共用同一套封面样式与二级页面过渡。
 */
@Composable
fun SystemAlbumsScreen(
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    dataVersion: Int = 0,
    onBack: () -> Unit,
    onOpenAlbum: (Long, String) -> Unit,
    onOpenSettings: () -> Unit,
    onDataChanged: () -> Unit,
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val albumGap = LocalConfiguration.current.screenWidthDp.dp * 0.052f

    var albums by remember { mutableStateOf<List<AlbumCard>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var scanExpanded by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableStateOf(0) }
    var initialScanTried by remember { mutableStateOf(false) }

    LaunchedEffect(dataVersion, refreshKey) {
        albums = runCatching { repository.systemAlbums(root) }
            .onFailure { snackbar?.showSnackbar(it.message ?: "加载系统相册失败") }
            .getOrDefault(emptyList())
        loaded = true
        // 首次进入且全机索引为空时自动做一次增量扫描，避免用户只看到空页面
        if (albums.isEmpty() && !initialScanTried && !scanning) {
            initialScanTried = true
            scanning = true
            runCatching { repository.scanSystemAlbums(root, false) }
            albums = runCatching { repository.systemAlbums(root) }.getOrDefault(emptyList())
            scanning = false
        }
    }
    LaunchedEffect(showMore) {
        if (!showMore) scanExpanded = false
    }

    Box(modifier = Modifier.fillMaxSize().background(chromeSurface())) {
        if (loaded && albums.isEmpty()) {
            EmptyState(
                Icons.Outlined.PhotoLibrary,
                "没有系统相册\n本机存储中还没有包含媒体的文件夹",
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = rememberLazyGridState(),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = albumGap,
                    end = albumGap,
                    top = topInset + 54.dp + 10.dp,
                    bottom = bottomPadding + 12.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(albumGap),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(albums, key = { it.nodeId }) { album ->
                    AlbumTile(
                        name = album.name,
                        coverPath = album.coverPath,
                        coverIsVideo = album.coverMediaType == MediaType.Video,
                        coverMissing = album.coverMissing,
                        count = album.count,
                        onClick = { onOpenAlbum(album.nodeId, album.name) },
                    )
                }
            }
        }

        ScreenTopBar(
            showBack = true,
            onBack = onBack,
            title = "系统相册",
            containerColor = chromeSurface(),
            right = {
                Box {
                    TopBarIcon(Icons.Filled.MoreVert, "更多") { showMore = true }
                    NyaPopupMenu(
                        expanded = showMore,
                        onDismissRequest = { showMore = false },
                    ) {
                        NyaSubMenu(
                            label = "扫描",
                            expanded = scanExpanded,
                            enabled = !scanning,
                            onToggle = { scanExpanded = !scanExpanded },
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
                                                val summary = repository.scanSystemAlbums(root, false)
                                                refreshKey++
                                                onDataChanged()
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
                                    showMore = false
                                    if (!scanning) {
                                        scanning = true
                                        scope.launch {
                                            try {
                                                val summary = repository.scanSystemAlbums(root, true)
                                                refreshKey++
                                                onDataChanged()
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
                                showMore = false
                                onOpenSettings()
                            },
                        )
                    }
                }
            },
        )
    }
}
