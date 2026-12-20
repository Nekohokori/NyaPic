package com.nyapic.core.data

import android.util.Log
import com.nyapic.core.model.AlbumInfo
import com.nyapic.core.model.AlbumCard
import com.nyapic.core.model.AlbumSourceInfo
import com.nyapic.core.model.BrowseItem
import com.nyapic.core.model.InternetMedia
import com.nyapic.core.model.LibraryInfo
import com.nyapic.core.model.MediaDetail
import com.nyapic.core.model.MediaItem
import com.nyapic.core.model.Page
import com.nyapic.core.model.ReferenceResult
import com.nyapic.core.model.ScanSummary
import com.nyapic.core.model.SortSpec
import com.nyapic.core.model.TagInfo
import com.nyapic.core.model.ThumbResult
import com.nyapic.core.model.TrashDeletePreview
import com.nyapic.core.model.TrashDeleteResult
import com.nyapic.core.model.TrashEntry
import com.nyapic.core.model.TrashManifest
import com.nyapic.core.model.TrashSnapshot
import com.nyapic.core.model.TrashSnapshotNode
import kotlinx.serialization.encodeToString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

class NyaPicException(message: String) : Exception(message)

/** 回收站在媒体库根目录下的相对位置（本地与 WebDAV 共用）。 */
private const val TRASH_DIR = ".bin"

/** 回收站保留时长：30 天。 */
private const val TRASH_RETENTION_MS = 30L * 24 * 60 * 60 * 1000

class NyaPicRepository(
    private val pluginManager: DriverPluginManager? = null,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private suspend fun call(method: String, params: JsonObject): JsonElement =
        withContext(Dispatchers.IO) {
            val request = buildJsonObject {
                put("method", method)
                put("params", params)
            }.toString()
            val response = try {
                NativeBridge.call(request)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                throw NyaPicException("原生库调用失败: ${error.message}")
            }
            val envelope = try {
                json.parseToJsonElement(response).jsonObject
            } catch (error: Throwable) {
                throw NyaPicException("响应解析失败")
            }
            val ok = envelope["ok"]?.jsonPrimitive?.booleanOrNull == true
            if (!ok) {
                throw NyaPicException(
                    envelope["error"]?.jsonPrimitive?.contentOrNull ?: "未知错误"
                )
            }
            envelope["data"] ?: JsonNull
        }

    private suspend inline fun <reified T> decode(method: String, params: JsonObject): T =
        json.decodeFromString(call(method, params).toString())

    private fun base(root: String) = buildJsonObject { put("root", root) }

    private fun kotlinx.serialization.json.JsonObjectBuilder.sort(sort: SortSpec) {
        put("sort", json.encodeToJsonElement(SortSpec.serializer(), sort))
    }

    private fun idArray(ids: List<Long>): JsonArray =
        JsonArray(ids.map { JsonPrimitive(it) })

    private fun stringArray(values: List<String>): JsonArray =
        JsonArray(values.map { JsonPrimitive(it) })

    suspend fun libraryInfo(root: String): LibraryInfo {
        val info = decode<LibraryInfo>("library.info", base(root))
        // 旧版 WebDAV 库的 lib.xml 常把库名记成缓存目录的 SHA-1 哈希，自动改用可读名称并回写服务器
        if (WebDavUrls.config(root) != null && looksLikeWebDavCacheHash(info.displayName, root)) {
            val fallback = defaultWebDavLibraryName(root)
            if (fallback.isNotBlank() && fallback != info.displayName) {
                return runCatching { renameLibrary(root, fallback) }.getOrDefault(info)
            }
        }
        return info
    }

    private fun looksLikeWebDavCacheHash(name: String, root: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return true
        val dirName = runCatching { java.io.File(root).name }.getOrDefault("")
        return trimmed == dirName || trimmed.matches(Regex("^[0-9a-fA-F]{40}$"))
    }

    private fun defaultWebDavLibraryName(root: String): String {
        val cfg = WebDavUrls.config(root) ?: return "WebDAV"
        val url = cfg.baseUrl
        val path = runCatching { java.net.URL(url).path }.getOrNull().orEmpty().trimEnd('/')
        val segment = path.substringAfterLast('/')
        val decoded = runCatching {
            java.net.URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(segment)
        return decoded.ifBlank {
            runCatching { java.net.URL(url).host }.getOrDefault("WebDAV")
        }
    }

    suspend fun createLibrary(root: String): LibraryInfo =
        decode("library.create", base(root))

    /** 将 WebDAV 远端文件列表写入媒体库索引（不下载文件，仅记录元数据）。 */
    suspend fun indexWebDav(root: String, entries: List<WebDavIndexEntry>): Int {
        val entriesArray = JsonArray(entries.map { entry ->
            buildJsonObject {
                put("relativePath", entry.relativePath)
                put("name", entry.name)
                put("realPath", entry.realPath)
                put("isDir", entry.isDir)
                put("size", entry.size)
                put("mtime", entry.mtime)
            }
        })
        val params = buildJsonObject {
            put("root", root)
            put("entries", entriesArray)
        }
        val value = call("library.indexWebdav", params)
        return (value as? JsonObject)?.get("indexed")?.toString()?.toIntOrNull() ?: 0
    }

    suspend fun libraryExists(root: String): Boolean =
        decode("library.check", base(root))

    suspend fun renameLibrary(root: String, name: String): LibraryInfo {
        val params = buildJsonObject {
            put("root", root)
            put("name", name)
        }
        val info = decode<LibraryInfo>("library.rename", params)
        // WebDAV 库的名称只记录在 lib.xml 中，改名后回写服务器即可，
        // 不附带上传 lib.db，避免覆盖其他设备刚写入的索引
        val cfg = WebDavUrls.config(root)
        val xmlFile = java.io.File(root, "lib.xml")
        if (cfg != null && xmlFile.isFile) {
            runCatching {
                val base = cfg.baseUrl.trimEnd('/')
                WebDavClient.uploadFile("$base/lib.xml", cfg.username, cfg.password, xmlFile)
            }
        }
        return info
    }

    suspend fun removeLibrary(root: String) {
        call("library.remove", base(root))
    }

    suspend fun lastScanAt(root: String): Long? {
        val value = call("library.lastScanAt", base(root))
        return if (value is JsonNull) null else value.toString().toLongOrNull()
    }

    suspend fun scan(root: String, full: Boolean): ScanSummary {
        // WebDAV 库由远端索引驱动：手动扫描时重新拉取服务器文件列表并全量重建索引，
        // 以发现服务器上新增或已删除的文件。本地库仍走 Rust 原生扫描。
        val config = WebDavUrls.config(root)
        val summary = if (config != null) {
            scanWebDav(root, config, full)
        } else {
            val params = buildJsonObject {
                put("root", root)
                put("full", full)
            }
            decode("library.scan", params)
        }
        // 全量/增量扫描已覆盖整个库，清除所有脏标记
        runCatching { clearAllDirty(root) }
        dataRefreshTicks.value += 1
        return summary
    }

    /** WebDAV 库的扫描：PROPFIND 列出远端 → 全量重建索引 → 回写 lib.db/lib.xml。 */
    private suspend fun scanWebDav(
        root: String,
        config: WebDavConfig,
        full: Boolean,
    ): ScanSummary {
        val base = config.baseUrl.trim().trimEnd('/')
        // 服务器目录往往同时以"本地库"方式打开，两种模式实际共用服务器上的 lib.db。
        // 必须先拉取服务器最新 DB 再索引、再上传；否则本地模式新增的节点
        // （例如手动新建的文件夹）会被这里上传的缓存 DB 整个覆盖掉。
        runCatching {
            val tmp = java.io.File(root, "lib.db.remote")
            WebDavClient.downloadFile("$base/lib.db", config.username, config.password, tmp)
            if (tmp.isFile && tmp.length() > 0) {
                // 先清掉旧 WAL/SHM，避免旧日志被重放到新替换的库文件上
                java.io.File(root, "lib.db-wal").delete()
                java.io.File(root, "lib.db-shm").delete()
                tmp.copyTo(java.io.File(root, "lib.db"), overwrite = true)
                tmp.delete()
            }
        }
        runCatching {
            WebDavClient.downloadFile(
                "$base/lib.xml",
                config.username,
                config.password,
                java.io.File(root, "lib.xml"),
            )
        }
        val entries = WebDavClient.listFiles(base, config.username, config.password)
        val indexEntries = entries.mapNotNull { entry ->
            val normalized = WebDavUrls.relativeDavPath(entry.href, base)
                ?.trimEnd('/')
                ?: return@mapNotNull null
            if (normalized.isBlank()) return@mapNotNull null
            // 隐藏目录（含回收站 `.bin`）不参与索引与浏览
            if (normalized.split('/').any { it.startsWith(".") }) return@mapNotNull null
            if (!entry.isDir) {
                val ext = normalized.substringAfterLast('.', "").lowercase()
                if (ext !in MEDIA_EXTENSIONS) return@mapNotNull null
            }
            WebDavIndexEntry(
                relativePath = normalized,
                name = normalized.substringAfterLast('/'),
                realPath = normalized,
                isDir = entry.isDir,
                size = entry.size,
                mtime = entry.mtime,
            )
        }
        val indexed = indexWebDav(root, indexEntries)
        // 回写数据库到服务器，保证远端 lib.db 与本地一致
        runCatching {
            val dbFile = java.io.File(root, "lib.db")
            val xmlFile = java.io.File(root, "lib.xml")
            if (dbFile.exists()) {
                WebDavClient.uploadFile("$base/lib.db", config.username, config.password, dbFile)
            }
            if (xmlFile.exists()) {
                WebDavClient.uploadFile("$base/lib.xml", config.username, config.password, xmlFile)
            }
        }
        return ScanSummary(
            scanned = indexEntries.size.toLong(),
            media = indexEntries.count { !it.isDir }.toLong(),
            added = indexed.toLong(),
            updated = 0L,
            removed = 0L,
            errors = emptyList(),
            elapsedMs = 0L,
        )
    }

    suspend fun children(
        root: String,
        parentId: Long?,
        sort: SortSpec,
    ): List<BrowseItem> {
        // 远端引用只在后台拉取，目录本身立即返回（先显示本地已索引内容）
        if (parentId != null) ensureRemoteRefIndexed(root, parentId)
        val params = buildJsonObject {
            put("root", root)
            if (parentId != null) put("parentId", parentId)
            sort(sort)
        }
        return decode("browse.children", params)
    }

    /** 在当前目录下新建文件夹（应用内创建的空文件夹不会被浏览视图隐藏）。 */
    suspend fun createFolder(root: String, parentId: Long?, name: String): Long {
        val trimmed = name.trim()
        val parentReal = parentId?.let { nodeInfo(root, it)?.realPath }
        // WebDAV 引用内的父目录本身就是远端 URL，需要在远端 MKCOL
        val remoteRefParent = parentReal?.takeIf { WebDavUrls.isWebDav(it) }
        val params = buildJsonObject {
            put("root", root)
            if (parentId != null) put("parentId", parentId)
            put("name", name)
        }
        val id = decode<Long>("browse.createFolder", params)
        try {
            if (remoteRefParent != null) {
                val normalized = WebDavUrls.normalizeUrlEncoding(
                    WebDavUrls.withAuth(remoteRefParent, root),
                )
                val (clean, username, password) = WebDavUrls.parseCredentials(normalized)
                val url = "${clean.trimEnd('/')}/${WebDavUrls.encodePath(trimmed)}"
                WebDavClient.makeCollection(url, username, password)
                val cfg = WebDavUrls.config(root)
                if (cfg != null) runCatching { uploadLibraryDb(root, cfg) }
            } else {
                // WebDAV 库还要在远端建出同名目录：否则网络模式下（索引来自远端列表）
                // 看不到这个空文件夹，本地/网络两种访问方式也会不一致
                val cfg = WebDavUrls.config(root)
                if (cfg != null) {
                    val parentRel = if (parentId != null) {
                        nodeRealPath(root, parentId)?.first?.trimEnd('/') ?: ""
                    } else {
                        ""
                    }
                    val rel = if (parentRel.isBlank()) trimmed else "$parentRel/$trimmed"
                    val url = "${cfg.baseUrl.trimEnd('/')}/${WebDavUrls.encodePath(rel)}"
                    WebDavClient.makeCollection(url, cfg.username, cfg.password)
                    // 立刻回写服务器 DB：下一次扫描会先下载服务器 DB，
                    // 若此时不上传，刚创建的文件夹节点会被旧 DB 覆盖
                    runCatching { uploadLibraryDb(root, cfg) }
                }
            }
        } catch (failure: Exception) {
            // 远端失败则回滚本地节点，避免留下只存在于一侧的幽灵文件夹
            runCatching {
                call(
                    "node.delete",
                    buildJsonObject {
                        put("root", root)
                        put("nodeId", id)
                    },
                )
            }
            throw failure
        }
        return id
    }

    suspend fun media(
        root: String,
        scopeId: Long?,
        sort: SortSpec,
        offset: Int,
        limit: Int,
    ): Page<MediaItem> {
        val params = buildJsonObject {
            put("root", root)
            if (scopeId != null) put("scopeId", scopeId)
            sort(sort)
            put("offset", offset)
            put("limit", limit)
        }
        return decode("browse.media", params)
    }

    suspend fun descendants(root: String, parentId: Long?, sort: SortSpec): List<BrowseItem> {
        if (parentId != null) ensureRemoteRefIndexed(root, parentId)
        val params = buildJsonObject {
            put("root", root)
            if (parentId != null) put("parentId", parentId)
            sort(sort)
        }
        return decode("browse.descendants", params)
    }

    suspend fun directMedia(
        root: String,
        parentId: Long?,
        sort: SortSpec,
        offset: Int,
        limit: Int,
        excludeRefs: Boolean = false,
    ): Page<MediaItem> {
        val params = buildJsonObject {
            put("root", root)
            if (parentId != null) put("parentId", parentId)
            sort(sort)
            put("offset", offset)
            put("limit", limit)
            if (excludeRefs) put("excludeRefs", true)
        }
        return decode("browse.directMedia", params)
    }

    suspend fun allMedia(
        root: String,
        sort: SortSpec,
        offset: Int,
        limit: Int,
    ): Page<MediaItem> {
        val params = buildJsonObject {
            put("root", root)
            sort(sort)
            put("offset", offset)
            put("limit", limit)
        }
        return decode("browse.allMedia", params)
    }

    suspend fun albums(root: String, scopeId: Long?): List<AlbumCard> {
        val params = buildJsonObject {
            put("root", root)
            if (scopeId != null) put("scopeId", scopeId)
        }
        return decode("browse.albums", params)
    }

    /** 系统相册列表：始终基于整个本机内部存储，与当前媒体库无关。 */
    suspend fun systemAlbums(root: String): List<AlbumCard> {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
        }
        return decode("system.albums", params)
    }

    /** 扫描系统相册专用的全机本机索引。 */
    suspend fun scanSystemAlbums(root: String, full: Boolean): ScanSummary {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("full", full)
        }
        val summary = decode<ScanSummary>("system.scan", params)
        // 扫描后刷新系统相册的缩略图/数据监听
        dataRefreshTicks.value += 1
        return summary
    }

    /** 解析系统相册文件夹作为复制/剪切目标：库内节点返回其 nodeId，库外返回本地绝对路径。 */
    suspend fun resolveSystemAlbumTarget(root: String, scopeId: Long): Pair<Long?, String?>? {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("nodeId", scopeId)
        }
        val value = runCatching { call("system.nodeRealPath", params) }.getOrNull() as? JsonObject
            ?: return null
        val realPath = value["realPath"]?.jsonPrimitive?.contentOrNull ?: return null
        val cfg = WebDavUrls.config(root)
        if (cfg == null) {
            val base = root.trimEnd('/')
            val real = realPath.trimEnd('/')
            if (real == base) return Pair(null, null)
            if (real.startsWith("$base/")) {
                val relative = real.removePrefix("$base/")
                val mapped = runCatching { nodeByPath(root, relative)?.id }.getOrNull()
                if (mapped != null) return Pair(mapped, null)
            }
        }
        return Pair(null, realPath)
    }

    suspend fun systemDirectMedia(
        root: String,
        scopeId: Long,
        sort: SortSpec,
        offset: Int,
        limit: Int,
    ): Page<MediaItem> {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("scopeId", scopeId)
            sort(sort)
            put("offset", offset)
            put("limit", limit)
        }
        return decode("system.directMedia", params)
    }

    suspend fun systemTaggedMedia(
        root: String,
        scopeId: Long,
        tagIds: List<Long>,
        matchAll: Boolean,
        sort: SortSpec,
        offset: Int,
        limit: Int,
        months: List<Int> = emptyList(),
        extensions: List<String> = emptyList(),
    ): Page<MediaItem> {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("scopeId", scopeId)
            put("tagIds", idArray(tagIds))
            put("matchAll", matchAll)
            put("months", JsonArray(months.map { JsonPrimitive(it) }))
            put("extensions", stringArray(extensions))
            sort(sort)
            put("offset", offset)
            put("limit", limit)
        }
        return decode("system.taggedMedia", params)
    }

    suspend fun systemTags(root: String): List<TagInfo> {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
        }
        return decode("system.tags", params)
    }

    suspend fun renameSystemNode(root: String, nodeId: Long, name: String) {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("nodeId", nodeId)
            put("name", name)
        }
        val timing = call("system.rename", params)
        Log.i("NyaPicRename", "system.rename node=$nodeId name=$name timing=$timing")
    }

    suspend fun systemTagsForNode(root: String, nodeId: Long): List<TagInfo> {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("nodeId", nodeId)
        }
        return decode("system.tagsForNode", params)
    }

    suspend fun setSystemTagsForNode(
        root: String,
        nodeId: Long,
        tagIds: List<Long>,
    ): List<TagInfo> {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("nodeId", nodeId)
            put("tagIds", idArray(tagIds))
        }
        return decode("system.setTagsForNode", params)
    }

    suspend fun scanSystemDirectory(root: String, nodeId: Long): ScanSummary {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("nodeId", nodeId)
        }
        return decode("system.scanDirectory", params)
    }

    /** 系统相册中新建标签写入全机索引库。 */
    suspend fun createSystemTag(root: String, name: String, color: Long): TagInfo {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("name", name)
            put("color", color)
        }
        return decode("system.createTag", params)
    }

    suspend fun deleteSystemMedia(root: String, nodeId: Long) {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("nodeId", nodeId)
        }
        call("system.delete", params)
    }

    suspend fun systemMediaDetail(root: String, nodeId: Long): MediaDetail {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("nodeId", nodeId)
        }
        return decode("system.nodeInfo", params)
    }

    /** 系统相册“复制本体”时，把当前库节点映射到全机索引库中的同一文件。 */
    suspend fun systemNodeByPhysicalPath(root: String, physicalPath: String): Long? {
        val internal = StoragePaths.internalRoot().trimEnd('/')
        val relative = physicalPath.removePrefix("$internal/").trimStart('/')
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("relativePath", relative)
        }
        val value = runCatching { call("system.nodeByPath", params) }.getOrNull()
            ?: return null
        if (value is JsonNull) return null
        return (value as? JsonObject)?.get("id")?.jsonPrimitive?.longOrNull
    }

    suspend fun albumList(root: String): List<AlbumInfo> =
        decode("album.list", base(root))

    suspend fun createAlbum(root: String, name: String): AlbumInfo {
        val params = buildJsonObject {
            put("root", root)
            put("name", name)
        }
        return decode("album.create", params)
    }

    suspend fun renameAlbum(root: String, albumId: Long, name: String): AlbumInfo {
        val params = buildJsonObject {
            put("root", root)
            put("albumId", albumId)
            put("name", name)
        }
        return decode("album.rename", params)
    }

    suspend fun deleteAlbum(root: String, albumId: Long) {
        val params = buildJsonObject {
            put("root", root)
            put("albumId", albumId)
        }
        call("album.delete", params)
    }

    /** 按给定顺序持久化相册排序，返回新的相册列表。 */
    suspend fun reorderAlbums(root: String, albumIds: List<Long>): List<AlbumInfo> {
        val params = buildJsonObject {
            put("root", root)
            put("albumIds", idArray(albumIds))
        }
        return decode("album.reorder", params)
    }

    /** 设置相册封面（传 null 恢复默认封面）。 */
    suspend fun setAlbumCover(root: String, albumId: Long, nodeId: Long?): AlbumInfo {
        val params = buildJsonObject {
            put("root", root)
            put("albumId", albumId)
            if (nodeId != null) put("nodeId", nodeId)
        }
        return decode("album.setCover", params)
    }

    suspend fun albumSources(root: String, albumId: Long): List<AlbumSourceInfo> {
        val params = buildJsonObject {
            put("root", root)
            put("albumId", albumId)
        }
        return decode("album.sources", params)
    }

    suspend fun addAlbumSources(
        root: String,
        albumId: Long,
        nodeIds: List<Long>,
    ): AlbumInfo {
        val params = buildJsonObject {
            put("root", root)
            put("albumId", albumId)
            put("nodeIds", idArray(nodeIds))
        }
        return decode("album.addSources", params)
    }

    suspend fun removeAlbumSource(root: String, albumId: Long, nodeId: Long): AlbumInfo {
        val params = buildJsonObject {
            put("root", root)
            put("albumId", albumId)
            put("nodeId", nodeId)
        }
        return decode("album.removeSource", params)
    }

    suspend fun setPrimaryAlbumSource(
        root: String,
        albumId: Long,
        nodeId: Long,
    ): List<AlbumSourceInfo> {
        val params = buildJsonObject {
            put("root", root)
            put("albumId", albumId)
            put("nodeId", nodeId)
        }
        return decode("album.setPrimarySource", params)
    }

    suspend fun albumMedia(
        root: String,
        albumId: Long,
        sort: SortSpec,
        offset: Int,
        limit: Int,
    ): Page<MediaItem> {
        val params = buildJsonObject {
            put("root", root)
            put("albumId", albumId)
            sort(sort)
            put("offset", offset)
            put("limit", limit)
        }
        return decode("album.media", params)
    }

    suspend fun search(
        root: String,
        scopeId: Long?,
        query: String,
        sort: SortSpec,
        offset: Int,
        limit: Int,
    ): Page<MediaItem> {
        val params = buildJsonObject {
            put("root", root)
            if (scopeId != null) put("scopeId", scopeId)
            put("query", query)
            sort(sort)
            put("offset", offset)
            put("limit", limit)
        }
        return decode("browse.search", params)
    }

    suspend fun mediaDetail(root: String, nodeId: Long): MediaDetail {
        val params = buildJsonObject {
            put("root", root)
            put("nodeId", nodeId)
        }
        return decode("browse.detail", params)
    }

    suspend fun tags(root: String): List<TagInfo> =
        decode("tags.list", base(root))

    /** 当前目录子树（directOnly=false）或直接子项（directOnly=true）内的标签及数量。 */
    suspend fun scopedTags(
        root: String,
        scopeId: Long,
        directOnly: Boolean = false,
    ): List<TagInfo> {
        val params = buildJsonObject {
            put("root", root)
            put("scopeId", scopeId)
            put("directOnly", directOnly)
        }
        return decode("tags.scoped", params)
    }

    /** 系统相册文件夹内直接包含的媒体标签及数量。 */
    suspend fun systemScopedTags(root: String, scopeId: Long): List<TagInfo> {
        val params = buildJsonObject {
            put("root", root)
            put("internalRoot", StoragePaths.internalRoot())
            put("scopeId", scopeId)
        }
        return decode("system.scopedTags", params)
    }

    /** 相册内（albumId 非空）或任意相册内（null）的标签及数量。 */
    suspend fun albumTagCounts(root: String, albumId: Long?): List<TagInfo> {
        val params = buildJsonObject {
            put("root", root)
            if (albumId != null) put("albumId", albumId)
        }
        return decode("albums.tagCounts", params)
    }

    suspend fun createTag(root: String, name: String, color: Long): TagInfo? {
        val params = buildJsonObject {
            put("root", root)
            put("name", name)
            put("color", color)
        }
        return decode("tags.create", params)
    }

    suspend fun updateTag(root: String, tagId: Long, name: String, color: Long): TagInfo? {
        val params = buildJsonObject {
            put("root", root)
            put("tagId", tagId)
            put("name", name)
            put("color", color)
        }
        return decode("tags.update", params)
    }

    suspend fun deleteTag(root: String, tagId: Long) {
        val params = buildJsonObject {
            put("root", root)
            put("tagId", tagId)
        }
        call("tags.delete", params)
    }

    suspend fun tagsForNode(root: String, nodeId: Long): List<TagInfo> {
        val params = buildJsonObject {
            put("root", root)
            put("nodeId", nodeId)
        }
        return decode("tags.forNode", params)
    }

    suspend fun setTagsForNode(root: String, nodeId: Long, tagIds: List<Long>): List<TagInfo> {
        val params = buildJsonObject {
            put("root", root)
            put("nodeId", nodeId)
            put("tagIds", idArray(tagIds))
        }
        return decode("tags.setForNode", params)
    }

    suspend fun taggedMedia(
        root: String,
        scopeId: Long?,
        tagIds: List<Long>,
        matchAll: Boolean,
        sort: SortSpec,
        offset: Int,
        limit: Int,
        albumId: Long? = null,
        inAnyAlbum: Boolean = false,
        months: List<Int> = emptyList(),
        extensions: List<String> = emptyList(),
        directOnly: Boolean = false,
    ): Page<MediaItem> {
        val params = buildJsonObject {
            put("root", root)
            if (scopeId != null) put("scopeId", scopeId)
            put("tagIds", idArray(tagIds))
            put("matchAll", matchAll)
            if (albumId != null) put("albumId", albumId)
            if (inAnyAlbum) put("inAnyAlbum", true)
            if (directOnly) put("directOnly", true)
            if (months.isNotEmpty()) put("months", idArray(months.map { it.toLong() }))
            if (extensions.isNotEmpty()) put("extensions", stringArray(extensions))
            sort(sort)
            put("offset", offset)
            put("limit", limit)
        }
        return decode("tags.media", params)
    }

    /**
     * 创建引用。四种来源：
     * - [RefSource.Local] 本地文件/文件夹（绝对路径）
     * - [RefSource.Library] 库内条目（保存相对路径，所有设备解析到同一位置）
     * - [RefSource.WebDav] 网络位置（地址 + 账号密码，自动判断文件/文件夹）
     */
    suspend fun createReference(
        root: String,
        parentId: Long?,
        name: String?,
        source: RefSource,
    ): ReferenceResult {
        val params = buildJsonObject {
            put("root", root)
            if (parentId != null) put("parentId", parentId)
            if (!name.isNullOrBlank()) put("name", name.trim())
            when (source) {
                is RefSource.Local -> {
                    put("mode", "local")
                    put("targetPath", source.path)
                }
                is RefSource.Library -> {
                    put("mode", "library")
                    put("targetNodeId", source.nodeId)
                }
                is RefSource.WebDav -> {
                    put("mode", "webdav")
                    put("targetPath", source.url)
                    put("isDir", source.isDir)
                }
            }
        }
        var result: ReferenceResult = decode("ref.create", params)
        // 网络目录引用创建后立即拉取一次：能马上发现地址/鉴权问题，也保证点进去就有内容
        if (source is RefSource.WebDav && source.isDir) {
            try {
                val info = nodeInfo(root, result.nodeId)
                    ?: throw NyaPicException("无法读取新建的引用")
                // 放到后台作用域执行，界面重组/弹窗关闭导致的取消不会中断拉取
                val job = indexScope.async { indexRemoteRef(root, info, info.realPath) }
                remoteRefJobs["$root|${result.nodeId}"] = job
                val written = job.await()
                remoteRefJobs.remove("$root|${result.nodeId}")
                result = result.copy(remoteIndexed = written)
            } catch (cancel: CancellationException) {
                // 调用方被取消不代表失败：后台任务继续，引用保留
                throw cancel
            } catch (failure: Exception) {
                // 拉取失败则撤销这次创建，避免留下一个永远打不开的引用
                runCatching { deleteReference(root, result.nodeId) }
                throw failure
            }
        } else if (source is RefSource.WebDav) {
            // 文件引用同样先验证连接，失败则撤销创建
            try {
                val (cleanUrl, username, password) = WebDavUrls.parseCredentials(source.url)
                WebDavClient.probe(cleanUrl, username, password)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                runCatching { deleteReference(root, result.nodeId) }
                throw failure
            }
        }
        // WebDAV 库的索引库是私有缓存目录里的一份副本，服务器上还有一份共享 lib.db。
        // 引用只写进了缓存库，必须回传；否则本地模式（直接读服务器那份）看不到新引用。
        syncRefChange(root)
        return result
    }

    /** 引用类改动只落在本地缓存库，WebDAV 库需要把 lib.db 回传服务器。 */
    private suspend fun syncRefChange(root: String) {
        val cfg = WebDavUrls.config(root) ?: return
        runCatching { uploadLibraryDb(root, cfg) }
        dataRefreshTicks.value += 1
    }

    /**
     * 复制一个引用根到目标文件夹（新引用、指向同一目标），不触碰其指向的源文件。
     * 返回新引用节点 id。
     */
    suspend fun copyReferenceTo(root: String, nodeId: Long, targetId: Long?): Long {
        val newId = duplicateReference(root, nodeId, targetId)
            ?: throw NyaPicException("复制引用失败")
        syncRefChange(root)
        return newId
    }

    /**
     * 解析引用根指向的库内目标节点。
     * 库内引用的 real_path 记录目标条目的实际路径：本地库为绝对路径，可映射回库内相对路径；
     * 远端（WebDAV）目标不是本地路径，或目标不在本库内时返回 null。
     */
    suspend fun refTargetNodeId(root: String, refNodeId: Long): Long? {
        val info = nodeInfo(root, refNodeId) ?: return null
        if (!info.isRefRoot) return null
        val real = info.realPath
        if (!real.startsWith("/")) return null
        val base = root.trimEnd('/')
        if (real == base || !real.startsWith("$base/")) return null
        val relative = real.removePrefix("$base/")
        return nodeByPath(root, relative)?.id
    }

    suspend fun deleteReference(root: String, nodeId: Long) {
        val params = buildJsonObject {
            put("root", root)
            put("nodeId", nodeId)
        }
        call("ref.delete", params)
        // 删除同样只改了缓存库；不回传的话，下次 WebDAV 扫描下载服务器旧库会让引用复活
        syncRefChange(root)
    }

    suspend fun rescanReference(root: String, nodeId: Long): ScanSummary {
        // WebDAV 网络引用需要远端列目录；本地/库内引用交给 Rust 文件系统扫描
        remoteRefIndexed.remove("$root|$nodeId")
        val info = nodeInfo(root, nodeId)
        if (info != null) {
            val remoteUrl = WebDavUrls.withAuth(info.realPath, root)
            if (WebDavUrls.isWebDav(remoteUrl)) {
                val written = refreshRemoteRef(root, nodeId)
                syncRefChange(root)
                return ScanSummary(
                    scanned = written.toLong(),
                    media = 0,
                    added = 0,
                    updated = 0,
                    removed = 0,
                    errors = emptyList(),
                    elapsedMs = 0,
                )
            }
        }
        val params = buildJsonObject {
            put("root", root)
            put("nodeId", nodeId)
        }
        val summary = decode<ScanSummary>("ref.rescan", params)
        // 重扫会改写引用子树的索引，WebDAV 库需要回传
        syncRefChange(root)
        return summary
    }

    suspend fun renameNode(root: String, nodeId: Long, name: String) {
        val params = buildJsonObject {
            put("root", root)
            put("nodeId", nodeId)
            put("name", name)
        }
        val timing = call("node.rename", params)
        Log.i("NyaPicRename", "node.rename root=$root node=$nodeId name=$name timing=$timing")
        // 引用改名只写了缓存库，WebDAV 库需要回传，否则下次扫描会被服务器旧库覆盖
        val kind = nodeInfo(root, nodeId)?.kind
        if (kind == 3 || kind == 4) syncRefChange(root)
    }

    suspend fun deleteMedia(root: String, nodeId: Long) {
        val result = deleteToTrash(root, listOf(nodeId))
        if (result.failedNodeIds.isNotEmpty()) trashPendingConfirm.value = result
    }

    /** 批量删除文件/文件夹，支持原生进度上报与取消；返回分类处理结果。 */
    suspend fun deleteMediaBatch(root: String, nodeIds: List<Long>): TrashDeleteResult {
        val result = deleteToTrash(root, nodeIds)
        if (result.failedNodeIds.isNotEmpty()) trashPendingConfirm.value = result
        return result
    }

    // ------------------------------------------------------------------
    // 回收站
    // ------------------------------------------------------------------

    /** WebDAV 移动到回收站失败、等待用户确认永久删除的结果。 */
    val trashPendingConfirm =
        kotlinx.coroutines.flow.MutableStateFlow<TrashDeleteResult?>(null)

    private fun trashManifestFile(root: String) =
        java.io.File(root, "$TRASH_DIR/trash.json")

    private fun readTrashManifest(root: String): TrashManifest {
        val file = trashManifestFile(root)
        if (!file.isFile) return TrashManifest()
        return runCatching {
            json.decodeFromString<TrashManifest>(file.readText())
        }.getOrDefault(TrashManifest())
    }

    private fun writeTrashManifest(root: String, manifest: TrashManifest) {
        val file = trashManifestFile(root)
        file.parentFile?.mkdirs()
        runCatching { file.writeText(json.encodeToString(manifest)) }
    }

    private fun rootPath(root: String): String =
        runCatching { java.io.File(root).canonicalPath }
            .getOrElse { java.io.File(root).absolutePath }
            .trimEnd('/')

    /** 真实节点的物理内容是否位于库根目录内。 */
    private fun realInsideLibrary(root: String, snapshot: TrashSnapshot): Boolean {
        val path = snapshot.realPath
        if (path.isBlank() || WebDavUrls.isWebDav(path)) return false
        // WebDAV 库的库内节点以相对路径存储，天然属于库内
        if (!path.startsWith("/")) return true
        val target = runCatching { java.io.File(path).canonicalPath }
            .getOrElse { java.io.File(path).absolutePath }
        val base = rootPath(root)
        return target == base || target.startsWith("$base/")
    }

    /** 引用是否指向库内条目（库内引用或 WebDAV 库内相对路径）。 */
    private fun refInsideLibrary(snapshot: TrashSnapshot): Boolean {
        if (!snapshot.refLibPath.isNullOrBlank()) return true
        val path = snapshot.realPath
        return path.isNotBlank() && !path.startsWith("/") && !WebDavUrls.isWebDav(path)
    }

    /**
     * 回收站条目记录的原位置（相对库根）。引用文件夹内部的条目对应真实文件，
     * 必须按真实物理路径记录，否则还原会按 ref:<uuid>/... 建立错误目录。
     */
    private fun physicalRelative(root: String, snapshot: TrashSnapshot): String {
        val real = snapshot.realPath
        if (!real.startsWith("/")) return snapshot.relativePath
        val base = rootPath(root)
        val target = runCatching { java.io.File(real).canonicalPath }.getOrElse { real }
        return if (target == base) "" else target.removePrefix("$base/")
    }

    /**
     * 文件夹进入回收站时，把内部文件拆成平面条目：
     * 每个文件单独恢复/彻底删除，恢复时还原原位置与标签。
     */
    private fun flattenFolderEntries(
        root: String,
        folder: TrashSnapshot,
        binRel: String,
        remote: Boolean,
    ): List<TrashEntry> {
        // 引用文件夹必须作为整体条目：拆开会破坏引用结构
        if (folder.kind != 1) return emptyList()
        val files = folder.nodes.filter { it.kind == 2 || it.kind == 4 }
        if (files.isEmpty()) return emptyList()
        val base = rootPath(root)
        val byId = folder.nodes.associateBy { it.id }
        val now = System.currentTimeMillis()

        fun absPath(node: TrashSnapshotNode): String {
            if (!folder.realPath.startsWith("/")) return ""
            val inner = node.relativePath.removePrefix(folder.relativePath).trimStart('/')
            return if (inner.isEmpty()) folder.realPath else "${folder.realPath.trimEnd('/')}/$inner"
        }

        /** 引用文件的祖先链：还原时一起重建引用根与中间目录。 */
        fun chainFor(node: TrashSnapshotNode): List<TrashSnapshotNode> {
            val chain = mutableListOf(node)
            var parent = node.parentId?.let { byId[it] }
            while (parent != null && parent.id != folder.nodeId) {
                chain += parent
                parent = parent.parentId?.let { byId[it] }
            }
            return chain.sortedBy { it.relativePath.count { ch -> ch == '/' } }
        }

        val canonicalBase = runCatching { java.io.File(base).canonicalPath }.getOrElse { base }
        return files.mapNotNull { node ->
            val inner = node.relativePath.removePrefix(folder.relativePath).trimStart('/')
            val innerParent = inner.substringBeforeLast('/', "")
            val isRefNode = node.isRefRoot || node.refUuid != null
            val chain = if (isRefNode) chainFor(node) else listOf(node)
            val fixed = chain.map { it.copy(realPath = absPath(it)) }
            val top = fixed.first()
            val physical = absPath(node)
            val originalRel = if (physical.startsWith("/")) {
                val target = runCatching { java.io.File(physical).canonicalPath }.getOrElse { physical }
                if (target == canonicalBase) "" else target.removePrefix("$canonicalBase/")
            } else {
                node.relativePath
            }
            TrashEntry(
                id = "$binRel/$inner",
                // 引用文件没有物理内容搬入 .bin；真实文件位于被移动文件夹内部的相对位置
                binRel = if (isRefNode) {
                    ""
                } else if (innerParent.isEmpty()) {
                    "$binRel/${folder.name}"
                } else {
                    "$binRel/${folder.name}/$innerParent"
                },
                originalRel = originalRel,
                parentRel = node.relativePath.substringBeforeLast('/', ""),
                name = node.name,
                kind = node.kind,
                isRef = isRefNode,
                remote = remote && !isRefNode,
                deletedAt = now,
                snapshot = TrashSnapshot(
                    nodeId = top.id,
                    relativePath = top.relativePath,
                    parentRel = top.relativePath.substringBeforeLast('/', ""),
                    name = top.name,
                    kind = top.kind,
                    realPath = top.realPath,
                    refLibPath = folder.refLibPath,
                    isRefRoot = top.isRefRoot,
                    nodes = fixed,
                    tags = folder.tags.filter { it.nodeId == node.id },
                ),
            )
        }
    }

    /** 清理因平面化删除而留在 `.bin` 中的空目录。 */
    private fun pruneEmptyTrashDirs(root: String) {
        val bin = java.io.File(root, TRASH_DIR)
        if (!bin.isDirectory) return
        fun prune(dir: java.io.File) {
            dir.listFiles()?.forEach { child -> if (child.isDirectory) prune(child) }
            if (dir != bin && dir.listFiles()?.isEmpty() == true) dir.delete()
        }
        runCatching { prune(bin) }
    }

    private suspend fun trashSnapshot(
        root: String,
        nodeId: Long,
        detach: Boolean,
    ): TrashSnapshot? {
        val params = buildJsonObject {
            put("root", root)
            put("nodeId", nodeId)
            put("detach", detach)
        }
        val value = runCatching { call("trash.snapshot", params) }.getOrNull() ?: return null
        return runCatching { json.decodeFromString<TrashSnapshot>(value.toString()) }.getOrNull()
    }

    /** 删除前预览：哪些条目会进入回收站、哪些属于库外会被永久删除。 */
    suspend fun trashDeletePreview(root: String, nodeIds: List<Long>): TrashDeletePreview {
        var inLibrary = 0
        var outOfLibrary = 0
        nodeIds.forEach { id ->
            val snapshot = trashSnapshot(root, id, detach = false) ?: return@forEach
            if (snapshot.isRefRoot) {
                // 引用根本身作为“引用条目”进入回收站
                inLibrary += 1
            } else if (snapshot.outsideLibrary) {
                // 本地目录/WebDAV 引用内部条目（或库内引用最终指向外部引用）永久删除
                outOfLibrary += 1
            } else {
                inLibrary += 1
            }
        }
        return TrashDeletePreview(inLibrary, outOfLibrary, 0)
    }

    /** 回收站列表；加载时顺带清理超过 30 天的条目。 */
    suspend fun trashList(root: String): List<TrashEntry> {
        cleanupTrash(root, TRASH_RETENTION_MS)
        return readTrashManifest(root).entries.sortedByDescending { it.deletedAt }
    }

    /**
     * 删除条目：库内真实文件/文件夹移动到 `.bin`，库内引用记录为可还原条目；
     * 库外条目与库外引用只移除索引并永久删除。WebDAV 移动失败时保留条目并返回失败列表。
     */
    suspend fun deleteToTrash(root: String, nodeIds: List<Long>): TrashDeleteResult =
        withContext(Dispatchers.IO) { deleteToTrashInternal(root, nodeIds) }

    private suspend fun deleteToTrashInternal(root: String, nodeIds: List<Long>): TrashDeleteResult {
        if (nodeIds.isEmpty()) return TrashDeleteResult()
        val cfg = WebDavUrls.config(root)
        val manifest = readTrashManifest(root).entries.toMutableList()
        var trashed = 0
        var permanent = 0
        val failedNames = mutableListOf<String>()
        val failedIds = mutableListOf<Long>()
        runCatching {
            call("file.resetTransfer", buildJsonObject { })
        }
        for (nodeId in nodeIds) {
            val snapshot = trashSnapshot(root, nodeId, detach = false) ?: continue
            val isRef = snapshot.isRefRoot
            // 引用根（含本地目录/WebDAV 引用本身）入回收站；
            // 本地目录/WebDAV 引用内部条目与其余库外条目直接永久删除
            val inside = if (isRef) true else !snapshot.outsideLibrary
            // 进度以文件数上报，和删除进度抽屉的总数保持一致
            val units = snapshot.nodes
                .count { it.kind == 2 || it.kind == 4 }
                .coerceAtLeast(1)
            try {
                if (!inside) {
                    // 库外（含外部引用内部条目）：直接删除物理内容，不进入回收站
                    permanentlyRemovePhysical(root, snapshot, cfg)
                    call("node.delete", buildJsonObject {
                        put("root", root)
                        put("nodeId", nodeId)
                    })
                    permanent += 1
                    stepTransferProgress(units)
                    continue
                }
                val detached = snapshot
                val binId = java.util.UUID.randomUUID().toString()
                val binRel = "$TRASH_DIR/$binId"
                if (!isRef) {
                    val remoteNode = cfg != null && !detached.realPath.startsWith("/")
                    val source = if (remoteNode) null else physicalFile(root, detached)
                    if (!remoteNode && source == null) {
                        // 物理内容已不存在，按索引删除处理
                        trashSnapshot(root, nodeId, detach = true)
                        runCatching {
                            call("node.delete", buildJsonObject {
                                put("root", root)
                                put("nodeId", nodeId)
                            })
                        }
                        permanent += 1
                        stepTransferProgress(units)
                        continue
                    }
                    val moved = if (remoteNode) {
                        moveRemoteToTrash(root, cfg!!, detached, binRel)
                    } else {
                        moveLocalToTrash(root, source!!, binRel, detached.name)
                    }
                    if (!moved) {
                        // 物理移动失败：条目原样保留，等待用户确认永久删除
                        failedNames += detached.name
                        failedIds += nodeId
                        stepTransferProgress(units)
                        continue
                    }
                }
                // 物理内容已进入回收站后再摘除标签并记录快照，失败不会丢标签
                val recorded = trashSnapshot(root, nodeId, detach = true)
                if (recorded == null) {
                    failedNames += detached.name
                    failedIds += nodeId
                    stepTransferProgress(units)
                    continue
                }
                runCatching {
                    call("node.delete", buildJsonObject {
                        put("root", root)
                        put("nodeId", nodeId)
                    })
                }
                manifest += flattenFolderEntries(root, recorded, binRel, cfg != null)
                    .ifEmpty {
                        listOf(
                            TrashEntry(
                                id = binId,
                                binRel = binRel,
                                // 引用文件夹内部条目对应真实文件：按真实物理位置记录，
                                // 否则还原时会按 ref:<uuid>/... 建立出错误的目录。
                                originalRel = physicalRelative(root, recorded),
                                parentRel = recorded.parentRel,
                                name = recorded.name,
                                kind = recorded.kind,
                                isRef = isRef,
                                remote = cfg != null && !isRef && !recorded.realPath.startsWith("/"),
                                deletedAt = System.currentTimeMillis(),
                                snapshot = recorded,
                            ),
                        )
                    }
                trashed += 1
                stepTransferProgress(units)
            } catch (_: Exception) {
                // 只有“移入回收站”失败才需要二次确认永久删除；
                // 库外/引用内部条目本就只能彻底删除，失败时不应在删除结束后再弹永久删除警告。
                if (inside) {
                    failedNames += snapshot.name
                    failedIds += nodeId
                }
            }
        }
        writeTrashManifest(root, TrashManifest(manifest))
        cleanupTrash(root, TRASH_RETENTION_MS)
        if (cfg != null) runCatching { uploadLibraryDb(root, cfg) }
        dataRefreshTicks.value += 1
        return TrashDeleteResult(trashed, permanent, failedNames, failedIds)
    }

    /** 用户确认后永久删除 WebDAV 回收站移动失败的条目。 */
    suspend fun confirmTrashPermanentDelete(root: String, nodeIds: List<Long>) {
        val cfg = WebDavUrls.config(root)
        nodeIds.forEach { nodeId ->
            val snapshot = trashSnapshot(root, nodeId, detach = true) ?: return@forEach
            if (snapshot.kind < 3) permanentlyRemovePhysical(root, snapshot, cfg)
            runCatching {
                call("node.delete", buildJsonObject {
                    put("root", root)
                    put("nodeId", nodeId)
                })
            }
        }
        trashPendingConfirm.value = null
        if (cfg != null) runCatching { uploadLibraryDb(root, cfg) }
        dataRefreshTicks.value += 1
    }

    /** 还原回收站条目；返回成功还原的数量。 */
    suspend fun restoreTrash(root: String, entryIds: List<String>): Int {
        if (entryIds.isEmpty()) return 0
        val cfg = WebDavUrls.config(root)
        val manifest = readTrashManifest(root).entries.toMutableList()
        var restored = 0
        val keep = mutableListOf<TrashEntry>()
        for (entry in manifest) {
            if (entry.id !in entryIds) {
                keep += entry
                continue
            }
            val ok = runCatching { restoreOne(root, cfg, entry) }.getOrDefault(false)
            if (ok) restored += 1 else keep += entry
        }
        writeTrashManifest(root, TrashManifest(keep))
        pruneEmptyTrashDirs(root)
        if (cfg != null) runCatching { uploadLibraryDb(root, cfg) }
        dataRefreshTicks.value += 1
        return restored
    }

    private suspend fun restoreOne(root: String, cfg: WebDavConfig?, entry: TrashEntry): Boolean {
        val target = java.io.File(root, entry.originalRel)
        if (!entry.isRef) {
            target.parentFile?.mkdirs()
            if (target.exists()) return false
            val source = java.io.File(root, entry.binRel).let { java.io.File(it, entry.name) }
            val moved = if (entry.remote && cfg != null) {
                moveRemoteFromTrash(root, cfg, entry)
            } else {
                moveLocalFromTrash(root, source, target, entry.name)
            }
            if (!moved) return false
        }
        // 库内引用没有物理内容，直接重建索引（标签随快照一并写回）
        val params = buildJsonObject {
            put("root", root)
            put("snapshot", json.encodeToJsonElement(TrashSnapshot.serializer(), entry.snapshot))
        }
        runCatching { call("trash.restore", params) }.getOrElse {
            // 索引还原失败则把物理内容放回回收站，保持可再次尝试
            if (!entry.isRef) {
                if (entry.remote && cfg != null) {
                    moveRemoteToTrash(root, cfg, entry.snapshot, entry.binRel)
                } else {
                    moveLocalToTrash(root, target, entry.binRel, entry.name)
                }
            }
            return false
        }
        return true
    }

    /** 彻底删除回收站条目（连同 `.bin` 中的物理内容）；支持进度回调与取消。 */
    suspend fun purgeTrash(
        root: String,
        entries: List<TrashEntry>,
        isCancelled: (() -> Boolean)? = null,
        onProgress: (suspend (done: Int, total: Int, entry: TrashEntry) -> Unit)? = null,
    ) {
        val cfg = WebDavUrls.config(root)
        val removedIds = mutableSetOf<String>()
        var processed = 0
        for (entry in entries) {
            if (isCancelled?.invoke() == true) break
            if (!entry.isRef) {
                if (entry.remote && cfg != null) {
                    runCatching {
                        val url = "${cfg.baseUrl.trimEnd('/')}/" +
                            WebDavUrls.encodePath("${entry.binRel}/${entry.name}".trimStart('/'))
                        WebDavClient.deleteFile(url, cfg.username, cfg.password)
                    }
                } else {
                    runCatching {
                        deleteRecursively(java.io.File(root, "${entry.binRel}/${entry.name}"))
                    }
                }
            }
            removedIds += entry.id
            processed += 1
            onProgress?.invoke(processed, entries.size, entry)
        }
        val manifest = readTrashManifest(root).entries.filterNot { entry ->
            entry.id in removedIds
        }
        writeTrashManifest(root, TrashManifest(manifest))
        pruneEmptyTrashDirs(root)
        dataRefreshTicks.value += 1
    }

    /** 删除超过保留期限的回收站条目。 */
    suspend fun cleanupTrash(root: String, retentionMs: Long) {
        val cutoff = System.currentTimeMillis() - retentionMs
        val expired = readTrashManifest(root).entries.filter { it.deletedAt < cutoff }
        if (expired.isNotEmpty()) purgeTrash(root, expired)
    }

    private fun physicalFile(root: String, snapshot: TrashSnapshot): java.io.File? {
        val raw = snapshot.realPath
        if (raw.isBlank()) return null
        val file = if (raw.startsWith("/")) java.io.File(raw) else java.io.File(root, raw)
        return file.takeIf { it.exists() }
    }

    private fun moveLocalToTrash(
        root: String,
        source: java.io.File,
        binRel: String,
        name: String,
    ): Boolean {
        val dir = java.io.File(root, binRel).apply { mkdirs() }
        val dest = java.io.File(dir, name)
        return moveLocal(source, dest)
    }

    private fun moveLocalFromTrash(
        root: String,
        source: java.io.File,
        target: java.io.File,
        name: String,
    ): Boolean = moveLocal(source, target)

    private fun moveLocal(source: java.io.File, dest: java.io.File): Boolean {
        if (!source.exists()) return false
        dest.parentFile?.mkdirs()
        if (source.renameTo(dest)) return true
        return runCatching {
            if (source.isDirectory) {
                source.copyRecursively(dest, overwrite = true)
                deleteRecursively(source)
            } else {
                source.copyTo(dest, overwrite = true)
                source.delete()
            }
            true
        }.getOrDefault(false)
    }

    private suspend fun moveRemoteToTrash(
        root: String,
        cfg: WebDavConfig,
        snapshot: TrashSnapshot,
        binRel: String,
    ): Boolean {
        val base = cfg.baseUrl.trimEnd('/')
        val srcUrl = "$base/${WebDavUrls.encodePath(snapshot.realPath.trimStart('/'))}"
        val destUrl = "$base/${WebDavUrls.encodePath("$binRel/${snapshot.name}".trimStart('/'))}"
        return runCatching {
            WebDavClient.makeCollection("$base/${WebDavUrls.encodePath(TRASH_DIR)}", cfg.username, cfg.password)
            WebDavClient.makeCollection("$base/${WebDavUrls.encodePath(binRel)}", cfg.username, cfg.password)
            WebDavClient.moveRemote(srcUrl, destUrl, cfg.username, cfg.password)
            true
        }.getOrDefault(false)
    }

    private suspend fun moveRemoteFromTrash(
        root: String,
        cfg: WebDavConfig,
        entry: TrashEntry,
    ): Boolean {
        val base = cfg.baseUrl.trimEnd('/')
        val srcUrl = "$base/" +
            WebDavUrls.encodePath("${entry.binRel}/${entry.name}".trimStart('/'))
        val destUrl = "$base/${WebDavUrls.encodePath(entry.originalRel.trimStart('/'))}"
        return runCatching {
            // 还原目录的各级父目录可能已不存在
            val parentRel = entry.originalRel.substringBeforeLast('/', "")
            if (parentRel.isNotEmpty()) {
                var prefix = ""
                parentRel.split('/').filter { it.isNotEmpty() }.forEach { segment ->
                    prefix = if (prefix.isEmpty()) segment else "$prefix/$segment"
                    WebDavClient.makeCollection(
                        "$base/${WebDavUrls.encodePath(prefix)}",
                        cfg.username,
                        cfg.password,
                    )
                }
            }
            WebDavClient.moveRemote(srcUrl, destUrl, cfg.username, cfg.password)
            true
        }.getOrDefault(false)
    }

    /** 永久删除库外真实文件（本地或远端），不进入回收站。 */
    private suspend fun permanentlyRemovePhysical(
        root: String,
        snapshot: TrashSnapshot,
        cfg: WebDavConfig?,
    ) {
        val raw = snapshot.realPath
        if (raw.isBlank()) return
        if (WebDavUrls.isWebDav(raw)) {
            // 本地库中的 WebDAV 引用内部条目：远端 DELETE（失败时抛出，保留索引与条目）
            val normalized = WebDavUrls.normalizeUrlEncoding(
                WebDavUrls.withAuth(raw, root),
            )
            val (clean, username, password) = WebDavUrls.parseCredentials(normalized)
            val target = if (snapshot.kind == 1 || snapshot.kind == 3) {
                clean.trimEnd('/') + "/"
            } else {
                clean
            }
            WebDavClient.deleteFile(target, username, password)
            return
        }
        if (cfg != null && !raw.startsWith("/")) {
            runCatching {
                val url = "${cfg.baseUrl.trimEnd('/')}/" +
                    WebDavUrls.encodePath(raw.trimStart('/'))
                WebDavClient.deleteFile(url, cfg.username, cfg.password)
            }
        } else {
            runCatching {
                val file = if (raw.startsWith("/")) {
                    java.io.File(raw)
                } else {
                    java.io.File(root, raw)
                }
                deleteRecursively(file)
            }
        }
    }

    private fun deleteRecursively(file: java.io.File) {
        if (file.isDirectory) file.listFiles()?.forEach { deleteRecursively(it) }
        runCatching { file.delete() }
    }

    /** 按 ID 获取节点的 real_path（WebDAV 库中为相对路径）与类型。 */
    private suspend fun nodeRealPath(root: String, nodeId: Long): Pair<String, Int>? =
        nodeInfo(root, nodeId)?.let { it.realPath to it.kind }

    /** 节点基础信息（物理/远端路径、类型、名称、库内相对路径）。 */
    private suspend fun nodeInfo(root: String, nodeId: Long): NodeInfo? {
        val params = buildJsonObject {
            put("root", root)
            put("nodeId", nodeId)
        }
        val value = call("node.realPath", params) as? JsonObject ?: return null
        val realPath = value["realPath"]?.jsonPrimitive?.contentOrNull ?: return null
        return NodeInfo(
            nodeId = nodeId,
            realPath = realPath,
            // kind 是 JSON 数字，contentOrNull 只对字符串生效，这里必须用 content
            kind = value["kind"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
            name = value["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            relativePath = value["relativePath"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            isRefRoot = value["isRefRoot"]?.jsonPrimitive?.booleanOrNull ?: false,
            refRootId = value["refRootId"]?.jsonPrimitive?.longOrNull,
        )
    }

    /** 节点名称与是否为媒体文件（用于文件级进度日志）。 */
    suspend fun nodeNameAndIsMedia(root: String, nodeId: Long): Pair<String, Boolean>? =
        nodeInfo(root, nodeId)?.let { it.name to (it.kind == 2 || it.kind == 4) }

    /** 节点是否为引用条目：只有引用根算引用，引用文件夹内部条目按实际文件对待。 */
    suspend fun nodeIsRef(root: String, nodeId: Long): Boolean =
        nodeInfo(root, nodeId)?.isRefRoot ?: false

    /** 把远端（WebDAV 引用内 / WebDAV 库）条目下载到本地缓存文件，供分享使用。 */
    suspend fun downloadRemoteFile(root: String, nodeId: Long, dest: java.io.File) {
        val info = nodeInfo(root, nodeId) ?: throw NyaPicException("条目不存在")
        val normalized = WebDavUrls.normalizeUrlEncoding(
            WebDavUrls.withAuth(info.realPath, root),
        )
        val (cleanUrl, username, password) = WebDavUrls.parseCredentials(normalized)
        dest.parentFile?.mkdirs()
        WebDavClient.downloadFile(cleanUrl, username, password, dest)
    }

    /** 已按需做过远端索引的引用节点，避免每次进入目录都重新列远端。 */
    private val remoteRefIndexed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** 正在进行的远端索引任务：界面重组不会中断它，也不会重复发起请求。 */
    private val remoteRefJobs = java.util.concurrent.ConcurrentHashMap<String, Deferred<Int>>()

    /** 独立于界面生命周期的后台作用域，用于执行远端索引。 */
    private val indexScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 远端索引写入数据后自增，界面据此刷新当前目录（进入目录本身不等待网络）。 */
    val remoteIndexTicks = kotlinx.coroutines.flow.MutableStateFlow(0L)

    /** 远端索引失败原因，界面读取后提示（null 表示无错误）。 */
    val remoteIndexError = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    /** 任意目录数据变动后自增（手动单目录刷新 / 静默脏刷新），界面据此重载。 */
    val dataRefreshTicks = kotlinx.coroutines.flow.MutableStateFlow(0L)

    /** 脏标记集合变动后自增，界面据此判断当前目录是否需要静默刷新。 */
    val dirtyTicks = kotlinx.coroutines.flow.MutableStateFlow(0L)

    /**
     * 进入 WebDAV 引用文件夹时在后台列远端并写入索引，**不阻塞目录加载**。
     * 结果通过 [remoteIndexTicks] 通知界面刷新；失败原因写入 [remoteIndexError]。
     */
    private fun ensureRemoteRefIndexed(root: String, parentId: Long) {
        val key = "$root|$parentId"
        if (key in remoteRefIndexed || remoteRefJobs.containsKey(key)) return
        val job = indexScope.async {
            try {
                val info = nodeInfo(root, parentId) ?: return@async 0
                // 仅文件夹需要展开；文件引用直接播放
                if (info.kind != 3) return@async 0
                // 本地引用无需远端索引；网络引用、以及 WebDAV 库内的库内引用才需要
                val remoteUrl = WebDavUrls.withAuth(info.realPath, root)
                if (!WebDavUrls.isWebDav(remoteUrl)) return@async 0
                val written = indexRemoteRef(root, info, remoteUrl)
                remoteRefIndexed.add(key)
                if (written > 0) remoteIndexTicks.value += 1
                written
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                remoteIndexError.value = failure.message ?: "读取远端引用失败"
                0
            } finally {
                remoteRefJobs.remove(key)
            }
        }
        remoteRefJobs[key] = job
    }

    /** 手动刷新引用：清掉缓存后强制重新拉取，返回写入条目数。 */
    suspend fun refreshRemoteRef(root: String, nodeId: Long): Int {
        val key = "$root|$nodeId"
        remoteRefIndexed.remove(key)
        remoteRefJobs.remove(key)?.cancel()
        val info = nodeInfo(root, nodeId) ?: throw NyaPicException("无法读取引用信息（nodeId=$nodeId）")
        val remoteUrl = WebDavUrls.withAuth(info.realPath, root)
        if (!WebDavUrls.isWebDav(remoteUrl)) return 0
        val written = indexRemoteRef(root, info, remoteUrl)
        remoteRefIndexed.add(key)
        if (written > 0) remoteIndexTicks.value += 1
        return written
    }

    // region 脏标记（ContentObserver 静默刷新 / 手动扫描后清除）

    suspend fun markDirty(root: String, nodeId: Long) {
        runCatching {
            call("dirty.mark", buildJsonObject { put("root", root); put("nodeId", nodeId) })
        }
        dirtyTicks.value += 1
    }

    suspend fun clearDirty(root: String, nodeId: Long) {
        runCatching {
            call("dirty.clear", buildJsonObject { put("root", root); put("nodeId", nodeId) })
        }
        dirtyTicks.value += 1
    }

    suspend fun clearAllDirty(root: String) {
        runCatching {
            call("dirty.clearAll", buildJsonObject { put("root", root) })
        }
        dirtyTicks.value += 1
    }

    /** 保守兜底：把所有已索引目录标脏（用于删除事件或媒体库查询失败）。 */
    suspend fun markAllDirty(root: String) {
        runCatching {
            call("dirty.markAll", buildJsonObject { put("root", root) })
        }
        dirtyTicks.value += 1
    }

    suspend fun dirtyNodeIds(root: String): List<Long> {
        val value = runCatching {
            call("dirty.list", buildJsonObject { put("root", root) })
        }.getOrNull() ?: return emptyList()
        return (value as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { it.jsonPrimitive.longOrNull }
            ?: emptyList()
    }

    suspend fun isDirty(root: String, nodeId: Long): Boolean {
        val value = runCatching {
            call("dirty.isDirty", buildJsonObject { put("root", root); put("nodeId", nodeId) })
        }.getOrNull() ?: return false
        return (value as? kotlinx.serialization.json.JsonPrimitive)?.booleanOrNull ?: false
    }

    /** 按库内相对路径查节点，供 ContentObserver 把变化文件映射到目录节点。 */
    suspend fun nodeByPath(root: String, relativePath: String): NodePathInfo? {
        val value = runCatching {
            call("node.byPath", buildJsonObject {
                put("root", root)
                put("relativePath", relativePath)
            })
        }.getOrNull() ?: return null
        val obj = value as? kotlinx.serialization.json.JsonObject ?: return null
        return NodePathInfo(
            id = obj["id"]?.jsonPrimitive?.longOrNull ?: return null,
            parentId = obj["parentId"]?.jsonPrimitive?.longOrNull,
            relativePath = obj["relativePath"]?.jsonPrimitive?.content ?: relativePath,
            realPath = obj["realPath"]?.jsonPrimitive?.content ?: "",
            kind = obj["kind"]?.jsonPrimitive?.intOrNull ?: 0,
            isRefRoot = obj["isRefRoot"]?.jsonPrimitive?.booleanOrNull ?: false,
        )
    }

    data class NodePathInfo(
        val id: Long,
        val parentId: Long?,
        val relativePath: String,
        val realPath: String,
        val kind: Int,
        val isRefRoot: Boolean,
    )

    // endregion

    /**
     * 单目录增量刷新：仅对账 [nodeId] 对应目录的**直接子项**，不递归子文件夹。
     * [nodeId] 为 null 表示库根目录（库根无实体节点）。
     * WebDAV 目录走 Depth:1 远端拉取，本地目录走 Rust 文件系统对账。
     * 成功后清除该目录脏标记；如有变动通过 [dataRefreshTicks] 通知界面。
     * 返回变动条目数。
     */
    suspend fun scanDirectory(root: String, nodeId: Long?): Int {
        val id = nodeId?.takeIf { it > 0L }
        val info = if (id != null) {
            nodeInfo(root, id) ?: throw NyaPicException("节点不存在（nodeId=$id）")
        } else {
            null
        }
        val remoteUrl = info?.let { WebDavUrls.withAuth(it.realPath, root) }
        val isWebDavLib = WebDavUrls.isWebDavLibrary(root)
        val remoteTarget = remoteUrl != null && WebDavUrls.isWebDav(remoteUrl)
        val changed = when {
            // 远端目标（WebDAV 库条目或 WebDAV 引用）走 Depth:1 远端索引
            remoteTarget -> indexRemoteDirShallow(root, info)
            // WebDAV 库根目录本身也是远端索引
            isWebDavLib && info == null -> indexRemoteDirShallow(root, info)
            // WebDAV 库内的本地目录引用：按该引用重扫本地文件系统，不能当成远端 URL 处理
            isWebDavLib -> {
                val refRootId = info?.refRootId ?: if (info?.isRefRoot == true) id else null
                if (refRootId != null) {
                    val summary = rescanReference(root, refRootId)
                    (summary.added + summary.updated + summary.removed).toInt()
                } else {
                    0
                }
            }
            else -> {
                val params = buildJsonObject {
                    put("root", root)
                    if (id != null) put("nodeId", id) // 缺省即库根目录
                }
                val summary: ScanSummary = decode("dir.scan", params)
                (summary.added + summary.updated + summary.removed).toInt()
            }
        }
        // 根目录的脏标记约定为 0
        runCatching { clearDirty(root, id ?: 0L) }
        if (changed > 0) dataRefreshTicks.value += 1
        return changed
    }

    /** WebDAV 单目录浅层索引：Depth:1 拉取直接子项并写入，不递归。[info] 为 null 表示库根目录。 */
    private suspend fun indexRemoteDirShallow(
        root: String,
        info: NodeInfo?,
    ): Int {
        val baseReal = info?.realPath?.trimEnd('/').orEmpty()
        val relativePrefix = info?.relativePath.orEmpty()
        val remoteUrl = WebDavUrls.withAuth(baseReal, root)
        val (cleanUrl, username, password) = WebDavUrls.parseCredentials(remoteUrl)
        val listUrl = if (cleanUrl.endsWith("/")) cleanUrl else "$cleanUrl/"
        val entries = WebDavClient.listFilesShallow(listUrl, username, password)
        val refIsUrl = WebDavUrls.isWebDav(baseReal)
        val mapped = entries.mapNotNull { entry ->
            val decoded = WebDavUrls.relativeDavPath(entry.href, listUrl)
                ?.trimEnd('/')
                ?: return@mapNotNull null
            if (decoded.isBlank()) return@mapNotNull null
            if (!entry.isDir) {
                val ext = decoded.substringAfterLast('.', "").lowercase()
                if (ext !in MEDIA_EXTENSIONS) return@mapNotNull null
            }
            WebDavIndexEntry(
                relativePath = if (relativePrefix.isEmpty()) decoded else "$relativePrefix/$decoded",
                name = decoded.substringAfterLast('/'),
                realPath = when {
                    refIsUrl -> "$baseReal/${WebDavUrls.encodePath(decoded)}"
                    // WebDAV 库根目录：real_path 是库内相对路径，不能带前导 "/"
                    baseReal.isEmpty() -> decoded
                    else -> "$baseReal/$decoded"
                },
                isDir = entry.isDir,
                size = entry.size,
                mtime = entry.mtime,
            )
        }
        // 单目录刷新也清掉该目录的远端懒加载缓存，避免进入时复用旧索引
        val key = "$root|${info?.nodeId ?: 0L}"
        remoteRefIndexed.remove(key)
        return indexRemoteDirEntries(root, info?.nodeId, mapped)
    }

    /** 调用 Rust dir.indexRemote，仅写入指定目录的直接子项。[nodeId] 为 null 表示库根目录。 */
    private suspend fun indexRemoteDirEntries(
        root: String,
        nodeId: Long?,
        entries: List<WebDavIndexEntry>,
    ): Int {
        val array = kotlinx.serialization.json.JsonArray(entries.map { entry ->
            buildJsonObject {
                put("relativePath", entry.relativePath)
                put("name", entry.name)
                put("realPath", entry.realPath)
                put("isDir", entry.isDir)
                put("size", entry.size)
                put("mtime", entry.mtime)
            }
        })
        val params = buildJsonObject {
            put("root", root)
            if (nodeId != null) put("nodeId", nodeId)
            put("entries", array)
        }
        val value = call("dir.indexRemote", params)
        return (value as? kotlinx.serialization.json.JsonObject)
            ?.get("changed")
            ?.jsonPrimitive
            ?.intOrNull ?: 0
    }

    /** 列出远端引用目录并写入该引用子树的索引，返回写入条目数。 */
    private suspend fun indexRemoteRef(root: String, info: NodeInfo, remoteUrl: String): Int {
        val (cleanUrl, username, password) = WebDavUrls.parseCredentials(remoteUrl)
        // 集合资源的 PROPFIND 目标必须以 "/" 结尾，否则部分服务端返回 301/404
        val listUrl = if (cleanUrl.endsWith("/")) cleanUrl else "$cleanUrl/"
        val entries = WebDavClient.listFiles(listUrl, username, password)
        if (entries.isEmpty()) {
            // 目录 PROPFIND 至少会返回自身（已被过滤）。若一个条目都没有，多半是地址指向了文件
            val lastSegment = cleanUrl.substringAfterLast('/').substringAfterLast('.', "")
            if (lastSegment.lowercase() in MEDIA_EXTENSIONS) {
                throw NyaPicException("该地址指向的是文件，请改选“引用媒体”：$cleanUrl")
            }
        }
        // 引用自身是完整网络地址时，子条目也用完整地址；否则沿用库内相对路径
        val baseReal = info.realPath.trimEnd('/')
        val refIsUrl = WebDavUrls.isWebDav(info.realPath)
        val mapped = entries.mapNotNull { entry ->
            val decoded = WebDavUrls.relativeDavPath(entry.href, listUrl)
                ?.trimEnd('/')
                ?: return@mapNotNull null
            if (decoded.isBlank()) return@mapNotNull null
            if (!entry.isDir) {
                val ext = decoded.substringAfterLast('.', "").lowercase()
                if (ext !in MEDIA_EXTENSIONS) return@mapNotNull null
            }
            WebDavIndexEntry(
                relativePath = "${info.relativePath}/$decoded",
                name = decoded.substringAfterLast('/'),
                realPath = if (refIsUrl) {
                    "$baseReal/${WebDavUrls.encodePath(decoded)}"
                } else {
                    "$baseReal/$decoded"
                },
                isDir = entry.isDir,
                size = entry.size,
                mtime = entry.mtime,
            )
        }
        val written = indexRefEntries(root, info.nodeId, mapped)
        remoteRefIndexed.add("$root|${info.nodeId}")
        return written
    }

    /** 把远端引用的子条目写入索引（只同步该引用子树）。 */
    private suspend fun indexRefEntries(
        root: String,
        refNodeId: Long,
        entries: List<WebDavIndexEntry>,
    ): Int {
        val array = JsonArray(entries.map { entry ->
            buildJsonObject {
                put("relativePath", entry.relativePath)
                put("name", entry.name)
                put("realPath", entry.realPath)
                put("isDir", entry.isDir)
                put("size", entry.size)
                put("mtime", entry.mtime)
            }
        })
        val params = buildJsonObject {
            put("root", root)
            put("nodeId", refNodeId)
            put("entries", array)
        }
        val value = call("ref.indexEntries", params)
        return (value as? JsonObject)?.get("indexed")?.toString()?.toIntOrNull() ?: 0
    }

    /**
     * WebDAV 库删除流程：先删远端文件/文件夹，再删本地索引，最后把更新后的 lib.db 上传到服务器。
     * 返回成功处理的条目数。
     */
    private suspend fun deleteWebDavMedia(root: String, nodeIds: List<Long>): Int {
        val cfg = WebDavUrls.config(root)
            ?: throw NyaPicException("WebDAV 配置缺失")
        var deleted = 0
        var refChanged = false
        for (nodeId in nodeIds) {
            val info = nodeInfo(root, nodeId) ?: continue
            if (info.kind == 3 || info.kind == 4) {
                // 引用只是“路牌”：只删索引，绝不能删它指向的远端文件
                val params = buildJsonObject {
                    put("root", root)
                    put("nodeId", nodeId)
                }
                runCatching { call("node.delete", params) }
                refChanged = true
                deleted += 1
                continue
            }
            val realPath = info.realPath
            val url = "${cfg.baseUrl}/${WebDavUrls.encodePath(realPath.trimStart('/'))}"
            WebDavClient.deleteFile(url, cfg.username, cfg.password)
            // 远端删除成功后再删本地索引；若节点已被父文件夹级联删除则忽略
            val params = buildJsonObject {
                put("root", root)
                put("nodeId", nodeId)
            }
            runCatching { call("node.delete", params) }
            deleted += 1
        }
        // 同步更新后的 lib.db / lib.xml 到服务器，保证远端副本与本地一致
        runCatching { uploadLibraryDb(root, cfg) }
        if (refChanged) dataRefreshTicks.value += 1
        return deleted
    }

    /** 把本地 lib.db / lib.xml 上传到 WebDAV 服务器。 */
    private suspend fun uploadLibraryDb(root: String, cfg: WebDavConfig) {
        val dbFile = java.io.File(root, "lib.db")
        val xmlFile = java.io.File(root, "lib.xml")
        val base = cfg.baseUrl.trimEnd('/')
        if (dbFile.exists()) {
            WebDavClient.uploadFile("$base/lib.db", cfg.username, cfg.password, dbFile)
        }
        if (xmlFile.exists()) {
            WebDavClient.uploadFile("$base/lib.xml", cfg.username, cfg.password, xmlFile)
        }
    }

    /** 复制一个引用根节点到目标文件夹：生成新引用、指向同一目标，不复制物理文件。 */
    private suspend fun duplicateReference(root: String, nodeId: Long, targetId: Long?): Long? {
        val params = buildJsonObject {
            put("root", root)
            put("nodeId", nodeId)
            if (targetId != null) put("targetId", targetId)
        }
        val newId = (call("ref.duplicate", params) as? JsonPrimitive)?.longOrNull
        if (newId != null) {
            // 新复制的引用需要重新扫描/远端索引，否则 WebDAV/本地目录引用副本没有子条目
            runCatching { rescanReference(root, newId) }.onFailure {
                remoteIndexError.value = it.message ?: "刷新新引用失败"
            }
        }
        return newId
    }

    /** 移动一个引用根节点（连同子树）到目标文件夹，仍保持为引用，不导入物理文件。 */
    private suspend fun moveReference(root: String, nodeId: Long, targetId: Long?) {
        val params = buildJsonObject {
            put("root", root)
            put("nodeId", nodeId)
            if (targetId != null) put("targetId", targetId)
        }
        call("ref.move", params)
    }

    /** 把媒体复制或剪切到目标文件夹（targetId 为空表示媒体库根目录），返回成功处理的条目数。 */
    suspend fun transferMedia(
        root: String,
        targetId: Long?,
        nodeIds: List<Long>,
        cut: Boolean,
    ): Int {
        // WebDAV 库的传输需要按条目来源（本地引用 vs 远端文件）分别处理，
        // 不能走纯本地 fs 操作的 file.transfer。
        val cfg = WebDavUrls.config(root)
        if (cfg != null) {
            return transferWebDav(root, targetId, nodeIds, cut, cfg)
        }
        return transferLocalLibrary(root, targetId, nodeIds, cut)
    }

    /**
     * 复制/剪切到不在当前库内的本地绝对路径（例如库外系统相册文件夹）。
     * WebDAV 库条目会按需流式下载，本地条目直接复制；剪切成功后删除源条目。
     */
    suspend fun transferMediaToPath(
        root: String,
        targetPath: String,
        nodeIds: List<Long>,
        cut: Boolean,
    ): Int {
        val cfg = WebDavUrls.config(root)
        val targetDir = java.io.File(targetPath)
        if (!targetDir.isDirectory && !targetDir.mkdirs()) {
            throw NyaPicException("无法创建目标文件夹")
        }
        var count = 0
        var firstError: Exception? = null
        var changed = false
        for (nodeId in nodeIds) {
            var units = 1
            try {
                val info = nodeInfo(root, nodeId) ?: continue
                if (info.isRefRoot) throw NyaPicException("引用不支持复制到系统相册")
                val realPath = info.realPath
                val isDir = info.kind == 1 || info.kind == 3
                if (isDir) {
                    units = runCatching { descendants(root, nodeId, SortSpec()).size }
                        .getOrDefault(1)
                        .coerceAtLeast(1)
                }
                val name = info.name.takeIf { it.isNotBlank() }
                    ?: realPath.trimEnd('/').substringAfterLast('/')
                val dest = java.io.File(targetDir, uniqueLocalName(targetDir, name))
                val isWebDavSource = WebDavUrls.isWebDav(realPath)
                val isRemoteRelative = cfg != null && !realPath.startsWith("/") && !isWebDavSource
                if (isWebDavSource || isRemoteRelative) {
                    val normalized = WebDavUrls.normalizeUrlEncoding(
                        WebDavUrls.withAuth(realPath, root),
                    )
                    val (clean, user, password) = WebDavUrls.parseCredentials(normalized)
                    val srcClean = clean.trimEnd('/')
                    try {
                        if (isDir) {
                            downloadRemoteDir(srcClean, user, password, dest)
                        } else {
                            WebDavClient.downloadFile(srcClean, user, password, dest)
                        }
                    } catch (failure: Exception) {
                        deleteRecursively(dest)
                        throw failure
                    }
                } else {
                    val srcFile = if (realPath.startsWith("/")) {
                        java.io.File(realPath)
                    } else {
                        java.io.File(root, realPath)
                    }
                    if (!srcFile.exists()) throw NyaPicException("源文件不存在")
                    try {
                        copyLocalEntry(srcFile, dest)
                    } catch (failure: Exception) {
                        deleteRecursively(dest)
                        throw failure
                    }
                }
                if (cut) {
                    runCatching { deleteMediaBatch(root, listOf(nodeId)) }
                }
                changed = true
                count += 1
                stepTransferProgress(units)
            } catch (failure: Exception) {
                if (firstError == null) firstError = failure
            }
        }
        if (changed) {
            if (cfg == null) {
                val base = root.trimEnd('/')
                val targetAbs = targetDir.absolutePath
                if (targetAbs == base || targetAbs.startsWith("$base/")) {
                    runCatching { scan(root, false) }
                }
            }
            dataRefreshTicks.value += 1
        }
        if (count == 0 && firstError != null) throw firstError!!
        if (firstError != null) {
            remoteIndexError.value = "${nodeIds.size - count} 项未完成：${firstError.message}"
        }
        return count
    }

    /** 按最近访问时间清理缩略图缓存，使其总大小不超过 [limitBytes]。 */
    suspend fun trimThumbnailCache(root: String, limitBytes: Long) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (limitBytes <= 0 || root.isBlank()) return@withContext
        val dir = java.io.File(root, ".nyapic_thumbs")
        if (!dir.isDirectory) return@withContext
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return@withContext
        var total = files.sumOf { it.length() }
        if (total <= limitBytes) return@withContext
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= limitBytes) break
            val len = file.length()
            if (file.delete()) total -= len
        }
    }

    /**
     * 把网络图片下载并复制到指定目标文件夹（库内节点、WebDAV 远端或库外绝对路径）。
     * 返回实际保存的文件名。
     */
    suspend fun importInternetImage(
        root: String,
        targetId: Long?,
        targetFolderPath: String?,
        media: InternetMedia,
        sequence: Int? = null,
    ): String {
        val cfg = WebDavUrls.config(root)
        val targetInfo = if (targetId != null) {
            nodeInfo(root, targetId) ?: throw NyaPicException("目标文件夹不存在")
        } else {
            null
        }
        if (targetInfo != null && targetInfo.kind != 1 && targetInfo.kind != 3) {
            throw NyaPicException("只能粘贴到文件夹")
        }
        val rawBaseName = if (media.isVideo) {
            InternetDownload.suggestedVideoFileName(
                media.title,
                media.videoUrl ?: media.downloadUrl ?: media.pageUrl,
            )
        } else {
            InternetDownload.suggestedFileName(media.title, media.imageUrl)
        }
        val baseName = if (sequence != null) {
            val dot = rawBaseName.lastIndexOf('.')
            if (dot > 0) {
                "${rawBaseName.substring(0, dot)}_$sequence${rawBaseName.substring(dot)}"
            } else {
                "${rawBaseName}_$sequence"
            }
        } else {
            rawBaseName
        }
        val remoteRefTarget = targetInfo != null && WebDavUrls.isWebDav(targetInfo.realPath)
        val webDavLibraryRemote = cfg != null && !remoteRefTarget &&
            (targetInfo == null || !targetInfo.realPath.startsWith("/"))
        if (remoteRefTarget || webDavLibraryRemote) {
            val destFolderUrl: String
            val username: String
            val password: String
            if (remoteRefTarget) {
                val normalized = WebDavUrls.normalizeUrlEncoding(
                    WebDavUrls.withAuth(targetInfo!!.realPath, root),
                )
                val (clean, user, pass) = WebDavUrls.parseCredentials(normalized)
                destFolderUrl = clean.trimEnd('/')
                username = user
                password = pass
            } else {
                val conf = cfg!!
                val base = conf.baseUrl.trimEnd('/')
                val targetRel = targetInfo?.realPath?.trimEnd('/').orEmpty()
                destFolderUrl = if (targetRel.isBlank()) {
                    base
                } else {
                    "$base/${WebDavUrls.encodePath(targetRel.trimStart('/'))}"
                }
                username = conf.username
                password = conf.password
            }
            val destName = uniqueRemoteName(destFolderUrl, baseName, username, password)
            val temp = java.io.File(root, ".nyapic_internet_${System.currentTimeMillis()}.tmp")
            try {
                InternetDownload.downloadBest(media, temp, pluginManager)
                WebDavClient.uploadFile(
                    "$destFolderUrl/${WebDavUrls.encodePath(destName)}",
                    username,
                    password,
                    temp,
                )
            } finally {
                temp.delete()
            }
            if (webDavLibraryRemote) {
                scan(root, false)
            } else {
                val targetRefRoot = targetInfo?.refRootId
                    ?: targetInfo?.takeIf { it.isRefRoot }?.nodeId
                if (targetRefRoot != null) runCatching { refreshRemoteRef(root, targetRefRoot) }
                if (cfg != null) runCatching { uploadLibraryDb(root, cfg) }
                dataRefreshTicks.value += 1
            }
            return destName
        }

        val targetDir = when {
            targetFolderPath != null -> java.io.File(targetFolderPath)
            targetInfo == null -> java.io.File(root)
            targetInfo.realPath.startsWith("/") -> java.io.File(targetInfo.realPath)
            else -> java.io.File(root, targetInfo.realPath)
        }
        if (!targetDir.isDirectory && !targetDir.mkdirs()) {
            throw NyaPicException("无法创建目标文件夹")
        }
        val destName = uniqueLocalName(targetDir, baseName)
        val dest = java.io.File(targetDir, destName)
        try {
            InternetDownload.downloadBest(media, dest, pluginManager)
        } catch (failure: Exception) {
            dest.delete()
            throw failure
        }
        val targetRefRoot = targetInfo?.refRootId
            ?: targetInfo?.takeIf { it.isRefRoot }?.nodeId
        when {
            targetFolderPath != null -> runCatching { scanSystemAlbums(root, false) }
            targetRefRoot != null -> runCatching { rescanReference(root, targetRefRoot) }
            cfg == null -> runCatching { scan(root, false) }
            else -> runCatching { uploadLibraryDb(root, cfg) }
        }
        dataRefreshTicks.value += 1
        return destName
    }

    /**
     * 本地库的复制/剪切：纯本地条目仍走 Rust `file.transfer`；
     * 只要来源或目标涉及 WebDAV 引用（http(s) 路径），由 Kotlin 侧完成远端下载/上传/COPY/MOVE，
     * 再刷新引用索引与本地扫描。
     */
    private suspend fun transferLocalLibrary(
        root: String,
        targetId: Long?,
        nodeIds: List<Long>,
        cut: Boolean,
    ): Int {
        val targetInfo = if (targetId != null) nodeInfo(root, targetId) else null
        if (targetId != null && targetInfo == null) {
            throw NyaPicException("目标文件夹不存在")
        }
        if (targetInfo != null && WebDavUrls.isWebDav(targetInfo.realPath)) {
            return transferToRemoteFolder(root, targetInfo, targetId, nodeIds, cut, null)
        }
        val localIds = mutableListOf<Long>()
        val remoteIds = mutableListOf<Long>()
        val refRootIds = mutableListOf<Long>()
        for (id in nodeIds) {
            val info = nodeInfo(root, id) ?: continue
            when {
                // 引用根只复制/移动引用本身，不复制其指向的物理目录
                info.isRefRoot -> refRootIds += id
                WebDavUrls.isWebDav(info.realPath) -> remoteIds += id
                else -> localIds += id
            }
        }
        if (remoteIds.isEmpty() && refRootIds.isEmpty()) {
            val params = buildJsonObject {
                put("root", root)
                if (targetId != null) put("targetId", targetId)
                put("nodeIds", idArray(nodeIds))
                put("cut", cut)
            }
            return decode("file.transfer", params)
        }
        var count = 0
        var firstError: Exception? = null
        var refChanged = false
        for (nodeId in refRootIds) {
            try {
                if (cut) {
                    moveReference(root, nodeId, targetId)
                } else {
                    duplicateReference(root, nodeId, targetId)
                        ?: throw NyaPicException("复制引用失败")
                }
                refChanged = true
                count += 1
                stepTransferProgress(1)
            } catch (failure: Exception) {
                if (firstError == null) firstError = failure
            }
        }
        if (localIds.isNotEmpty()) {
            try {
                val params = buildJsonObject {
                    put("root", root)
                    if (targetId != null) put("targetId", targetId)
                    put("nodeIds", idArray(localIds))
                    put("cut", cut)
                }
                count += decode<Int>("file.transfer", params)
            } catch (failure: Exception) {
                firstError = failure
            }
        }
        val targetDir = when {
            targetInfo == null -> java.io.File(root)
            targetInfo.realPath.startsWith("/") -> java.io.File(targetInfo.realPath)
            else -> java.io.File(root, targetInfo.realPath)
        }
        if (!targetDir.isDirectory) targetDir.mkdirs()
        val refreshRoots = mutableSetOf<Long>()
        var localChanged = false
        for (nodeId in remoteIds) {
            var units = 1
            try {
                if (!targetDir.isDirectory) throw NyaPicException("无法创建目标文件夹")
                val info = nodeInfo(root, nodeId) ?: continue
                val isDir = info.kind == 1 || info.kind == 3
                if (isDir) {
                    units = runCatching { descendants(root, nodeId, SortSpec()).size }
                        .getOrDefault(1)
                        .coerceAtLeast(1)
                }
                val normalized = WebDavUrls.normalizeUrlEncoding(
                    WebDavUrls.withAuth(info.realPath, root),
                )
                val (clean, srcUser, srcPass) = WebDavUrls.parseCredentials(normalized)
                val srcClean = clean.trimEnd('/')
                val name = info.name.takeIf { it.isNotBlank() }
                    ?: info.realPath.trimEnd('/').substringAfterLast('/')
                val destName = uniqueLocalName(targetDir, name)
                val dest = java.io.File(targetDir, destName)
                try {
                    if (isDir) {
                        downloadRemoteDir(srcClean, srcUser, srcPass, dest)
                    } else {
                        WebDavClient.downloadFile(srcClean, srcUser, srcPass, dest)
                    }
                } catch (failure: Exception) {
                    deleteRecursively(dest)
                    throw failure
                }
                if (cut) {
                    deleteRemoteEntry(srcClean, isDir, srcUser, srcPass)
                    info.refRootId?.let { refreshRoots.add(it) }
                }
                count += 1
                localChanged = true
                stepTransferProgress(units)
            } catch (failure: Exception) {
                if (firstError == null) firstError = failure
            }
        }
        for (refRoot in refreshRoots) {
            runCatching { refreshRemoteRef(root, refRoot) }
        }
        if (localChanged) {
            runCatching { scan(root, false) }.onFailure {
                if (firstError == null) firstError = it as? Exception ?: Exception(it)
            }
        }
        if (localChanged || refChanged || refreshRoots.isNotEmpty()) dataRefreshTicks.value += 1
        if (count == 0 && firstError != null) throw firstError!!
        if (firstError != null) {
            remoteIndexError.value = "${nodeIds.size - count} 项未完成：${firstError.message}"
        }
        return count
    }

    /**
     * 复制/剪切到 WebDAV 引用内的目标文件夹（目标 real_path 为 http(s) URL）。
     * 支持来源为远端引用条目、本地文件/文件夹或 WebDAV 库内条目；引用根仍只移动/复制引用本身。
     */
    private suspend fun transferToRemoteFolder(
        root: String,
        targetInfo: NodeInfo,
        targetId: Long?,
        nodeIds: List<Long>,
        cut: Boolean,
        cfg: WebDavConfig?,
    ): Int {
        if (targetInfo.kind != 1 && targetInfo.kind != 3) {
            throw NyaPicException("只能粘贴到文件夹")
        }
        val targetUrl = WebDavUrls.normalizeUrlEncoding(
            WebDavUrls.withAuth(targetInfo.realPath, root),
        )
        val (targetClean, targetUser, targetPass) = WebDavUrls.parseCredentials(targetUrl)
        val destFolderUrl = targetClean.trimEnd('/')
        val targetRefRoot = targetInfo.refRootId ?: if (targetInfo.isRefRoot) targetInfo.nodeId else null
        var count = 0
        var firstError: Exception? = null
        var refChanged = false
        var physicalChanged = false
        var localSourceDeleted = false
        var librarySourceChanged = false
        val refreshRoots = mutableSetOf<Long>()
        for (nodeId in nodeIds) {
            var units = 1
            try {
                val info = nodeInfo(root, nodeId) ?: continue
                if (info.isRefRoot) {
                    // 引用根只处理引用本身，进度按 1 项计
                    if (cut) {
                        moveReference(root, nodeId, targetId)
                    } else {
                        duplicateReference(root, nodeId, targetId)
                            ?: throw NyaPicException("复制引用失败")
                    }
                    refChanged = true
                    count += 1
                    stepTransferProgress(units)
                    continue
                }
                val isDir = info.kind == 1 || info.kind == 3
                if (isDir) {
                    units = runCatching { descendants(root, nodeId, SortSpec()).size }
                        .getOrDefault(1)
                        .coerceAtLeast(1)
                }
                val realPath = info.realPath
                val isRemoteSource = WebDavUrls.isWebDav(realPath) ||
                    (cfg != null && !realPath.startsWith("/"))
                val name = info.name.takeIf { it.isNotBlank() }
                    ?: realPath.trimEnd('/').substringAfterLast('/')
                var srcClean = ""
                var srcUser = ""
                var srcPass = ""
                if (isRemoteSource) {
                    val normalized = WebDavUrls.normalizeUrlEncoding(
                        WebDavUrls.withAuth(realPath, root),
                    )
                    val (clean, user, pass) = WebDavUrls.parseCredentials(normalized)
                    srcClean = clean.trimEnd('/')
                    srcUser = user
                    srcPass = pass
                    if (cut && srcClean.substringBeforeLast('/', "") == destFolderUrl) {
                        continue
                    }
                    if (isDir && (destFolderUrl == srcClean || destFolderUrl.startsWith("$srcClean/"))) {
                        throw WebDavException(if (cut) "不能移动到自身内部" else "不能复制到自身内部")
                    }
                }
                val destName = uniqueRemoteName(destFolderUrl, name, targetUser, targetPass)
                val destUrl = "$destFolderUrl/${WebDavUrls.encodePath(destName)}"
                if (isRemoteSource) {
                    remoteTransfer(
                        srcClean,
                        destUrl,
                        destFolderUrl,
                        isDir,
                        cut,
                        srcUser,
                        srcPass,
                        targetUser,
                        targetPass,
                        destFolderUrl,
                    )
                    physicalChanged = true
                    if (cut) {
                        val sourceRefRoot = info.refRootId
                        if (sourceRefRoot != null) {
                            refreshRoots.add(sourceRefRoot)
                        } else if (cfg != null) {
                            librarySourceChanged = true
                        }
                    }
                } else {
                    val srcFile = if (realPath.startsWith("/")) {
                        java.io.File(realPath)
                    } else {
                        java.io.File(root, realPath)
                    }
                    if (!srcFile.exists()) throw WebDavException("源文件不存在：$name")
                    uploadLocalToRemote(srcFile, isDir, destFolderUrl, destName, targetUser, targetPass)
                    physicalChanged = true
                    if (cut) {
                        deleteRecursively(srcFile)
                        localSourceDeleted = true
                        if (cfg != null) librarySourceChanged = true
                    }
                }
                count += 1
                stepTransferProgress(units)
            } catch (failure: Exception) {
                if (firstError == null) firstError = failure
            }
        }
        if (physicalChanged && targetRefRoot != null) refreshRoots.add(targetRefRoot)
        for (refRoot in refreshRoots) {
            runCatching { refreshRemoteRef(root, refRoot) }
        }
        if (cfg != null) {
            if (refChanged || physicalChanged || localSourceDeleted) {
                runCatching { uploadLibraryDb(root, cfg) }
            }
            if (librarySourceChanged) {
                runCatching { scan(root, false) }.onFailure {
                    if (firstError == null) firstError = it as? Exception ?: Exception(it)
                }
            }
            if (refChanged || physicalChanged || localSourceDeleted) {
                dataRefreshTicks.value += 1
            }
        } else {
            if (localSourceDeleted) {
                runCatching { scan(root, false) }.onFailure {
                    if (firstError == null) firstError = it as? Exception ?: Exception(it)
                }
            }
            if (refChanged || physicalChanged || localSourceDeleted) {
                dataRefreshTicks.value += 1
            }
        }
        if (count == 0 && firstError != null) throw firstError!!
        if (firstError != null) {
            remoteIndexError.value = "${nodeIds.size - count} 项未完成：${firstError.message}"
        }
        return count
    }

    /**
     * WebDAV 库的复制/剪切：逐个判断条目是引用还是远端文件。
     * 引用根复制/移动的是引用本身（DB 操作，不触碰物理文件）；其余条目走 PUT/COPY/MOVE。
     * 完成后按需要重新索引并同步 lib.db 到服务器。
     */
    private suspend fun transferWebDav(
        root: String,
        targetId: Long?,
        nodeIds: List<Long>,
        cut: Boolean,
        cfg: WebDavConfig,
    ): Int {
        // 目标若是 WebDAV 引用内（URL）或本地目录引用（本地绝对路径），需走对应的目标分支
        if (targetId != null) {
            val targetInfo = nodeInfo(root, targetId)
            if (targetInfo != null) {
                if (WebDavUrls.isWebDav(targetInfo.realPath)) {
                    return transferToRemoteFolder(root, targetInfo, targetId, nodeIds, cut, cfg)
                }
                if (targetInfo.realPath.startsWith("/")) {
                    return transferWebDavToLocalFolder(root, targetInfo, targetId, nodeIds, cut, cfg)
                }
            }
        }
        val base = cfg.baseUrl.trimEnd('/')
        // 目标文件夹的相对路径（WebDAV 文件夹的 real_path 就是相对路径）
        val targetRel = if (targetId != null) {
            nodeRealPath(root, targetId)?.first?.trimEnd('/') ?: ""
        } else {
            ""
        }
        var count = 0
        var firstError: Exception? = null
        var refChanged = false // 引用发生了复制/移动，需要回写 lib.db
        var physicalChanged = false // 发生了物理文件复制/移动，需要重新索引
        for (nodeId in nodeIds) {
            // WebDAV 传输没有原生进度上报，这里按条目补上，
            // 否则进度条会一直停在 0，用户会以为卡住而取消，只能复制出第一个文件
            var units = 1
            try {
                val info = nodeInfo(root, nodeId) ?: continue
                // 引用根：复制/移动的是引用本身，进度按 1 项计
                if (info.isRefRoot) {
                    if (cut) {
                        moveReference(root, nodeId, targetId)
                    } else {
                        duplicateReference(root, nodeId, targetId)
                            ?: throw NyaPicException("复制引用失败")
                    }
                    refChanged = true
                    count += 1
                    stepTransferProgress(1)
                    continue
                }
                val realPath = info.realPath
                val isLocal = realPath.startsWith("/")
                val isWebDavPath = WebDavUrls.isWebDav(realPath)
                val isDir = info.kind == 1 || info.kind == 3 // RealFolder 或 RefFolder
                if (isDir) {
                    units = runCatching { descendants(root, nodeId, SortSpec()).size }
                        .getOrDefault(1)
                        .coerceAtLeast(1)
                }
                // 引用条目使用引用名作为目标名称
                val name = info.name.takeIf { it.isNotBlank() }
                    ?: realPath.substringAfterLast('/')
                // 与本地库保持一致：剪切到其当前所在目录属于无操作
                val sourceParent = realPath.trimEnd('/').substringBeforeLast('/', "")
                if (cut && !isLocal && !isWebDavPath && sourceParent == targetRel) {
                    continue
                }
                // 与本地库保持一致：不允许把文件夹移动到自身或自身的子目录内
                if (!isLocal && !isWebDavPath && isDir &&
                    (targetRel == realPath || targetRel.startsWith("$realPath/"))
                ) {
                    throw WebDavException("不能移动到自身内部")
                }
                // 与本地库保持一致：目标已存在时生成"名称 (1).扩展名"而不是覆盖或报错
                val destRel = uniqueDestRel(base, targetRel, name, cfg)
                // DB 中存的是解码后的原始路径，拼进请求 URL / Destination 头前必须逐段编码
                val destUrl = "$base/${WebDavUrls.encodePath(destRel.trimStart('/'))}"

                if (isLocal) {
                    // 本地引用：把本地文件/文件夹上传到目标 WebDAV 路径
                    val srcFile = java.io.File(realPath)
                    if (isDir) {
                        // 目标目录要先建出来，否则逐个 PUT 会因父目录缺失而失败
                        WebDavClient.makeCollection(destUrl, cfg.username, cfg.password)
                        uploadDir(srcFile, destUrl.trimEnd('/'), cfg)
                    } else {
                        WebDavClient.uploadFile(destUrl, cfg.username, cfg.password, srcFile)
                    }
                    if (cut) {
                        // 与本地库一致：剪切引用只移除引用节点，源文件保留在原处
                        val delParams = buildJsonObject {
                            put("root", root)
                            put("nodeId", nodeId)
                        }
                        runCatching { call("node.delete", delParams) }
                    }
                } else if (isWebDavPath) {
                    // 直接指向网络位置的引用：以其自带凭证在远端 COPY/MOVE
                    val normalized = WebDavUrls.normalizeUrlEncoding(
                        WebDavUrls.withAuth(realPath, root),
                    )
                    val (srcUrl, user, pass) = WebDavUrls.parseCredentials(normalized)
                    remoteTransfer(
                        srcUrl,
                        destUrl,
                        base,
                        isDir,
                        cut,
                        user,
                        pass,
                        cfg.username,
                        cfg.password,
                        base,
                    )
                } else {
                    // 远端文件/文件夹：同服务器内 COPY 或 MOVE
                    val srcUrl = "$base/${WebDavUrls.encodePath(realPath.trimStart('/'))}"
                    remoteTransfer(srcUrl, destUrl, base, isDir, cut, cfg.username, cfg.password)
                }
                count += 1
                physicalChanged = true
                // 只上报成功的条目，进度数才和"已复制 N 项"一致
                stepTransferProgress(units)
            } catch (failure: Exception) {
                // 单个条目失败不应中断整批：与本地库"能复制多少算多少"的体验保持一致
                if (firstError == null) firstError = failure
            }
        }
        // 引用的增删改只发生在本地缓存 DB 里：必须先上传到服务器，
        // 否则 scanWebDav 会先下载服务器旧 DB 把这些改动覆盖掉。
        if (refChanged) {
            runCatching { uploadLibraryDb(root, cfg) }
            dataRefreshTicks.value += 1
        }
        if (physicalChanged) {
            // 下载服务器 DB（已含上面上传的引用）、列远端目录登记新文件、再上传
            scan(root, false)
        }
        if (count == 0 && firstError != null) throw firstError!!
        if (firstError != null) {
            // 部分成功：把首个失败原因暴露出来，避免"只复制了一个却没有任何提示"
            remoteIndexError.value =
                "${nodeIds.size - count} 项未完成：${firstError.message}"
        }
        return count
    }

    /**
     * WebDAV 库内条目复制/剪切到本地目录引用：远端条目先下载到目标本地目录，
     * 完成后重扫目标引用并回写 lib.db；剪切成功后再删除源条目。
     */
    private suspend fun transferWebDavToLocalFolder(
        root: String,
        targetInfo: NodeInfo,
        targetId: Long,
        nodeIds: List<Long>,
        cut: Boolean,
        cfg: WebDavConfig,
    ): Int {
        if (targetInfo.kind != 1 && targetInfo.kind != 3) {
            throw NyaPicException("只能粘贴到文件夹")
        }
        val targetDir = java.io.File(targetInfo.realPath)
        if (!targetDir.isDirectory && !targetDir.mkdirs()) {
            throw NyaPicException("无法创建目标文件夹")
        }
        val targetRefRoot = targetInfo.refRootId
            ?: if (targetInfo.isRefRoot) targetInfo.nodeId else null
        var count = 0
        var firstError: Exception? = null
        var refChanged = false
        var physicalChanged = false
        for (nodeId in nodeIds) {
            var units = 1
            try {
                val info = nodeInfo(root, nodeId) ?: continue
                if (info.isRefRoot) {
                    if (cut) {
                        moveReference(root, nodeId, targetId)
                    } else {
                        duplicateReference(root, nodeId, targetId)
                            ?: throw NyaPicException("复制引用失败")
                    }
                    refChanged = true
                    count += 1
                    stepTransferProgress(1)
                    continue
                }
                val realPath = info.realPath
                val isDir = info.kind == 1 || info.kind == 3
                if (isDir) {
                    units = runCatching { descendants(root, nodeId, SortSpec()).size }
                        .getOrDefault(1)
                        .coerceAtLeast(1)
                }
                val name = info.name.takeIf { it.isNotBlank() }
                    ?: realPath.trimEnd('/').substringAfterLast('/')
                val destName = uniqueLocalName(targetDir, name)
                val dest = java.io.File(targetDir, destName)
                if (realPath.startsWith("/")) {
                    // 来源本身是本地引用条目：直接复制本地内容
                    val srcFile = java.io.File(realPath)
                    if (!srcFile.exists()) throw NyaPicException("源文件不存在")
                    try {
                        copyLocalEntry(srcFile, dest)
                    } catch (failure: Exception) {
                        deleteRecursively(dest)
                        throw failure
                    }
                    if (cut) {
                        runCatching { deleteMediaBatch(root, listOf(nodeId)) }
                        info.refRootId?.let { runCatching { rescanReference(root, it) } }
                    } else {
                        physicalChanged = true
                    }
                } else {
                    // 来源是 WebDAV 库远端条目或 WebDAV 引用内条目：流式下载到本地目标
                    val normalized = WebDavUrls.normalizeUrlEncoding(
                        WebDavUrls.withAuth(realPath, root),
                    )
                    val (clean, srcUser, srcPass) = WebDavUrls.parseCredentials(normalized)
                    val srcClean = clean.trimEnd('/')
                    try {
                        if (isDir) {
                            downloadRemoteDir(srcClean, srcUser, srcPass, dest)
                        } else {
                            WebDavClient.downloadFile(srcClean, srcUser, srcPass, dest)
                        }
                    } catch (failure: Exception) {
                        deleteRecursively(dest)
                        throw failure
                    }
                    if (cut) {
                        runCatching { deleteMediaBatch(root, listOf(nodeId)) }
                    }
                    physicalChanged = true
                }
                count += 1
                stepTransferProgress(units)
            } catch (failure: Exception) {
                if (firstError == null) firstError = failure
            }
        }
        if (physicalChanged || refChanged) {
            if (targetRefRoot != null) {
                runCatching { rescanReference(root, targetRefRoot) }.onFailure {
                    if (firstError == null) firstError = it as? Exception ?: Exception(it)
                }
            } else {
                runCatching { uploadLibraryDb(root, cfg) }
            }
            dataRefreshTicks.value += 1
        }
        if (count == 0 && firstError != null) throw firstError!!
        if (firstError != null) {
            remoteIndexError.value = "${nodeIds.size - count} 项未完成：${firstError.message}"
        }
        return count
    }

    /** 复制本地文件或文件夹到目标位置（用于 WebDAV 库内本地引用之间的复制）。 */
    private fun copyLocalEntry(src: java.io.File, dest: java.io.File) {
        if (src.isDirectory) {
            dest.mkdirs()
            src.listFiles()?.forEach { child ->
                copyLocalEntry(child, java.io.File(dest, child.name))
            }
        } else {
            dest.parentFile?.mkdirs()
            src.inputStream().use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }

    /** 上报非原生（WebDAV）传输进度，供进度抽屉读取。 */
    suspend fun stepTransferProgress(count: Int = 1) {
        runCatching {
            call(
                "file.transferStep",
                buildJsonObject { put("count", count.coerceAtLeast(1)) },
            )
        }
    }

    /**
     * 优先使用服务端 COPY/MOVE；若服务端不支持该方法或拒绝执行，
     * 退化为 GET+PUT 的流式传输，保证任意 WebDAV 实现都能完成复制/剪切。
     */
    private suspend fun remoteTransfer(
        srcUrl: String,
        destUrl: String,
        rootUrl: String,
        isDir: Boolean,
        move: Boolean,
        username: String,
        password: String,
        destUsername: String = username,
        destPassword: String = password,
        destRootUrl: String = rootUrl,
    ) {
        val sameOrigin = sameWebDavOrigin(srcUrl, destUrl)
        val primary = if (sameOrigin) {
            runCatching {
                if (move) {
                    WebDavClient.moveRemote(srcUrl, destUrl, username, password)
                } else {
                    WebDavClient.copyRemote(srcUrl, destUrl, username, password)
                }
            }
        } else {
            null
        }
        if (primary == null) {
            // 跨服务器无法使用服务端 COPY/MOVE，直接用流式转发
            try {
                WebDavClient.copyByStream(
                    srcUrl,
                    destUrl,
                    destRootUrl,
                    isDir,
                    username,
                    password,
                    destUsername,
                    destPassword,
                )
                if (move) deleteRemoteEntry(srcUrl, isDir, username, password)
            } catch (fallback: Exception) {
                throw WebDavException("流式传输失败：${fallback.message}")
            }
            return
        }
        val failure = primary.exceptionOrNull() ?: return
        val message = failure.message.orEmpty()
        // 源与目标凭证一致时的鉴权/连接问题兜底也没有意义，直接抛出原始错误
        if (message.contains("无法连接")) throw failure
        if (message.contains("（401）") && username == destUsername && password == destPassword) {
            throw failure
        }
        try {
            WebDavClient.copyByStream(
                srcUrl,
                destUrl,
                destRootUrl,
                isDir,
                username,
                password,
                destUsername,
                destPassword,
            )
            if (move) deleteRemoteEntry(srcUrl, isDir, username, password)
        } catch (fallback: Exception) {
            throw WebDavException(
                "${failure.message ?: "传输失败"}；改用流式传输也失败：${fallback.message}"
            )
        }
    }

    /** 判断两个 WebDAV URL 是否同源（协议 + 主机 + 端口一致）。 */
    private fun sameWebDavOrigin(left: String, right: String): Boolean = runCatching {
        val a = java.net.URL(left)
        val b = java.net.URL(right)
        val portA = if (a.port != -1) a.port else a.defaultPort
        val portB = if (b.port != -1) b.port else b.defaultPort
        a.protocol.equals(b.protocol, ignoreCase = true) &&
            a.host.equals(b.host, ignoreCase = true) &&
            portA == portB
    }.getOrDefault(false)

    /** 本地目标目录中生成不重名的名称，规则与原生侧一致（名称 (1).扩展名）。 */
    private fun uniqueLocalName(dir: java.io.File, name: String): String {
        if (!java.io.File(dir, name).exists()) return name
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        for (index in 1 until 1000) {
            val candidate = "$stem ($index)$extension"
            if (!java.io.File(dir, candidate).exists()) return candidate
        }
        throw WebDavException("目标目录中同名文件过多")
    }

    /** 远端目标目录中生成不重名的名称，规则与本地一致（名称 (1).扩展名）。 */
    private suspend fun uniqueRemoteName(
        folderUrl: String,
        name: String,
        username: String,
        password: String,
    ): String {
        fun urlOf(candidate: String) = "${folderUrl.trimEnd('/')}/${WebDavUrls.encodePath(candidate)}"
        if (!WebDavClient.exists(urlOf(name), username, password)) return name
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        for (index in 1 until 1000) {
            val candidate = "$stem ($index)$extension"
            if (!WebDavClient.exists(urlOf(candidate), username, password)) return candidate
        }
        throw WebDavException("目标目录中同名文件过多")
    }

    /** 递归下载远端文件或文件夹到本地目标位置。 */
    private suspend fun downloadRemoteDir(
        srcUrl: String,
        username: String,
        password: String,
        dest: java.io.File,
    ) {
        dest.mkdirs()
        val base = srcUrl.trimEnd('/')
        val children = WebDavClient.listFilesShallow("$base/", username, password)
        for (entry in children) {
            val rel = WebDavUrls.relativeDavPath(entry.href, "$base/") ?: continue
            if (rel.isEmpty() || rel.contains('/')) continue
            val childUrl = "$base/${WebDavUrls.encodePath(rel)}" +
                if (entry.isDir) "/" else ""
            val childDest = java.io.File(dest, rel)
            if (entry.isDir) {
                downloadRemoteDir(childUrl, username, password, childDest)
            } else {
                WebDavClient.downloadFile(childUrl, username, password, childDest)
            }
        }
    }

    /** 上传本地文件或文件夹到远端目标目录。 */
    private suspend fun uploadLocalToRemote(
        srcFile: java.io.File,
        isDir: Boolean,
        destFolderUrl: String,
        destName: String,
        username: String,
        password: String,
    ) {
        val destUrl = "${destFolderUrl.trimEnd('/')}/${WebDavUrls.encodePath(destName)}"
        if (!isDir) {
            WebDavClient.uploadFile(destUrl, username, password, srcFile)
            return
        }
        WebDavClient.makeCollection(destUrl, username, password)
        uploadLocalDirToRemote(srcFile, destUrl, username, password)
    }

    private suspend fun uploadLocalDirToRemote(
        dir: java.io.File,
        destUrl: String,
        username: String,
        password: String,
    ) {
        dir.listFiles()?.forEach { child ->
            val childUrl = "${destUrl.trimEnd('/')}/${WebDavUrls.encodePath(child.name)}"
            if (child.isDirectory) {
                WebDavClient.makeCollection(childUrl, username, password)
                uploadLocalDirToRemote(child, childUrl, username, password)
            } else {
                WebDavClient.uploadFile(childUrl, username, password, child)
            }
        }
    }

    /** 删除远端条目；目录 URL 以 "/" 结尾，兼容要求集合地址带斜杠的服务端。 */
    private suspend fun deleteRemoteEntry(
        srcUrl: String,
        isDir: Boolean,
        username: String,
        password: String,
    ) {
        val target = if (isDir) srcUrl.trimEnd('/') + "/" else srcUrl
        WebDavClient.deleteFile(target, username, password)
    }

    /** 与本地库一致：目标已存在时生成"名称 (1).扩展名"的唯一目标相对路径。 */
    private suspend fun uniqueDestRel(
        base: String,
        targetRel: String,
        name: String,
        cfg: WebDavConfig,
    ): String {
        fun relOf(candidate: String) =
            if (targetRel.isEmpty()) candidate else "$targetRel/$candidate"
        fun urlOf(rel: String) = "$base/${WebDavUrls.encodePath(rel.trimStart('/'))}"
        if (!WebDavClient.exists(urlOf(relOf(name)), cfg.username, cfg.password)) {
            return relOf(name)
        }
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        for (index in 1 until 1000) {
            val rel = relOf("$stem ($index)$extension")
            if (!WebDavClient.exists(urlOf(rel), cfg.username, cfg.password)) {
                return rel
            }
        }
        throw WebDavException("目标目录中同名文件过多")
    }

    /** 递归上传本地文件夹到 WebDAV 目标路径。 */
    private suspend fun uploadDir(dir: java.io.File, destUrl: String, cfg: WebDavConfig) {
        dir.listFiles()?.forEach { child ->
            val childUrl = "$destUrl/${WebDavUrls.encodePath(child.name)}"
            if (child.isDirectory) {
                WebDavClient.makeCollection(childUrl, cfg.username, cfg.password)
                uploadDir(child, childUrl, cfg)
            } else {
                WebDavClient.uploadFile(childUrl, cfg.username, cfg.password, child)
            }
        }
    }

    /** 传输进行中的原生进度：已完成的文件数与是否已被取消。 */
    suspend fun transferProgress(): Pair<Int, Boolean> {
        val data = call("file.transferProgress", buildJsonObject { }).jsonObject
        val done = data["done"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()?.toInt() ?: 0
        val cancelled = data["cancelled"]?.jsonPrimitive?.booleanOrNull == true
        return done to cancelled
    }

    /** 请求中断正在进行的传输；原生侧会在下一个文件开始前停止。 */
    suspend fun cancelTransfer() {
        call("file.cancelTransfer", buildJsonObject { })
    }

    /** 清空上一次传输残留的进度与取消状态，避免新一轮操作接续旧进度。 */
    suspend fun resetTransferProgress() {
        call("file.resetTransfer", buildJsonObject { })
    }

    suspend fun checkMissing(root: String, nodeId: Long): Boolean {
        val params = buildJsonObject {
            put("root", root)
            put("nodeId", nodeId)
        }
        return decode("node.checkMissing", params)
    }

    suspend fun thumbnail(root: String, path: String, size: Int = 200): ThumbResult {
        val params = buildJsonObject {
            put("root", root)
            put("path", path)
            put("size", size)
        }
        return decode("thumb.get", params)
    }
}
