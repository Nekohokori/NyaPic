package com.nyapic.core.ui

import com.nyapic.core.model.MediaItem
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 按 [groupBy] 对媒体列表分组，返回与网格展示顺序一致的分组结果：
 * 组内保持原始（排序后的）顺序，组间按键的首次出现顺序排列。
 * [MediaGroupBy.None] 返回 null，表示不分组（调用方应原样使用输入列表）。
 */
fun groupedMediaItems(
    items: List<MediaItem>,
    groupBy: MediaGroupBy,
): List<Pair<String, List<MediaItem>>>? = when (groupBy) {
    MediaGroupBy.None -> null
    MediaGroupBy.Type -> items.groupBy { item ->
        item.extension.uppercase().ifBlank {
            item.name.substringAfterLast('.', "").uppercase().ifBlank { "其他" }
        }
    }.toList()
    MediaGroupBy.Location -> items.groupBy { item ->
        File(item.physicalPath).parentFile?.name ?: "其他"
    }.toList()
    MediaGroupBy.Time -> {
        val format = SimpleDateFormat("yyyy年M月", Locale.getDefault())
        items.groupBy { item ->
            val time = item.dateTaken?.takeIf { it > 0 } ?: item.mtime
            format.format(Date(time))
        }.toList()
    }
}

/** 分组后展平为与网格阅读顺序一致的扁平列表；不分组时返回副本，保证调用方每次拿到新引用。 */
fun orderedMediaItems(items: List<MediaItem>, groupBy: MediaGroupBy): List<MediaItem> =
    groupedMediaItems(items, groupBy)?.flatMap { it.second } ?: items.toList()
