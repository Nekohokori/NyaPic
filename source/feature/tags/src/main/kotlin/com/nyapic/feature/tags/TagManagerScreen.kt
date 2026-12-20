package com.nyapic.feature.tags

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import com.nyapic.core.ui.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nyapic.core.model.TagInfo
import com.nyapic.core.ui.EmptyState
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.TagPalette
import com.nyapic.core.ui.TopBarIcon
import com.nyapic.core.ui.colorOf
import com.nyapic.core.ui.theme.warningSurface
import kotlinx.coroutines.launch

@Composable
fun TagManagerScreen(
    onBack: () -> Unit,
    onChanged: () -> Unit = {},
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    var tags by remember { mutableStateOf<List<TagInfo>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TagInfo?>(null) }
    var deleting by remember { mutableStateOf<TagInfo?>(null) }

    LaunchedEffect(root, reload) {
        tags = runCatching { repository.tags(root) }.getOrDefault(emptyList())
    }

    fun notify(message: String) {
        scope.launch { snackbar?.showSnackbar(message) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenTopBar(
            showBack = true,
            onBack = onBack,
            title = "标签管理",
            right = {
                TopBarIcon(Icons.Filled.Add, "新建标签") { creating = true }
            },
        )
        if (tags.isEmpty()) {
            EmptyState(
                Icons.Outlined.LocalOffer,
                "还没有标签",
                modifier = Modifier.weight(1f),
            )
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(tags, key = { it.id }) { tag ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editing = tag }
                            .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(14.dp)
                                .background(colorOf(tag.color), CircleShape)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tag.name,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${tag.count} 个条目",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { editing = tag }) {
                            Icon(Icons.Filled.Edit, contentDescription = "编辑标签")
                        }
                        IconButton(onClick = { deleting = tag }) {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = "删除标签",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 40.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }

    if (creating) {
        TagDefinitionDialog(
            title = "新建标签",
            initialName = "",
            initialColor = TagPalette.first(),
            onDismiss = { creating = false },
            onConfirm = { name, color ->
                creating = false
                scope.launch {
                    try {
                        repository.createTag(root, name, color)
                        reload += 1
                        onChanged()
                        notify("已创建标签「$name」")
                    } catch (failure: Exception) {
                        notify(failure.message ?: "创建标签失败")
                    }
                }
            },
        )
    }

    val editingTag = editing
    if (editingTag != null) {
        TagDefinitionDialog(
            title = "编辑标签",
            initialName = editingTag.name,
            initialColor = editingTag.color,
            onDismiss = { editing = null },
            onConfirm = { name, color ->
                editing = null
                scope.launch {
                    try {
                        repository.updateTag(root, editingTag.id, name, color)
                        reload += 1
                        onChanged()
                        notify("标签已更新")
                    } catch (failure: Exception) {
                        notify(failure.message ?: "更新标签失败")
                    }
                }
            },
        )
    }

    val deletingTag = deleting
    if (deletingTag != null) {
        AlertDialog(
            containerColor = warningSurface(),
            onDismissRequest = { deleting = null },
            title = { Text("删除标签") },
            text = {
                Text("删除「${deletingTag.name}」会将其从 ${deletingTag.count} 个条目上移除，确定继续吗？")
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        try {
                            repository.deleteTag(root, deletingTag.id)
                            reload += 1
                            onChanged()
                            notify("已删除标签")
                        } catch (failure: Exception) {
                            notify(failure.message ?: "删除标签失败")
                        }
                    }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消") }
            },
        )
    }
}

private fun customColorOf(hue: Float, value: Float): Long {
    val rgb = AndroidColor.HSVToColor(floatArrayOf(hue, 0.85f, value))
    return 0xFF000000L or (rgb.toLong() and 0xFFFFFFL)
}

@Composable
private fun TagDefinitionDialog(
    title: String,
    initialName: String,
    initialColor: Long,
    onDismiss: () -> Unit,
    onConfirm: (String, Long) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var color by remember { mutableStateOf(initialColor) }
    var useCustom by remember { mutableStateOf(initialColor !in TagPalette) }

    val hsv = remember {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColor.toInt(), it) }
    }
    var hue by remember { mutableStateOf(hsv[0]) }
    var brightness by remember { mutableStateOf(hsv[2].coerceIn(0.2f, 1f)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("名称") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Text("颜色", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TagPalette.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(colorOf(preset))
                                .border(
                                    width = if (!useCustom && color == preset) 2.dp else 1.dp,
                                    color = if (!useCustom && color == preset) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                    shape = CircleShape,
                                )
                                .clickable {
                                    useCustom = false
                                    color = preset
                                }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(
                                if (useCustom) {
                                    colorOf(color)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            )
                            .border(
                                width = if (useCustom) 2.dp else 1.dp,
                                color = if (useCustom) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = CircleShape,
                            )
                            .clickable {
                                useCustom = true
                                color = customColorOf(hue, brightness)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("+", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (useCustom) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(colorOf(color))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "#%06X".format(color and 0xFFFFFF),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text("色相", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = hue,
                        onValueChange = {
                            hue = it
                            color = customColorOf(hue, brightness)
                        },
                        valueRange = 0f..360f,
                    )
                    Text("明度", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = brightness,
                        onValueChange = {
                            brightness = it
                            color = customColorOf(hue, brightness)
                        },
                        valueRange = 0.2f..1f,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name.trim(), color) },
            ) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
