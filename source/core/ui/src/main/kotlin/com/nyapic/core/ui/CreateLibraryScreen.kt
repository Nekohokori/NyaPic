package com.nyapic.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.chromeSurface

/** “添加媒体库”菜单的三种入口。 */
enum class AddLibraryAction { Create, Open, Connect }

/**
 * 创建媒体库入口页：提供"本地文件夹"、"本机存储"、"WebDAV"三种方式。
 * 选择具体路径后由调用方弹出媒体库名称输入框。
 */
@Composable
fun CreateLibraryScreen(
    internalStorageUsed: Boolean,
    onBack: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onUseInternalStorage: () -> Unit,
    onOpenWebDav: () -> Unit,
) {
    LibraryOptionsScreen(
        title = "创建媒体库",
        folderSubtitle = "选择设备中的一个文件夹作为媒体库",
        internalSubtitle = "使用本机存储根目录作为媒体库",
        internalStorageUsed = internalStorageUsed,
        showWebDav = true,
        onBack = onBack,
        onPickLocalFolder = onPickLocalFolder,
        onUseInternalStorage = onUseInternalStorage,
        onOpenWebDav = onOpenWebDav,
    )
}

/**
 * 打开媒体库入口页：与创建页样式一致，但只接受已包含 lib.db / lib.xml 的目录，
 * 且不提供 WebDAV 选项（WebDAV 走“连接媒体库”）。
 */
@Composable
fun OpenLibraryScreen(
    internalStorageUsed: Boolean,
    onBack: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onUseInternalStorage: () -> Unit,
) {
    LibraryOptionsScreen(
        title = "打开媒体库",
        folderSubtitle = "选择包含 lib.db 与 lib.xml 的文件夹",
        internalSubtitle = "打开内部存储中的已有媒体库",
        internalStorageUsed = internalStorageUsed,
        showWebDav = false,
        onBack = onBack,
        onPickLocalFolder = onPickLocalFolder,
        onUseInternalStorage = onUseInternalStorage,
        onOpenWebDav = {},
    )
}

@Composable
private fun LibraryOptionsScreen(
    title: String,
    folderSubtitle: String,
    internalSubtitle: String,
    internalStorageUsed: Boolean,
    showWebDav: Boolean,
    onBack: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onUseInternalStorage: () -> Unit,
    onOpenWebDav: () -> Unit,
) {
    val light = !LocalDarkTheme.current
    val tint = if (light) Color(0xFF1B1B1B) else Color.White

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(chromeSurface())
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "返回",
                    tint = tint,
                    modifier = Modifier.size(33.6.dp),
                )
            }
            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = tint,
                modifier = Modifier.padding(start = 4.dp),
            )
        }

        Spacer(Modifier.height(8.dp))

        OptionRow(
            icon = Icons.Filled.Folder,
            title = "本地文件夹",
            subtitle = folderSubtitle,
            tint = tint,
            onClick = onPickLocalFolder,
        )
        OptionRow(
            icon = Icons.Filled.PhoneAndroid,
            title = "本机存储",
            subtitle = internalSubtitle,
            tint = tint,
            enabled = !internalStorageUsed,
            onClick = onUseInternalStorage,
        )
        if (showWebDav) {
            OptionRow(
                icon = Icons.Outlined.Cloud,
                title = "WebDAV",
                subtitle = "连接 WebDAV 服务器上的目录",
                tint = tint,
                onClick = onOpenWebDav,
            )
        }
    }
}

@Composable
private fun OptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val rowTint = if (enabled) tint else tint.copy(alpha = 0.38f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    androidx.compose.foundation.shape.CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = rowTint, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = rowTint,
            )
            Text(
                text = subtitle,
                fontSize = 13.sp,
                color = rowTint.copy(alpha = 0.6f),
            )
        }
    }
}
