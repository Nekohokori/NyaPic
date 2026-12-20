package com.nyapic.core.data

import java.util.concurrent.ConcurrentHashMap

object ThumbnailService {

    private val repository = NyaPicRepository()
    private val cache = ConcurrentHashMap<String, String>()
    private val failed = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var root: String? = null

    private val supported = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

    /** 缩略图最长边：原图大于该值时缩到该值，原图更小时保持原尺寸。 */
    const val MAX_SIZE = 200

    /** 缩略图缓存上限（字节），由设置项更新。 */
    @Volatile
    var maxCacheBytes: Long = 1000L * 1024L * 1024L

    private val generated = java.util.concurrent.atomic.AtomicInteger(0)

    /** 达到上限时清理旧缓存（每累计生成一定数量检查一次，避免频繁扫描目录）。 */
    suspend fun trimCache(rootPath: String) {
        runCatching { repository.trimThumbnailCache(rootPath, maxCacheBytes) }
    }

    fun setLibrary(rootPath: String?) {
        if (root != rootPath) {
            cache.clear()
            failed.clear()
            root = rootPath
        }
    }

    /** 同步读取已生成的缩略图，用于列表项重新进入屏幕时避免重复异步请求。 */
    fun cached(path: String): String? = cache[path]

    /** 该文件能否由 Rust 侧生成缩略图（否则交给 Coil 直接解码原文件）。 */
    fun canGenerate(path: String): Boolean =
        path.substringAfterLast('.', "").lowercase() in supported

    suspend fun resolve(path: String, rootPath: String? = null): String? {
        val libraryRoot = rootPath ?: root ?: return null
        val extension = path.substringAfterLast('.', "").lowercase()
        if (extension !in supported) return null
        cache[path]?.let { return it }
        if (path in failed) return null
        return try {
            val result = repository.thumbnail(libraryRoot, path, MAX_SIZE)
            if (result.fallback || result.path.isEmpty()) {
                failed.add(path)
                null
            } else {
                cache[path] = result.path
                if (generated.incrementAndGet() % 50 == 0) {
                    trimCache(libraryRoot)
                }
                result.path
            }
        } catch (error: Throwable) {
            failed.add(path)
            null
        }
    }
}
