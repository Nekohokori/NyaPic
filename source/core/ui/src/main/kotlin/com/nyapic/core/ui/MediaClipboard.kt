package com.nyapic.core.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class MediaClipMode { Copy, Cut }

data class MediaClipEntry(val root: String, val nodeId: Long, val name: String)

/** 应用内的媒体剪贴板：编辑模式复制/剪切的条目在此暂存，随后在浏览页粘贴。 */
object MediaClipboard {
    var mode by mutableStateOf(MediaClipMode.Copy)
        private set

    var entries by mutableStateOf<List<MediaClipEntry>>(emptyList())
        private set

    val isEmpty: Boolean get() = entries.isEmpty()

    fun put(mode: MediaClipMode, root: String, items: List<Pair<Long, String>>) {
        this.mode = mode
        entries = items.map { (id, name) -> MediaClipEntry(root, id, name) }
    }

    fun clear() {
        entries = emptyList()
    }
}
