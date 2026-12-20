package com.nyapic.core.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/** 支持索引的媒体文件扩展名（小写，不含点）。 */
val MEDIA_EXTENSIONS = setOf(
    "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif",
    "mp4", "mov", "mkv", "webm", "m4v", "3gp",
)

/** 远端 WebDAV 条目。 */
data class DavEntry(
    val href: String,
    val isDir: Boolean,
    val size: Long,
    val mtime: Long,
)

/** 写入 Rust 媒体库索引的 WebDAV 条目。 */
data class WebDavIndexEntry(
    val relativePath: String,
    val name: String,
    val realPath: String,
    val isDir: Boolean,
    val size: Long,
    val mtime: Long,
)

/** 引用来源。 */
sealed interface RefSource {
    /** 本地文件或文件夹（绝对路径）。 */
    data class Local(val path: String) : RefSource

    /** 库内条目：只记录相对路径，所有设备指向同一位置。 */
    data class Library(val nodeId: Long) : RefSource

    /** 网络位置：地址内嵌账号密码，[isDir] 由 PROPFIND 自动探测。 */
    data class WebDav(val url: String, val isDir: Boolean) : RefSource
}

/** 节点基础信息。 */
data class NodeInfo(
    val nodeId: Long,
    val realPath: String,
    val kind: Int,
    val name: String,
    val relativePath: String,
    val isRefRoot: Boolean = false,
    val refRootId: Long? = null,
)

/** WebDAV 库连接配置。 */
data class WebDavConfig(
    val baseUrl: String,
    val username: String,
    val password: String,
)

/**
 * 轻量 WebDAV 客户端：连接探测、递归列出远端文件、下载文件。
 * 使用系统自带 HttpURLConnection，无需额外依赖。
 */
object WebDavClient {

    /** PROPFIND 请求体：显式索取属性，避免部分服务端不返回 resourcetype 等信息。 */
    private const val PROPFIND_BODY =
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<d:propfind xmlns:d=\"DAV:\"><d:prop>" +
            "<d:resourcetype/><d:getcontentlength/><d:getlastmodified/>" +
            "</d:prop></d:propfind>"

    /**
     * 检测 [url] 是否可写：先 PROPFIND 确认可达与鉴权，再 PUT 一个临时文件验证写入，
     * 最后 DELETE 清理。全部成功返回 true；任何一步失败抛异常说明原因。
     */
    suspend fun checkWritable(url: String, username: String, password: String): Boolean =
        withContext(Dispatchers.IO) {
            val base = normalize(url)
            // 1) PROPFIND：验证可达与鉴权
            val prop = open(base, "PROPFIND", username, password)
            prop.setRequestProperty("Depth", "0")
            prop.connectTimeout = 8000
            prop.readTimeout = 8000
            val propCode = runCatching { prop.responseCode }.getOrElse {
                throw WebDavException("无法连接到服务器：${it.message}")
            }
            prop.disconnect()
            if (propCode == HttpURLConnection.HTTP_UNAUTHORIZED) {
                throw WebDavException("用户名或密码错误")
            }
            if (propCode !in 200..299 && propCode != HttpURLConnection.HTTP_MULT_CHOICE) {
                throw WebDavException("服务器返回错误（$propCode）")
            }

            // 2) PUT 临时文件：验证写入权限
            val tempName = ".nyapic_write_test_${System.currentTimeMillis()}"
            val tempUrl = "$base/$tempName"
            val put = open(tempUrl, "PUT", username, password)
            put.doOutput = true
            put.setRequestProperty("Content-Type", "application/octet-stream")
            put.connectTimeout = 8000
            put.readTimeout = 8000
            runCatching { put.outputStream.use { it.write(ByteArray(1)) } }
            val putCode = runCatching { put.responseCode }.getOrElse {
                throw WebDavException("无法写入目标路径：${it.message}")
            }
            put.disconnect()
            if (putCode !in 200..299) {
                throw WebDavException("目标路径不可写（$putCode）")
            }

            // 3) DELETE 清理临时文件
            val del = open(tempUrl, "DELETE", username, password)
            del.connectTimeout = 8000
            del.readTimeout = 8000
            runCatching { del.responseCode }
            del.disconnect()

            true
        }

    /**
     * 递归列出 [url] 下的所有条目（文件和文件夹），跳过根目录自身。
     * 先尝试 Depth: infinity；服务端不支持时退化为逐层 Depth: 1 递归。
     */
    suspend fun listFiles(url: String, username: String, password: String): List<DavEntry> =
        withContext(Dispatchers.IO) {
            val base = normalize(url)
            val root = "$base/"
            val first = runCatching { propfind(root, "infinity", username, password) }
            if (first.isSuccess) {
                val entries = first.getOrThrow()
                // 部分服务端会忽略 Depth: infinity，只返回第一层。若结果里没有任何嵌套条目，
                // 改用逐层递归补全，避免全量索引把"没列出来的深层文件"误判为已删除。
                if (entries.any { depthBelow(it.href, root) >= 2 }) {
                    return@withContext entries
                }
                val deep = runCatching { listFilesRecursive(root, username, password) }.getOrNull()
                return@withContext if (deep != null && deep.size > entries.size) deep else entries
            }
            // Depth: infinity 被拒绝（403/501/超时等）时逐层列出
            listFilesRecursive(root, username, password)
        }

    /** href 相对 [rootUrl] 的层级：直接子项为 1，更深为 2 及以上。 */
    private fun depthBelow(href: String, rootUrl: String): Int {
        val relative = WebDavUrls.relativeDavPath(href, rootUrl) ?: return 0
        return relative.split('/').count { it.isNotEmpty() }
    }

    /** 该目录下是否同时存在 lib.db 与 lib.xml，即是否为 NyaPic 媒体库根目录。 */
    suspend fun isLibraryRoot(url: String, username: String, password: String): Boolean =
        withContext(Dispatchers.IO) {
            val names = listFilesShallow(url, username, password).mapNotNull { entry ->
                val hrefPath = if (entry.href.startsWith("http")) {
                    runCatching { java.net.URL(entry.href).path }.getOrDefault(entry.href)
                } else {
                    entry.href
                }
                runCatching { java.net.URLDecoder.decode(hrefPath, "UTF-8") }
                    .getOrDefault(hrefPath)
                    .trimEnd('/')
                    .substringAfterLast('/')
            }
            "lib.db" in names && "lib.xml" in names
        }

    /** 轻量探测目标是否可访问（Depth: 0），用于创建文件引用前验证连接。 */
    suspend fun probe(url: String, username: String, password: String) =
        withContext(Dispatchers.IO) {
            propfind(normalize(url), "0", username, password)
        }

    /**
     * 仅列出 [url] 的**直接子项**（Depth: 1），跳过根目录自身。
     * 用于单目录增量刷新，不递归子文件夹。
     */
    suspend fun listFilesShallow(
        url: String,
        username: String,
        password: String,
    ): List<DavEntry> = withContext(Dispatchers.IO) {
        val base = normalize(url)
        val root = if (base.endsWith("/")) base else "$base/"
        propfind(root, "1", username, password)
    }

    /** 单次 PROPFIND（带请求体，部分服务端无请求体时不会返回任何属性）。 */
    private fun propfind(
        url: String,
        depth: String,
        username: String,
        password: String,
    ): List<DavEntry> {
        val conn = open(url, "PROPFIND", username, password)
        conn.setRequestProperty("Depth", depth)
        conn.setRequestProperty("Content-Type", "application/xml; charset=utf-8")
        conn.connectTimeout = 15000
        conn.readTimeout = 60000
        conn.doOutput = true
        runCatching {
            conn.outputStream.use { it.write(PROPFIND_BODY.toByteArray(Charsets.UTF_8)) }
        }
        val code = runCatching { conn.responseCode }.getOrElse {
            conn.disconnect()
            throw WebDavException("无法连接到服务器：${it.message}")
        }
        if (code == HttpURLConnection.HTTP_UNAUTHORIZED) {
            conn.disconnect()
            throw WebDavException("用户名或密码错误")
        }
        if (code !in 200..299 && code != HttpURLConnection.HTTP_MULT_CHOICE) {
            conn.disconnect()
            throw WebDavException("列出文件失败（$code）")
        }
        val stream = conn.inputStream
        return try {
            parseMultistatus(stream, url)
        } finally {
            runCatching { stream.close() }
            conn.disconnect()
        }
    }

    /** Depth: 1 逐层递归（广度优先），用于不支持 Depth: infinity 的服务端。 */
    private fun listFilesRecursive(
        rootUrl: String,
        username: String,
        password: String,
    ): List<DavEntry> {
        val queue = ArrayDeque<String>()
        val visited = mutableSetOf<String>()
        val result = mutableListOf<DavEntry>()
        queue.add("")
        var guard = 0
        while (queue.isNotEmpty() && guard < 4096 && result.size < 20000) {
            guard += 1
            val rel = queue.removeFirst()
            if (!visited.add(rel)) continue
            val dirUrl = if (rel.isEmpty()) rootUrl else "$rootUrl${WebDavUrls.encodePath(rel)}/"
            val batch = try {
                propfind(dirUrl, "1", username, password)
            } catch (_: Exception) {
                continue
            }
            for (entry in batch) {
                val childRel = WebDavUrls.relativeDavPath(entry.href, rootUrl) ?: continue
                if (childRel.isEmpty()) continue
                // 保留服务端原始 href，调用方统一用 WebDavUrls.relativeDavPath 解析相对路径
                result.add(entry)
                if (entry.isDir) queue.add(childRel)
            }
        }
        return result
    }

    private fun pathOf(url: String): String =
        runCatching { java.net.URL(url).path }.getOrDefault(url).trimEnd('/')


    /** 下载远端文件到本地 [dest]。 */
    suspend fun downloadFile(
        url: String,
        username: String,
        password: String,
        dest: File,
    ): Unit = withContext(Dispatchers.IO) {
        val conn = open(url, "GET", username, password)
        conn.connectTimeout = 15000
        conn.readTimeout = 60000
        val code = conn.responseCode
        if (code !in 200..299) {
            conn.disconnect()
            throw WebDavException("下载失败（$code）：$url")
        }
        dest.parentFile?.mkdirs()
        conn.inputStream.use { input ->
            FileOutputStream(dest).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
            }
        }
        conn.disconnect()
    }

    /** 上传本地文件到 WebDAV 远端 URL。 */
    suspend fun uploadFile(
        url: String,
        username: String,
        password: String,
        file: File,
    ): Unit = withContext(Dispatchers.IO) {
        val conn = open(url, "PUT", username, password)
        conn.connectTimeout = 15000
        conn.readTimeout = 120000
        conn.doOutput = true
        // 大文件（视频）必须流式传输，否则 HttpURLConnection 会把整个文件
        // 缓冲到内存中以计算 Content-Length，导致 OOM / 上传失败。
        conn.setFixedLengthStreamingMode(file.length())
        conn.setRequestProperty("Content-Type", "application/octet-stream")
        FileInputStream(file).use { input ->
            conn.outputStream.use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
            }
        }
        val code = conn.responseCode
        conn.disconnect()
        if (code !in 200..299) {
            throw WebDavException("上传失败（$code）：$url")
        }
    }

    /** 删除远端文件或文件夹（文件夹会连同内容一并删除）。 */
    suspend fun deleteFile(
        url: String,
        username: String,
        password: String,
    ): Unit = withContext(Dispatchers.IO) {
        val conn = open(url, "DELETE", username, password)
        conn.connectTimeout = 15000
        conn.readTimeout = 60000
        val code = conn.responseCode
        conn.disconnect()
        // 404 视为已删除，不报错
        if (code !in 200..299 && code != 404) {
            throw WebDavException("删除失败（$code）：$url")
        }
    }

    /** 判断目标路径是否已存在（PROPFIND Depth: 0）。 */
    suspend fun exists(url: String, username: String, password: String): Boolean =
        withContext(Dispatchers.IO) {
            val conn = open(url, "PROPFIND", username, password)
            conn.setRequestProperty("Depth", "0")
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            val code = runCatching { conn.responseCode }.getOrDefault(0)
            conn.disconnect()
            // 301/302 表示集合资源重定向到带 "/" 的地址，同样说明目标已存在
            code in 200..299 || code == 301 || code == 302
        }

    /** 同服务器内复制文件/文件夹（WebDAV COPY），overwrite=true 时覆盖目标。 */
    suspend fun copyRemote(
        sourceUrl: String,
        destUrl: String,
        username: String,
        password: String,
        overwrite: Boolean = false,
    ): Unit = withContext(Dispatchers.IO) {
        val conn = open(sourceUrl, "COPY", username, password)
        conn.connectTimeout = 15000
        conn.readTimeout = 120000
        conn.setRequestProperty("Destination", destUrl)
        conn.setRequestProperty("Overwrite", if (overwrite) "T" else "F")
        val code = conn.responseCode
        val detail = if (code in 200..299) "" else errorDetail(conn)
        conn.disconnect()
        if (code !in 200..299) {
            throw WebDavException("复制失败（$code）$detail：$sourceUrl -> $destUrl")
        }
    }

    /** 同服务器内移动文件/文件夹（WebDAV MOVE），overwrite=true 时覆盖目标。 */
    suspend fun moveRemote(
        sourceUrl: String,
        destUrl: String,
        username: String,
        password: String,
        overwrite: Boolean = false,
    ): Unit = withContext(Dispatchers.IO) {
        val conn = open(sourceUrl, "MOVE", username, password)
        conn.connectTimeout = 15000
        conn.readTimeout = 120000
        conn.setRequestProperty("Destination", destUrl)
        conn.setRequestProperty("Overwrite", if (overwrite) "T" else "F")
        val code = conn.responseCode
        val detail = if (code in 200..299) "" else errorDetail(conn)
        conn.disconnect()
        if (code !in 200..299) {
            throw WebDavException("移动失败（$code）$detail：$sourceUrl -> $destUrl")
        }
    }

    /** 读取错误响应体的一小段内容，便于定位服务端拒绝原因。 */
    private fun errorDetail(conn: HttpURLConnection): String {
        val text = runCatching {
            conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull().orEmpty().trim()
        return if (text.isEmpty()) "" else "（${text.take(160)}）"
    }

    /** 创建集合（文件夹）；已存在（405）视为成功。 */
    suspend fun makeCollection(
        url: String,
        username: String,
        password: String,
    ): Unit = withContext(Dispatchers.IO) {
        val conn = open(url.trimEnd('/') + "/", "MKCOL", username, password)
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        val code = runCatching { conn.responseCode }.getOrDefault(0)
        conn.disconnect()
        if (code !in 200..299 && code != 405) {
            throw WebDavException("创建目录失败（$code）：$url")
        }
    }

    /** [targetUrl] 相对 [rootUrl] 的各级祖先目录 URL（由浅到深，不含自身）。 */
    private fun ancestorUrls(targetUrl: String, rootUrl: String): List<String> {
        val root = runCatching { URL(rootUrl) }.getOrNull() ?: return emptyList()
        val rootPath = pathOf(rootUrl).trimEnd('/')
        val targetPath = pathOf(targetUrl)
        if (!targetPath.startsWith("$rootPath/")) return emptyList()
        val segments = targetPath.removePrefix("$rootPath/").split('/').dropLast(1)
        val authority = "${root.protocol}://${root.host}" +
            if (root.port != -1) ":${root.port}" else ""
        var accumulated = rootPath
        return segments.map { segment ->
            val decoded = runCatching {
                java.net.URLDecoder.decode(segment, "UTF-8")
            }.getOrDefault(segment)
            accumulated = "$accumulated/${WebDavUrls.encodePath(decoded)}"
            "$authority$accumulated"
        }
    }

    /** 逐级创建 [targetUrl] 的父目录，保证后续 PUT 不会因父目录缺失而失败。 */
    private suspend fun ensureParents(targetUrl: String, rootUrl: String, user: String, pass: String) {
        for (dir in ancestorUrls(targetUrl, rootUrl)) {
            runCatching { makeCollection(dir, user, pass) }
        }
    }

    /**
     * 服务端不支持 COPY/MOVE，或 COPY/MOVE 被拒绝时的兜底：直接流式转发。
     * 文件用 GET → PUT；文件夹先取子项再递归。目标父目录会自动补建。
     */
    suspend fun copyByStream(
        srcUrl: String,
        destUrl: String,
        rootUrl: String,
        isDir: Boolean,
        username: String,
        password: String,
        destUsername: String = username,
        destPassword: String = password,
    ): Unit = withContext(Dispatchers.IO) {
        if (isDir) {
            // 先列出子项再创建目标目录：若目标位于源目录内部，避免把新目录也列进来
            val children = listFilesShallow(srcUrl, username, password)
            ensureParents(destUrl, rootUrl, destUsername, destPassword)
            makeCollection(destUrl, destUsername, destPassword)
            for (entry in children) {
                val rel = WebDavUrls.relativeDavPath(entry.href, srcUrl) ?: continue
                if (rel.isEmpty() || rel.contains('/')) continue
                val suffix = if (entry.isDir) "/" else ""
                copyByStream(
                    "${srcUrl.trimEnd('/')}/${WebDavUrls.encodePath(rel)}$suffix",
                    "${destUrl.trimEnd('/')}/${WebDavUrls.encodePath(rel)}$suffix",
                    rootUrl,
                    entry.isDir,
                    username,
                    password,
                    destUsername,
                    destPassword,
                )
            }
        } else {
            ensureParents(destUrl, rootUrl, destUsername, destPassword)
            val src = open(srcUrl, "GET", username, password)
            src.connectTimeout = 15000
            src.readTimeout = 60000
            val srcCode = runCatching { src.responseCode }.getOrElse {
                src.disconnect()
                throw WebDavException("读取源文件失败：${it.message}")
            }
            if (srcCode !in 200..299) {
                src.disconnect()
                throw WebDavException("读取源文件失败（$srcCode）：$srcUrl")
            }
            val length = src.contentLengthLong
            val dst = open(destUrl, "PUT", destUsername, destPassword)
            dst.connectTimeout = 15000
            dst.readTimeout = 120000
            dst.doOutput = true
            dst.setRequestProperty("Content-Type", "application/octet-stream")
            // 长度未知（分块传输）时改用分块上传，避免把整个文件读进内存
            if (length > 0) {
                dst.setFixedLengthStreamingMode(length)
            } else {
                dst.setChunkedStreamingMode(64 * 1024)
            }
            try {
                src.inputStream.use { input ->
                    dst.outputStream.use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                    }
                }
            } finally {
                src.disconnect()
            }
            val dstCode = runCatching { dst.responseCode }.getOrElse {
                dst.disconnect()
                throw WebDavException("写入目标文件失败：${it.message}")
            }
            dst.disconnect()
            if (dstCode !in 200..299) {
                throw WebDavException("写入目标文件失败（$dstCode）：$destUrl")
            }
        }
    }

    private fun parseMultistatus(stream: java.io.InputStream, base: String): List<DavEntry> {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = true
        val parser = factory.newPullParser()
        parser.setInput(stream, null)
        val entries = mutableListOf<DavEntry>()
        var href: String? = null
        var isDir = false
        var size: Long = 0
        var mtime: Long = 0
        var inResponse = false
        var inProp = false
        var inResourceType = false
        var text: String? = null
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name
                    when (name) {
                        "response" -> {
                            inResponse = true
                            href = null
                            isDir = false
                            size = 0
                            mtime = 0
                        }
                        "prop" -> inProp = true
                        "resourcetype" -> if (inProp) inResourceType = true
                        "collection" -> if (inResourceType) isDir = true
                    }
                    text = null
                }
                XmlPullParser.TEXT -> {
                    text = parser.text
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name
                    when (name) {
                        "response" -> {
                            inResponse = false
                            val h = href
                            if (h != null &&
                                WebDavUrls.relativeDavPath(h, base) != null
                            ) {
                                entries.add(DavEntry(h, isDir, size, mtime))
                            }
                        }
                        "prop" -> inProp = false
                        "resourcetype" -> inResourceType = false
                        "href" -> if (inResponse) href = text?.trim()
                        "getcontentlength" -> if (inProp) size = text?.trim()?.toLongOrNull() ?: 0
                        "getlastmodified" -> if (inProp) mtime = parseHttpDate(text?.trim())
                    }
                }
            }
            eventType = parser.next()
        }
        return entries
    }

    private fun basePath(base: String): String {
        return try {
            URL(base).path.trimEnd('/')
        } catch (_: Exception) {
            ""
        }
    }

    private fun parseHttpDate(value: String?): Long {
        if (value.isNullOrEmpty()) return 0
        return runCatching {
            java.time.ZonedDateTime.parse(
                value,
                java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME,
            ).toInstant().toEpochMilli()
        }.getOrDefault(0L)
    }

    private fun normalize(url: String): String = url.trim().trimEnd('/')

    private fun open(url: String, method: String, username: String, password: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        // HttpURLConnection.setRequestMethod 只允许标准方法（GET/PUT/DELETE...），
        // WebDAV 的 PROPFIND 等方法会被拒绝，这里通过反射直接设置 method 字段绕过校验。
        setMethod(conn, method)
        conn.instanceFollowRedirects = true
        if (username.isNotEmpty() || password.isNotEmpty()) {
            val token = Base64.getEncoder()
                .encodeToString("$username:$password".toByteArray(Charsets.UTF_8))
            conn.setRequestProperty("Authorization", "Basic $token")
        }
        return conn
    }

    private fun setMethod(conn: HttpURLConnection, method: String) {
        try {
            conn.requestMethod = method
        } catch (_: java.net.ProtocolException) {
            val field = java.net.HttpURLConnection::class.java
                .getDeclaredField("method")
            field.isAccessible = true
            field.set(conn, method)
        }
    }
}

class WebDavException(message: String) : Exception(message)

/** WebDAV 路径与凭证辅助。 */
object WebDavUrls {

    /** 判断给定路径是否为 WebDAV 远端 URL（http/https）。 */
    fun isWebDav(path: String): Boolean {
        val lower = path.trim().lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    /**
     * 把相对路径逐段做 URL 编码（保留 "/" 分隔符）。
     * 数据库中的 real_path 是解码后的原始路径（可能含中文/空格），
     * 直接拼进请求 URL 或 Destination 头会导致请求非法，必须先编码。
     */
    fun encodePath(relPath: String): String =
        relPath.split('/').joinToString("/") { segment ->
            java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }

    /** 将 URL 路径逐段先解码再统一编码，修正由节点名称直接拼接产生的未编码路径。 */
    fun normalizeUrlEncoding(url: String): String {
        return try {
            val parsed = java.net.URL(url)
            val decodedPath = parsed.path.orEmpty().split('/').joinToString("/") { segment ->
                runCatching {
                    java.net.URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8")
                }.getOrDefault(segment)
            }
            val userInfo = parsed.userInfo?.let { "$it@" }.orEmpty()
            val port = if (parsed.port != -1) ":${parsed.port}" else ""
            val query = parsed.query?.let { "?$it" }.orEmpty()
            "${parsed.protocol}://$userInfo${parsed.host}$port${encodePath(decodedPath)}$query"
        } catch (_: Exception) {
            url
        }
    }

    /** 将 href 或 URL 统一为已解码、无尾部斜杠、以 / 开头的路径，用于可靠比较。 */
    fun normalizedPath(raw: String): String {
        val path = if (isWebDav(raw)) {
            runCatching { java.net.URL(raw).path }.getOrDefault(raw)
        } else {
            raw.trim()
        }
        val decoded = runCatching {
            java.net.URLDecoder.decode(path.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(path)
        val trimmed = decoded.trimEnd('/')
        return when {
            trimmed.isEmpty() -> "/"
            trimmed.startsWith("/") -> trimmed
            else -> "/$trimmed"
        }
    }

    /** [href] 相对根目录 [baseUrl] 的已解码相对路径；不在该根目录下或就是根目录自身时返回 null。 */
    fun relativeDavPath(href: String, baseUrl: String): String? {
        val base = normalizedPath(baseUrl)
        val target = normalizedPath(href)
        val prefix = if (base == "/") "/" else "$base/"
        if (target == base || !target.startsWith(prefix)) return null
        return target.removePrefix(prefix).trimStart('/').takeIf { it.isNotEmpty() }
    }

    /** 把账号密码编码进 URL 的 userinfo（Coil/ExoPlayer 会据此发送 Basic 鉴权）。 */
    fun withCredentials(url: String, username: String, password: String): String {
        if (username.isEmpty() && password.isEmpty()) return url
        return try {
            val parsed = java.net.URL(url)
            val userInfo = java.net.URLEncoder.encode(username, "UTF-8") + ":" +
                java.net.URLEncoder.encode(password, "UTF-8")
            val port = if (parsed.port != -1) ":${parsed.port}" else ""
            val query = parsed.query?.let { "?$it" }.orEmpty()
            // 路径必须重新编码：地址里的中文/空格等字符直接拼进请求行会被服务端拒绝
            "${parsed.protocol}://$userInfo@${parsed.host}$port${encodePath(parsed.path)}$query"
        } catch (_: Exception) {
            url
        }
    }

    /** 判断 [libraryRoot] 是否为 WebDAV 库（目录下存在 webdav.json）。 */
    fun isWebDavLibrary(libraryRoot: String): Boolean =
        java.io.File(libraryRoot, "webdav.json").exists()

    /**
     * 该条目是否需要走网络加载：
     * - 引用节点的 real_path 本身就是完整 http(s) 地址（本地库里的 WebDAV 引用）；
     * - 或条目属于 WebDAV 库（real_path 是相对路径，需要拼上库的 base URL）。
     */
    fun needsRemoteLoad(path: String, libraryRoot: String): Boolean =
        isWebDav(path) || (isWebDavLibrary(libraryRoot) && !path.startsWith("/"))

    /** 读取 WebDAV 库的连接配置，失败返回 null。 */
    fun config(libraryRoot: String): WebDavConfig? {
        val config = java.io.File(libraryRoot, "webdav.json").takeIf { it.exists() }
            ?: return null
        val json = runCatching { org.json.JSONObject(config.readText()) }.getOrNull()
            ?: return null
        val base = json.optString("url", "").trim().trimEnd('/')
        if (base.isEmpty()) return null
        return WebDavConfig(
            baseUrl = base,
            username = json.optString("username", ""),
            password = json.optString("password", ""),
        )
    }

    /**
     * 把 WebDAV 条目的相对路径转换为带 Basic 鉴权的完整 URL，供 Coil/ExoPlayer 流式加载。
     * 从库根目录的 webdav.json 读取 base URL、用户名、密码。
     * 若不是 WebDAV 库或解析失败，原样返回 [path]。
     */
    fun withAuth(path: String, libraryRoot: String): String {
        // 引用节点的 real_path 是本地绝对路径（如 /storage/...）或完整网络地址，
        // 直接返回，不要拼成 WebDAV URL。
        if (path.startsWith("/") && !path.startsWith("http")) return path
        if (isWebDav(path)) return path
        val config = java.io.File(libraryRoot, "webdav.json").takeIf { it.exists() }
            ?: return path
        val json = runCatching { org.json.JSONObject(config.readText()) }.getOrNull()
            ?: return path
        val base = json.optString("url", "").trim().trimEnd('/')
        if (base.isEmpty()) return path
        val user = json.optString("username", "")
        val pass = json.optString("password", "")
        // 把相对路径拼到 base URL 上；若 path 本身已是完整 URL 则直接用
        // 相对路径里可能含中文/空格，必须逐段编码，否则拼出的 URL 非法
        val fullUrl = if (isWebDav(path)) path else "$base/${encodePath(path.trimStart('/'))}"
        if (user.isEmpty() && pass.isEmpty()) return fullUrl
        return try {
            val url = java.net.URL(fullUrl)
            val userInfo = java.net.URLEncoder.encode(user, "UTF-8") + ":" +
                java.net.URLEncoder.encode(pass, "UTF-8")
            // 注意：不能用 java.net.URL(protocol, host, port, file) 构造，
            // 因为 host 中含 user:pass@ 时会被误判为 IPv6 地址而抛 MalformedURLException。
            val port = if (url.port != -1) ":${url.port}" else ""
            "${url.protocol}://$userInfo@${url.host}$port${url.file}"
        } catch (_: Exception) {
            fullUrl
        }
    }

    /**
     * 拆出 URL 中的账号密码，返回 (不含凭证的 URL, 用户名, 密码)。
     * 无凭证时用户名为空字符串。
     */
    fun parseCredentials(url: String): Triple<String, String, String> {
        return try {
            val parsed = java.net.URL(url)
            val userInfo = parsed.userInfo ?: return Triple(url, "", "")
            val decoded = java.net.URLDecoder.decode(userInfo, "UTF-8")
            val user = decoded.substringBefore(':')
            val pass = if (decoded.contains(':')) decoded.substringAfter(':') else ""
            val port = if (parsed.port != -1) ":${parsed.port}" else ""
            Triple("${parsed.protocol}://${parsed.host}$port${parsed.file}", user, pass)
        } catch (_: Exception) {
            Triple(url, "", "")
        }
    }

    /**
     * 从带 user:pass@ 的 URL 中剥离凭证，返回 (不含凭证的 URL, "Basic xxx" 头值或 null)。
     * ExoPlayer 等组件不会自动发送 URL 内嵌凭证，需手动设置 Authorization 头。
     */
    fun splitAuth(credentialedUrl: String): Pair<String, String?> {
        val (cleanUrl, user, pass) = parseCredentials(credentialedUrl)
        if (user.isEmpty() && pass.isEmpty()) return credentialedUrl to null
        val token = java.util.Base64.getEncoder()
            .encodeToString("$user:$pass".toByteArray(Charsets.UTF_8))
        return cleanUrl to "Basic $token"
    }
}
