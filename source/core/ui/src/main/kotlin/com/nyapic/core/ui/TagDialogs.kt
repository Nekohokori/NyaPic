package com.nyapic.core.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyapic.core.model.TagInfo
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.theme.LocalDarkTheme

/**
 * 与"详情"抽屉同款的标签面板：上方为标签胶囊多选，下方为长胶囊输入框与取色器，
 * 两者之间用延伸到屏幕边缘的细线分隔。只有点击"确定"后才回调，不动态生效。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NyaTagSheet(
    tags: List<TagInfo>,
    initialSelected: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: (selected: Set<Long>, newName: String, newColor: Long) -> Unit,
) {
    val light = !LocalDarkTheme.current
    var selected by remember(initialSelected) { mutableStateOf(initialSelected) }
    var newName by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(TagPalette.first()) }
    var useCustom by remember { mutableStateOf(false) }
    val hsv = remember {
        FloatArray(3).also { AndroidColor.colorToHSV(color.toInt(), it) }
    }
    var hue by remember { mutableStateOf(hsv[0]) }
    var brightness by remember { mutableStateOf(hsv[2].coerceIn(0.2f, 1f)) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (light) Color.White else MaterialTheme.colorScheme.surface,
    ) {
        CompositionLocalProvider(LocalRippleConfiguration provides null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "标签",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { onConfirm(selected, newName.trim(), color) },
                ) { Text("确定") }
            }
            TagSheetLine()

            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                if (tags.isEmpty()) {
                    Text(
                        text = "暂无标签，可在下方新建。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        tags.forEach { tag ->
                            TagCapsule(
                                tag = tag,
                                selected = tag.id in selected,
                                light = light,
                                onClick = {
                                    selected = if (tag.id in selected) {
                                        selected - tag.id
                                    } else {
                                        selected + tag.id
                                    }
                                },
                            )
                        }
                    }
                }
            }

            TagSheetLine()

            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .background(
                            if (light) Color(0xFFF5F5F5) else MaterialTheme.colorScheme.surfaceVariant,
                            CircleShape,
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = if (light) {
                                Color(0xFF1B1B1B)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        decorationBox = { inner ->
                            Box {
                                if (newName.isEmpty()) {
                                    Text(
                                        text = "新建标签",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TagPalette.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .background(colorOf(preset), CircleShape)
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
                            .background(
                                if (useCustom) {
                                    colorOf(color)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                CircleShape,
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
                                color = sheetCustomColor(hue, brightness)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("+", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                if (useCustom) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .background(colorOf(color), RoundedCornerShape(6.dp))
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
                            color = sheetCustomColor(hue, brightness)
                        },
                        valueRange = 0f..360f,
                    )
                    Text("明度", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = brightness,
                        onValueChange = {
                            brightness = it
                            color = sheetCustomColor(hue, brightness)
                        },
                        valueRange = 0.2f..1f,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        }
    }
}

@Composable
private fun TagCapsule(
    tag: TagInfo,
    selected: Boolean,
    light: Boolean,
    onClick: () -> Unit,
) {
    val background = when {
        light && selected -> Color(0xFFDCE1E8)
        light -> Color(0xFFF5F5F5)
        selected -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.20f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = when {
        light && selected -> Color(0xFF1B1B1B)
        light -> Color(0xFF5A5A5A)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .background(background, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .background(colorOf(tag.color), CircleShape)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = tag.name,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor,
            maxLines = 1,
        )
    }
}

private fun sheetCustomColor(hue: Float, value: Float): Long {
    val rgb = AndroidColor.HSVToColor(floatArrayOf(hue, 0.85f, value))
    return 0xFF000000L or (rgb.toLong() and 0xFFFFFFL)
}

/** 通屏细线：从屏幕左边缘延伸到右边缘。 */
@Composable
private fun TagSheetLine() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f),
    )
}

@Composable
fun TagFilterDialog(
    tags: List<TagInfo>,
    initialSelected: Set<Long>,
    initialMatchAll: Boolean,
    onDismiss: () -> Unit,
    onApply: (Set<Long>, Boolean) -> Unit,
) {
    var selected by remember(initialSelected) { mutableStateOf(initialSelected) }
    var matchAll by remember(initialMatchAll) { mutableStateOf(initialMatchAll) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("按标签筛选") },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !matchAll,
                        onClick = { matchAll = false },
                        label = { Text("任一标签") },
                    )
                    FilterChip(
                        selected = matchAll,
                        onClick = { matchAll = true },
                        label = { Text("全部标签") },
                    )
                }
                Spacer(Modifier.size(8.dp))
                if (tags.isEmpty()) {
                    Text("还没有标签。")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 340.dp)) {
                        items(tags, key = { it.id }) { tag ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selected = if (tag.id in selected) {
                                            selected - tag.id
                                        } else {
                                            selected + tag.id
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = tag.id in selected,
                                    onCheckedChange = {
                                        selected = if (tag.id in selected) {
                                            selected - tag.id
                                        } else {
                                            selected + tag.id
                                        }
                                    },
                                )
                                Box(
                                    Modifier
                                        .size(12.dp)
                                        .background(colorOf(tag.color), CircleShape)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(tag.name)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "${tag.count}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onApply(selected, matchAll) },
                enabled = selected.isNotEmpty(),
            ) { Text("应用") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
