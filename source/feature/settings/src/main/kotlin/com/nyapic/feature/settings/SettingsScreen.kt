package com.nyapic.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import com.nyapic.core.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nyapic.core.data.NyaPicRepository
import com.nyapic.core.data.ThumbnailService
import com.nyapic.core.data.VideoThumbnailService
import com.nyapic.core.model.LibraryEntry
import com.nyapic.core.model.SortField
import com.nyapic.core.model.SortSpec
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.ScreenTopBar
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    libraries: List<LibraryEntry>,
    currentRoot: String,
    theme: ThemeMode,
    showMediaNames: Boolean,
    sort: SortSpec,
    thumbnailCacheLimitMb: Int = 1000,
    onBack: () -> Unit,
    onAddLibrary: () -> Unit,
    onSwitchLibrary: (String) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onShowMediaNamesChange: (Boolean) -> Unit,
    onSortChange: (SortSpec) -> Unit,
    onThumbnailCacheLimitChange: (Int) -> Unit = {},
    onRemoveLibrary: (String) -> Unit,
    onLibrariesChanged: () -> Unit,
    onDataChanged: () -> Unit = {},
) {
    val repository = LocalRepository.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    var scanning by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<LibraryEntry?>(null) }
    var renameText by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<LibraryEntry?>(null) }
    var pickingCacheLimit by remember { mutableStateOf(false) }

    fun notify(message: String) {
        scope.launch { snackbar?.showSnackbar(message) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenTopBar(showBack = true, onBack = onBack, title = "设置")

        LazyColumn(modifier = Modifier.weight(1f)) {
            item { SectionHeader("外观") }
            ThemeMode.entries.forEach { mode ->
                item(key = "theme-${mode.name}") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onThemeChange(mode) }
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = theme == mode,
                            onClick = { onThemeChange(mode) },
                        )
                        Text(themeLabel(mode))
                    }
                }
            }

            item { SectionHeader("浏览") }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("显示媒体名称")
                        Text(
                            "关闭后文件夹视图中的媒体不显示文件名",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = showMediaNames,
                        onCheckedChange = onShowMediaNamesChange,
                    )
                }
            }
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("默认排序")
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SortField.entries.forEach { field ->
                            SortChip(
                                label = sortLabel(field),
                                selected = sort.field == field,
                                onClick = { onSortChange(sort.copy(field = field)) },
                            )
                        }
                        SortChip(
                            label = if (sort.ascending) "升序 ↑" else "降序 ↓",
                            selected = false,
                            onClick = { onSortChange(sort.copy(ascending = !sort.ascending)) },
                        )
                    }
                }
            }

            item { SectionHeader("媒体库") }
            items(libraries, key = { it.rootPath }) { entry ->
                val active = entry.rootPath == currentRoot
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSwitchLibrary(entry.rootPath) }
                        .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (active) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "当前媒体库",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Box(Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.displayName,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = entry.rootPath,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = {
                        renaming = entry
                        renameText = entry.displayName
                    }) {
                        Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = "重命名")
                    }
                    IconButton(onClick = { removing = entry }) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = "移除媒体库",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAddLibrary() }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("添加媒体库…")
                }
            }

            item { SectionHeader("扫描与缓存") }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        enabled = !scanning,
                        onClick = {
                            scanning = true
                            scope.launch {
                                try {
                                    val summary = repository.scan(currentRoot, false)
                                    onDataChanged()
                                    notify("新增 ${summary.added}，更新 ${summary.updated}，移除 ${summary.removed}")
                                } catch (failure: Exception) {
                                    notify(failure.message ?: "扫描失败")
                                } finally {
                                    scanning = false
                                }
                            }
                        },
                    ) { Text("增量扫描") }
                    TextButton(
                        enabled = !scanning,
                        onClick = {
                            scanning = true
                            scope.launch {
                                try {
                                    val summary = repository.scan(currentRoot, true)
                                    onDataChanged()
                                    notify("全量扫描完成：${summary.scanned} 项")
                                } catch (failure: Exception) {
                                    notify(failure.message ?: "扫描失败")
                                } finally {
                                    scanning = false
                                }
                            }
                        },
                    ) { Text("全量扫描") }
                    if (scanning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { pickingCacheLimit = true }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("缩略图缓存上限")
                        Text(
                            "限制 .nyapic_thumbs 占用的最大空间，超出后自动清理最早的缓存",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        formatCacheLimit(thumbnailCacheLimitMb),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val rootFile = File(currentRoot)
                            val removed = runCatching {
                                File(rootFile, ".nyapic_thumbs").deleteRecursively()
                            }.getOrDefault(false)
                            ThumbnailService.setLibrary(null)
                            ThumbnailService.setLibrary(currentRoot)
                            VideoThumbnailService.setLibrary(null)
                            VideoThumbnailService.setLibrary(currentRoot)
                            notify(if (removed) "缩略图缓存已清理" else "没有可清理的缓存")
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("清理缩略图缓存")
                }
            }

            item { SectionHeader("关于") }
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("NyaPic", fontWeight = FontWeight.SemiBold)
                    Text(
                        "版本 1.0.0",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "媒体索引保存在每个媒体库根目录的 lib.db 中。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    val renameEntry = renaming
    if (renameEntry != null) {
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("重命名媒体库") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("显示名称") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        val name = renameText.trim()
                        renaming = null
                        scope.launch {
                            try {
                                repository.renameLibrary(renameEntry.rootPath, name)
                                onLibrariesChanged()
                                notify("已重命名")
                            } catch (failure: Exception) {
                                notify(failure.message ?: "重命名失败")
                            }
                        }
                    },
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) { Text("取消") }
            },
        )
    }

    if (pickingCacheLimit) {
        AlertDialog(
            onDismissRequest = { pickingCacheLimit = false },
            title = { Text("缩略图缓存上限") },
            text = {
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    items(thumbnailCacheLimitOptions(), key = { it }) { mb ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    pickingCacheLimit = false
                                    onThumbnailCacheLimitChange(mb)
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = thumbnailCacheLimitMb == mb,
                                onClick = {
                                    pickingCacheLimit = false
                                    onThumbnailCacheLimitChange(mb)
                                },
                            )
                            Text(formatCacheLimit(mb))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickingCacheLimit = false }) { Text("取消") }
            },
        )
    }

    val removeEntry = removing
    if (removeEntry != null) {
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("移除媒体库") },
            text = {
                Text("将删除该媒体库的 lib.db、lib.xml 和缩略图缓存，媒体文件本身会保留。确定继续吗？")
            },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    onRemoveLibrary(removeEntry.rootPath)
                }) { Text("移除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { removing = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Column {
        Spacer(Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
    }
}

@Composable
private fun SortChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                CircleShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

private fun themeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.System -> "跟随系统"
    ThemeMode.Light -> "浅色"
    ThemeMode.Dark -> "深色"
}

private fun sortLabel(field: SortField): String = when (field) {
    SortField.Name -> "名称"
    SortField.Time -> "时间"
    SortField.Size -> "大小"
    SortField.Type -> "类型"
}

private fun thumbnailCacheLimitOptions(): List<Int> =
    (200..4000 step 200).toList() + 4096

private fun formatCacheLimit(mb: Int): String =
    if (mb >= 1024 && mb % 1024 == 0) "${mb / 1024}GB" else "${mb}MB"
