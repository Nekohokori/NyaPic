package com.nyapic.core.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import com.nyapic.core.model.BrowseItem
import com.nyapic.core.model.InternetMedia
import com.nyapic.core.model.MediaItem
import com.nyapic.core.model.SortSpec
import com.nyapic.core.model.TagInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** 文件夹视图的面包屑节点。 */
data class BrowseCrumb(val id: Long?, val name: String)

/** 文件夹复制/剪切的待处理请求。 */
data class TransferRequest(val nodeIds: List<Long>, val cut: Boolean)

/** 复制/剪切执行完成后的结果，用于返回后提示并刷新。 */
data class TransferOutcome(
    val done: Int,
    val total: Int,
    val cancelled: Boolean,
    val failed: Int,
    val cut: Boolean,
)

/** 库内引用选择器返回的条目。 */
data class RefPick(val nodeId: Long, val name: String)

/**
 * 浏览 Tab（文件夹视图）的会话状态。
 * 提升到导航宿主之上持有，避免进入查看页再返回时丢失目录、排序与已加载内容。
 */
@Stable
class BrowseTabState(libraryName: String, initialSort: SortSpec) {
    val sort = mutableStateOf(initialSort)
    val expanded = mutableStateOf(false)
    val crumbs =
        mutableStateOf(listOf(BrowseCrumb(null, libraryName.ifBlank { "媒体库" })))
    val items = mutableStateOf<List<BrowseItem>>(emptyList())

    /** 库内引用选择器返回的条目（消费后置空）。 */
    val refPickResult = mutableStateOf<RefPick?>(null)

    /** 目录切换计数：仅在目录确实变化且内容加载完成后递增，用于触发条目入场动画。 */
    val folderTick = mutableStateOf(0)

    /** 已经播放过入场动画的计数；Tab 重新进入时保持不变，因此不会重播。 */
    var animatedTick = 0

    /** 最近一次加载完成时的媒体库与目录，用于判断目录是否真的变化。 */
    var hasLoadedOnce = false
    var loadedRoot: String? = null
    var loadedFolderId: Long? = null

    /** Tag 栏数据：当前目录（含子文件夹）下有媒体的标签及其数量；持久化以避免切 Tab 后重算。 */
    val tagBarItems = mutableStateOf<List<Pair<TagInfo, Int>>>(emptyList())
    val tagBarLoaded = mutableStateOf(false)

    /** 已选中的标签；非空时处于标签视图（多标签为交集），切 Tab 后保持。 */
    val selectedTagIds = mutableStateOf<Set<Long>>(emptySet())

    /** 筛选面板中的月份与类型条件，与标签一起构成筛选视图，切 Tab 后保持。 */
    val selectedMonths = mutableStateOf<Set<Int>>(emptySet())
    val selectedTypes = mutableStateOf<Set<String>>(emptySet())

    /** Tag 栏统计缓存：键为“库根|目录|dataVersion|refreshKey”，数据变化时自然失效；最多保留 32 个目录。 */
    val tagStatsCache = mutableStateOf<Map<String, List<Pair<TagInfo, Int>>>>(emptyMap())

    /** 上次触发标签视图入场动画的键，避免切 Tab 返回时重播。 */
    var tagRevealKey: String? = null

    /** 当前目录键，用于区分"目录变化"与"切 Tab 返回"。 */
    var lastFolderKey: String? = null

    /** 编辑模式与选中条目：提升到会话状态，进入二级页面再返回时保持。 */
    val editMode = mutableStateOf(false)
    val selected = mutableStateOf<Map<Long, BrowseItem>>(emptyMap())

    /** 本地数据变更计数（扫描、打标签、重命名等），切 Tab 后保持，避免标签统计重复触发。 */
    val refreshKey = mutableStateOf(0)

    /** 文件夹复制/剪切的请求与执行结果。 */
    val transferRequest = mutableStateOf<TransferRequest?>(null)
    val transferOutcome = mutableStateOf<TransferOutcome?>(null)

    /** “添加到相册”：待添加的节点 id（进入相册选择器时写入）。 */
    val addToAlbumNodeIds = mutableStateOf<List<Long>>(emptyList())

    /** “复制引用”：待复制的条目（nodeId 与是否为引用根），进入目标文件夹选择器时写入。 */
    val refCopyEntries = mutableStateOf<List<Pair<Long, Boolean>>>(emptyList())
}

/** 网络 Tab 的会话状态：切 Tab 后保持搜索词、驱动与结果。 */
@Stable
class NetworkTabState(initialDriverId: String = "baidu") {
    /** 当前选中的驱动插件 id；插件被删除后会自动回退到列表第一个插件。 */
    val driverId = mutableStateOf(initialDriverId)
    val query = mutableStateOf("")
    val submittedQuery = mutableStateOf("")
    val inResults = mutableStateOf(false)
    val loading = mutableStateOf(false)
    val loadingMore = mutableStateOf(false)
    val loadMoreFailed = mutableStateOf(false)
    val hasMore = mutableStateOf(true)
    val nextPage = mutableStateOf(0)
    val error = mutableStateOf<String?>(null)
    val results = mutableStateOf<List<InternetMedia>>(emptyList())
    val selected = mutableStateOf<InternetMedia?>(null)
    val gridState = LazyGridState()
    val listState = LazyListState()
    val viewMode = mutableStateOf(SearchResultView.Wall)

    /** 是否已按当前驱动插件的 defaultView 初始化过视图模式。 */
    var viewModeInitialized = false

    /** 搜索会话作用域：切 Tab 时请求不中断，结果写回状态。 */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val searchSeq = mutableStateOf(0)

    /** 已完成顶部重置的搜索序号；重新进入 Tab 时不重复滚动到顶部，保留原滚动进度。 */
    var lastScrolledSeq = 0
}

/** 全局 Tab 的媒体分组方式。 */
enum class MediaGroupBy { None, Time, Type, Location }

/**
 * 相册详情页的会话状态。
 * 提升到导航宿主之上持有：进入"相册选择器"再返回时保持编辑模式与已选条目。
 */
@Stable
class AlbumDetailState {
    val editMode = mutableStateOf(false)
    val selected = mutableStateOf<Map<Long, MediaItem>>(emptyMap())

    /** 复制/剪切的待处理请求与执行结果。 */
    val transferRequest = mutableStateOf<TransferRequest?>(null)
    val transferOutcome = mutableStateOf<TransferOutcome?>(null)

    /** 复制引用的待处理条目（nodeId 与是否为引用根）与执行结果。 */
    val refCopyEntries = mutableStateOf<List<Pair<Long, Boolean>>>(emptyList())
    val refCopyOutcome = mutableStateOf<TransferOutcome?>(null)
}

/** 全局 Tab 的会话状态（显示当前媒体库内全部媒体，排序与分页器由导航宿主持有）。 */
@Stable
class GlobalTabState(initialSort: SortSpec) {
    val sort = mutableStateOf(initialSort)
    val groupBy = mutableStateOf(MediaGroupBy.None)

    /** 筛选面板条件；与标签一起决定是否进入筛选视图。 */
    val selectedMonths = mutableStateOf<Set<Int>>(emptySet())
    val selectedTypes = mutableStateOf<Set<String>>(emptySet())
    val selectedTagIds = mutableStateOf<Set<Long>>(emptySet())

    /** 编辑模式与选中条目：提升到会话状态，进入二级选择器再返回时保持。 */
    val editMode = mutableStateOf(false)
    val selected = mutableStateOf<Map<Long, MediaItem>>(emptyMap())

    /** 文件夹复制/剪切与复制引用的请求与结果。 */
    val transferRequest = mutableStateOf<TransferRequest?>(null)
    val transferOutcome = mutableStateOf<TransferOutcome?>(null)
    val refCopyEntries = mutableStateOf<List<Pair<Long, Boolean>>>(emptyList())
    val refCopyOutcome = mutableStateOf<TransferOutcome?>(null)
}
