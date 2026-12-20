package com.nyapic.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyapic.core.ui.theme.chromeSurface

/** 导航栏与编辑工具栏共用的高度，保证两者切换时视觉一致。 */
val BottomBarHeight = 64.dp

/** 编辑工具栏的布局：默认、文件夹浏览页与媒体墙（全局/相册详情）。 */
enum class EditBarStyle { Default, Browse, Media, Trash, Albums }

/**
 * 编辑模式工具栏的共享状态。
 * 各视图页在编辑模式下写入可用性与回调，App 层负责渲染工具栏并做切换动画。
 */
@Stable
class EditBarState {
    /** 当前渲染哪种工具栏布局；由持有编辑模式各视图在组合时设置。 */
    var style by mutableStateOf(EditBarStyle.Default)

    // ---- 默认布局：标签 / 引用 / 复制 / 剪切 / 删除 / 分享 ----
    var tagEnabled by mutableStateOf(false)
    var refEnabled by mutableStateOf(false)
    var shareEnabled by mutableStateOf(false)
    var copyEnabled by mutableStateOf(false)
    var cutEnabled by mutableStateOf(false)
    var deleteEnabled by mutableStateOf(false)

    var onTag: () -> Unit = {}
    var onRef: () -> Unit = {}
    var onShare: () -> Unit = {}
    var onCopy: () -> Unit = {}
    var onCut: () -> Unit = {}
    var onDelete: () -> Unit = {}

    // ---- 媒体墙布局：分享 / 标签 / 复制 / 删除 / 更多 ----
    var addEnabled by mutableStateOf(false)
    var moveEnabled by mutableStateOf(false)
    var moreEnabled by mutableStateOf(false)

    var onAdd: () -> Unit = {}
    var onMove: () -> Unit = {}

    /** “更多”下拉菜单的展开状态。 */
    var moreExpanded by mutableStateOf(false)

    // ---- 媒体墙“更多”菜单：复制到粘贴板 ----
    var copyClipboardEnabled by mutableStateOf(false)
    var onCopyClipboard: () -> Unit = {}

    // ---- “更多”菜单项 ----
    var renameEnabled by mutableStateOf(false)
    var copyTagsEnabled by mutableStateOf(false)
    var copyRefEnabled by mutableStateOf(false)
    var copySelfEnabled by mutableStateOf(false)
    var pasteTagsEnabled by mutableStateOf(false)

    var onRename: () -> Unit = {}
    var onCopyTags: () -> Unit = {}
    var onCopyRef: () -> Unit = {}
    var onCopySelf: () -> Unit = {}
    var onPasteTags: () -> Unit = {}

    // ---- 回收站布局：还原 / 彻底删除 ----
    var restoreEnabled by mutableStateOf(false)
    var onRestore: () -> Unit = {}
    var purgeEnabled by mutableStateOf(false)
    var onPurge: () -> Unit = {}

    // ---- 相册根页面布局：重命名 / 解散 ----
    var dissolveEnabled by mutableStateOf(false)
    var onDissolve: () -> Unit = {}

    fun clear() {
        style = EditBarStyle.Default
        tagEnabled = false
        refEnabled = false
        shareEnabled = false
        copyEnabled = false
        cutEnabled = false
        deleteEnabled = false
        onTag = {}
        onRef = {}
        onShare = {}
        onCopy = {}
        onCut = {}
        onDelete = {}
        addEnabled = false
        moveEnabled = false
        moreEnabled = false
        onAdd = {}
        onMove = {}
        moreExpanded = false
        copyClipboardEnabled = false
        onCopyClipboard = {}
        renameEnabled = false
        copyTagsEnabled = false
        copyRefEnabled = false
        copySelfEnabled = false
        pasteTagsEnabled = false
        onRename = {}
        onCopyTags = {}
        onCopyRef = {}
        onCopySelf = {}
        onPasteTags = {}
        restoreEnabled = false
        onRestore = {}
        purgeEnabled = false
        onPurge = {}
        dissolveEnabled = false
        onDissolve = {}
    }
}

@Composable
fun EditBottomBar(state: EditBarState) {
    Surface(color = chromeSurface()) {
        Column(Modifier.navigationBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BottomBarHeight),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (state.style) {
                    EditBarStyle.Default -> DefaultActions(state)
                    EditBarStyle.Browse -> BrowseActions(state)
                    EditBarStyle.Media -> MediaActions(state)
                    EditBarStyle.Trash -> TrashActions(state)
                    EditBarStyle.Albums -> AlbumActions(state)
                }
            }
        }
    }
}

@Composable
private fun DefaultActions(state: EditBarState) {
    EditBarAction(Icons.Outlined.LocalOffer, "标签", state.tagEnabled) { state.onTag() }
    EditBarAction(Icons.Outlined.Link, "引用", state.refEnabled) { state.onRef() }
    EditBarAction(Icons.Outlined.ContentCopy, "复制", state.copyEnabled) { state.onCopy() }
    EditBarAction(Icons.Outlined.ContentCut, "剪切", state.cutEnabled) { state.onCut() }
    EditBarAction(Icons.Outlined.Delete, "删除", state.deleteEnabled) { state.onDelete() }
    EditBarAction(Icons.Outlined.Share, "分享", state.shareEnabled) { state.onShare() }
}

@Composable
private fun BrowseActions(state: EditBarState) {
    EditBarAction(Icons.Outlined.Share, "分享", state.shareEnabled) { state.onShare() }
    EditBarAction(Icons.Outlined.LocalOffer, "标签", state.tagEnabled) { state.onTag() }
    EditBarAction(Icons.Outlined.ContentCopy, "复制", state.copyEnabled) { state.onCopy() }
    EditBarAction(Icons.Outlined.Delete, "删除", state.deleteEnabled) { state.onDelete() }
    Box {
        EditBarAction(
            Icons.Outlined.MoreHoriz,
            "更多",
            state.moreEnabled,
        ) { state.moreExpanded = true }
        NyaPopupMenu(
            expanded = state.moreExpanded,
            onDismissRequest = { state.moreExpanded = false },
        ) {
            DropdownMenuItem(
                text = { Text("添加到") },
                enabled = state.addEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onAdd()
                },
            )
            DropdownMenuItem(
                text = { Text("重命名") },
                enabled = state.renameEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onRename()
                },
            )
            NyaMenuDivider()
            DropdownMenuItem(
                text = { Text("剪切") },
                enabled = state.moveEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onMove()
                },
            )
            NyaMenuDivider()
            DropdownMenuItem(
                text = { Text("复制本体") },
                enabled = state.copySelfEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onCopySelf()
                },
            )
            DropdownMenuItem(
                text = { Text("复制引用") },
                enabled = state.copyRefEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onCopyRef()
                },
            )
            DropdownMenuItem(
                text = { Text("复制标签") },
                enabled = state.copyTagsEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onCopyTags()
                },
            )
            NyaMenuDivider()
            DropdownMenuItem(
                text = { Text("粘贴标签") },
                enabled = state.pasteTagsEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onPasteTags()
                },
            )
        }
    }
}

@Composable
private fun MediaActions(state: EditBarState) {
    EditBarAction(Icons.Outlined.Share, "分享", state.shareEnabled) { state.onShare() }
    EditBarAction(Icons.Outlined.LocalOffer, "标签", state.tagEnabled) { state.onTag() }
    EditBarAction(Icons.Outlined.ContentCopy, "复制", state.copyEnabled) { state.onCopy() }
    EditBarAction(Icons.Outlined.Delete, "删除", state.deleteEnabled) { state.onDelete() }
    Box {
        EditBarAction(
            Icons.Outlined.MoreHoriz,
            "更多",
            state.moreEnabled,
        ) { state.moreExpanded = true }
        NyaPopupMenu(
            expanded = state.moreExpanded,
            onDismissRequest = { state.moreExpanded = false },
        ) {
            DropdownMenuItem(
                text = { Text("复制粘贴板") },
                enabled = state.copyClipboardEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onCopyClipboard()
                },
            )
            DropdownMenuItem(
                text = { Text("重命名") },
                enabled = state.renameEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onRename()
                },
            )
            NyaMenuDivider()
            DropdownMenuItem(
                text = { Text("剪切") },
                enabled = state.moveEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onMove()
                },
            )
            NyaMenuDivider()
            DropdownMenuItem(
                text = { Text("复制本体") },
                enabled = state.copySelfEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onCopySelf()
                },
            )
            DropdownMenuItem(
                text = { Text("复制引用") },
                enabled = state.copyRefEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onCopyRef()
                },
            )
            DropdownMenuItem(
                text = { Text("复制标签") },
                enabled = state.copyTagsEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onCopyTags()
                },
            )
            NyaMenuDivider()
            DropdownMenuItem(
                text = { Text("粘贴标签") },
                enabled = state.pasteTagsEnabled,
                onClick = {
                    state.moreExpanded = false
                    state.onPasteTags()
                },
            )
        }
    }
}

@Composable
private fun TrashActions(state: EditBarState) {
    EditBarAction(Icons.Outlined.Restore, "还原", state.restoreEnabled) { state.onRestore() }
    EditBarAction(Icons.Outlined.DeleteForever, "删除", state.purgeEnabled) { state.onPurge() }
}

@Composable
private fun AlbumActions(state: EditBarState) {
    EditBarAction(Icons.Outlined.Edit, "重命名", state.renameEnabled) { state.onRename() }
    EditBarAction(Icons.Outlined.Delete, "解散", state.dissolveEnabled) { state.onDissolve() }
}

@Composable
private fun EditBarAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
    }
    Column(
        modifier = Modifier
            .width(56.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.5.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 10.3.sp, color = tint)
    }
}
