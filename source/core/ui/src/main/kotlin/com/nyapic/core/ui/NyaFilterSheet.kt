package com.nyapic.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyapic.core.model.TagInfo
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.theme.LocalDarkTheme

/** 筛选抽屉中可选的常见扩展名。 */
private val FilterExtensions = listOf(
    "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "avif",
    "mp4", "mov", "mkv", "webm", "avi", "m4v", "3gp",
)

/**
 * 与媒体显示页"详情"抽屉同款的筛选面板：占屏幕高度 2/3，
 * 从上到下依次为时间（1-12 月）、类型（扩展名）、标签，参数之间以通屏细线分隔，可多选组合。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NyaFilterSheet(
    tags: List<TagInfo>,
    selectedMonths: Set<Int>,
    onMonthsChange: (Set<Int>) -> Unit,
    selectedTypes: Set<String>,
    onTypesChange: (Set<String>) -> Unit,
    selectedTagIds: Set<Long>,
    onTagIdsChange: (Set<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    val light = !LocalDarkTheme.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (light) Color.White else MaterialTheme.colorScheme.surface,
    ) {
        val sheetHeight = LocalConfiguration.current.screenHeightDp.dp * 2 / 3
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "筛选",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = {
                        onMonthsChange(emptySet())
                        onTypesChange(emptySet())
                        onTagIdsChange(emptySet())
                    },
                ) { Text("清除全部") }
            }
            SheetDivider()

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                FilterSectionTitle("时间")
                // 6 列 × 2 行，等宽对齐
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    (0 until 2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (1..6).forEach { column ->
                                val month = row * 6 + column
                                FilterPill(
                                    text = "${month}月",
                                    selected = month in selectedMonths,
                                    light = light,
                                    onClick = {
                                        onMonthsChange(
                                            if (month in selectedMonths) {
                                                selectedMonths - month
                                            } else {
                                                selectedMonths + month
                                            }
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            SheetDivider()
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                FilterSectionTitle("类型")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilterExtensions.forEach { extension ->
                        FilterPill(
                            text = extension.uppercase(),
                            selected = extension in selectedTypes,
                            light = light,
                            onClick = {
                                onTypesChange(
                                    if (extension in selectedTypes) {
                                        selectedTypes - extension
                                    } else {
                                        selectedTypes + extension
                                    }
                                )
                            },
                        )
                    }
                }
            }

            SheetDivider()
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                FilterSectionTitle("标签")
                if (tags.isEmpty()) {
                    Text(
                        text = "暂无标签",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        tags.forEach { tag ->
                            FilterPill(
                                text = tag.name,
                                selected = tag.id in selectedTagIds,
                                light = light,
                                leadingDot = tag.color,
                                onClick = {
                                    onTagIdsChange(
                                        if (tag.id in selectedTagIds) {
                                            selectedTagIds - tag.id
                                        } else {
                                            selectedTagIds + tag.id
                                        }
                                    )
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** 通屏细线：从屏幕左边缘延伸到右边缘。 */
@Composable
private fun SheetDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 12.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f),
    )
}

/** 灰色胶囊按钮：无描边，选中时加深底色。 */
@Composable
private fun FilterPill(
    text: String,
    selected: Boolean,
    light: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingDot: Long? = null,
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
        modifier = modifier
            .background(background, CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (leadingDot != null) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(colorOf(leadingDot), CircleShape)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun FilterSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}
