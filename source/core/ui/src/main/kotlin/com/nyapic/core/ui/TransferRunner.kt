package com.nyapic.core.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nyapic.core.data.NyaPicRepository
import com.nyapic.core.data.RefSource
import com.nyapic.core.data.WebDavUrls
import com.nyapic.core.model.BrowseItem
import com.nyapic.core.model.InternetMedia
import com.nyapic.core.model.MediaItem
import com.nyapic.core.model.MediaType
import com.nyapic.core.model.SortSpec
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.theme.LocalDarkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 复制/剪切的进程级执行器。
 * 协程与进度都不挂在任何页面的组合作用域上：页面重组、退出动画或被销毁
 * 都不会取消正在进行的文件操作，也不会丢掉进度。
 */
object TransferRunner {
    var running by mutableStateOf(false)
        private set
    var done by mutableStateOf(0)
        private set
    var total by mutableStateOf(0)
        private set
    var failed by mutableStateOf(0)
        private set
    var cancelled by mutableStateOf(false)
        private set
    var finished by mutableStateOf(false)
        private set

    /** 已完成文件的进度日志（最新的在末尾）。 */
    val log = mutableStateListOf<String>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var repository: NyaPicRepository? = null
    private var cancelRequested = false

    fun requestCancel() {
        cancelled = true
        if (cancelRequested) return
        cancelRequested = true
        val current = repository ?: return
        // 通知原生侧在下一个文件开始前停止
        scope.launch { runCatching { current.cancelTransfer() } }
    }

    fun consumeFinished() {
        finished = false
    }

    fun start(
        repository: NyaPicRepository,
        root: String,
        targetId: Long?,
        nodeIds: List<Long>,
        cut: Boolean,
        sort: SortSpec,
        targetFolderPath: String? = null,
    ) {
        if (running) return
        this.repository = repository
        running = true
        done = 0
        failed = 0
        cancelled = false
        cancelRequested = false
        total = 1
        log.clear()
        scope.launch {
            try {
                // 先让进度抽屉完成组合并弹出，再开始文件操作
                delay(200)
                // 抽屉出现前就点了取消则直接结束
                if (!cancelled) {
                    // 文件夹按其内部文件数计数，而不是整体算 1 个；同时记录文件名用于进度日志
                    val names = mutableListOf<String>()
                    val counts = nodeIds.associateWith { id ->
                        val isRefRoot = runCatching { repository.nodeIsRef(root, id) }
                            .getOrDefault(false)
                        if (isRefRoot) {
                            // 引用根只复制/移动引用本身，按 1 项计，不能把其子条目当成复制内容
                            names += runCatching {
                                repository.nodeNameAndIsMedia(root, id)
                            }.getOrNull()?.first.orEmpty()
                            1
                        } else {
                            val children = runCatching { repository.descendants(root, id, sort) }
                                .getOrDefault(emptyList())
                            if (children.isNotEmpty()) {
                                names += children.map { it.name }
                                children.size
                            } else {
                                // 顶层文件/空目录本身不在 descendants 结果里
                                names += runCatching {
                                    repository.nodeNameAndIsMedia(root, id)
                                }.getOrNull()?.takeIf { it.second }?.first.orEmpty()
                                1
                            }
                        }
                    }
                    total = counts.values.sum().coerceAtLeast(1)
                    val verb = if (cut) "剪切" else "复制"
                    // 清掉上一轮残留的原生进度，避免新一轮从旧值接着走
                    runCatching { repository.resetTransferProgress() }
                    // 原生侧每复制一个文件就累加进度，这里持续轮询读取
                    val poller = launch {
                        var logged = 0
                        while (isActive) {
                            val (nativeDone, nativeCancelled) =
                                runCatching { repository.transferProgress() }
                                    .getOrDefault(done to false)
                            if (nativeDone > done) {
                                val next = nativeDone.coerceAtMost(total)
                                while (logged < next) {
                                    names.getOrNull(logged)
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let { name -> appendLog("已$verb“$name”") }
                                    logged += 1
                                }
                                done = next
                            }
                            if (nativeCancelled) cancelled = true
                            delay(120)
                        }
                    }
                    try {
                        // 整批一次交给原生，单个大文件夹内部也有文件级进度与取消
                        if (targetFolderPath != null) {
                            repository.transferMediaToPath(root, targetFolderPath, nodeIds, cut)
                        } else {
                            repository.transferMedia(root, targetId, nodeIds, cut)
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Throwable) {
                        failed = 1
                    } finally {
                        poller.cancelAndJoin()
                    }
                    val (finalDone, _) = runCatching { repository.transferProgress() }
                        .getOrDefault(done to false)
                    done = maxOf(done, finalDone).coerceAtMost(total)
                }
            } catch (cancel: CancellationException) {
                // 作用域被取消时直接将状态收尾
            } catch (failure: Throwable) {
                // 兜底：任何异常都不应穿透到组合层
            } finally {
                running = false
                finished = true
            }
        }
    }

    /** 追加一条进度日志，最多保留 200 条。 */
    private fun appendLog(entry: String) {
        log.add(entry)
        if (log.size > 200) log.removeAt(0)
    }
}

/**
 * Internet 图片复制执行器：下载网络图片并写入目标文件夹/相册来源。
 * 与 [TransferRunner] 共用同款进度抽屉与进程级作用域。
 */
object InternetImportRunner {
    var running by mutableStateOf(false)
        private set
    var done by mutableStateOf(0)
        private set
    var total by mutableStateOf(1)
        private set
    var failed by mutableStateOf(0)
        private set
    var cancelled by mutableStateOf(false)
        private set
    var finished by mutableStateOf(false)
        private set

    /** 已完成条目的进度日志（最新的在末尾）。 */
    val log = mutableStateListOf<String>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var cancelRequested = false

    fun requestCancel() {
        cancelled = true
        cancelRequested = true
    }

    fun consumeFinished() {
        finished = false
    }

    fun start(
        repository: NyaPicRepository,
        root: String,
        targetId: Long?,
        media: InternetMedia,
        targetFolderPath: String? = null,
    ) {
        start(
            repository = repository,
            root = root,
            targetId = targetId,
            mediaList = listOf(media),
            targetFolderPath = targetFolderPath,
            numbered = false,
        )
    }

    fun start(
        repository: NyaPicRepository,
        root: String,
        targetId: Long?,
        mediaList: List<InternetMedia>,
        targetFolderPath: String? = null,
        numbered: Boolean = true,
    ) {
        if (running || mediaList.isEmpty()) return
        running = true
        done = 0
        failed = 0
        cancelled = false
        cancelRequested = false
        total = mediaList.size
        log.clear()
        scope.launch {
            try {
                // 先让进度抽屉完成组合并弹出，再开始下载
                delay(200)
                for ((index, media) in mediaList.withIndex()) {
                    if (cancelRequested) {
                        cancelled = true
                        break
                    }
                    val fallbackName = if (media.isVideo) "视频" else "图片"
                    appendLog("正在下载“${media.title?.take(24)?.ifBlank { fallbackName } ?: fallbackName}”…")
                    try {
                        val saved = repository.importInternetImage(
                            root = root,
                            targetId = targetId,
                            targetFolderPath = targetFolderPath,
                            media = media,
                            sequence = if (numbered) index + 1 else null,
                        )
                        done += 1
                        appendLog("已复制“$saved”")
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Throwable) {
                        failed += 1
                        appendLog(failure.message ?: "复制失败")
                    }
                }
            } catch (_: CancellationException) {
                // 作用域被取消时直接收尾
            } catch (_: Throwable) {
                failed = 1
            } finally {
                running = false
                finished = true
            }
        }
    }

    private fun appendLog(entry: String) {
        log.add(entry)
        if (log.size > 200) log.removeAt(0)
    }
}

/**
 * 引用创建（复制引用 / 引用到此）的进程级执行器。
 * 与 [TransferRunner] 一样，协程与进度不挂在页面组合作用域上。
 *
 * [start] 的 entries 每项为 (nodeId, 是否为引用根)：引用根复制引用本身，其余新建库内引用。
 */
object ReferenceRunner {
    var running by mutableStateOf(false)
        private set
    var done by mutableStateOf(0)
        private set
    var total by mutableStateOf(0)
        private set
    var failed by mutableStateOf(0)
        private set
    var cancelled by mutableStateOf(false)
        private set
    var finished by mutableStateOf(false)
        private set

    /** 已完成条目的进度日志（最新的在末尾）。 */
    val log = mutableStateListOf<String>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var cancelRequested = false

    fun requestCancel() {
        cancelled = true
        cancelRequested = true
    }

    fun consumeFinished() {
        finished = false
    }

    fun start(
        repository: NyaPicRepository,
        root: String,
        targetId: Long?,
        entries: List<Pair<Long, Boolean>>,
    ) {
        if (running) return
        running = true
        done = 0
        failed = 0
        cancelled = false
        cancelRequested = false
        total = entries.size
        log.clear()
        scope.launch {
            try {
                // 先让进度抽屉完成组合并弹出，再开始创建引用
                delay(200)
                for ((id, isRefRoot) in entries) {
                    if (cancelRequested) {
                        cancelled = true
                        break
                    }
                    val name = runCatching { repository.nodeNameAndIsMedia(root, id) }
                        .getOrNull()?.first.orEmpty()
                    val ok = runCatching {
                        if (isRefRoot) {
                            repository.copyReferenceTo(root, id, targetId)
                        } else {
                            repository.createReference(root, targetId, null, RefSource.Library(id))
                        }
                    }.isSuccess
                    if (ok) {
                        done += 1
                        appendLog("已引用“$name”")
                    } else {
                        failed += 1
                    }
                }
            } catch (cancel: CancellationException) {
                // 作用域被取消时直接收尾
            } catch (_: Throwable) {
                // 兜底：任何异常都不应穿透到组合层
            } finally {
                running = false
                finished = true
            }
        }
    }

    private fun appendLog(entry: String) {
        log.add(entry)
        if (log.size > 200) log.removeAt(0)
    }
}

/**
 * 复制/剪切执行中的进度抽屉：长胶囊进度条 + 已完成/总数 + 文件进度日志 + 取消。
 * 使用 Dialog 而非 ModalBottomSheet：点击空白处不再关闭，
 * 只有"取消"按钮和系统返回键可以中断操作。
 */
@Composable
fun TransferProgressSheet(
    done: Int,
    total: Int,
    onCancel: () -> Unit,
    log: List<String> = emptyList(),
) {
    val light = !LocalDarkTheme.current
    val progress = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
    // 日志区域固定展示 8 行，即使条目更少也不收缩
    val visibleRows = 8
    val rowHeight = 18.dp
    val listState = rememberLazyListState()
    LaunchedEffect(log.size) {
        if (log.isNotEmpty()) {
            listState.animateScrollToItem((log.size - visibleRows).coerceAtLeast(0))
        }
    }
    val dividerColor = if (light) Color(0xFFEBEBEB) else MaterialTheme.colorScheme.outlineVariant
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.32f)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = if (light) Color.White else MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 24.dp)
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "$done/$total",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(
                                if (light) {
                                    Color(0xFFF5F5F5)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress)
                                .background(
                                    if (light) {
                                        Color(0xFF3478F6)
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    CircleShape,
                                ),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        thickness = 0.5.dp,
                        color = dividerColor,
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight * visibleRows)
                            .padding(vertical = 4.dp),
                    ) {
                        items(log) { entry ->
                            Text(
                                text = entry,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (light) {
                                    Color(0xFF8E8E93)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowHeight),
                            )
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        thickness = 0.5.dp,
                        color = dividerColor,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onCancel) {
                        Text("取消", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

/** 分享条目描述。 */
data class ShareEntry(
    val nodeId: Long,
    val name: String,
    val mediaType: MediaType?,
    val physicalPath: String,
    val missing: Boolean = false,
)

/**
 * 分享前把远端（WebDAV 引用内/WebDAV 库）条目缓存到应用缓存目录，
 * 下载过程中复用与复制文件相同的进度抽屉样式和日志。
 */
object ShareCacheRunner {
    var running by mutableStateOf(false)
        private set
    var done by mutableStateOf(0)
        private set
    var total by mutableStateOf(0)
        private set
    val log = mutableStateListOf<String>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var cancelRequested = false

    fun requestCancel() {
        cancelRequested = true
    }

    fun startMedia(
        context: Context,
        repository: NyaPicRepository,
        root: String,
        items: List<MediaItem>,
        onMessage: (String) -> Unit,
    ) {
        start(
            context,
            repository,
            root,
            items.map {
                ShareEntry(it.nodeId, it.name, it.mediaType, it.physicalPath, it.missing)
            },
            onMessage,
        )
    }

    fun startBrowse(
        context: Context,
        repository: NyaPicRepository,
        root: String,
        items: List<BrowseItem>,
        onMessage: (String) -> Unit,
    ) {
        start(
            context,
            repository,
            root,
            items.map {
                ShareEntry(it.nodeId, it.name, it.mediaType, it.physicalPath, it.missing)
            },
            onMessage,
        )
    }

    private fun start(
        context: Context,
        repository: NyaPicRepository,
        root: String,
        allEntries: List<ShareEntry>,
        onMessage: (String) -> Unit,
    ) {
        if (running) return
        val entries = allEntries.filter { !it.missing }
        if (entries.isEmpty()) {
            onMessage("没有可分享的媒体")
            return
        }
        val remoteEntries = entries.filter { WebDavUrls.needsRemoteLoad(it.physicalPath, root) }
        if (remoteEntries.isEmpty()) {
            scope.launch {
                shareNow(context, root, entries, emptyMap(), onMessage)
            }
            return
        }
        running = true
        done = 0
        total = remoteEntries.size
        cancelRequested = false
        log.clear()
        val cacheFiles = mutableMapOf<Long, File>()
        scope.launch {
            try {
                // 让进度抽屉先完成一帧渲染再开始耗时下载
                delay(160)
                val cacheDir = File(context.cacheDir, "share_cache")
                deleteRecursively(cacheDir)
                cacheDir.mkdirs()
                for (entry in remoteEntries) {
                    if (cancelRequested) break
                    appendLog("正在缓存“${entry.name}”")
                    val dest = uniqueFile(cacheDir, entry.name)
                    var failure: Throwable? = null
                    runCatching {
                        withContext(Dispatchers.IO) {
                            repository.downloadRemoteFile(root, entry.nodeId, dest)
                        }
                    }.onFailure { failure = it }
                    if (failure != null) {
                        onMessage(failure?.message ?: "缓存失败")
                        return@launch
                    }
                    cacheFiles[entry.nodeId] = dest
                    done += 1
                    appendLog("已缓存“${entry.name}”")
                }
                if (cancelRequested) {
                    onMessage("已取消分享")
                    return@launch
                }
                shareNow(context, root, entries, cacheFiles, onMessage)
            } catch (cancel: CancellationException) {
                // 作用域取消时直接收尾
            } catch (failure: Throwable) {
                onMessage(failure.message ?: "分享失败")
            } finally {
                running = false
            }
        }
    }

    private fun shareNow(
        context: Context,
        root: String,
        entries: List<ShareEntry>,
        cacheFiles: Map<Long, File>,
        onMessage: (String) -> Unit,
    ) {
        val media = entries.filter { !it.missing }
        val uris = mutableListOf<Uri>()
        for (item in media) {
            val file = cacheFiles[item.nodeId] ?: run {
                val absolute = if (item.physicalPath.startsWith("/")) {
                    item.physicalPath
                } else {
                    File(root, item.physicalPath).absolutePath
                }
                File(absolute)
            }
            if (!file.exists()) continue
            runCatching {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file,
                )
            }.getOrNull()?.let { uris.add(it) }
        }
        if (uris.isEmpty()) {
            onMessage("分享失败")
            return
        }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }
        intent.type = when {
            media.all { it.mediaType == MediaType.Image } -> "image/*"
            media.all { it.mediaType == MediaType.Video } -> "video/*"
            else -> "*/*"
        }
        val clip = ClipData.newUri(context.contentResolver, "media", uris.first())
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        intent.clipData = clip
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching {
            val chooser = Intent.createChooser(intent, "分享").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
        }.onFailure { onMessage(it.message ?: "分享失败") }
    }

    private fun appendLog(entry: String) {
        log.add(entry)
        if (log.size > 200) log.removeAt(0)
    }

    private fun uniqueFile(dir: File, name: String): File {
        val safe = name.replace('/', '_').ifBlank { "media" }
        val dot = safe.lastIndexOf('.')
        val stem = if (dot > 0) safe.substring(0, dot) else safe
        val extension = if (dot > 0) safe.substring(dot) else ""
        var candidate = File(dir, safe)
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "$stem ($index)$extension")
            index += 1
        }
        return candidate
    }

    private fun deleteRecursively(file: File) {
        if (file.isDirectory) {
            file.listFiles()?.forEach { deleteRecursively(it) }
        }
        runCatching { file.delete() }
    }
}
