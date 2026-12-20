package com.nyapic.core.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 标签剪贴板（类似格式刷）：编辑模式下“复制标签”暂存标签集合，随后“粘贴标签”会用这份集合
 * 整体覆盖目标条目的标签。即使复制到的标签为空也算有内容，粘贴时会清空目标标签。
 * 复制后不会自动清空，便于连续粘贴到多个条目。
 */
object TagClipboard {
    var tagIds by mutableStateOf<List<Long>>(emptyList())
        private set

    /** 是否执行过复制；与标签数量无关，空标签集合也是一次有效的复制。 */
    var hasContent by mutableStateOf(false)
        private set

    val isEmpty: Boolean get() = !hasContent

    fun put(ids: List<Long>) {
        tagIds = ids.distinct()
        hasContent = true
    }

    fun clear() {
        tagIds = emptyList()
        hasContent = false
    }
}
