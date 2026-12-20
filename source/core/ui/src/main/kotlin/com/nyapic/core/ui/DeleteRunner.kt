package com.nyapic.core.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nyapic.core.data.NyaPicRepository
import com.nyapic.core.model.SortSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 删除执行器：与复制/剪切一致的进度与取消。
 * 但操作在 0.4 秒内完成时不弹出进度抽屉（visible 保持 false）。
 */
object DeleteRunner {
    var running by mutableStateOf(false)
        private set
    var visible by mutableStateOf(false)
        private set
    var done by mutableStateOf(0)
        private set
    var total by mutableStateOf(1)
        private set
    var items by mutableStateOf(0)
        private set
    var trashed by mutableStateOf(0)
        private set
    var permanent by mutableStateOf(0)
        private set
    var failed by mutableStateOf(0)
        private set
    var cancelled by mutableStateOf(false)
        private set
    var finished by mutableStateOf(false)
        private set

    /** 已完成文件的进度日志（最新的在末尾）。 */
    val log = mutableStateListOf<String>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var repository: NyaPicRepository? = null
    private var cancelRequested = false

    fun requestCancel() {
        cancelled = true
        if (cancelRequested) return
        cancelRequested = true
        val current = repository ?: return
        scope.launch { runCatching { current.cancelTransfer() } }
    }

    fun consumeFinished() {
        finished = false
    }

    fun start(
        repository: NyaPicRepository,
        root: String,
        nodeIds: List<Long>,
        sort: SortSpec,
    ) {
        if (running) return
        this.repository = repository
        running = true
        visible = false
        done = 0
        total = nodeIds.size.coerceAtLeast(1)
        items = nodeIds.size
        trashed = 0
        permanent = 0
        failed = 0
        cancelled = false
        cancelRequested = false
        log.clear()
        scope.launch {
            // 先启动抽屉显示计时，避免大选择集统计耗时导致“卡一下才弹出进度”
            val showJob = launch {
                delay(400)
                if (running && !finished) visible = true
            }
            try {
                // 文件夹按其内部文件数计数；同时记录文件名用于进度日志。
                // 统计大量子项可能耗时，必须放到 IO 线程，避免主线程卡顿。
                val names = mutableListOf<String>()
                val fileCount = withContext(Dispatchers.IO) {
                    var sum = 0
                    for (id in nodeIds) {
                        val children = runCatching { repository.descendants(root, id, sort) }
                            .getOrDefault(emptyList())
                        if (children.isNotEmpty()) {
                            names += children.map { it.name }
                            sum += children.size
                        } else {
                            // 顶层文件/空目录本身不在 descendants 结果里
                            names += runCatching {
                                repository.nodeNameAndIsMedia(root, id)
                            }.getOrNull()?.takeIf { it.second }?.first.orEmpty()
                            sum += 1
                        }
                    }
                    sum
                }
                total = fileCount.coerceAtLeast(1)
                withContext(Dispatchers.IO) {
                    runCatching { repository.resetTransferProgress() }
                }
                val poller = launch {
                    var logged = 0
                    while (isActive) {
                        val (nativeDone, nativeCancelled) = withContext(Dispatchers.IO) {
                            runCatching { repository.transferProgress() }
                                .getOrDefault(done to false)
                        }
                        if (nativeDone > done) {
                            val next = nativeDone.coerceAtMost(total)
                            while (logged < next) {
                                names.getOrNull(logged)
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let { name -> appendLog("已删除“$name”") }
                                logged += 1
                            }
                            done = next
                        }
                        if (nativeCancelled) cancelled = true
                        delay(120)
                    }
                }
                try {
                    val result = withContext(Dispatchers.IO) {
                        repository.deleteMediaBatch(root, nodeIds)
                    }
                    trashed = result.trashed
                    permanent = result.permanentlyDeleted
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (failure: Throwable) {
                    failed = 1
                } finally {
                    poller.cancelAndJoin()
                }
                val (finalDone, _) = withContext(Dispatchers.IO) {
                    runCatching { repository.transferProgress() }
                        .getOrDefault(done to false)
                }
                done = maxOf(done, finalDone).coerceAtMost(total)
            } catch (cancel: CancellationException) {
                // 作用域被取消时直接将状态收尾
            } catch (failure: Throwable) {
                // 兜底：任何异常都不应穿透到组合层
            } finally {
                showJob.cancel()
                running = false
                visible = false
                finished = true
            }
        }
    }

    /** 追加一条进度日志，最多保留 200 条。 */
    private fun appendLog(entry: String) {
        log.add(entry)
        if (log.size > 200) log.removeAt(0)
    }
}
