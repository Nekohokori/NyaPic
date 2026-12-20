package com.nyapic.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class LibraryInfo(
    val rootPath: String,
    val libraryId: String,
    val displayName: String,
    val schemaVersion: Long,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
enum class NodeKind {
    @SerialName("realFolder")
    RealFolder,

    @SerialName("realFile")
    RealFile,

    @SerialName("refFolder")
    RefFolder,

    @SerialName("refFile")
    RefFile;

    val isFolder: Boolean get() = this == RealFolder || this == RefFolder
    val isMedia: Boolean get() = this == RealFile || this == RefFile
    val isVirtual: Boolean get() = this == RefFolder || this == RefFile
}

@Serializable
enum class MediaType {
    @SerialName("image")
    Image,

    @SerialName("video")
    Video,
}

@Serializable
enum class SortField {
    @SerialName("name")
    Name,

    @SerialName("time")
    Time,

    @SerialName("size")
    Size,

    @SerialName("type")
    Type,
}

@Serializable
data class SortSpec(
    val field: SortField = SortField.Name,
    val ascending: Boolean = true,
)

@Serializable
data class BrowseItem(
    val nodeId: Long,
    val parentId: Long? = null,
    val name: String,
    val kind: NodeKind,
    val mediaType: MediaType? = null,
    val physicalPath: String,
    val isRef: Boolean = false,
    val isRefRoot: Boolean = false,
    val missing: Boolean = false,
    /** 位于本地目录/WebDAV 引用内部（或库内引用最终指向外部引用）。 */
    val outsideLibrary: Boolean = false,
    val tagColors: List<Long> = emptyList(),
    val size: Long = 0,
    val mtime: Long = 0,
    val dateTaken: Long? = null,
)

@Serializable
data class MediaItem(
    val nodeId: Long,
    val parentId: Long? = null,
    val name: String,
    val kind: NodeKind,
    val mediaType: MediaType,
    val extension: String = "",
    val physicalPath: String,
    val isRef: Boolean = false,
    val isRefRoot: Boolean = false,
    val missing: Boolean = false,
    /** 位于本地目录/WebDAV 引用内部（或库内引用最终指向外部引用）。 */
    val outsideLibrary: Boolean = false,
    val width: Long? = null,
    val height: Long? = null,
    val durationMs: Long? = null,
    val dateTaken: Long? = null,
    val mtime: Long = 0,
    val size: Long = 0,
    /** 该条目拥有的标签颜色，用于缩略图左上角的标签圆点。 */
    val tagColors: List<Long> = emptyList(),
)

@Serializable
data class AlbumCard(
    val nodeId: Long,
    val name: String,
    val relativePath: String,
    val count: Long,
    val coverNodeId: Long? = null,
    val coverPath: String = "",
    val coverMediaType: MediaType? = null,
    val coverMissing: Boolean = false,
    val isRef: Boolean = false,
)

@Serializable
data class AlbumInfo(
    val id: Long,
    val name: String,
    val sourceCount: Long = 0,
    /** 文件夹来源数量；纯媒体来源不计入。 */
    val folderSourceCount: Long = 0,
    val count: Long = 0,
    val coverNodeId: Long? = null,
    val coverPath: String = "",
    val coverMediaType: MediaType? = null,
    val coverMissing: Boolean = false,
)

@Serializable
data class AlbumSourceInfo(
    val nodeId: Long,
    val name: String,
    val relativePath: String,
    val physicalPath: String = "",
    val kind: NodeKind,
    val isRef: Boolean = false,
    val missing: Boolean = false,
    val count: Long = 0,
    val isPrimary: Boolean = false,
)

@Serializable
data class TagInfo(
    val id: Long,
    val name: String,
    val color: Long,
    val count: Long = 0,
)

@Serializable
data class MediaDetail(
    val item: MediaItem,
    val parentPath: String,
    val tags: List<TagInfo> = emptyList(),
)

@Serializable
data class ReferenceResult(
    val nodeId: Long,
    val name: String,
    val kind: NodeKind,
    val physicalPath: String,
    /** 网络目录引用创建时立即拉取到的条目数，用于向用户反馈是否真的读到了目录内容。 */
    val remoteIndexed: Int = 0,
)

@Serializable
data class Page<T>(
    val items: List<T>,
    val total: Long,
    val offset: Long,
    val limit: Long,
    val hasMore: Boolean,
)

@Serializable
data class ScanSummary(
    val scanned: Long = 0,
    val media: Long = 0,
    val added: Long = 0,
    val updated: Long = 0,
    val removed: Long = 0,
    val errors: List<String> = emptyList(),
    val elapsedMs: Long = 0,
)

@Serializable
data class ThumbResult(
    val path: String,
    val fallback: Boolean,
)

enum class ThemeMode {
    System,
    Light,
    Dark,
}

/** 网络图片搜索结果条目，包含图片地址与可解析的详情信息。 */
data class InternetMedia(
    val imageUrl: String,
    val title: String? = null,
    val pageUrl: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    /** 保存（下载/复制/添加到）时优先尝试的高清原图地址。 */
    val downloadUrl: String? = null,
    /** 是否为视频搜索结果（如 Bilibili 视频）。 */
    val isVideo: Boolean = false,
    /** 视频 BV 号。 */
    val bvid: String? = null,
    /** Bilibili 视频分P/合集条目的 cid，用于精确定位与下载对应选集。 */
    val videoCid: Long? = null,
    /** 视频时长（秒）。 */
    val durationSeconds: Int? = null,
    /** 视频作者 / UP 主。 */
    val author: String? = null,
    /** 可直接播放的视频地址（非 Bilibili 等通用视频源使用）。 */
    val videoUrl: String? = null,
    /** 多图条目的全部图片地址（按展示顺序）；为空时仅展示 imageUrl。 */
    val imageUrls: List<String> = emptyList(),
    /** 图文文章 ID（如 Bilibili 专栏 cv 号），用于进入查看页前懒加载完整图集。 */
    val articleId: String? = null,
    /** 产生该条目的驱动插件 id，用于回调插件解析图集等扩展内容。 */
    val pluginId: String? = null,
)

data class AppSettings(
    val theme: ThemeMode = ThemeMode.Light,
    val showMediaNames: Boolean = true,
    val sort: SortSpec = SortSpec(),
    /** 媒体分组方式（MediaGroupBy 的名称），持久化以免每次进入都重新设置。 */
    val groupBy: String = "None",
    /** 缩略图缓存上限（MB），范围 200MB ~ 4GB，200MB 一档。 */
    val thumbnailCacheLimitMb: Int = 1000,
)

data class LibraryEntry(
    val rootPath: String,
    val displayName: String,
)

/** 回收站条目的节点快照（与 Rust `trash.snapshot` 的 JSON 一一对应）。 */
@Serializable
data class TrashSnapshotNode(
    val id: Long,
    val parentId: Long? = null,
    val parentRel: String = "",
    val relativePath: String,
    val name: String,
    val kind: Int,
    val realPath: String = "",
    val mediaType: String? = null,
    val extension: String = "",
    val size: Long = 0,
    val mtime: Long = 0,
    val dateTaken: Long? = null,
    val width: Long? = null,
    val height: Long? = null,
    val durationMs: Long? = null,
    val refUuid: String? = null,
    val refRootId: Long? = null,
    val isRefRoot: Boolean = false,
    val refLibPath: String? = null,
    val manual: Boolean = false,
)

@Serializable
data class TrashSnapshotTag(
    val nodeId: Long = 0,
    val tagId: Long,
)

@Serializable
data class TrashSnapshot(
    val nodeId: Long,
    val relativePath: String,
    val parentRel: String = "",
    val name: String,
    val kind: Int,
    val realPath: String = "",
    val refLibPath: String? = null,
    val isRefRoot: Boolean = false,
    /** 删除时是否属于库外（永久删除，不进入回收站）。 */
    val outsideLibrary: Boolean = false,
    val nodes: List<TrashSnapshotNode> = emptyList(),
    val tags: List<TrashSnapshotTag> = emptyList(),
)

/** 回收站中的一个条目；物理内容位于库根目录下的 [binRel]。 */
@Serializable
data class TrashEntry(
    val id: String,
    val binRel: String,
    val originalRel: String,
    val parentRel: String = "",
    val name: String,
    val kind: Int,
    val isRef: Boolean,
    /** 物理内容已由 Kotlin 侧移动到远端回收站（WebDAV 库）。 */
    val remote: Boolean = false,
    val deletedAt: Long,
    val snapshot: TrashSnapshot,
)

@Serializable
data class TrashManifest(val entries: List<TrashEntry> = emptyList())

/** 回收站条目的稳定伪 id（仅用于网格选择与查看页定位）。 */
val TrashEntry.itemId: Long get() = id.hashCode().toLong()

/** 将回收站条目转换为可展示的媒体项（物理内容位于库根的 `.bin` 内）。 */
fun TrashEntry.toMediaItem(root: String): MediaItem {
    val node = snapshot.nodes.firstOrNull { it.id == snapshot.nodeId }
    val isFolder = kind == 1 || kind == 3
    val physical = when {
        // WebDAV 库远端回收站条目仍位于服务器 .bin 下，记录库内相对路径供缩略图/查看页流式加载
        remote -> "${binRel.trimStart('/')}/$name"
        // 引用条目没有搬进 .bin：文件夹不预览，文件直接用引用目标的本地绝对路径
        isRef -> if (isFolder) "" else snapshot.realPath.takeIf { it.startsWith("/") }.orEmpty()
        else -> "$root/${binRel.trimStart('/')}/$name"
    }
    return MediaItem(
        nodeId = itemId,
        parentId = null,
        name = name,
        kind = if (isFolder) NodeKind.RealFolder else NodeKind.RealFile,
        mediaType = node?.mediaType?.let { value ->
            MediaType.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
        } ?: MediaType.Image,
        extension = node?.extension.orEmpty(),
        physicalPath = physical,
        // 透传引用标记，使 ThumbnailImage 在右下角画出与相册/浏览页一致的箭头角标
        isRef = isRef,
        isRefRoot = false,
        missing = false,
        size = node?.size ?: 0,
        mtime = deletedAt,
    )
}

/** 删除前对选中条目的分类，用于提示哪些条目不会进入回收站。 */
data class TrashDeletePreview(
    val inLibrary: Int = 0,
    val outOfLibrary: Int = 0,
    val externalRefs: Int = 0,
)

/** 删除结果；[failedNodeIds] 非空表示 WebDAV 移入回收站失败，等待用户确认永久删除。 */
data class TrashDeleteResult(
    val trashed: Int = 0,
    val permanentlyDeleted: Int = 0,
    val failedNames: List<String> = emptyList(),
    val failedNodeIds: List<Long> = emptyList(),
)
