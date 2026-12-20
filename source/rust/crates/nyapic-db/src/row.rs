use nyapic_core::{BrowseItem, MediaItem, MediaType, NodeKind};
use rusqlite::Row;

#[derive(Debug, Clone)]
pub struct NodeRecord {
    pub id: i64,
    pub parent_id: Option<i64>,
    pub name: String,
    pub kind: NodeKind,
    pub real_path: String,
    pub media_type: Option<MediaType>,
    pub extension: String,
    pub size: i64,
    pub mtime: i64,
    pub date_taken: Option<i64>,
    pub width: Option<i64>,
    pub height: Option<i64>,
    pub duration_ms: Option<i64>,
    pub missing: bool,
    pub ref_uuid: Option<String>,
    pub ref_root_id: Option<i64>,
    /// 引用根的目标物理路径；真实节点为 None（路径按父链推导）。
    pub ref_target: Option<String>,
    pub is_ref_root: bool,
}

pub const NODE_COLUMNS: &str = "n.id, n.parent_id, n.name, n.kind, n.ref_target, \
     n.media_type, n.extension, n.size, n.mtime, n.date_taken, n.width, n.height, \
     n.duration_ms, n.missing, n.ref_uuid, n.ref_root_id, n.is_ref_root";

pub fn node_from_row(row: &Row<'_>) -> rusqlite::Result<NodeRecord> {
    let kind_value: i64 = row.get(3)?;
    let kind = NodeKind::from_i64(kind_value).unwrap_or(NodeKind::RealFile);
    let media_value: Option<String> = row.get(5)?;
    Ok(NodeRecord {
        id: row.get(0)?,
        parent_id: row.get(1)?,
        name: row.get(2)?,
        kind,
        // 存储层不再保存路径，由调用方按父链推导后填回。
        real_path: String::new(),
        media_type: media_value.as_deref().and_then(MediaType::from_str),
        extension: row.get::<_, Option<String>>(6)?.unwrap_or_default(),
        size: row.get(7)?,
        mtime: row.get(8)?,
        date_taken: row.get(9)?,
        width: row.get(10)?,
        height: row.get(11)?,
        duration_ms: row.get(12)?,
        missing: row.get::<_, i64>(13)? != 0,
        ref_uuid: row.get(14)?,
        ref_root_id: row.get(15)?,
        ref_target: row.get(4)?,
        is_ref_root: row.get::<_, i64>(16)? != 0,
    })
}

pub const BROWSE_COLUMNS: &str = "n.id, n.parent_id, n.name, n.kind, n.media_type, '' AS real_path, n.is_ref_root, \
     n.missing, n.size, n.mtime, n.date_taken, n.ref_uuid, \
     (SELECT group_concat(t.color, '|') FROM file_tags ft JOIN tags t ON t.id = ft.tag_id \
      WHERE ft.node_id = n.id)";

pub fn browse_from_row(row: &Row<'_>) -> rusqlite::Result<BrowseItem> {
    let kind_value: i64 = row.get(3)?;
    let kind = NodeKind::from_i64(kind_value).unwrap_or(NodeKind::RealFile);
    let media_value: Option<String> = row.get(4)?;
    let colors: Option<String> = row.get(12)?;
    let tag_colors = colors
        .unwrap_or_default()
        .split('|')
        .filter_map(|value| value.parse::<i64>().ok())
        .collect::<Vec<_>>();
    let is_ref_root = row.get::<_, i64>(6)? != 0;
    let ref_uuid: Option<String> = row.get(11)?;
    Ok(BrowseItem {
        node_id: row.get(0)?,
        parent_id: row.get(1)?,
        name: row.get(2)?,
        kind,
        media_type: media_value.as_deref().and_then(MediaType::from_str),
        physical_path: row.get(5)?,
        // 只有引用根本身显示为“引用”；引用文件夹内部的文件/文件夹按真实内容对待，
        // 它们操作的就是所指向的实际文件。嵌套的引用根仍保留引用身份。
        is_ref: is_ref_root || (kind.is_virtual() && ref_uuid.is_none()),
        is_ref_root,
        missing: row.get::<_, i64>(7)? != 0,
        outside_library: false,
        tag_colors,
        size: row.get(8)?,
        mtime: row.get(9)?,
        date_taken: row.get(10)?,
    })
}

pub const MEDIA_COLUMNS: &str = "n.id, n.parent_id, n.name, n.kind, n.media_type, n.extension, '' AS real_path, \
     n.missing, n.width, n.height, n.duration_ms, n.date_taken, n.mtime, n.size, n.is_ref_root, \
     n.ref_uuid, \
     (SELECT group_concat(t.color, '|') FROM file_tags ft JOIN tags t ON t.id = ft.tag_id \
      WHERE ft.node_id = n.id)";

pub fn media_from_row(row: &Row<'_>) -> rusqlite::Result<MediaItem> {
    let kind_value: i64 = row.get(3)?;
    let kind = NodeKind::from_i64(kind_value).unwrap_or(NodeKind::RealFile);
    // media_type / extension 在表结构中均可为空：旧库或引用条目可能未写入，
    // 此处按可空读取并兜底推断，避免单条坏数据导致整页查询失败。
    let media_value: Option<String> = row.get(4)?;
    let extension: String = row.get::<_, Option<String>>(5)?.unwrap_or_default();
    let media_type = media_value
        .as_deref()
        .and_then(MediaType::from_str)
        .unwrap_or_else(|| {
            if extension.is_empty() {
                MediaType::Image
            } else {
                let probe = std::path::PathBuf::from(format!("file.{extension}"));
                nyapic_core::media::media_type_for_path(&probe).unwrap_or(MediaType::Image)
            }
        });
    let resolved_extension = extension;
    let colors: Option<String> = row.get(16)?;
    let tag_colors = colors
        .unwrap_or_default()
        .split('|')
        .filter_map(|value| value.parse::<i64>().ok())
        .collect::<Vec<_>>();
    let is_ref_root = row.get::<_, i64>(14)? != 0;
    let ref_uuid: Option<String> = row.get(15)?;
    Ok(MediaItem {
        node_id: row.get(0)?,
        parent_id: row.get(1)?,
        name: row.get(2)?,
        kind,
        media_type,
        extension: resolved_extension,
        // 物理路径不再入库，由查询层按父链统一填充。
        physical_path: String::new(),
        is_ref: is_ref_root || (kind.is_virtual() && ref_uuid.is_none()),
        is_ref_root,
        missing: row.get::<_, i64>(7)? != 0,
        outside_library: false,
        width: row.get(8)?,
        height: row.get(9)?,
        duration_ms: row.get(10)?,
        date_taken: row.get(11)?,
        mtime: row.get(12)?,
        size: row.get(13)?,
        tag_colors,
    })
}
