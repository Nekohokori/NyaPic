package com.nyapic.core.ui

import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyapic.core.data.DriverPluginInfo
import com.nyapic.core.data.DriverPlugins
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.chromeSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 驱动插件管理页：左上返回、右上加号选择系统文件安装，列表左侧可删除插件。 */
@Composable
fun PluginManagerScreen(
    onBack: () -> Unit,
    onPluginsChanged: () -> Unit = {},
) {
    val context = LocalContext.current
    val pluginManager = remember(context) { DriverPlugins.get(context) }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val light = !LocalDarkTheme.current
    var plugins by remember { mutableStateOf(pluginManager.listPlugins()) }
    var installing by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<DriverPluginInfo?>(null) }

    BackHandler { onBack() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            installing = true
            val result = withContext(Dispatchers.IO) {
                runCatching { pluginManager.installPlugin(uri) }
            }
            installing = false
            val installed = result.getOrNull()
            if (installed != null) {
                plugins = pluginManager.listPlugins()
                onPluginsChanged()
                snackbar?.showSnackbar("已添加插件：${installed.name}")
            } else {
                snackbar?.showSnackbar(result.exceptionOrNull()?.message ?: "插件安装失败")
            }
        }
    }

    fun deletePlugin(plugin: DriverPluginInfo) {
        pluginManager.deletePlugin(plugin.id)
        plugins = pluginManager.listPlugins()
        onPluginsChanged()
        scope.launch { snackbar?.showSnackbar("已删除插件：${plugin.name}") }
    }

    fun exportPlugin(plugin: DriverPluginInfo) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = pluginManager.readPluginText(plugin.id) ?: error("无法读取插件文件")
                    val resolver = context.contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, plugin.fileName)
                        put(MediaStore.Downloads.MIME_TYPE, "text/javascript")
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("无法创建导出文件")
                    try {
                        val output = resolver.openOutputStream(uri) ?: error("无法写入导出文件")
                        output.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                        val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                        resolver.update(uri, done, null, null)
                    } catch (failure: Throwable) {
                        runCatching { resolver.delete(uri, null, null) }
                        throw failure
                    }
                    "已导出到 Download 文件夹：${plugin.fileName}"
                }
            }
            result.onSuccess { message ->
                snackbar?.showSnackbar(message)
            }.onFailure { failure ->
                snackbar?.showSnackbar(failure.message ?: "插件导出失败")
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = chromeSurface()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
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
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "返回",
                            tint = if (light) Color(0xFF1B1B1B) else Color.White,
                            modifier = Modifier.size(33.6.dp),
                        )
                    }
                    Text(
                        text = "驱动插件",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (light) Color(0xFF1B1B1B) else Color.White,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp),
                    )
                    IconButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "添加插件",
                            tint = if (light) Color(0xFF1B1B1B) else Color.White,
                        )
                    }
                }

                if (plugins.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "暂无驱动插件",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "点击右上角 + 选择单文件插件添加",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        items(plugins, key = { it.id }) { plugin ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PluginLogo(plugin)
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 10.dp, end = 8.dp),
                                ) {
                                    Text(
                                        text = plugin.name,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (light) Color(0xFF1B1B1B) else Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = plugin.fileName,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { exportPlugin(plugin) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Share,
                                        contentDescription = "导出插件",
                                        tint = if (light) Color(0xFF1B1B1B) else Color.White,
                                    )
                                }
                                IconButton(onClick = { pendingDelete = plugin }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Delete,
                                        contentDescription = "删除插件",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 58.dp, end = 16.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            )
                        }
                    }
                }
            }

            if (installing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }

    val deletingPlugin = pendingDelete
    if (deletingPlugin != null) {
        DeleteConfirmDialog(
            spec = DeleteDialogSpec(
                message = "确定要卸载此插件吗",
                permanent = false,
                dangerText = false,
            ),
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete = null
                deletePlugin(deletingPlugin)
            },
        )
    }
}

@Composable
private fun PluginLogo(plugin: DriverPluginInfo) {
    val logoBitmap = rememberPluginLogo(plugin.logo)
    if (logoBitmap != null) {
        Image(
            bitmap = logoBitmap,
            contentDescription = plugin.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(40.dp),
        )
    } else {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Extension,
                contentDescription = plugin.name,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
