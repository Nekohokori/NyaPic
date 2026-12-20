package com.nyapic.core.data

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 视频首帧缩略图服务。
 *
 * 视频缩略图只能通过 MediaMetadataRetriever 解码，和图片（Rust image crate）不同：
 * - 直接把视频文件交给 Coil 的 VideoFrameDecoder，会让列表里每个可见视频各起一次解码，
 *   大视频 / 高分辨率视频既慢又会抢占系统解码器资源，甚至解码失败；
 * - 因此这里统一在后台解码，限制同时解码数量，只输出缩放后的关键帧，
 *   并按「路径 + mtime + size」落盘到库内 .nyapic_thumbs，后续直接复用。
 *
 * 生成期间如果超过 [TIMEOUT_MS] 仍未完成则放弃本次结果，避免一个坏文件长期占住解码线程。
 */
object VideoThumbnailService {

    const val CACHE_DIR = ".nyapic_thumbs"

    /** 缩略图最长边。网格与占位首帧共用，400 足以覆盖高分屏的方形卡片。 */
    const val MAX_SIZE = 400

    private const val TIMEOUT_MS = 15_000L

    private val cache = ConcurrentHashMap<String, String>()
    private val failed = ConcurrentHashMap.newKeySet<String>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<String?>>()

    @Volatile
    private var root: String? = null

    // 固定 2 个线程：同时解码多个 4K 视频会显著拖慢首帧出图，也容易和 ExoPlayer 抢解码器。
    private val executor = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "nyapic-video-thumb").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
    }

    fun setLibrary(rootPath: String?) {
        if (root != rootPath) {
            cache.clear()
            failed.clear()
            root = rootPath
        }
    }

    /** 同步读取已生成的结果（仅内存），用于列表项重新进入屏幕时避免重复请求。 */
    fun cached(path: String): String? = cache[path]

    /** 生成（或复用）视频首帧缩略图，失败返回 null。 */
    suspend fun resolve(
        path: String,
        rootPath: String? = null,
        maxSize: Int = MAX_SIZE,
    ): String? {
        if (path.isBlank()) return null
        cache[path]?.let { return it }
        if (path in failed) return null
        val libraryRoot = rootPath ?: root ?: return null
        return withContext(Dispatchers.IO) {
            val file = File(path)
            if (!file.isFile) return@withContext null

            val key = cacheKey(path, file.lastModified(), file.length(), maxSize)
            val cacheDir = File(libraryRoot, CACHE_DIR)
            val output = File(cacheDir, "v_$key.jpg")
            if (output.isFile && output.length() > 0L) {
                cache[path] = output.absolutePath
                return@withContext output.absolutePath
            }

            // 同一个文件被列表项与显示页同时请求时共用一次解码
            val gate = CompletableDeferred<String?>()
            val existing = inFlight.putIfAbsent(key, gate)
            if (existing != null) return@withContext existing.await()

            val result = try {
                generateWithTimeout(file, cacheDir, output, maxSize)
            } catch (cancelled: CancellationException) {
                gate.complete(null)
                inFlight.remove(key, gate)
                throw cancelled
            } catch (error: Throwable) {
                null
            }
            if (result != null) {
                cache[path] = result
            } else {
                failed.add(path)
            }
            gate.complete(result)
            inFlight.remove(key, gate)
            result
        }
    }

    /**
     * 把阻塞的 MediaMetadataRetriever 解码丢到固定线程池，并用轮询等待结果。
     * 这样即使某个文件解码卡死，也只占用一个后台线程，不会阻塞调用方。
     */
    private suspend fun generateWithTimeout(
        file: File,
        cacheDir: File,
        output: File,
        maxSize: Int,
    ): String? {
        val task = executor.submit(Callable { generate(file, cacheDir, output, maxSize) })
        val result = withTimeoutOrNull(TIMEOUT_MS) {
            while (!task.isDone) {
                delay(40)
            }
            runCatching { task.get() }.getOrNull()
        }
        if (!task.isDone) {
            // 中断原生解码；即使对方不响应，也只会拖住一个后台线程
            task.cancel(true)
        }
        return result
    }

    private fun generate(
        file: File,
        cacheDir: File,
        output: File,
        maxSize: Int,
    ): String? {
        if (!cacheDir.isDirectory && !cacheDir.mkdirs()) return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            // MediaMetadataRetriever 返回的画面已按视频旋转信息输出，
            // 但宽高元数据是编码方向的，90/270 度时需要交换后再计算目标尺寸。
            val rotation = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val rawWidth = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val rawHeight = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val swapped = rotation % 180 != 0
            val width = if (swapped) rawHeight else rawWidth
            val height = if (swapped) rawWidth else rawHeight
            val target = fitSize(width, height, maxSize)

            // 0 秒处通常就是关键帧，只解码缩放后的目标尺寸，避免整帧大图占用内存
            fun frameAt(micros: Long): Bitmap? = runCatching {
                if (target != null) {
                    retriever.getScaledFrameAtTime(
                        micros,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        target.first,
                        target.second,
                    )
                } else {
                    retriever.getFrameAtTime(micros, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
            }.getOrNull()

            // 逐级降级：0 秒缩放帧 → 1 秒缩放帧 → 0 秒原始帧（交给 scaleDown 缩小）
            val bitmap = frameAt(0L)
                ?: frameAt(1_000_000L)
                ?: runCatching {
                    retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }.getOrNull()
                ?: return null
            val scaled = scaleDown(bitmap, maxSize)
            if (writeJpeg(scaled, output)) output.absolutePath else null
        } catch (error: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun fitSize(width: Int, height: Int, maxSize: Int): Pair<Int, Int>? {
        if (width <= 0 || height <= 0) return null
        val longest = maxOf(width, height)
        if (longest <= maxSize) return width to height
        val scale = maxSize.toFloat() / longest
        return (width * scale).toInt().coerceAtLeast(1) to
            (height * scale).toInt().coerceAtLeast(1)
    }

    private fun scaleDown(bitmap: Bitmap, maxSize: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxSize) return bitmap
        val scale = maxSize.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    private fun writeJpeg(bitmap: Bitmap, output: File): Boolean {
        // 唯一临时文件名，避免同一文件被并发写入时互相覆盖
        val temp = File(output.parentFile, "${output.name}.${System.nanoTime()}.tmp")
        return try {
            FileOutputStream(temp).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, stream)
            }
            if (temp.length() > 0L) {
                output.delete()
                temp.renameTo(output)
            } else {
                temp.delete()
                false
            }
        } catch (error: Throwable) {
            temp.delete()
            false
        } finally {
            bitmap.recycle()
        }
    }

    private fun cacheKey(path: String, mtime: Long, size: Long, maxSize: Int): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("$path|$mtime|$size|$maxSize".toByteArray())
        return digest.digest().take(12).joinToString("") { "%02x".format(it) }
    }
}
