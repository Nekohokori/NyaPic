use nyapic_core::{
    media::unix_ms_now,
    MediaType, NodeKind, Result,
};
use rusqlite::{params_from_iter, OptionalExtension, Transaction};
use std::collections::{HashMap, HashSet};
use std::path::Path;

use crate::row::{node_from_row, NodeRecord, NODE_COLUMNS};
use crate::schema::DbExt;
use crate::LibraryDb;

#[derive(Debug, Clone)]
struct LocInfo {
    parent_id: Option<i64>,
    is_ref_root: bool,
    ref_lib_path: Option<String>,
}

#[derive(Debug, Clone)]
pub struct NodeUpsert {
    pub parent_id: Option<i64>,
    pub name: String,
    pub kind: NodeKind,
    pub media_type: Option<MediaType>,
    pub extension: String,
    pub size: i64,
    pub mtime: i64,
    pub date_taken: Option<i64>,
    pub width: Option<i64>,
    pub height: Option<i64>,
    pub duration_ms: Option<i64>,
    pub ref_uuid: Option<String>,
    pub ref_root_id: Option<i64>,
    /// 引用根的目标物理路径/URL；真实节点为 None。
    pub ref_target: Option<String>,
    pub is_ref_root: bool,
}

impl NodeUpsert {
    pub fn real_folder(parent_id: Option<i64>, name: String, mtime: i64) -> Self {
        Self {
            parent_id,
            name,
            kind: NodeKind::RealFolder,
            media_type: None,
            extension: String::new(),
            size: 0,
            mtime,
            date_taken: None,
            width: None,
            height: None,
            duration_ms: None,
            ref_uuid: None,
            ref_root_id: None,
            ref_target: None,
            is_ref_root: false,
        }
    }

    pub fn foldered_file(
        parent_id: Option<i64>,
        name: String,
        size: i64,
        mtime: i64,
        media_type: Option<MediaType>,
        extension: String,
        ref_uuid: Option<String>,
        ref_root_id: Option<i64>,
    ) -> Self {
        let kind = if ref_uuid.is_some() {
            NodeKind::RefFile
        } else {
            NodeKind::RealFile
        };
        Self {
            parent_id,
            name,
            kind,
            media_type,
            extension,
            size,
            mtime,
            date_taken: None,
            width: None,
            height: None,
            duration_ms: None,
            ref_uuid,
            ref_root_id,
            ref_target: None,
            is_ref_root: false,
        }
    }
}

/// 拼接物理路径前缀与子项名称，兼容空前缀、远端 URL 的结尾斜杠。
fn join_real_path(base: &str, name: &str) -> String {
    if base.is_empty() {
        name.to_string()
    } else if base.ends_with('/') {
        format!("{base}{name}")
    } else {
        format!("{base}/{name}")
    }
}

impl LibraryDb {
    pub fn begin(&self) -> Result<Transaction<'_>> {
        self.conn.unchecked_transaction().db()
    }

    pub fn set_ref_root_self(&self, node_id: i64) -> Result<()> {
        self.conn
            .execute(
                "UPDATE nodes SET ref_root_id = ?1 WHERE id = ?1",
                [node_id],
            )
            .db()?;
        Ok(())
    }

    pub fn set_node_missing(&self, node_id: i64, missing: bool) -> Result<()> {
        self.conn
            .execute(
                "UPDATE nodes SET missing = ?2 WHERE id = ?1",
                rusqlite::params![node_id, i64::from(missing)],
            )
            .db()?;
        Ok(())
    }

    /// 库内真实节点是否使用库内相对路径（WebDAV 创建的库）。
    /// 纯邻接表下不再依赖节点存储的路径，改为按库标识文件判断。
    pub fn uses_relative_paths(&self) -> Result<bool> {
        Ok(self.root.join("webdav.json").is_file())
    }

    pub fn update_node_file_state(
        &self,
        node_id: i64,
        size: i64,
        mtime: i64,
        missing: bool,
    ) -> Result<()> {
        self.conn
            .execute(
                "UPDATE nodes SET size = ?2, mtime = ?3, missing = ?4 WHERE id = ?1",
                rusqlite::params![node_id, size, mtime, i64::from(missing)],
            )
            .db()?;
        Ok(())
    }

    pub fn mark_reference_missing(&self, reference_uuid: &str, missing: bool) -> Result<()> {
        self.conn
            .execute(
                "UPDATE nodes SET missing = ?2 WHERE ref_uuid = ?1",
                rusqlite::params![reference_uuid, i64::from(missing)],
            )
            .db()?;
        Ok(())
    }

    pub fn update_node_media_meta(
        &self,
        node_id: i64,
        width: Option<i64>,
        height: Option<i64>,
        duration_ms: Option<i64>,
        date_taken: Option<i64>,
    ) -> Result<()> {
        self.conn
            .execute(
                "UPDATE nodes SET width = ?2, height = ?3, duration_ms = ?4, \
                 date_taken = COALESCE(?5, date_taken) WHERE id = ?1",
                rusqlite::params![node_id, width, height, duration_ms, date_taken],
            )
            .db()?;
        Ok(())
    }

    /// 在同一父目录下按名称查找直接子节点。
    /// 引用节点（ref_uuid 非空）与真实节点各自独立，优先返回真实节点。
    pub fn child_id_by_name(&self, parent_id: Option<i64>, name: &str) -> Result<Option<i64>> {
        Ok(self
            .conn
            .query_row(
                "SELECT id FROM nodes WHERE parent_id IS ?1 AND name = ?2 \
                 ORDER BY (ref_uuid IS NULL) DESC, id ASC LIMIT 1",
                rusqlite::params![parent_id, name],
                |row| row.get(0),
            )
            .optional()
            .db()?)
    }

    /// 按邻接表插入或更新节点。
    /// 身份键为 (parent_id, name, ref_uuid)：真实节点 ref_uuid 为 NULL；
    /// 每个引用根有独立 uuid，因此同一目录下允许同名引用共存。
    pub fn upsert_node(&self, node: &NodeUpsert) -> Result<i64> {
        let existing: Option<i64> = self
            .conn
            .query_row(
                "SELECT id FROM nodes WHERE parent_id IS ?1 AND name = ?2 \
                 AND ((ref_uuid IS NULL AND ?3 IS NULL) OR ref_uuid = ?3) LIMIT 1",
                rusqlite::params![node.parent_id, node.name, node.ref_uuid],
                |row| row.get(0),
            )
            .optional()
            .db()?;
        if let Some(id) = existing {
            self.conn
                .execute(
                    "UPDATE nodes SET kind = ?2, ref_target = ?3, media_type = ?4, \
                     extension = ?5, size = ?6, mtime = ?7, \
                     date_taken = COALESCE(?8, date_taken), \
                     width = COALESCE(?9, width), height = COALESCE(?10, height), \
                     duration_ms = COALESCE(?11, duration_ms), missing = 0, \
                     ref_uuid = ?12, ref_root_id = ?13, is_ref_root = ?14 WHERE id = ?1",
                    rusqlite::params![
                        id,
                        node.kind.as_i64(),
                        node.ref_target,
                        node.media_type.map(|value| value.as_str()),
                        node.extension,
                        node.size,
                        node.mtime,
                        node.date_taken,
                        node.width,
                        node.height,
                        node.duration_ms,
                        node.ref_uuid,
                        node.ref_root_id,
                        i64::from(node.is_ref_root),
                    ],
                )
                .db()?;
            return Ok(id);
        }
        self.conn
            .execute(
                "INSERT INTO nodes (parent_id, name, kind, ref_target, media_type, \
                 extension, size, mtime, date_taken, width, height, duration_ms, missing, ref_uuid, \
                 ref_root_id, is_ref_root, created_at) \
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, 0, ?13, ?14, ?15, ?16)",
                rusqlite::params![
                    node.parent_id,
                    node.name,
                    node.kind.as_i64(),
                    node.ref_target,
                    node.media_type.map(|value| value.as_str()),
                    node.extension,
                    node.size,
                    node.mtime,
                    node.date_taken,
                    node.width,
                    node.height,
                    node.duration_ms,
                    node.ref_uuid,
                    node.ref_root_id,
                    i64::from(node.is_ref_root),
                    unix_ms_now(),
                ],
            )
            .db()?;
        Ok(self.conn.last_insert_rowid())
    }

    /// 计算节点的物化相对路径（仅用于展示/外部接口，不作为存储模型）。
    pub fn relative_path_of(&self, node_id: i64) -> Result<String> {
        let mut parts: Vec<String> = Vec::new();
        let mut current = self.node_by_id_raw(node_id)?;
        let mut guard = 0;
        while let Some(node) = current {
            guard += 1;
            if guard > 512 {
                break;
            }
            parts.push(node.name.clone());
            current = match node.parent_id {
                Some(parent) => self.node_by_id_raw(parent)?,
                None => None,
            };
        }
        parts.reverse();
        Ok(parts.join("/"))
    }

    /// 读取节点的原始行（`real_path` 为存储值，非推导结果）。
    pub fn node_by_id_raw(&self, id: i64) -> Result<Option<NodeRecord>> {
        Ok(self
            .conn
            .query_row(
                &format!("SELECT {NODE_COLUMNS} FROM nodes n WHERE n.id = ?1"),
                [id],
                node_from_row,
            )
            .optional()
            .db()?)
    }

    /// 节点的有效物理路径。
    ///
    /// 纯邻接表：真实节点不存路径，顶层节点由「库根目录 + 名称」得到、
    /// 其余节点由父节点路径 + 名称推导；只有引用根需要 ref_target（目标路径）。
    pub fn effective_real_path(&self, node_id: i64) -> Result<Option<String>> {
        let mut names: Vec<String> = Vec::new();
        let mut current = self.node_by_id_raw(node_id)?;
        let mut guard = 0;
        while let Some(node) = current {
            guard += 1;
            if guard > 512 {
                return Ok(None);
            }
            if node.is_ref_root {
                let mut path = node.ref_target.clone().unwrap_or_default();
                for name in names.iter().rev() {
                    path = join_real_path(&path, name);
                }
                return Ok(Some(path));
            }
            if node.parent_id.is_none() {
                let mut path = self.top_level_base(&node.name)?;
                for name in names.iter().rev() {
                    path = join_real_path(&path, name);
                }
                return Ok(Some(path));
            }
            names.push(node.name.clone());
            current = self.node_by_id_raw(node.parent_id.unwrap())?;
        }
        Ok(None)
    }

    /// 库顶层节点的物理基准：WebDAV 库为库内相对路径，本地库为库根 + 名称。
    fn top_level_base(&self, name: &str) -> Result<String> {
        if self.uses_relative_paths()? {
            Ok(name.to_string())
        } else {
            Ok(self.root.join(name).to_string_lossy().to_string())
        }
    }

    /// 批量计算有效物理路径：一次递归向上取出全部祖先，避免逐节点查询。
    pub fn effective_real_paths(&self, ids: &[i64]) -> Result<HashMap<i64, String>> {
        let relative_style = self.uses_relative_paths()?;
        let mut rows: HashMap<i64, (Option<i64>, String, Option<String>, bool)> = HashMap::new();
        for chunk in ids.chunks(400) {
            if chunk.is_empty() {
                continue;
            }
            let placeholders = std::iter::repeat("?")
                .take(chunk.len())
                .collect::<Vec<_>>()
                .join(",");
            let sql = format!(
                "WITH RECURSIVE chain(id, parent_id, name, ref_target, is_ref_root) AS (\
                   SELECT id, parent_id, name, ref_target, is_ref_root FROM nodes \
                     WHERE id IN ({placeholders}) \
                   UNION \
                   SELECT p.id, p.parent_id, p.name, p.ref_target, p.is_ref_root \
                     FROM nodes p JOIN chain c ON p.id = c.parent_id\
                 ) SELECT id, parent_id, name, ref_target, is_ref_root FROM chain"
            );
            let mut stmt = self.conn.prepare(&sql).db()?;
            let mapped = stmt
                .query_map(params_from_iter(chunk.iter()), |row| {
                    Ok((
                        row.get::<_, i64>(0)?,
                        row.get::<_, Option<i64>>(1)?,
                        row.get::<_, String>(2)?,
                        row.get::<_, Option<String>>(3)?,
                        row.get::<_, i64>(4)? != 0,
                    ))
                })
                .db()?;
            for row in mapped {
                let (id, parent, name, ref_target, is_ref_root) = row.db()?;
                rows.insert(id, (parent, name, ref_target, is_ref_root));
            }
        }

        let mut out: HashMap<i64, String> = HashMap::with_capacity(ids.len());
        for &id in ids {
            if out.contains_key(&id) {
                continue;
            }
            let mut stack: Vec<i64> = Vec::new();
            let mut current = Some(id);
            let mut guard = 0;
            while let Some(cid) = current {
                if out.contains_key(&cid) {
                    break;
                }
                guard += 1;
                if guard > 512 {
                    break;
                }
                let Some((parent, name, ref_target, is_ref_root)) = rows.get(&cid) else {
                    break;
                };
                stack.push(cid);
                if *is_ref_root {
                    out.insert(cid, ref_target.clone().unwrap_or_default());
                    stack.pop();
                    break;
                }
                if parent.is_none() {
                    let base = if relative_style {
                        name.clone()
                    } else {
                        self.root.join(name).to_string_lossy().to_string()
                    };
                    out.insert(cid, base);
                    stack.pop();
                    break;
                }
                current = *parent;
            }
            while let Some(cid) = stack.pop() {
                if out.contains_key(&cid) {
                    continue;
                }
                let Some((parent, name, _ref_target, _is_ref_root)) = rows.get(&cid) else {
                    continue;
                };
                let base = parent
                    .and_then(|value| out.get(&value).cloned())
                    .unwrap_or_default();
                out.insert(cid, join_real_path(&base, name));
            }
        }
        Ok(out)
    }

    /// 按库内相对路径查找节点（逐级按 parent_id + name 下钻）。
    pub fn node_by_relative_path(&self, relative_path: &str) -> Result<Option<NodeRecord>> {
        let mut parent_id: Option<i64> = None;
        let mut found: Option<i64> = None;
        for segment in relative_path.split('/').filter(|value| !value.is_empty()) {
            let id = match self.child_id_by_name(parent_id, segment)? {
                Some(id) => id,
                None => return Ok(None),
            };
            found = Some(id);
            parent_id = Some(id);
        }
        // 只对最终命中的节点推导有效路径，中间层级用原始行避免重复向上遍历。
        match found {
            Some(id) => self.node_by_id(id),
            None => Ok(None),
        }
    }

    /// 批量判断节点是否位于媒体库外（本地目录/WebDAV 引用内部，或库内引用最终指向外部引用）。
    /// 引用根本身返回 false（删除引用本身走回收站）。
    pub fn external_flags(&self, ids: &[i64]) -> Result<HashMap<i64, bool>> {
        let mut map: HashMap<i64, LocInfo> = HashMap::new();
        self.load_loc_chains(ids, &mut map)?;
        let mut cache: HashMap<i64, bool> = HashMap::new();
        let mut out = HashMap::with_capacity(ids.len());
        for &id in ids {
            let value = match map.get(&id) {
                Some(info) if info.is_ref_root => false,
                Some(_) => self.classify_external_node(
                    id,
                    &mut map,
                    &mut cache,
                    &mut HashSet::new(),
                )?,
                None => false,
            };
            out.insert(id, value);
        }
        Ok(out)
    }

    pub fn node_is_external(&self, node_id: i64) -> Result<bool> {
        let mut flags = self.external_flags(&[node_id])?;
        Ok(flags.remove(&node_id).unwrap_or(false))
    }

    fn load_loc_chains(
        &self,
        ids: &[i64],
        map: &mut HashMap<i64, LocInfo>,
    ) -> Result<()> {
        for chunk in ids.chunks(400) {
            if chunk.is_empty() {
                continue;
            }
            let placeholders = std::iter::repeat("?")
                .take(chunk.len())
                .collect::<Vec<_>>()
                .join(",");
            let sql = format!(
                "WITH RECURSIVE chain(id, parent_id, is_ref_root, ref_lib_path) AS (\
                   SELECT id, parent_id, is_ref_root, ref_lib_path FROM nodes \
                     WHERE id IN ({placeholders}) \
                   UNION \
                   SELECT p.id, p.parent_id, p.is_ref_root, p.ref_lib_path \
                     FROM nodes p JOIN chain c ON p.id = c.parent_id\
                 ) SELECT id, parent_id, is_ref_root, ref_lib_path FROM chain"
            );
            let mut stmt = self.conn.prepare(&sql).db()?;
            let rows = stmt
                .query_map(params_from_iter(chunk.iter()), |row| {
                    Ok((
                        row.get::<_, i64>(0)?,
                        row.get::<_, Option<i64>>(1)?,
                        row.get::<_, i64>(2)? != 0,
                        row.get::<_, Option<String>>(3)?,
                    ))
                })
                .db()?;
            for row in rows {
                let (id, parent_id, is_ref_root, ref_lib_path) = row.db()?;
                map.insert(
                    id,
                    LocInfo {
                        parent_id,
                        is_ref_root,
                        ref_lib_path,
                    },
                );
            }
        }
        Ok(())
    }

    fn classify_external_node(
        &self,
        node_id: i64,
        map: &mut HashMap<i64, LocInfo>,
        cache: &mut HashMap<i64, bool>,
        visiting: &mut HashSet<i64>,
    ) -> Result<bool> {
        if let Some(value) = cache.get(&node_id) {
            return Ok(*value);
        }
        if !visiting.insert(node_id) {
            return Ok(false);
        }
        if !map.contains_key(&node_id) {
            self.load_loc_chains(&[node_id], map)?;
        }
        let result = match map.get(&node_id).cloned() {
            None => false,
            Some(start) if start.is_ref_root => {
                self.classify_ref_root(node_id, map, cache, visiting)?
            }
            Some(start) => {
                let mut current = start.parent_id;
                let mut found_root: Option<i64> = None;
                let mut guard = 0;
                while let Some(cid) = current {
                    guard += 1;
                    if guard > 512 {
                        break;
                    }
                    if !map.contains_key(&cid) {
                        self.load_loc_chains(&[cid], map)?;
                    }
                    let Some(info) = map.get(&cid).cloned() else {
                        break;
                    };
                    if info.is_ref_root {
                        found_root = Some(cid);
                        break;
                    }
                    current = info.parent_id;
                }
                match found_root {
                    Some(root_id) => {
                        self.classify_ref_root(root_id, map, cache, visiting)?
                    }
                    None => false,
                }
            }
        };
        visiting.remove(&node_id);
        cache.insert(node_id, result);
        Ok(result)
    }

    /// 引用根是否属于库外：本地目录/WebDAV 引用恒为库外；
    /// 库内引用按其指向的目标节点继续判定（目标也可能位于外部引用内）。
    fn classify_ref_root(
        &self,
        root_id: i64,
        map: &mut HashMap<i64, LocInfo>,
        cache: &mut HashMap<i64, bool>,
        visiting: &mut HashSet<i64>,
    ) -> Result<bool> {
        let lib_path = map
            .get(&root_id)
            .and_then(|info| info.ref_lib_path.clone())
            .filter(|value| !value.trim().is_empty());
        let Some(lib_path) = lib_path else {
            return Ok(true);
        };
        match self.node_by_relative_path(&lib_path)? {
            Some(target) => {
                if !map.contains_key(&target.id) {
                    self.load_loc_chains(&[target.id], map)?;
                }
                self.classify_external_node(target.id, map, cache, visiting)
            }
            None => Ok(false),
        }
    }

    /// 全库节点及其物化相对路径（用于扫描对账）。
    pub fn all_nodes_with_paths(&self) -> Result<Vec<(NodeRecord, String)>> {
        let sql = format!(
            "WITH RECURSIVE sub(id, path) AS (\
               SELECT id, name FROM nodes WHERE parent_id IS NULL \
               UNION ALL SELECT c.id, sub.path || '/' || c.name \
                 FROM nodes c JOIN sub ON c.parent_id = sub.id\
             ) SELECT {NODE_COLUMNS}, sub.path FROM nodes n JOIN sub ON n.id = sub.id"
        );
        let mut stmt = self.conn.prepare(&sql).db()?;
        let rows = stmt
            .query_map([], |row| {
                Ok((node_from_row(row)?, row.get::<_, String>(17)?))
            })
            .db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        Ok(items)
    }

    /// 以 [root_id] 为根，返回子树节点及其物化相对路径。
    /// [anchor] 为根节点的完整库内相对路径，子节点在此基础上拼接。
    pub fn subtree_nodes_with_paths(
        &self,
        root_id: i64,
        anchor: &str,
    ) -> Result<Vec<(NodeRecord, String)>> {
        let sql = format!(
            "WITH RECURSIVE sub(id, path) AS (\
               SELECT id, ?2 FROM nodes WHERE id = ?1 \
               UNION ALL SELECT c.id, sub.path || '/' || c.name \
                 FROM nodes c JOIN sub ON c.parent_id = sub.id\
             ) SELECT {NODE_COLUMNS}, sub.path FROM nodes n JOIN sub ON n.id = sub.id"
        );
        let mut stmt = self.conn.prepare(&sql).db()?;
        let rows = stmt
            .query_map(rusqlite::params![root_id, anchor], |row| {
                Ok((node_from_row(row)?, row.get::<_, String>(17)?))
            })
            .db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        Ok(items)
    }

    pub fn node_ids_in_subtree(&self, node_id: i64) -> Result<Vec<i64>> {
        let mut stmt = self
            .conn
            .prepare(
                "WITH RECURSIVE sub(id) AS (\
                   SELECT id FROM nodes WHERE id = ?1 \
                   UNION ALL SELECT c.id FROM nodes c JOIN sub s ON c.parent_id = s.id\
                 ) SELECT id FROM sub",
            )
            .db()?;
        let rows = stmt.query_map([node_id], |row| row.get::<_, i64>(0)).db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        Ok(items)
    }

    /// [child_id] 是否位于 [ancestor_id] 的子树中（含自身）。
    pub fn is_in_subtree(&self, child_id: i64, ancestor_id: i64) -> Result<bool> {
        let mut current = Some(child_id);
        let mut guard = 0;
        while let Some(id) = current {
            if id == ancestor_id {
                return Ok(true);
            }
            guard += 1;
            if guard > 512 {
                break;
            }
            current = self.node_by_id(id)?.and_then(|node| node.parent_id);
        }
        Ok(false)
    }

    pub fn delete_nodes(&self, ids: &[i64]) -> Result<()> {
        for chunk in ids.chunks(400) {
            let placeholders = std::iter::repeat("?")
                .take(chunk.len())
                .collect::<Vec<_>>()
                .join(",");
            let sql = format!("DELETE FROM nodes WHERE id IN ({placeholders})");
            self.conn
                .execute(&sql, params_from_iter(chunk.iter()))
                .db()?;
        }
        Ok(())
    }

    /// 所有引用相关节点（引用节点与引用根）的物化相对路径集合。
    /// 远端索引里没有引用，upsert 前需要跳过这些路径，避免覆盖引用身份。
    pub fn ref_related_paths(&self) -> Result<std::collections::HashSet<String>> {
        let mut set = std::collections::HashSet::new();
        for (node, path) in self.all_nodes_with_paths()? {
            if node.ref_uuid.is_some() || node.is_ref_root {
                set.insert(path);
            }
        }
        Ok(set)
    }

    /// 扫描后清理"已不存在"的节点，但永不删除用户手动创建的节点（manual = 1）。
    /// 手动新建的文件夹是空文件夹的特例，另一种访问模式下的扫描不应把它清掉。
    pub fn delete_stale_nodes(&self, ids: &[i64]) -> Result<()> {
        for chunk in ids.chunks(400) {
            let placeholders = std::iter::repeat("?")
                .take(chunk.len())
                .collect::<Vec<_>>()
                .join(",");
            let sql =
                format!("DELETE FROM nodes WHERE manual = 0 AND id IN ({placeholders})");
            self.conn
                .execute(&sql, params_from_iter(chunk.iter()))
                .db()?;
        }
        Ok(())
    }

    pub fn delete_node_subtree(&self, node_id: i64) -> Result<()> {
        let ids = self.node_ids_in_subtree(node_id)?;
        // file_tags 以 node_id 外键 ON DELETE CASCADE，删除节点即清理标签。
        self.delete_nodes(&ids)
    }

    /// 剪切媒体后同步节点位置（保留节点 id，从而保留引用与相册归属与标签）。
    pub fn move_node(
        &self,
        node_id: i64,
        parent_id: Option<i64>,
        name: &str,
        size: i64,
        mtime: i64,
    ) -> Result<()> {
        self.conn
            .execute(
                "UPDATE nodes SET parent_id = ?2, name = ?3, \
                 size = ?4, mtime = ?5, missing = 0 WHERE id = ?1",
                rusqlite::params![node_id, parent_id, name, size, mtime],
            )
            .db()?;
        Ok(())
    }

    pub fn set_node_parent(&self, node_id: i64, parent_id: Option<i64>) -> Result<()> {
        self.conn
            .execute(
                "UPDATE nodes SET parent_id = ?2 WHERE id = ?1",
                rusqlite::params![node_id, parent_id],
            )
            .db()?;
        Ok(())
    }

    pub fn delete_all_real_nodes(&self) -> Result<()> {
        let ids: Vec<i64> = {
            let mut stmt = self
                .conn
                .prepare("SELECT id FROM nodes WHERE ref_uuid IS NULL AND is_ref_root = 0")
                .db()?;
            let rows = stmt.query_map([], |row| row.get::<_, i64>(0)).db()?;
            let mut items = Vec::new();
            for row in rows {
                items.push(row.db()?);
            }
            items
        };
        self.delete_nodes(&ids)
    }

    pub fn node_count(&self) -> Result<i64> {
        Ok(self
            .conn
            .query_row("SELECT COUNT(*) FROM nodes", [], |row| row.get(0))
            .db()?)
    }

    pub fn reference_target_in_use(&self, real_path: &str) -> Result<bool> {
        let count: i64 = self
            .conn
            .query_row(
                "SELECT COUNT(*) FROM nodes WHERE is_ref_root = 1 AND ref_target = ?1",
                [real_path],
                |row| row.get(0),
            )
            .db()?;
        Ok(count > 0)
    }

    pub fn ref_roots(&self) -> Result<Vec<NodeRecord>> {
        let mut stmt = self
            .conn
            .prepare(&format!(
                "SELECT {NODE_COLUMNS} FROM nodes n WHERE n.is_ref_root = 1 \
                 ORDER BY n.id ASC"
            ))
            .db()?;
        let rows = stmt.query_map([], node_from_row).db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        Ok(items)
    }

    /// 记录库内引用的目标相对路径（None 表示不是库内引用）。
    pub fn set_ref_lib_path(&self, node_id: i64, lib_path: Option<&str>) -> Result<()> {
        self.conn
            .execute(
                "UPDATE nodes SET ref_lib_path = ?2 WHERE id = ?1",
                rusqlite::params![node_id, lib_path],
            )
            .db()?;
        Ok(())
    }

    /// 库内引用根节点：id, ref_uuid, ref_target, ref_lib_path, name
    pub fn library_ref_roots(&self) -> Result<Vec<(i64, String, String, String, String)>> {
        let mut stmt = self
            .conn
            .prepare(
                "SELECT id, ref_uuid, COALESCE(ref_target, ''), ref_lib_path, name FROM nodes \
                 WHERE is_ref_root = 1 AND ref_lib_path IS NOT NULL AND ref_lib_path <> '' \
                 ORDER BY id ASC",
            )
            .db()?;
        let rows = stmt
            .query_map([], |row| {
                Ok((
                    row.get::<_, i64>(0)?,
                    row.get::<_, Option<String>>(1)?.unwrap_or_default(),
                    row.get::<_, String>(2)?,
                    row.get::<_, String>(3)?,
                    row.get::<_, String>(4)?,
                ))
            })
            .db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        Ok(items)
    }

    /// 读取某个节点的库内引用目标相对路径（非库内引用返回 None）。
    pub fn ref_lib_path(&self, node_id: i64) -> Result<Option<String>> {
        Ok(self
            .conn
            .query_row(
                "SELECT ref_lib_path FROM nodes WHERE id = ?1",
                [node_id],
                |row| row.get::<_, Option<String>>(0),
            )
            .optional()
            .db()?
            .flatten())
    }

    /// 更新引用根节点解析后的目标路径与未就绪状态。
    pub fn update_ref_resolved(&self, node_id: i64, real_path: &str, missing: bool) -> Result<()> {
        self.conn
            .execute(
                "UPDATE nodes SET ref_target = ?2, missing = ?3 WHERE id = ?1",
                rusqlite::params![node_id, real_path, i64::from(missing)],
            )
            .db()?;
        Ok(())
    }

    /// 在当前目录下新建真实文件夹，标记为应用内创建（空目录不隐藏）
    pub fn create_folder(&self, parent_id: Option<i64>, name: &str) -> Result<i64> {
        let trimmed = name.trim();
        if trimmed.is_empty() {
            return Err(nyapic_core::AppError::Msg("名称不能为空".into()));
        }
        if trimmed.contains('/') || trimmed.contains('\\') {
            return Err(nyapic_core::AppError::Msg("名称不能包含斜杠".into()));
        }
        let parent = match parent_id {
            Some(id) => Some(
                self.node_by_id(id)?
                    .ok_or_else(|| nyapic_core::AppError::Msg("父目录不存在".into()))?,
            ),
            None => None,
        };
        if let Some(node) = &parent {
            if !node.kind.is_folder() {
                return Err(nyapic_core::AppError::Msg("只能在文件夹内创建".into()));
            }
        }
        // 引用子树内新建文件夹必须保持引用身份（与父节点同一 ref_uuid / 根）
        let parent_ref: Option<(String, i64)> = match &parent {
            Some(node) if node.kind.is_virtual() || node.is_ref_root => {
                node.ref_uuid.clone().map(|uuid| {
                    let root_id = if node.is_ref_root {
                        node.id
                    } else {
                        node.ref_root_id.unwrap_or(node.id)
                    };
                    (uuid, root_id)
                })
            }
            _ => None,
        };
        let duplicate = match &parent_ref {
            Some((uuid, _)) => self
                .conn
                .query_row(
                    "SELECT id FROM nodes WHERE parent_id IS ?1 AND name = ?2 \
                     AND ref_uuid = ?3 LIMIT 1",
                    rusqlite::params![parent_id, trimmed, uuid],
                    |row| row.get::<_, i64>(0),
                )
                .optional()
                .db()?
                .is_some(),
            None => self.child_id_by_name(parent_id, trimmed)?.is_some(),
        };
        if duplicate {
            return Err(nyapic_core::AppError::Msg("同名条目已存在".into()));
        }
        let remote = parent
            .as_ref()
            .map_or(false, |node| {
                node.real_path.starts_with("http://") || node.real_path.starts_with("https://")
            });
        if !remote {
            let physical = match &parent {
                Some(node) => {
                    // WebDAV 库的路径是库内相对路径，必须按库根目录解析；
                    // 本地库 / 绝对引用目标则直接拼接。
                    let relative_style = !node.real_path.starts_with('/');
                    if relative_style {
                        self.root().join(&node.real_path).join(trimmed)
                    } else {
                        Path::new(&node.real_path).join(trimmed)
                    }
                }
                None => self.root().join(trimmed),
            };
            std::fs::create_dir_all(&physical)
                .map_err(|error| nyapic_core::AppError::Io(format!("创建文件夹失败: {error}")))?;
        }
        let id = match &parent_ref {
            Some((uuid, root_id)) => self.upsert_node(&NodeUpsert {
                parent_id,
                name: trimmed.to_string(),
                kind: NodeKind::RefFolder,
                media_type: None,
                extension: String::new(),
                size: 0,
                mtime: unix_ms_now(),
                date_taken: None,
                width: None,
                height: None,
                duration_ms: None,
                ref_uuid: Some(uuid.clone()),
                ref_root_id: Some(*root_id),
                ref_target: None,
                is_ref_root: false,
            })?,
            None => {
                let id = self.upsert_node(&NodeUpsert::real_folder(
                    parent_id,
                    trimmed.to_string(),
                    unix_ms_now(),
                ))?;
                self.conn
                    .execute("UPDATE nodes SET manual = 1 WHERE id = ?1", [id])
                    .db()?;
                id
            }
        };
        Ok(id)
    }

    pub fn rename_node(&self, node_id: i64, name: &str) -> Result<()> {
        let trimmed = name.trim();
        if trimmed.is_empty() {
            return Err(nyapic_core::AppError::Msg("名称不能为空".into()));
        }
        self.conn
            .execute(
                "UPDATE nodes SET name = ?2 WHERE id = ?1",
                rusqlite::params![node_id, trimmed],
            )
            .db()?;
        Ok(())
    }

    /// 重命名/移动真实文件夹后，重定位指向该子树的引用根。
    ///
    /// 引用根是独立的路径锚点，其 ref_target 是目标位置；目标被改名后必须同步，
    /// 其余节点（包括引用根内部条目）都由父链推导，不需要更新。
    pub fn rebase_ref_root_real_paths(&self, old_real: &str, new_real: &str) -> Result<()> {
        if old_real.is_empty() || old_real == new_real {
            return Ok(());
        }
        self.conn
            .execute(
                "UPDATE nodes SET ref_target = ?2 || substr(ref_target, length(?1) + 1) \
                 WHERE is_ref_root = 1 \
                   AND (ref_target = ?1 OR (ref_target >= ?1 || '/' AND ref_target < ?1 || '0'))",
                rusqlite::params![old_real, new_real],
            )
            .db()?;
        Ok(())
    }

    pub fn has_reference_to_in_parent(
        &self,
        parent_id: Option<i64>,
        real_path: &str,
    ) -> Result<bool> {
        let count: i64 = match parent_id {
            Some(id) => self.conn.query_row(
                "SELECT COUNT(*) FROM nodes WHERE is_ref_root = 1 AND parent_id = ?1 AND ref_target = ?2",
                rusqlite::params![id, real_path],
                |row| row.get(0),
            ),
            None => self.conn.query_row(
                "SELECT COUNT(*) FROM nodes WHERE is_ref_root = 1 AND parent_id IS NULL AND ref_target = ?1",
                [real_path],
                |row| row.get(0),
            ),
        }
        .db()?;
        Ok(count > 0)
    }
}
