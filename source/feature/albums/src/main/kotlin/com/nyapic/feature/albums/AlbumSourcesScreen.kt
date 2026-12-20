package com.nyapic.feature.albums

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyapic.core.model.AlbumSourceInfo
import com.nyapic.core.model.MediaType
import com.nyapic.core.ui.FolderGlyph
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.RefArrowBadge
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.ThumbnailImage
import com.nyapic.core.ui.TopBarIcon
import com.nyapic.core.ui.theme.chromeSurface
import kotlinx.coroutines.launch

/** 相册来源设置（二级页面）：查看、添加、移除来源。 */
@Composable
fun AlbumSourcesScreen(
    albumId: Long,
    dataVersion: Int = 0,
    onBack: () -> Unit,
    onAddSources: () -> Unit,
    onChanged: () -> Unit,
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    var sources by remember { mutableStateOf<List<AlbumSourceInfo>>(emptyList()) }
    var version by remember { mutableStateOf(0) }

    LaunchedEffect(root, albumId, dataVersion, version) {
        sources = runCatching { repository.albumSources(root, albumId) }
            .onFailure { snackbar?.showSnackbar(it.message ?: "加载来源失败") }
            .getOrDefault(emptyList())
    }

    Column(modifier = Modifier.fillMaxSize().background(chromeSurface())) {
        ScreenTopBar(
            showBack = true,
            onBack = onBack,
            title = "相册来源",
            containerColor = chromeSurface(),
            right = {
                TopBarIcon(Icons.Filled.Add, "添加来源") { onAddSources() }
            },
        )

        if (sources.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "还没有来源\n点击右上角 + 添加文件夹或媒体",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(sources, key = { it.nodeId }) { source ->
                    SourceRow(
                        source = source,
                        onSetPrimary = {
                            scope.launch {
                                runCatching {
                                    repository.setPrimaryAlbumSource(
                                        root,
                                        albumId,
                                        source.nodeId,
                                    )
                                }
                                    .onSuccess {
                                        version += 1
                                        onChanged()
                                    }
                                    .onFailure {
                                        snackbar?.showSnackbar(it.message ?: "设置主来源失败")
                                    }
                            }
                        },
                        onRemove = {
                            scope.launch {
                                runCatching {
                                    repository.removeAlbumSource(root, albumId, source.nodeId)
                                }
                                    .onSuccess {
                                        version += 1
                                        onChanged()
                                    }
                                    .onFailure {
                                        snackbar?.showSnackbar(it.message ?: "移除失败")
                                    }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceRow(
    source: AlbumSourceInfo,
    onSetPrimary: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(40.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (source.kind.isFolder) {
                FolderGlyph(Modifier.size(width = 34.dp, height = 28.dp))
            } else {
                ThumbnailImage(
                    path = source.physicalPath,
                    isVideo = false,
                    isRef = source.isRef,
                    missing = source.missing,
                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)),
                    rounded = false,
                )
            }
            if (source.isRef && source.kind.isFolder) {
                // 文件引用的角标由 ThumbnailImage 内部绘制，这里只给文件夹补充
                RefArrowBadge(
                    color = if (source.missing) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = source.name,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = buildString {
                    append(
                        when {
                            source.kind.isFolder && source.isRef -> "引用文件夹"
                            source.kind.isFolder -> "文件夹"
                            source.isRef -> "引用媒体"
                            else -> "媒体"
                        }
                    )
                    if (source.kind.isFolder) append(" · ${source.count} 项")
                    if (source.isPrimary) append(" · 主来源")
                    if (source.missing) append(" · 未就绪")
                },
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // 只有文件夹（含引用文件夹）可以设为主来源
        if (source.kind.isFolder) {
            IconButton(onClick = onSetPrimary) {
                Icon(
                    if (source.isPrimary) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = if (source.isPrimary) "已设为主来源" else "设为主来源",
                    tint = if (source.isPrimary) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        IconButton(onClick = onRemove) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "移除来源",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
