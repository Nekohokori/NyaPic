package com.nyapic.core.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.nyapic.core.model.InternetMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.javascript.Context as RhinoContext
import org.mozilla.javascript.Function
import org.mozilla.javascript.JavaScriptException
import org.mozilla.javascript.NativeJSON
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Undefined
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/** 一个已安装的驱动插件（来自 data/files/plugins 下的单文件 JS）。 */
data class DriverPluginInfo(
    val id: String,
    val name: String,
    val logo: String,
    val logoScale: Float = 1f,
    val defaultView: String = "wall",
    val order: Int,
    val fileName: String,
    val hasGallery: Boolean,
)

/** 插件脚本可调用的 app API：网络请求、编码解析与结果输出。 */
class PluginApi internal constructor(
    private val cx: RhinoContext,
    private val scope: Scriptable,
    private val http: PluginHttp,
) {
    internal val emitted = ArrayList<JSONObject>()

    fun httpGet(url: String): String = http.get(url, "{}")

    fun httpGet(url: String, headersJson: String?): String = http.get(url, headersJson)

    /** 返回 JSON 字符串：{ status, location, headers, body }，用于需要处理 Cookie/重定向的爬虫。 */
    fun request(url: String, headersJson: String?, followRedirects: Boolean): String =
        http.requestJson(url, headersJson, followRedirects)

    fun redirectLocation(url: String, userAgent: String): String = http.redirectLocation(url, userAgent)

    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    fun decodeHtml(raw: String): String = raw
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
        .replace("&nbsp;", " ")

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim().replace("&amp;", "&")
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://") -> "https://" + trimmed.removePrefix("http://")
            else -> trimmed
        }
    }

    fun sleep(ms: Int) {
        if (ms > 0) Thread.sleep(ms.toLong())
    }

    fun log(message: String) {
        Log.d("NyaPicPlugin", message.take(1000))
    }

    /** 通过 app 提供的方法输出条目：传入 JS 对象即可加入搜索结果列表。 */
    fun emit(item: Any?) {
        val json = stringifyJs(cx, scope, item)
        if (!json.isNullOrBlank()) {
            runCatching { emitted.add(JSONObject(json)) }
        }
    }

    fun emitJson(json: String) {
        runCatching { emitted.add(JSONObject(json)) }
    }
}

internal class PluginHttp {
    private val defaultUa =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    fun get(url: String, headersJson: String?): String {
        val response = JSONObject(requestJson(url, headersJson, true))
        val status = response.optInt("status", -1)
        if (status !in 200..299) error("HTTP $status")
        return response.optString("body")
    }

    fun requestJson(url: String, headersJson: String?, followRedirects: Boolean): String {
        val headers = parseHeaders(headersJson)
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 12_000
            instanceFollowRedirects = followRedirects
            val hasUa = headers.keys.any { it.equals("User-Agent", ignoreCase = true) }
            if (!hasUa) setRequestProperty("User-Agent", defaultUa)
            headers.forEach { (name, value) ->
                runCatching { setRequestProperty(name, value) }
            }
        }
        try {
            val status = conn.responseCode
            val body = runCatching {
                val stream = if (status in 200..299) conn.inputStream else conn.errorStream
                stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            }.getOrDefault("")
            val response = JSONObject()
            response.put("status", status)
            response.put("location", conn.getHeaderField("Location").orEmpty())
            response.put("body", body)
            val headersObj = JSONObject()
            conn.headerFields.forEach { (name, values) ->
                if (name != null) {
                    headersObj.put(name, JSONArray(values?.toList() ?: emptyList<String>()))
                }
            }
            response.put("headers", headersObj)
            return response.toString()
        } finally {
            conn.disconnect()
        }
    }

    fun redirectLocation(url: String, userAgent: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", userAgent.ifBlank { defaultUa })
            setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
            setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
        }
        try {
            val code = conn.responseCode
            if (code !in 300..399) return ""
            return conn.getHeaderField("Location").orEmpty()
        } finally {
            conn.disconnect()
        }
    }

    private fun parseHeaders(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            val out = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key)
                if (key.isNotBlank()) out[key] = value
            }
            out
        }.getOrDefault(emptyMap())
    }
}

/** 驱动插件管理器：负责插件安装/删除与 JS 插件执行。 */
class DriverPluginManager(context: Context) {
    private val appContext = context.applicationContext
    private val pluginDir = File(appContext.filesDir, "plugins")
    private val prefs = appContext.getSharedPreferences("driver_plugins", Context.MODE_PRIVATE)
    private val metaCache = mutableMapOf<String, Pair<Long, DriverPluginInfo?>>()
    private val galleryCache = ConcurrentHashMap<String, List<String>>()

    @Volatile
    var revision: Int = 0
        private set

    init {
        if (!pluginDir.exists()) pluginDir.mkdirs()
    }

    /** 上次选择的驱动插件 id，跨启动保留。 */
    fun selectedDriverId(): String? =
        prefs.getString("selected_driver_id", null)?.trim()?.takeIf { it.isNotEmpty() }

    fun setSelectedDriverId(id: String) {
        val trimmed = id.trim()
        if (trimmed.isNotEmpty()) {
            prefs.edit().putString("selected_driver_id", trimmed).apply()
        }
    }

    /** 插件列表（按 order/名称排序）。 */
    fun listPlugins(): List<DriverPluginInfo> = synchronized(metaCache) {
        pluginFiles()
            .mapNotNull { readMetaCached(it) }
            .sortedWith(compareBy({ it.order }, { it.name }))
    }

    fun pluginFile(pluginId: String): File? {
        val id = pluginId.trim()
        if (id.isEmpty()) return null
        return pluginFiles().firstOrNull { readMetaCached(it)?.id == id }
    }

    fun readPluginText(pluginId: String): String? =
        pluginFile(pluginId)?.takeIf { it.isFile }?.runCatching { readText() }?.getOrNull()

    fun hasGallery(pluginId: String?): Boolean {
        val id = pluginId?.trim().orEmpty()
        if (id.isEmpty()) return false
        return pluginFile(id)?.let { readMetaCached(it)?.hasGallery } == true
    }

    /** 安装或覆盖一个单文件插件。 */
    fun installPlugin(uri: Uri): DriverPluginInfo {
        val text = appContext.contentResolver.openInputStream(uri)
            ?.use { it.bufferedReader(Charsets.UTF_8).readText() }
            ?: error("无法读取插件文件")
        if (text.length > 512 * 1024) error("插件文件过大")
        val temp = File.createTempFile("nyapic_plugin_", ".js", appContext.cacheDir)
        try {
            temp.writeText(text)
            val meta = readMeta(temp, text) ?: error("插件缺少有效的 plugin 对象（需要 id、name 和 search 函数）")
            val safeId = meta.id.replace(Regex("[^A-Za-z0-9_\\-]"), "_").ifBlank { "plugin_${System.currentTimeMillis()}" }
            val target = File(pluginDir, "$safeId.js")
            target.writeText(text)
            synchronized(metaCache) {
                metaCache.remove(target.absolutePath)
            }
            revision += 1
            return readMetaCached(target) ?: error("插件加载失败")
        } finally {
            temp.delete()
        }
    }

    fun deletePlugin(pluginId: String) {
        val file = pluginFile(pluginId) ?: return
        file.delete()
        synchronized(metaCache) {
            metaCache.remove(file.absolutePath)
        }
        galleryCache.entries.removeAll { it.key.startsWith("$pluginId:") }
        revision += 1
    }

    /** 执行插件 search(keyword, page, api)，把结果转换为统一媒体条目。 */
    suspend fun search(pluginId: String, keyword: String, page: Int): List<InternetMedia> = withContext(Dispatchers.IO) {
        val file = pluginFile(pluginId) ?: error("驱动插件不存在或已被删除")
        withPlugin(file) { cx, scope, api, plugin ->
            val searchFn = ScriptableObject.getProperty(plugin, "search") as? Function
                ?: error("插件缺少 search 函数")
            val result = try {
                searchFn.call(cx, scope, plugin, arrayOf<Any?>(keyword, page, api))
            } catch (failure: JavaScriptException) {
                throw IllegalStateException(failure.message ?: "插件执行失败")
            }
            val items = ArrayList<JSONObject>()
            items.addAll(api.emitted)
            val json = stringifyJs(cx, scope, result)
            if (!json.isNullOrBlank()) {
                val array = runCatching { JSONArray(json) }.getOrNull()
                if (array != null) {
                    for (index in 0 until array.length()) {
                        array.optJSONObject(index)?.let(items::add)
                    }
                }
            }
            items.mapNotNull { parseMedia(it, pluginId) }.distinctBy { media ->
                media.imageUrl.ifBlank { media.bvid ?: media.pageUrl ?: media.hashCode().toString() }
            }
        }
    }

    /** 调用插件 gallery(articleId, api) 获取图文完整图集。 */
    suspend fun fetchGallery(pluginId: String?, articleId: String): List<String> = withContext(Dispatchers.IO) {
        val id = pluginId?.trim().orEmpty()
        if (id.isEmpty() || articleId.isBlank()) return@withContext emptyList()
        val key = "$id:$articleId"
        galleryCache[key]?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
        val file = pluginFile(id) ?: return@withContext emptyList()
        val images = withPlugin(file) { cx, scope, api, plugin ->
            val galleryFn = ScriptableObject.getProperty(plugin, "gallery") as? Function
                ?: return@withPlugin emptyList()
            val result = try {
                galleryFn.call(cx, scope, plugin, arrayOf<Any?>(articleId, api))
            } catch (failure: JavaScriptException) {
                throw IllegalStateException(failure.message ?: "图文解析失败")
            }
            val out = mutableListOf<String>()
            val json = stringifyJs(cx, scope, result)
            if (!json.isNullOrBlank()) {
                val array = runCatching { JSONArray(json) }.getOrNull()
                if (array != null) {
                    for (index in 0 until array.length()) {
                        val url = array.optString(index).trim()
                        if (url.isNotEmpty()) out.add(url)
                    }
                }
            }
            out.distinct()
        }
        if (images.isNotEmpty()) galleryCache[key] = images
        images
    }

    /** 调用插件 play(media, api) 解析可播放地址；无该钩子或返回 null 时返回 null。 */
    suspend fun resolveVideoPlayback(pluginId: String?, media: InternetMedia): InternetVideoPlaybackInfo? =
        withContext(Dispatchers.IO) {
            val id = pluginId?.trim().orEmpty()
            if (id.isEmpty()) return@withContext null
            val file = pluginFile(id) ?: return@withContext null
            withPlugin(file) { cx, scope, api, plugin ->
                val playFn = ScriptableObject.getProperty(plugin, "play") as? Function
                    ?: return@withPlugin null
                val mediaObj = buildMediaObject(cx, scope, media)
                val result = try {
                    playFn.call(cx, scope, plugin, arrayOf<Any?>(mediaObj, api))
                } catch (failure: JavaScriptException) {
                    throw IllegalStateException(failure.message ?: "视频解析失败")
                }
                if (result == null || result is Undefined) return@withPlugin null
                val json = stringifyJs(cx, scope, result) ?: return@withPlugin null
                val obj = runCatching { JSONObject(json) }.getOrNull() ?: return@withPlugin null
                val url = obj.optString("url").trim()
                if (!url.startsWith("http")) error("无法解析播放地址")
                InternetVideoPlaybackInfo(
                    url = url,
                    width = obj.optInt("width").takeIf { it > 0 },
                    height = obj.optInt("height").takeIf { it > 0 },
                    durationSeconds = obj.optInt("durationSeconds").takeIf { it > 0 },
                )
            }
        }

    /** 调用插件 collection(media, api) 获取视频选集；无该钩子或不可选集时返回 null。 */
    suspend fun fetchVideoCollection(pluginId: String?, media: InternetMedia): InternetVideoCollection? =
        withContext(Dispatchers.IO) {
            val id = pluginId?.trim().orEmpty()
            if (id.isEmpty()) return@withContext null
            val file = pluginFile(id) ?: return@withContext null
            withPlugin(file) { cx, scope, api, plugin ->
                val collectionFn = ScriptableObject.getProperty(plugin, "collection") as? Function
                    ?: return@withPlugin null
                val mediaObj = buildMediaObject(cx, scope, media)
                val result = try {
                    collectionFn.call(cx, scope, plugin, arrayOf<Any?>(mediaObj, api))
                } catch (failure: JavaScriptException) {
                    throw IllegalStateException(failure.message ?: "选集解析失败")
                }
                val json = stringifyJs(cx, scope, result) ?: return@withPlugin null
                val obj = runCatching { JSONObject(json) }.getOrNull() ?: return@withPlugin null
                parseVideoCollection(obj)
            }
        }

    private fun buildMediaObject(cx: RhinoContext, scope: Scriptable, media: InternetMedia): Scriptable {
        val mediaObj = cx.newObject(scope)
        mediaObj.put("title", mediaObj, media.title ?: "")
        mediaObj.put("imageUrl", mediaObj, media.imageUrl)
        mediaObj.put("pageUrl", mediaObj, media.pageUrl ?: "")
        mediaObj.put("downloadUrl", mediaObj, media.downloadUrl ?: "")
        mediaObj.put("videoUrl", mediaObj, media.videoUrl ?: "")
        mediaObj.put("bvid", mediaObj, media.bvid ?: "")
        mediaObj.put("videoCid", mediaObj, media.videoCid?.toDouble() ?: 0.0)
        mediaObj.put("width", mediaObj, media.width?.toDouble() ?: 0.0)
        mediaObj.put("height", mediaObj, media.height?.toDouble() ?: 0.0)
        mediaObj.put("durationSeconds", mediaObj, media.durationSeconds?.toDouble() ?: 0.0)
        mediaObj.put("author", mediaObj, media.author ?: "")
        mediaObj.put("articleId", mediaObj, media.articleId ?: "")
        return mediaObj
    }

    private fun parseVideoCollection(obj: JSONObject): InternetVideoCollection? {
        val array = obj.optJSONArray("episodes") ?: return null
        val episodes = ArrayList<InternetVideoEpisode>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val bvid = item.optString("bvid").trim().takeIf { it.isNotEmpty() }
            val videoUrl = item.optString("videoUrl").trim().takeIf { it.startsWith("http") }
            if (bvid == null && videoUrl == null) continue
            val cid = if (item.has("cid") && !item.isNull("cid")) {
                item.optLong("cid").takeIf { it > 0 }
            } else {
                null
            }
            episodes.add(
                InternetVideoEpisode(
                    title = item.optString("title").trim().ifBlank { "视频" },
                    bvid = bvid,
                    cid = cid,
                    pageUrl = item.optString("pageUrl").trim().takeIf { it.isNotEmpty() },
                    durationSeconds = intOrNull(item, "durationSeconds"),
                    videoUrl = videoUrl,
                ),
            )
        }
        if (episodes.size <= 1) return null
        val active = obj.optInt("activeIndex", 0).coerceIn(0, episodes.lastIndex)
        val title = obj.optString("title").trim().ifBlank { "集合" }
        return InternetVideoCollection(title = title, episodes = episodes, activeIndex = active)
    }

    private fun <T> withPlugin(
        file: File,
        block: (RhinoContext, Scriptable, PluginApi, Scriptable) -> T,
    ): T {
        val cx = RhinoContext.enter()
        try {
            cx.optimizationLevel = -1
            val scope = cx.initStandardObjects()
            val api = PluginApi(cx, scope, PluginHttp())
            try {
                cx.evaluateString(scope, file.readText(), file.name, 1, null)
            } catch (failure: JavaScriptException) {
                error("插件加载失败：${failure.message ?: file.name}")
            }
            val plugin = scope.get("plugin", scope) as? Scriptable
                ?: error("插件缺少 plugin 对象")
            return try {
                block(cx, scope, api, plugin)
            } catch (failure: JavaScriptException) {
                throw IllegalStateException(failure.message ?: "插件执行失败")
            }
        } finally {
            RhinoContext.exit()
        }
    }

    private fun pluginFiles(): List<File> =
        pluginDir.listFiles { file -> file.isFile && file.name.endsWith(".js") }
            ?.toList()
            .orEmpty()

    private fun readMetaCached(file: File): DriverPluginInfo? {
        val stamp = file.lastModified() * 31 + file.length()
        synchronized(metaCache) {
            metaCache[file.absolutePath]?.let { (cachedStamp, info) ->
                if (cachedStamp == stamp) return info
            }
        }
        val info = runCatching { readMeta(file, file.readText()) }.getOrNull()
        synchronized(metaCache) {
            metaCache[file.absolutePath] = stamp to info
        }
        return info
    }

    private fun readMeta(file: File, text: String): DriverPluginInfo? {
        val cx = RhinoContext.enter()
        try {
            cx.optimizationLevel = -1
            val scope = cx.initStandardObjects()
            cx.evaluateString(scope, text, file.name, 1, null)
            val plugin = scope.get("plugin", scope) as? Scriptable ?: return null
            val id = (ScriptableObject.getProperty(plugin, "id") as? String)?.trim().orEmpty()
            val name = (ScriptableObject.getProperty(plugin, "name") as? String)?.trim().orEmpty()
            val search = ScriptableObject.getProperty(plugin, "search")
            if (id.isEmpty() || name.isEmpty() || search !is Function) return null
            val logo = (ScriptableObject.getProperty(plugin, "logo") as? String)?.trim().orEmpty()
            val logoScaleValue = ScriptableObject.getProperty(plugin, "logoScale")
            val logoScale = when (logoScaleValue) {
                is Number -> logoScaleValue.toFloat()
                is String -> logoScaleValue.trim().toFloatOrNull() ?: 1f
                else -> 1f
            }.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.1f, 10f) ?: 1f
            val defaultView = when (val viewValue = ScriptableObject.getProperty(plugin, "defaultView")) {
                is String -> viewValue.trim().lowercase().takeIf { it == "wall" || it == "list" } ?: "wall"
                else -> "wall"
            }
            val orderValue = ScriptableObject.getProperty(plugin, "order")
            val order = when (orderValue) {
                is Number -> orderValue.toInt()
                is String -> orderValue.toIntOrNull() ?: 100
                else -> 100
            }
            val gallery = ScriptableObject.getProperty(plugin, "gallery")
            return DriverPluginInfo(
                id = id,
                name = name,
                logo = logo,
                logoScale = logoScale,
                defaultView = defaultView,
                order = order,
                fileName = file.name,
                hasGallery = gallery is Function,
            )
        } catch (failure: Throwable) {
            Log.w("NyaPicPlugin", "invalid plugin ${file.name}: ${failure.message}")
            return null
        } finally {
            RhinoContext.exit()
        }
    }

    private fun parseMedia(obj: JSONObject, pluginId: String): InternetMedia? {
        val imageUrl = obj.optString("imageUrl").trim()
        val pageUrl = obj.optString("pageUrl").trim().takeIf { it.isNotEmpty() }
        val bvid = obj.optString("bvid").trim().takeIf { it.isNotEmpty() }
        val videoUrl = obj.optString("videoUrl").trim().takeIf { it.isNotEmpty() }
        if (imageUrl.isEmpty() && pageUrl == null && bvid == null && videoUrl == null) return null
        val imageUrls = obj.optJSONArray("imageUrls")?.let { array ->
            (0 until array.length())
                .mapNotNull { index -> array.optString(index).trim().takeIf { it.isNotEmpty() } }
                .distinct()
        }.orEmpty()
        return InternetMedia(
            imageUrl = imageUrl,
            title = obj.optString("title").trim().takeIf { it.isNotEmpty() },
            pageUrl = pageUrl,
            width = intOrNull(obj, "width"),
            height = intOrNull(obj, "height"),
            downloadUrl = obj.optString("downloadUrl").trim().takeIf { it.isNotEmpty() },
            isVideo = obj.optBoolean("isVideo", false),
            bvid = bvid,
            durationSeconds = intOrNull(obj, "durationSeconds"),
            author = obj.optString("author").trim().takeIf { it.isNotEmpty() },
            videoUrl = videoUrl,
            imageUrls = imageUrls,
            articleId = obj.optString("articleId").trim().takeIf { it.isNotEmpty() },
            pluginId = pluginId,
        )
    }

    private fun intOrNull(obj: JSONObject, key: String): Int? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val number = obj.optInt(key, 0)
        if (number > 0) return number
        return obj.optString(key).toIntOrNull()?.takeIf { it > 0 }
    }
}

private fun stringifyJs(cx: RhinoContext, scope: Scriptable, value: Any?): String? {
    if (value == null || value === Undefined.instance || value === Scriptable.NOT_FOUND) return null
    val json = NativeJSON.stringify(cx, scope, value, null, null)
    if (json == null || json === Undefined.instance || json === Scriptable.NOT_FOUND) return null
    return json.toString()
}

/** 插件管理器单例：搜索页、查看页与插件管理页共享同一 data 目录。 */
object DriverPlugins {
    @Volatile
    private var instance: DriverPluginManager? = null

    fun get(context: Context): DriverPluginManager {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: DriverPluginManager(context.applicationContext).also { instance = it }
        }
    }
}
