package com.nyapic.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nyapic.core.model.TagInfo
import kotlin.math.roundToInt

/** 选中胶囊飞向"已选中区"的幽灵动画数据。 */
private class FlyingCapsule(
    val key: Int,
    val name: String,
    val count: Int,
    val start: Rect,
)

/**
 * Tag 栏：无背景，常驻；最左为标签图标（已选中区入口），其右为标签胶囊。
 * 点击胶囊选中并飞向图标压缩消失；点击图标弹出取消选中菜单。
 */
@Composable
fun NyaTagBar(
    items: List<Pair<TagInfo, Int>>,
    loaded: Boolean,
    selected: Set<Long>,
    iconTint: Color,
    onToggle: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedCaps = items.filter { it.first.id in selected }
    val restCaps = items.filter { it.first.id !in selected }
    var showSelectedMenu by remember { mutableStateOf(false) }
    // 栏与图标的坐标，用于计算飞行起点/终点
    var barTopLeft by remember { mutableStateOf(Offset.Zero) }
    var anchorCenter by remember { mutableStateOf(Offset.Zero) }
    val capsuleBounds = remember { mutableStateMapOf<Long, Rect>() }
    var flying by remember { mutableStateOf<List<FlyingCapsule>>(emptyList()) }
    var flySeq by remember { mutableStateOf(0) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .onGloballyPositioned { barTopLeft = it.boundsInRoot().topLeft },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxSize(),
        ) {
            // 已选中区：标签图标，颜色始终跟随顶栏；无选中时点击提示
            Box {
                val painter = rememberVectorPainter(Icons.Outlined.LocalOffer)
                Canvas(
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .size(24.dp)
                        .clickable { showSelectedMenu = true }
                        .onGloballyPositioned {
                            anchorCenter = it.boundsInRoot().center - barTopLeft
                        },
                ) {
                    with(painter) {
                        draw(size, colorFilter = ColorFilter.tint(iconTint))
                    }
                }
                NyaPopupMenu(
                    expanded = showSelectedMenu,
                    onDismissRequest = { showSelectedMenu = false },
                ) {
                    if (selectedCaps.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("未选中标签") },
                            enabled = false,
                            onClick = {},
                        )
                    }
                    selectedCaps.forEach { (tag, _) ->
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TagDot(listOf(tag.color))
                                    Spacer(Modifier.width(10.dp))
                                    Text(tag.name)
                                }
                            },
                            onClick = {
                                onToggle(tag.id)
                                if (selected.size <= 1) showSelectedMenu = false
                            },
                        )
                    }
                }
            }
            // 图标与胶囊区之间的细分割线（1 物理像素）
            val hairline = with(LocalDensity.current) { 1.toDp() }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .width(hairline)
                    .height(18.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)),
            )
            if (items.isEmpty()) {
                if (loaded) {
                    Text(
                        text = "无标签",
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            } else {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(restCaps, key = { it.first.id }) { (tag, count) ->
                        TagCapsule(
                            name = tag.name,
                            count = count,
                            onClick = {
                                // 记录起点，播放"飞到已选中区压缩消失"的幽灵动画
                                val rect = capsuleBounds[tag.id]
                                if (rect != null) {
                                    flySeq += 1
                                    flying = flying + FlyingCapsule(
                                        flySeq, tag.name, count,
                                        Rect(rect.topLeft - barTopLeft, rect.size),
                                    )
                                }
                                onToggle(tag.id)
                            },
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = tween(200),
                                    fadeOutSpec = tween(200),
                                    placementSpec = tween(200),
                                )
                                .onGloballyPositioned {
                                    capsuleBounds[tag.id] = it.boundsInRoot()
                                },
                        )
                    }
                }
            }
        }
        // 飞行中的胶囊幽灵：水平向左平移到图标处，压缩并淡出
        flying.forEach { ghost ->
            val progress = remember { Animatable(0f) }
            LaunchedEffect(ghost.key) {
                progress.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
                flying = flying.filter { it.key != ghost.key }
            }
            val p = progress.value
            // 目标为图标中心，需换算成胶囊左上角坐标，保证水平移动
            val target = if (anchorCenter == Offset.Zero) {
                ghost.start.topLeft
            } else {
                Offset(
                    anchorCenter.x - ghost.start.width / 2,
                    anchorCenter.y - ghost.start.height / 2,
                )
            }
            val x = ghost.start.left + (target.x - ghost.start.left) * p
            val y = ghost.start.top + (target.y - ghost.start.top) * p
            Box(
                modifier = Modifier
                    .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                    .graphicsLayer {
                        alpha = 1f - p
                        val scale = 1f - 0.85f * p
                        scaleX = scale
                        scaleY = scale
                    },
            ) {
                TagCapsule(name = ghost.name, count = ghost.count, onClick = {})
            }
        }
    }
}

/** 标签胶囊：计数（数量大于 0 时显示在名称左侧）+ 名称。 */
@Composable
private fun TagCapsule(
    name: String,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val foreground = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = name,
            color = foreground,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
        if (count > 0) {
            Spacer(Modifier.width(5.dp))
            Text(
                text = count.toString(),
                color = foreground.copy(alpha = 0.6f),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}
