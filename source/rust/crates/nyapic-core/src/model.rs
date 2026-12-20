use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LibraryInfo {
    pub root_path: String,
    pub library_id: String,
    pub display_name: String,
    pub schema_version: i64,
    pub created_at: i64,
    pub updated_at: i64,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum NodeKind {
    RealFolder,
    RealFile,
    RefFolder,
    RefFile,
}

impl NodeKind {
    pub fn as_i64(self) -> i64 {
        match self {
            Self::RealFolder => 1,
            Self::RealFile => 2,
            Self::RefFolder => 3,
            Self::RefFile => 4,
        }
    }

    pub fn from_i64(value: i64) -> Option<Self> {
        match value {
            1 => Some(Self::RealFolder),
            2 => Some(Self::RealFile),
            3 => Some(Self::RefFolder),
            4 => Some(Self::RefFile),
            _ => None,
        }
    }

    pub fn is_folder(self) -> bool {
        matches!(self, Self::RealFolder | Self::RefFolder)
    }

    pub fn is_media(self) -> bool {
        matches!(self, Self::RealFile | Self::RefFile)
    }

    pub fn is_virtual(self) -> bool {
        matches!(self, Self::RefFolder | Self::RefFile)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum MediaType {
    Image,
    Video,
}

impl MediaType {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Image => "image",
            Self::Video => "video",
        }
    }

    pub fn from_str(value: &str) -> Option<Self> {
        match value {
            "image" => Some(Self::Image),
            "video" => Some(Self::Video),
            _ => None,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "lowercase")]
pub enum SortField {
    #[default]
    Name,
    Time,
    Size,
    Type,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SortSpec {
    #[serde(default)]
    pub field: SortField,
    #[serde(default = "default_ascending")]
    pub ascending: bool,
}

fn default_ascending() -> bool {
    true
}

impl Default for SortSpec {
    fn default() -> Self {
        Self {
            field: SortField::Name,
            ascending: true,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BrowseItem {
    pub node_id: i64,
    pub parent_id: Option<i64>,
    pub name: String,
    pub kind: NodeKind,
    pub media_type: Option<MediaType>,
    pub physical_path: String,
    pub is_ref: bool,
    pub is_ref_root: bool,
    pub missing: bool,
    /// 位于本地目录/WebDAV 引用内部（或库内引用最终指向外部引用），删除时永久删除。
    #[serde(default)]
    pub outside_library: bool,
    #[serde(default)]
    pub tag_colors: Vec<i64>,
    pub size: i64,
    pub mtime: i64,
    pub date_taken: Option<i64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MediaItem {
    pub node_id: i64,
    pub parent_id: Option<i64>,
    pub name: String,
    pub kind: NodeKind,
    pub media_type: MediaType,
    pub extension: String,
    pub physical_path: String,
    pub is_ref: bool,
    pub is_ref_root: bool,
    pub missing: bool,
    /// 位于本地目录/WebDAV 引用内部（或库内引用最终指向外部引用），删除时永久删除。
    #[serde(default)]
    pub outside_library: bool,
    pub width: Option<i64>,
    pub height: Option<i64>,
    pub duration_ms: Option<i64>,
    pub date_taken: Option<i64>,
    pub mtime: i64,
    pub size: i64,
    #[serde(default)]
    pub tag_colors: Vec<i64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AlbumCard {
    pub node_id: i64,
    pub name: String,
    pub relative_path: String,
    pub count: i64,
    pub cover_node_id: Option<i64>,
    pub cover_path: String,
    pub cover_media_type: Option<MediaType>,
    pub cover_missing: bool,
    pub is_ref: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AlbumInfo {
    pub id: i64,
    pub name: String,
    pub source_count: i64,
    /// 文件夹来源的数量；纯媒体来源不计入。
    pub folder_source_count: i64,
    pub count: i64,
    pub cover_node_id: Option<i64>,
    pub cover_path: String,
    pub cover_media_type: Option<MediaType>,
    pub cover_missing: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AlbumSourceInfo {
    pub node_id: i64,
    pub name: String,
    pub relative_path: String,
    pub physical_path: String,
    pub kind: NodeKind,
    pub is_ref: bool,
    pub missing: bool,
    pub count: i64,
    /// 是否被指定为该相册的主来源；未指定时以第一个来源为主来源。
    pub is_primary: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TagInfo {
    pub id: i64,
    pub name: String,
    pub color: i64,
    pub count: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MediaDetail {
    pub item: MediaItem,
    pub parent_path: String,
    pub tags: Vec<TagInfo>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReferenceResult {
    pub node_id: i64,
    pub name: String,
    pub kind: NodeKind,
    pub physical_path: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Page<T> {
    pub items: Vec<T>,
    pub total: i64,
    pub offset: i64,
    pub limit: i64,
    pub has_more: bool,
}

impl<T> Page<T> {
    pub fn new(items: Vec<T>, total: i64, offset: i64, limit: i64) -> Self {
        let has_more = offset + (items.len() as i64) < total;
        Self {
            items,
            total,
            offset,
            limit,
            has_more,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ScanSummary {
    pub scanned: i64,
    pub media: i64,
    pub added: i64,
    pub updated: i64,
    pub removed: i64,
    pub errors: Vec<String>,
    pub elapsed_ms: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ThumbResult {
    pub path: String,
    pub fallback: bool,
}
