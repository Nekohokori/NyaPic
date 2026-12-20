package com.nyapic.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.nyapic.core.data.DriverPlugins
import com.nyapic.core.data.NyaPicRepository
import com.nyapic.core.data.NyaPicStore
import okhttp3.Credentials
import okhttp3.Interceptor
import okhttp3.OkHttpClient

class NyaPicApplication : Application(), ImageLoaderFactory {

    /** 全局单例：界面与 ContentObserver 共享，保证数据流互通。 */
    val store by lazy { NyaPicStore(this) }
    val repository by lazy { NyaPicRepository(DriverPlugins.get(this)) }

    override fun onCreate() {
        super.onCreate()
        // 监听系统媒体库变化，静默标记变化目录为脏（下次进入时静默刷新）
        MediaChangeObserver.start(this)
    }

    override fun newImageLoader(): ImageLoader {
        // WebDAV 图片 URL 内嵌了 user:pass@ 凭证，但 OkHttp 不会自动据此发送 Authorization 头。
        // 此拦截器提取 URL 中的 userInfo，转成 Basic auth 头后剥离凭证，确保带鉴权的流式加载正常。
        val authInterceptor = Interceptor { chain ->
            val request = chain.request()
            val url = request.url
            val username = url.username
            val password = url.password
            if (username.isEmpty() && password.isEmpty()) {
                return@Interceptor chain.proceed(request)
            }
            val credentials = Credentials.basic(username, password)
            val cleanUrl = url.newBuilder().username("").password("").build()
            chain.proceed(
                request.newBuilder()
                    .url(cleanUrl)
                    .header("Authorization", credentials)
                    .build(),
            )
        }
        val okHttpClient = OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
            .components { add(VideoFrameDecoder.Factory()) }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            // 缩略图已落盘在媒体库的 .nyapic_thumbs，无需再复制一份；
            // WebDAV 流式加载的媒体也使用此缓存，上限 100MB
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            .crossfade(false)
            .build()
    }
}
