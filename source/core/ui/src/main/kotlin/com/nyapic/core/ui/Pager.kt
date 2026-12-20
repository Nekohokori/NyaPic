package com.nyapic.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.nyapic.core.model.MediaItem
import com.nyapic.core.model.Page
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MediaPagerState(
    private val loader: suspend (offset: Int, limit: Int) -> Page<MediaItem>,
    private val pageSize: Int = 120,
) {
    var items by mutableStateOf<List<MediaItem>>(emptyList())
        private set
    var total by mutableStateOf(0L)
        private set
    var loading by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var offset = 0
    private var loadedVersion = Int.MIN_VALUE
    private val refreshMutex = Mutex()

    /** 数据版本发生变化时才需要重新加载，避免返回列表页时无谓刷新导致跳动。 */
    fun needsRefresh(version: Int): Boolean = !loaded || loadedVersion != version

    /**
     * 重新加载。会保留当前已加载的数量，避免刷新后列表退回第一页造成滚动位置跳动。
     * 用互斥锁串行化：前一次刷新因版本变化被取消时，后一次必须等它收尾后再执行，
     * 否则会在 loading 仍为 true 时被跳过，导致 loaded 永远为 false、页面一直空白。
     */
    suspend fun refresh(version: Int = 0) {
        refreshMutex.withLock {
            loading = true
            error = null
            try {
                val desired = maxOf(pageSize, items.size)
                val collected = ArrayList<MediaItem>(desired)
                var cursor = 0
                while (collected.size < desired) {
                    val page = loader(cursor, pageSize)
                    total = page.total
                    if (page.items.isEmpty()) break
                    collected.addAll(page.items)
                    cursor += page.items.size
                    if (cursor >= total) break
                }
                items = collected
                offset = collected.size
                loaded = true
                loadedVersion = version
            } catch (cancel: CancellationException) {
                // 协程取消（页面离开 / effect 重启）不能当成加载失败，必须原样抛出，
                // 否则会污染 error、阻止 loaded 置位，导致界面永久停在加载态。
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "加载失败"
            } finally {
                loading = false
            }
        }
    }

    suspend fun loadMore() {
        if (loading || offset >= total) return
        loading = true
        try {
            val page = loader(offset, pageSize)
            val existing = items.mapTo(HashSet()) { it.nodeId }
            items = items + page.items.filterNot { it.nodeId in existing }
            total = page.total
            offset += page.items.size
            if (page.items.isEmpty()) offset = total.toInt()
        } catch (cancel: CancellationException) {
            // 协程取消（页面离开 / effect 重启）不能当成加载失败，必须原样抛出，
            // 否则会污染 error、阻止 loaded 置位，导致界面永久停在加载态。
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "加载失败"
        } finally {
            loading = false
        }
    }
}

@Composable
fun rememberMediaPager(
    key: Any?,
    loader: suspend (offset: Int, limit: Int) -> Page<MediaItem>,
): MediaPagerState {
    val currentLoader = rememberUpdatedState(loader)
    return remember(key) {
        MediaPagerState(loader = { offset, limit -> currentLoader.value(offset, limit) })
    }
}
