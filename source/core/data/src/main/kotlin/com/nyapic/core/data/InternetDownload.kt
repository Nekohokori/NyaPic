package com.nyapic.core.data

import com.nyapic.core.model.InternetMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/** 网络图片下载与命名工具（供 Internet 媒体查看页下载、复制到文件夹/相册使用）。 */
object InternetDownload {
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    private const val REFERER = "https://image.baidu.com/"

    private val videoExtensions = setOf("mp4", "webm", "mkv", "mov")
    private val supportedExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp") + videoExtensions

    suspend fun download(url: String, dest: File) = withContext(Dispatchers.IO) {
        downloadFrom(url, dest, REFERER, "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
    }

    private suspend fun downloadFrom(url: String, dest: File, referer: String, accept: String) = withContext(Dispatchers.IO) {
        dest.parentFile?.mkdirs()
        val conn = open(url, referer, accept)
        try {
            if (conn.responseCode !in 200..299) error("下载失败：HTTP ${conn.responseCode}")
            val type = conn.contentType.orEmpty().lowercase()
            if (type.startsWith("text/") || type.contains("json") || type.contains("xml")) {
                error("返回内容不是媒体文件")
            }
            conn.inputStream.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
        } finally {
            conn.disconnect()
        }
    }

    /** 优先尝试高清原图/视频流，失败后依次回退到放大参数的百度代理图与缩略图。 */
    suspend fun downloadBest(
        media: InternetMedia,
        dest: File,
        pluginManager: DriverPluginManager? = null,
    ): String {
        if (media.isVideo) {
            val info = InternetVideoResolver.resolve(media, pluginManager)
            val referer = videoReferer(media, info.url)
            try {
                dest.delete()
                downloadFrom(info.url, dest, referer, "video/*,*/*;q=0.8")
                if (dest.length() <= 0L) error("下载内容为空")
                return info.url
            } catch (cancelled: CancellationException) {
                dest.delete()
                throw cancelled
            } catch (failure: Throwable) {
                dest.delete()
                throw failure
            }
        }
        var lastError: Throwable? = null
        for (url in candidateUrls(media)) {
            try {
                dest.delete()
                download(url, dest)
                if (dest.length() > 0L) return url
                lastError = error("下载内容为空")
            } catch (cancelled: CancellationException) {
                dest.delete()
                throw cancelled
            } catch (failure: Throwable) {
                dest.delete()
                lastError = failure
            }
        }
        throw lastError ?: error("没有可用的图片地址")
    }

    suspend fun downloadToStream(url: String, output: OutputStream) = withContext(Dispatchers.IO) {
        val conn = open(url)
        try {
            if (conn.responseCode !in 200..299) error("下载失败：HTTP ${conn.responseCode}")
            val type = conn.contentType.orEmpty().lowercase()
            if (type.startsWith("text/") || type.contains("json") || type.contains("xml")) {
                error("返回内容不是图片")
            }
            conn.inputStream.use { input -> input.copyTo(output) }
        } finally {
            conn.disconnect()
        }
    }

    fun candidateUrls(media: InternetMedia): List<String> {
        val urls = LinkedHashSet<String>()
        val download = media.downloadUrl?.trim().orEmpty()
        if (download.startsWith("http")) {
            urls.add(download)
            upscaleBaiduProxy(download, media.width, media.height)?.let(urls::add)
        }
        upscaleBaiduProxy(media.imageUrl, media.width, media.height)?.let(urls::add)
        if (media.imageUrl.isNotBlank()) urls.add(media.imageUrl)
        return urls.toList()
    }

    /** 对百度图片代理地址尝试放大 w/h 参数以获取更高分辨率版本。 */
    private fun upscaleBaiduProxy(url: String, width: Int?, height: Int?): String? {
        if (!url.contains("baidu.com", ignoreCase = true) || !url.contains("/it/u=")) return null
        val wMatch = Regex("[?&]w=(\\d+)").find(url) ?: return null
        val hMatch = Regex("[?&]h=(\\d+)").find(url) ?: return null
        val currentW = wMatch.groupValues[1].toIntOrNull() ?: return null
        val currentH = hMatch.groupValues[1].toIntOrNull() ?: return null
        val targetW = (width?.takeIf { it > 0 } ?: maxOf(currentW * 2, 1200)).coerceIn(1, 4096)
        val targetH = (height?.takeIf { it > 0 } ?: maxOf(currentH * 2, 1200)).coerceIn(1, 4096)
        if (targetW <= currentW && targetH <= currentH) return null
        var result = url.replace(Regex("([?&])w=\\d+")) { "${it.groupValues[1]}w=$targetW" }
        result = result.replace(Regex("([?&])h=\\d+")) { "${it.groupValues[1]}h=$targetH" }
        return result.takeIf { it != url }
    }

    /** 依据标题与图片地址生成安全文件名（含扩展名）。 */
    fun suggestedFileName(title: String?, imageUrl: String): String {
        val ext = extensionOf(imageUrl)
        val raw = title?.trim().orEmpty()
        var base = raw
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_")
            .trim()
            .trim('.')
            .take(80)
            .ifBlank { "internet_${System.currentTimeMillis()}" }
        if (base.lowercase().endsWith(".$ext")) {
            base = base.dropLast(ext.length + 1).trim().ifBlank { "internet_${System.currentTimeMillis()}" }
        }
        return "$base.$ext"
    }

    /** 视频保存文件名：优先沿用视频地址扩展名，无法判断时默认 mp4。 */
    fun suggestedVideoFileName(title: String?, sourceUrl: String? = null): String {
        val ext = sourceUrl
            ?.substringBefore('?')
            ?.substringBefore('#')
            ?.substringAfterLast('.', "")
            ?.lowercase()
            ?.takeIf { it in videoExtensions }
            ?: "mp4"
        return suggestedFileName(title, "https://example.invalid/video.$ext")
    }

    private fun videoReferer(media: InternetMedia, resolvedUrl: String): String {
        val page = media.pageUrl.orEmpty()
        if (!media.bvid.isNullOrBlank() || page.contains("bilibili.com") || resolvedUrl.contains("bilibili")) {
            return "https://www.bilibili.com/"
        }
        val source = page.takeIf { it.startsWith("http") } ?: resolvedUrl
        return runCatching {
            val parsed = URL(source)
            "${parsed.protocol}://${parsed.host}/"
        }.getOrDefault("")
    }

    fun mimeTypeOf(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        else -> "image/jpeg"
    }

    private fun extensionOf(url: String): String {
        val path = runCatching { URL(url).path }.getOrNull() ?: url.substringBefore('?')
        val ext = path.substringAfterLast('.', "").substringBefore('?').lowercase()
        if (ext in supportedExtensions) return ext
        val lower = url.lowercase()
        return when {
            lower.contains("f=png") || lower.contains("format=png") -> "png"
            lower.contains("f=gif") || lower.contains("format=gif") -> "gif"
            lower.contains("f=webp") || lower.contains("format=webp") -> "webp"
            else -> "jpg"
        }
    }

    private fun open(
        url: String,
        referer: String = REFERER,
        accept: String = "image/avif,image/webp,image/apng,image/*,*/*;q=0.8",
    ): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Referer", referer)
            setRequestProperty("Accept", accept)
            setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
        }
}
