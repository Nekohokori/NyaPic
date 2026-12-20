package com.nyapic.feature.albums

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nyapic.core.model.BrowseItem
import com.nyapic.core.model.SortField
import com.nyapic.core.model.SortSpec
import com.nyapic.core.ui.FolderGlyph
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.RefArrowBadge
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.ThumbnailImage
import com.nyapic.core.ui.theme.chromeSurface
import kotlinx.coroutines.launch

private data class PickerCrumb(val id: Long?, val name: String)

/**
 * 来源选择器（二级页面）：在当前媒体库内勾选文件夹、引用文件夹、媒体与引用媒体。
 * 每个文件夹只贡献本层媒体，需要包含子文件夹时请一并勾选。
 */
@Composable
fun AlbumPickerScreen(
    albumId: Long,
    libraryName: String,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    var crumbs by remember {
        mutableStateOf(listOf(PickerCrumb(null, libraryName.ifBlank { "媒体库" })))
    }
    var items by remember { mutableStateOf<List<BrowseItem>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var saving by remember { mutableStateOf(false) }
    val currentId = crumbs.last().id
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LaunchedEffect(root, currentId) {
        items = runCatching {
            repository.children(root, currentId, SortSpec(SortField.Name, true))
        }
            .onFailure { snackbar?.showSnackbar(it.message ?: "加载失败") }
            .getOrDefault(emptyList())
    }

    fun goBack() {
        if (crumbs.size > 1) crumbs = crumbs.dropLast(1) else onBack()
    }

    BackHandler { goBack() }

    Box(modifier = Modifier.fillMaxSize().background(chromeSurface())) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = topInset + 54.dp + 8.dp,
                bottom = 72.dp,
            ),
        ) {
            items(items, key = { it.nodeId }) { item ->
                val checked = item.nodeId in selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (item.kind.isFolder) {
                                crumbs = crumbs + PickerCrumb(item.nodeId, item.name)
                            } else {
                                selected = if (checked) {
                                    selected - item.nodeId
                                } else {
                                    selected + item.nodeId
                                }
                            }
                        }
                        .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(42.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (item.kind.isFolder) {
                            FolderGlyph(Modifier.size(width = 34.dp, height = 28.dp))
                        } else {
                            ThumbnailImage(
                                path = item.physicalPath,
                                isVideo = item.mediaType == com.nyapic.core.model.MediaType.Video,
                                isRef = item.isRef,
                                missing = item.missing,
                                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)),
                                rounded = false,
                            )
                        }
                        if (item.isRef && item.kind.isFolder) {
                            // 文件引用由 ThumbnailImage 内部绘制角标，这里只给文件夹补充
                            RefArrowBadge(
                                color = if (item.missing) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.align(Alignment.BottomEnd),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = item.name,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { value ->
                            selected = if (value) {
                                selected + item.nodeId
                            } else {
                                selected - item.nodeId
                            }
                        },
                    )
                }
            }
        }

        Column(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
            ScreenTopBar(
                showBack = true,
                onBack = { goBack() },
                title = "选择来源 · ${crumbs.last().name}",
                containerColor = chromeSurface(),
            )
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            color = chromeSurface(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "已选 ${selected.size} 项",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Button(
                    enabled = selected.isNotEmpty() && !saving,
                    onClick = {
                        saving = true
                        scope.launch {
                            runCatching {
                                repository.addAlbumSources(root, albumId, selected.toList())
                            }
                                .onSuccess {
                                    snackbar?.showSnackbar("已添加 ${selected.size} 个来源")
                                    onDone()
                                }
                                .onFailure {
                                    saving = false
                                    snackbar?.showSnackbar(it.message ?: "添加失败")
                                }
                        }
                    },
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "添加",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }
        }
    }
}
