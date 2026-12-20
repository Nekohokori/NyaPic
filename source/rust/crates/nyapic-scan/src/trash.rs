//! 回收站所需的“条目快照”与“还原”能力。
//!
//! 物理移动（本地 fs::rename / WebDAV MOVE）由 Kotlin 侧完成，本模块只负责：
//! - 删除前把节点子树与标签快照成可序列化的 JSON；
//! - 还原时按快照把节点与标签写回数据库。
//!
//! 邻接表模型下，节点身份为 id；快照保存原始 parent_id 关系，还原时用
//! “旧 id → 新 id”的映射重建父子关系。顶层父目录若已不存在，按路径补齐。

use std::collections::HashMap;
use std::path::Path;

use nyapic_core::{AppError, MediaType, NodeKind, Result};
use nyapic_db::{LibraryDb, NodeUpsert};
use rusqlite::OptionalExtension;
use serde::{Deserialize, Serialize};
use serde_json::Value;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TrashNode {
    pub id: i64,
    #[serde(default)]
    pub parent_id: Option<i64>,
    pub relative_path: String,
    pub name: String,
    pub kind: i64,
    #[serde(default)]
    pub real_path: String,
    #[serde(default)]
    pub media_type: Option<String>,
    #[serde(default)]
    pub extension: String,
    #[serde(default)]
    pub size: i64,
    #[serde(default)]
    pub mtime: i64,
    #[serde(default)]
    pub date_taken: Option<i64>,
    #[serde(default)]
    pub width: Option<i64>,
    #[serde(default)]
    pub height: Option<i64>,
    #[serde(default)]
    pub duration_ms: Option<i64>,
    #[serde(default)]
    pub ref_uuid: Option<String>,
    #[serde(default)]
    pub ref_root_id: Option<i64>,
    #[serde(default)]
    pub is_ref_root: bool,
    #[serde(default)]
    pub ref_lib_path: Option<String>,
    #[serde(default)]
    pub manual: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TrashTag {
    pub node_id: i64,
    pub tag_id: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TrashSnapshot {
    pub node_id: i64,
    pub relative_path: String,
    #[serde(default)]
    pub parent_rel: String,
    pub name: String,
    pub kind: i64,
    #[serde(default)]
    pub real_path: String,
    #[serde(default)]
    pub ref_lib_path: Option<String>,
    #[serde(default)]
    pub is_ref_root: bool,
    /// 位于本地目录/WebDAV 引用内部（或库内引用最终指向外部引用）时删除不进入回收站。
    #[serde(default)]
    pub outside_library: bool,
    pub nodes: Vec<TrashNode>,
    pub tags: Vec<TrashTag>,
}

/// 读取节点子树的快照，并从索引中移除这些条目的标签（物理文件不动）。
/// 调用方应在成功把物理内容移入回收站之后再调用，避免移动失败却先丢了标签。
pub fn snapshot(root: impl AsRef<Path>, node_id: i64, detach: bool) -> Result<Value> {
    let db = LibraryDb::open(root.as_ref())?;
    let conn = db.conn();
    let top_path = db.relative_path_of(node_id)?;
    let parent_rel = db.parent_relative_path(node_id)?;
    let mut stmt = conn
        .prepare(
            "WITH RECURSIVE sub(id, path) AS (\
               SELECT id, ?2 FROM nodes WHERE id = ?1 \
               UNION ALL SELECT c.id, sub.path || '/' || c.name \
                 FROM nodes c JOIN sub ON c.parent_id = sub.id\
             ) \
             SELECT n.id, n.parent_id, sub.path, n.name, n.kind, COALESCE(n.ref_target, ''), \
                    n.media_type, n.extension, n.size, n.mtime, n.date_taken, n.width, \
                    n.height, n.duration_ms, n.ref_uuid, n.ref_root_id, n.is_ref_root, \
                    n.ref_lib_path, n.manual \
             FROM nodes n JOIN sub ON n.id = sub.id",
        )
        .map_err(|error| AppError::Db(error.to_string()))?;
    let rows = stmt
        .query_map(rusqlite::params![node_id, top_path], |row| {
            Ok(TrashNode {
                id: row.get(0)?,
                parent_id: row.get(1)?,
                relative_path: row.get(2)?,
                name: row.get(3)?,
                kind: row.get(4)?,
                real_path: row.get(5)?,
                media_type: row.get(6)?,
                extension: row.get::<_, Option<String>>(7)?.unwrap_or_default(),
                size: row.get(8)?,
                mtime: row.get(9)?,
                date_taken: row.get(10)?,
                width: row.get(11)?,
                height: row.get(12)?,
                duration_ms: row.get(13)?,
                ref_uuid: row.get(14)?,
                ref_root_id: row.get(15)?,
                is_ref_root: row.get::<_, i64>(16)? != 0,
                ref_lib_path: row.get(17)?,
                manual: row.get::<_, i64>(18)? != 0,
            })
        })
        .map_err(|error| AppError::Db(error.to_string()))?;

    let mut nodes = Vec::new();
    for row in rows {
        nodes.push(row.map_err(|error| AppError::Db(error.to_string()))?);
    }
    if nodes.is_empty() {
        return Err(AppError::Msg("条目不存在".to_string()));
    }
    // 顶层在前，便于顺序还原
    nodes.sort_by_key(|node| node.relative_path.matches('/').count());

    let mut tags = Vec::new();
    let mut delete_tag = conn
        .prepare("DELETE FROM file_tags WHERE node_id = ?1")
        .map_err(|error| AppError::Db(error.to_string()))?;
    for node in &nodes {
        let mut stmt = conn
            .prepare("SELECT tag_id FROM file_tags WHERE node_id = ?1")
            .map_err(|error| AppError::Db(error.to_string()))?;
        let rows = stmt
            .query_map([node.id], |row| row.get::<_, i64>(0))
            .map_err(|error| AppError::Db(error.to_string()))?;
        for row in rows {
            tags.push(TrashTag {
                node_id: node.id,
                tag_id: row.map_err(|error| AppError::Db(error.to_string()))?,
            });
        }
        // 标签随条目进入回收站，避免计数仍停留在原节点
        if detach {
            delete_tag
                .execute([node.id])
                .map_err(|error| AppError::Db(error.to_string()))?;
        }
    }

    let top = nodes
        .iter()
        .find(|node| node.id == node_id)
        .ok_or_else(|| AppError::Msg("条目不存在".to_string()))?;
    // 快照里的物理路径必须是有效路径：real_path 列只是冗余缓存，
    // 顶层条目按父链重新推导后再交给调用方做物理移动。
    let top_real = db
        .effective_real_path(node_id)?
        .unwrap_or_else(|| top.real_path.clone());
    let outside_library = if top.is_ref_root {
        false
    } else {
        db.node_is_external(node_id)?
    };
    let value = serde_json::to_value(TrashSnapshot {
        node_id: top.id,
        relative_path: top.relative_path.clone(),
        parent_rel,
        name: top.name.clone(),
        kind: top.kind,
        real_path: top_real,
        ref_lib_path: top.ref_lib_path.clone(),
        is_ref_root: top.is_ref_root,
        outside_library,
        nodes,
        tags,
    })
    .map_err(|error| AppError::Msg(error.to_string()))?;
    Ok(value)
}

/// 按快照把节点与标签写回数据库；物理内容必须已经由调用方还原到原位置。
pub fn restore_snapshot(root: impl AsRef<Path>, value: &Value) -> Result<()> {
    let snapshot: TrashSnapshot =
        serde_json::from_value(value.clone()).map_err(|error| AppError::Msg(error.to_string()))?;
    let mut db = LibraryDb::open(root.as_ref())?;

    let mut new_id_by_old: HashMap<i64, i64> = HashMap::new();

    let mut ordered = snapshot.nodes.clone();
    ordered.sort_by_key(|node| node.relative_path.matches('/').count());
    let top_node = ordered
        .iter()
        .find(|node| node.id == snapshot.node_id)
        .or_else(|| ordered.first());
    // 顶层父目录优先挂回快照记录的原始父节点：同名真实文件夹与引用文件夹并存时，
    // 仅按名称查找会选到真实文件夹，导致引用节点被挂错位置形成重复条目。
    let top_parent_id = match top_node.and_then(|node| node.parent_id) {
        Some(parent_id) if db.node_by_id(parent_id)?.is_some() => Some(parent_id),
        _ => {
            let ref_uuid = top_node
                .filter(|node| node.ref_uuid.is_some() && !node.is_ref_root)
                .and_then(|node| node.ref_uuid.as_deref());
            if snapshot.parent_rel.is_empty() {
                None
            } else {
                ensure_parent_chain(&mut db, &snapshot.parent_rel, ref_uuid)?
            }
        }
    };
    for node in &ordered {
        // 顶层节点挂到“原父目录（可能已重建）”；其余节点按旧 parent_id 映射。
        let parent_id = if node.id == snapshot.node_id {
            top_parent_id
        } else {
            node.parent_id
                .and_then(|parent| new_id_by_old.get(&parent).copied())
                .or(top_parent_id)
        };
        let kind = NodeKind::from_i64(node.kind)
            .ok_or_else(|| AppError::Msg("未知的节点类型".to_string()))?;
        let media_type = node
            .media_type
            .as_deref()
            .and_then(MediaType::from_str);
        // 引用根的目标位置从快照恢复；真实节点不再存储路径。
        let ref_target = if node.is_ref_root {
            Some(node.real_path.clone())
        } else {
            None
        };
        // 引用根 id 可能是旧 id：已还原的映射到新 id，根自身稍后由
        // set_ref_root_self 修正。
        let ref_root_id = node
            .ref_root_id
            .map(|old| new_id_by_old.get(&old).copied().unwrap_or(old));
        let upsert = NodeUpsert {
            parent_id,
            name: node.name.clone(),
            kind,
            media_type,
            extension: node.extension.clone(),
            size: node.size,
            mtime: node.mtime,
            date_taken: node.date_taken,
            width: node.width,
            height: node.height,
            duration_ms: node.duration_ms,
            ref_uuid: node.ref_uuid.clone(),
            ref_root_id,
            ref_target,
            is_ref_root: node.is_ref_root,
        };
        let new_id = db.upsert_node(&upsert)?;
        if node.is_ref_root {
            db.set_ref_root_self(new_id)?;
        }
        // upsert_node 不包含这两个字段，单独补写
        db.conn()
            .execute(
                "UPDATE nodes SET ref_lib_path = ?2, manual = ?3 WHERE id = ?1",
                rusqlite::params![new_id, node.ref_lib_path, i64::from(node.manual)],
            )
            .map_err(|error| AppError::Db(error.to_string()))?;
        new_id_by_old.insert(node.id, new_id);
    }

    for tag in &snapshot.tags {
        let Some(node_id) = new_id_by_old.get(&tag.node_id).copied() else {
            continue;
        };
        db.conn()
            .execute(
                "INSERT OR IGNORE INTO file_tags(node_id, tag_id) VALUES (?1, ?2)",
                rusqlite::params![node_id, tag.tag_id],
            )
            .map_err(|error| AppError::Db(error.to_string()))?;
    }
    db.touch_library()?;
    Ok(())
}

/// 确保父目录链存在，返回最深一级的节点 id。
/// [ref_uuid] 非空时表示顶层节点属于某个引用子树，路径上的引用节点按 ref_uuid
/// 精确匹配（避免与同名真实文件夹混淆），缺失的中间目录按引用文件夹补齐。
fn ensure_parent_chain(
    db: &mut LibraryDb,
    parent_rel: &str,
    ref_uuid: Option<&str>,
) -> Result<Option<i64>> {
    let mut current_id: Option<i64> = None;
    let mut ref_root_id: Option<i64> = None;
    for segment in parent_rel.split('/').filter(|value| !value.is_empty()) {
        let by_ref: Option<i64> = match ref_uuid {
            Some(uuid) => db
                .conn()
                .query_row(
                    "SELECT id FROM nodes WHERE parent_id IS ?1 AND name = ?2 \
                     AND ref_uuid = ?3 LIMIT 1",
                    rusqlite::params![current_id, segment, uuid],
                    |row| row.get(0),
                )
                .optional()
                .map_err(|error| AppError::Db(error.to_string()))?,
            None => None,
        };
        let existing = if by_ref.is_some() {
            by_ref
        } else if ref_root_id.is_some() {
            // 已进入引用子树，不能再回退匹配同名的真实节点
            None
        } else {
            db.child_id_by_name(current_id, segment)?
        };
        if let Some(id) = existing {
            if ref_root_id.is_none() {
                if let (Some(uuid), Some(node)) = (ref_uuid, db.node_by_id(id)?) {
                    if node.is_ref_root && node.ref_uuid.as_deref() == Some(uuid) {
                        ref_root_id = Some(id);
                    }
                }
            }
            current_id = Some(id);
            continue;
        }
        let node = if let Some(root_id) = ref_root_id {
            NodeUpsert {
                parent_id: current_id,
                name: segment.to_string(),
                kind: NodeKind::RefFolder,
                media_type: None,
                extension: String::new(),
                size: 0,
                mtime: 0,
                date_taken: None,
                width: None,
                height: None,
                duration_ms: None,
                ref_uuid: ref_uuid.map(|value| value.to_string()),
                ref_root_id: Some(root_id),
                ref_target: None,
                is_ref_root: false,
            }
        } else {
            NodeUpsert::real_folder(current_id, segment.to_string(), 0)
        };
        current_id = Some(db.upsert_node(&node)?);
    }
    Ok(current_id)
}
