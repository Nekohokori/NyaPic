package com.nyapic.core.ui

import com.nyapic.core.model.SortSpec

/**
 * 打开媒体显示页时，发起它的网格当时正在展示的内容描述。
 *
 * 显示页据此重建与网格完全一致的媒体列表（同样的范围、筛选、排序与分组），
 * 而不是用一份脱离上下文的查询重新加载，从而保证 filmstrip 与网格顺序一致。
 */
data class ViewerQuery(
    val source: ViewerSource,
    val sort: SortSpec,
    val groupBy: MediaGroupBy = MediaGroupBy.None,
)

/** 显示页列表的数据来源，与各网格使用的 RPC 一一对应。 */
sealed interface ViewerSource {
    /** 全局 Tab：全库范围。 */
    data object Global : ViewerSource

    /** 浏览 Tab 未展开子文件夹：仅当前目录的直接媒体子项（不含子文件夹）。 */
    data class FolderDirect(
        val parentId: Long?,
        /** 系统相册查看时排除引用条目。 */
        val excludeRefs: Boolean = false,
    ) : ViewerSource

    /** 浏览 Tab 展开了子文件夹：当前目录递归范围内的全部媒体。 */
    data class FolderRecursive(val scopeId: Long?) : ViewerSource

    /** 相册详情：该相册所有来源（多源相册）的媒体。 */
    data class Album(val albumId: Long) : ViewerSource

    /** 搜索结果页。 */
    data class Search(val scopeId: Long?, val text: String) : ViewerSource

    /**
     * 筛选 / 标签视图。对应 `repository.taggedMedia`，可同时限定范围、标签、月份、类型，
     * 或限定到某个相册 / 任意相册。
     */
    data class Filter(
        val scopeId: Long?,
        val tagIds: List<Long>,
        val matchAll: Boolean,
        val albumId: Long? = null,
        val inAnyAlbum: Boolean = false,
        val months: List<Int> = emptyList(),
        val types: List<String> = emptyList(),
        /** 仅统计 scopeId 文件夹的直接媒体，不包含子文件夹。 */
        val directOnly: Boolean = false,
        /** 系统相册：使用全机内部存储索引，而非当前媒体库。 */
        val systemScope: Boolean = false,
    ) : ViewerSource

    /** 系统相册详情：指定文件夹的直接普通媒体，使用全机索引。 */
    data class SystemFolderDirect(val parentId: Long) : ViewerSource

    /** 回收站：`.bin` 中的条目，仅支持恢复与彻底删除。 */
    data object Trash : ViewerSource
}
