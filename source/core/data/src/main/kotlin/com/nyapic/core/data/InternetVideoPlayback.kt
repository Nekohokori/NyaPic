package com.nyapic.core.data

import com.nyapic.core.model.InternetMedia

/** 集合/选集条目：既可用于 Bilibili 分P或合集，也可用于其他驱动的通用选集。 */
data class InternetVideoEpisode(
    val title: String,
    val bvid: String? = null,
    val cid: Long? = null,
    val pageUrl: String? = null,
    val durationSeconds: Int? = null,
    val videoUrl: String? = null,
)

/** 视频集合（选集列表）及当前播放条目索引。 */
data class InternetVideoCollection(
    val title: String,
    val episodes: List<InternetVideoEpisode>,
    val activeIndex: Int = 0,
)

/** 通用视频解析结果：可直接播放/下载的地址与视频基本信息。 */
data class InternetVideoPlaybackInfo(
    val url: String,
    val width: Int? = null,
    val height: Int? = null,
    val durationSeconds: Int? = null,
    val collection: InternetVideoCollection? = null,
)

/**
 * 通用 Internet 视频解析：
 * 优先调用当前驱动插件的 play(media, api) 钩子解析播放地址，
 * 插件未提供该钩子或返回空时，回退到条目的显式视频地址/直接媒体链接。
 */
object InternetVideoResolver {
    private val videoExtensions = setOf("mp4", "webm", "mkv", "mov", "m3u8", "flv")

    suspend fun resolve(
        media: InternetMedia,
        pluginManager: DriverPluginManager? = null,
    ): InternetVideoPlaybackInfo {
        if (pluginManager != null) {
            val fromPlugin = pluginManager.resolveVideoPlayback(media.pluginId, media)
            if (fromPlugin != null) return fromPlugin
        }
        val direct = media.videoUrl?.trim().orEmpty()
        if (direct.startsWith("http")) {
            return InternetVideoPlaybackInfo(
                url = direct,
                width = media.width,
                height = media.height,
                durationSeconds = media.durationSeconds,
            )
        }
        val candidates = listOf(media.downloadUrl, media.pageUrl, media.imageUrl)
            .mapNotNull { it?.trim() }
            .filter { it.startsWith("http") && isDirectVideoUrl(it) }
        val fallback = candidates.firstOrNull() ?: error("暂不支持播放此视频")
        return InternetVideoPlaybackInfo(
            url = fallback,
            width = media.width,
            height = media.height,
            durationSeconds = media.durationSeconds,
        )
    }

    private fun isDirectVideoUrl(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return videoExtensions.any { path.endsWith(".$it") }
    }
}
