package com.nyapic.app

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import com.nyapic.core.data.WebDavUrls
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/**
 * 监听系统媒体库（MediaStore）变化，把变化文件所在目录标记为脏，
 * 下次进入该目录时由界面静默增量刷新。WebDAV 库不在此监听范围内（由手动下拉刷新覆盖）。
 *
 * 变化文件的定位策略：
 * 1. 按 date_added / date_modified 查询最近变化的媒体路径，映射到所属目录；
 * 2. 查询失败（权限或字段问题）或查不到路径（通常是删除事件）时，
 *    保守地把该库所有已索引目录标脏，进入目录时静默对账，保证不会漏更新。
 */
object MediaChangeObserver {

    private const val TAG = "MediaChangeObserver"
    private const val PREFS = "media_observer"
    private const val KEY_LAST = "last_observed_sec"
    private const val DEBOUNCE_MS = 800L
    private const val QUERY_LIMIT = 2000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingJob = AtomicReference<Job?>(null)
    private var registered = false

    private fun mediaUris() = listOf(
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
    )

    fun start(app: NyaPicApplication) {
        if (registered) return
        registered = true
        val resolver = app.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scheduleScan(app)
            }
        }
        for (uri in mediaUris()) {
            resolver.registerContentObserver(uri, true, observer)
        }
        // 启动时补查一次：应用未运行期间产生的变化不会被 ContentObserver 捕获
        scheduleScan(app, startup = true)
    }

    private fun scheduleScan(app: NyaPicApplication, startup: Boolean = false) {
        pendingJob.getAndSet(null)?.cancel()
        val job = scope.launch {
            delay(DEBOUNCE_MS)
            runCatching { scanChanged(app, startup) }
                .onFailure { Log.w(TAG, "处理媒体库变化失败", it) }
        }
        pendingJob.set(job)
    }

    private suspend fun scanChanged(app: NyaPicApplication, startup: Boolean) {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val nowSec = System.currentTimeMillis() / 1000L
        // 上次检查时刻（秒）。跨进程保留，避免重复扫描旧文件
        val lastSec = prefs.getLong(KEY_LAST, nowSec)

        // 只处理本地库；WebDAV 库由手动下拉刷新覆盖
        val localRoots = app.store.libraryRoots.first()
            .filter { !WebDavUrls.isWebDavLibrary(it) }
            .map { it.trimEnd('/') }
        if (localRoots.isEmpty()) {
            prefs.edit().putLong(KEY_LAST, nowSec).apply()
            return
        }

        val paths = queryChangedPaths(app.contentResolver, lastSec)
        prefs.edit().putLong(KEY_LAST, nowSec).apply()

        if (paths == null || (paths.isEmpty() && !startup)) {
            // 查询失败（权限/字段问题）或事件来自删除（无法定位已删除文件）：
            // 保守地把所有已索引目录标脏，进入时静默对账，保证不会漏更新。
            // 启动补查时若无新增/修改则不做处理，避免每次启动都全量标脏。
            for (root in localRoots) {
                runCatching { app.repository.markAllDirty(root) }
            }
            return
        }

        val marked = HashSet<String>()
        val checkedDirs = HashSet<String>()
        for (path in paths) {
            if (path.contains(".nyapic")) continue
            val (root, relative) = matchRoot(localRoots, path) ?: continue
            // 同一目录内的多个文件只解析一次节点
            val candidate = relative.substringBeforeLast('/', "").trimEnd('/')
            if (!checkedDirs.add("$root|$candidate")) continue
            val dirNodeId = findDirNodeId(app, root, relative)
            val key = "$root|$dirNodeId"
            if (marked.add(key)) {
                runCatching { app.repository.markDirty(root, dirNodeId) }
            }
        }
        // paths 非空但都不属于任何媒体库（如相机、截图）时无需处理
    }

    /** 返回最近变化的媒体绝对路径；查询整体失败返回 null。 */
    private fun queryChangedPaths(resolver: ContentResolver, sinceSec: Long): List<String>? {
        val result = ArrayList<String>()
        val projection = arrayOf(
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.DISPLAY_NAME,
        )
        // 同时看 date_added（新增）与 date_modified（修改）。
        // 用 date_added 可覆盖“拷贝进设备的旧照片（mtime 为原始时间）”的情况。
        val selection = "(${MediaStore.MediaColumns.DATE_ADDED} >= ? OR " +
            "${MediaStore.MediaColumns.DATE_MODIFIED} >= ?)"
        val args = arrayOf(sinceSec.toString(), sinceSec.toString())
        var anySucceeded = false
        for (uri in mediaUris()) {
            val cursor = runCatching {
                resolver.query(uri, projection, selection, args, null)
            }.onFailure { Log.w(TAG, "查询媒体库失败: $uri", it) }.getOrNull() ?: continue
            anySucceeded = true
            cursor.use { c ->
                val dataIdx = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                val relIdx = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                while (c.moveToNext() && result.size < QUERY_LIMIT) {
                    val direct = if (dataIdx >= 0) c.getString(dataIdx) else null
                    val path = if (!direct.isNullOrBlank()) {
                        direct
                    } else {
                        // DATA 在部分系统上不可用，用 RELATIVE_PATH + DISPLAY_NAME 还原
                        val rel = if (relIdx >= 0) c.getString(relIdx) else null
                        val name = if (nameIdx >= 0) c.getString(nameIdx) else null
                        if (rel != null && name != null) {
                            Environment.getExternalStorageDirectory().absolutePath + "/" + rel + name
                        } else {
                            null
                        }
                    }
                    if (!path.isNullOrBlank()) result.add(path)
                }
            }
        }
        return if (anySucceeded) result else null
    }

    /** 把绝对路径匹配到某个本地库根，返回 (root, 库内相对路径)。 */
    private fun matchRoot(roots: List<String>, path: String): Pair<String, String>? {
        val normalized = path.trim()
        for (root in roots) {
            if (normalized == root) return root to ""
            val prefix = "$root/"
            if (normalized.startsWith(prefix)) {
                return root to normalized.removePrefix(prefix)
            }
        }
        return null
    }

    /**
     * 找到变化文件所在目录的节点 id：优先精确目录，目录未入库则向上回溯到最近的
     * 已存在祖先目录；都找不到时返回 0（库根目录约定）。
     */
    private suspend fun findDirNodeId(
        app: NyaPicApplication,
        root: String,
        fileRelative: String,
    ): Long {
        var candidate = fileRelative.substringBeforeLast('/', "").trimEnd('/')
        val tried = HashSet<String>()
        while (true) {
            if (!tried.add(candidate)) break
            val node = app.repository.nodeByPath(root, candidate)
            if (node != null && node.kind.isFolderKind()) {
                return node.id
            }
            if (candidate.isEmpty()) break
            candidate = candidate.substringBeforeLast('/', "").trimEnd('/')
        }
        // 库根目录没有实体节点，约定 0 为根
        return 0L
    }

    private fun Int.isFolderKind(): Boolean = this == 1 || this == 3
}
