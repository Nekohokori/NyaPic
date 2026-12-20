use nyapic_core::{
    model::{SortSpec, Page},
    sort, AlbumCard, BrowseItem, MediaItem, MediaType, NodeKind, Result,
};
use rusqlite::{
    params_from_iter,
    types::Value,
    OptionalExtension,
};
use std::path::Path;

use crate::row::{
    browse_from_row, media_from_row, node_from_row, NodeRecord, BROWSE_COLUMNS, MEDIA_COLUMNS,
    NODE_COLUMNS,
};
use crate::schema::DbExt;
use crate::LibraryDb;

pub(crate) fn desc_cte(scope: Option<i64>) -> String {
    let top = if scope.is_some() {
        "SELECT id FROM nodes WHERE parent_id = ?"
    } else {
        "SELECT id FROM nodes WHERE parent_id IS NULL"
    };
    format!(
        "WITH RECURSIVE desc(id) AS ({top} \
         UNION ALL SELECT c.id FROM nodes c JOIN desc d ON c.parent_id = d.id) "
    )
}

fn scope_args(scope: Option<i64>) -> Vec<Value> {
    scope.map(Value::Integer).into_iter().collect()
}

fn escape_like(value: &str) -> String {
    value.replace('\\', "\\\\").replace('%', "\\%").replace('_', "\\_")
}

/// 将库内相对路径解析为实际可用的物理路径。
///
/// - 绝对路径（以 `/` 开头）或完整 URL（http/https）：原样返回。
/// - 相对路径：若库根目录下存在对应文件，拼接为本地绝对路径；
///   否则保持相对路径（由上层拼接 WebDAV URL 进行网络加载）。
///
/// 这样 WebDAV 库在本地打开时，只要媒体文件存在于本地目录，就能直接以文件方式加载；
/// 当文件不在本地（纯 WebDAV 访问）时，仍走网络加载。
pub fn resolve_physical_path(root: &Path, real_path: &str) -> String {
    if real_path.starts_with('/')
        || real_path.starts_with("http://")
        || real_path.starts_with("https://")
    {
        return real_path.to_string();
    }
    let local_path = root.join(real_path);
    if local_path.exists() {
        local_path.to_string_lossy().to_string()
    } else {
        real_path.to_string()
    }
}

fn query_items<T>(
    conn: &rusqlite::Connection,
    sql: &str,
    args: &[Value],
    mapper: impl Fn(&rusqlite::Row<'_>) -> rusqlite::Result<T>,
) -> Result<Vec<T>> {
    let mut stmt = conn.prepare(sql).db()?;
    let rows = stmt.query_map(params_from_iter(args.iter()), mapper).db()?;
    let mut items = Vec::new();
    for row in rows {
        items.push(row.db()?);
    }
    Ok(items)
}

fn query_count(conn: &rusqlite::Connection, sql: &str, args: &[Value]) -> Result<i64> {
    Ok(conn
        .query_row(sql, params_from_iter(args.iter()), |row| row.get(0))
        .db()?)
}

impl LibraryDb {
    /// 节点完整信息；`real_path` 为按父链推导后的有效物理路径。
    pub fn node_by_id(&self, id: i64) -> Result<Option<NodeRecord>> {
        let mut node = self.node_by_id_raw(id)?;
        if let Some(value) = node.as_mut() {
            if let Some(path) = self.effective_real_path(id)? {
                value.real_path = path;
            }
        }
        Ok(node)
    }

    /// 把条目里的物理路径替换为按邻接表父链推导出的有效路径。
    fn fill_browse_paths(&self, items: &mut [BrowseItem]) -> Result<()> {
        if items.is_empty() {
            return Ok(());
        }
        let ids: Vec<i64> = items.iter().map(|item| item.node_id).collect();
        let paths = self.effective_real_paths(&ids)?;
        let outside = self.external_flags(&ids)?;
        for item in items.iter_mut() {
            if let Some(path) = paths.get(&item.node_id) {
                item.physical_path = resolve_physical_path(&self.root, path);
            }
            item.outside_library = outside.get(&item.node_id).copied().unwrap_or(false);
        }
        Ok(())
    }

    pub(crate) fn fill_media_paths(&self, items: &mut [MediaItem]) -> Result<()> {
        if items.is_empty() {
            return Ok(());
        }
        let ids: Vec<i64> = items.iter().map(|item| item.node_id).collect();
        let paths = self.effective_real_paths(&ids)?;
        let outside = self.external_flags(&ids)?;
        for item in items.iter_mut() {
            if let Some(path) = paths.get(&item.node_id) {
                item.physical_path = resolve_physical_path(&self.root, path);
            }
            item.outside_library = outside.get(&item.node_id).copied().unwrap_or(false);
        }
        Ok(())
    }

    /// 按库内相对路径逐级下钻查找（邻接表模型，不依赖存储的路径列）。
    pub fn node_by_relative(&self, relative_path: &str) -> Result<Option<NodeRecord>> {
        self.node_by_relative_path(relative_path)
    }

    /// 列出某个父节点的全部直接子节点（含所有类型，不做浏览过滤），
    /// 供单目录增量扫描对账使用。
    pub fn direct_child_nodes(&self, parent: Option<i64>) -> Result<Vec<NodeRecord>> {
        let (sql, args) = match parent {
            Some(id) => (
                format!("SELECT {NODE_COLUMNS} FROM nodes n WHERE n.parent_id = ?1"),
                vec![Value::Integer(id)],
            ),
            None => (
                format!("SELECT {NODE_COLUMNS} FROM nodes n WHERE n.parent_id IS NULL"),
                Vec::new(),
            ),
        };
        query_items(&self.conn, &sql, &args, node_from_row)
    }

    pub fn child_folders(&self, parent: Option<i64>) -> Result<Vec<NodeRecord>> {
        let (sql, args) = match parent {
            Some(id) => (
                format!(
                    "SELECT {NODE_COLUMNS} FROM nodes n WHERE n.parent_id = ?1 AND n.kind IN (1,3) \
                     ORDER BY n.name COLLATE NOCASE ASC"
                ),
                vec![Value::Integer(id)],
            ),
            None => (
                format!(
                    "SELECT {NODE_COLUMNS} FROM nodes n WHERE n.parent_id IS NULL AND n.kind IN (1,3) \
                     ORDER BY n.name COLLATE NOCASE ASC"
                ),
                Vec::new(),
            ),
        };
        query_items(&self.conn, &sql, &args, node_from_row)
    }

    pub fn children(&self, parent: Option<i64>, sort: SortSpec) -> Result<Vec<BrowseItem>> {
        let order = sort::folder_first_order(sort, "n");
        let (filter, args) = match parent {
            Some(id) => ("n.parent_id = ?1", vec![Value::Integer(id)]),
            None => ("n.parent_id IS NULL", Vec::new()),
        };
        // 文件夹仅当自身或子树内存在内容时才展示：媒体文件、应用内创建的文件夹、引用条目，
        // 以及它们的祖先目录；没有任何内容的嵌套空文件夹链整体隐藏。
        let sql = format!(
            "WITH RECURSIVE kept(id) AS (\
               SELECT parent_id FROM nodes \
                 WHERE parent_id IS NOT NULL \
                   AND (kind IN (2,4) OR manual = 1 OR ref_uuid IS NOT NULL) \
               UNION \
               SELECT n.parent_id FROM nodes n JOIN kept k ON n.id = k.id \
                 WHERE n.parent_id IS NOT NULL\
             ) \
             SELECT {BROWSE_COLUMNS} FROM nodes n WHERE {filter} \
             AND (n.kind IN (2,4) OR n.manual = 1 OR n.ref_uuid IS NOT NULL \
                  OR n.id IN (SELECT id FROM kept)) \
             ORDER BY {order}"
        );
        let mut items = query_items(&self.conn, &sql, &args, browse_from_row)?;
        self.fill_browse_paths(&mut items)?;
        Ok(items)
    }

    pub fn media_page_in_scope(
        &self,
        scope: Option<i64>,
        sort: SortSpec,
        offset: i64,
        limit: i64,
    ) -> Result<Page<MediaItem>> {
        let cte = desc_cte(scope);
        let order = sort::order_clause(sort, "n");
        let mut args = scope_args(scope);
        let count_sql = format!(
            "{cte} SELECT COUNT(*) FROM nodes n JOIN desc d ON n.id = d.id WHERE n.kind IN (2,4)"
        );
        let total = query_count(&self.conn, &count_sql, &args)?;

        let sql = format!(
            "{cte} SELECT {MEDIA_COLUMNS} FROM nodes n JOIN desc d ON n.id = d.id \
             WHERE n.kind IN (2,4) ORDER BY {order} LIMIT ? OFFSET ?"
        );
        args.push(Value::Integer(limit));
        args.push(Value::Integer(offset));
        let mut items = query_items(&self.conn, &sql, &args, media_from_row)?;
        self.fill_media_paths(&mut items)?;
        Ok(Page::new(items, total, offset, limit))
    }

    pub fn all_media_page(
        &self,
        sort: SortSpec,
        offset: i64,
        limit: i64,
    ) -> Result<Page<MediaItem>> {
        self.media_page_in_scope(None, sort, offset, limit)
    }

    pub fn direct_media_page(
        &self,
        parent: Option<i64>,
        sort: SortSpec,
        offset: i64,
        limit: i64,
        exclude_refs: bool,
    ) -> Result<Page<MediaItem>> {
        let order = sort::order_clause(sort, "n");
        let kind_filter = if exclude_refs {
            "n.kind = 2"
        } else {
            "n.kind IN (2,4)"
        };
        let (filter, args) = match parent {
            Some(id) => ("n.parent_id = ?", vec![Value::Integer(id)]),
            None => ("n.parent_id IS NULL", Vec::new()),
        };
        let count_sql = format!(
            "SELECT COUNT(*) FROM nodes n WHERE {filter} AND {kind_filter}"
        );
        let total = query_count(&self.conn, &count_sql, &args)?;

        let sql = format!(
            "SELECT {MEDIA_COLUMNS} FROM nodes n WHERE {filter} AND {kind_filter} \
             ORDER BY {order} LIMIT ? OFFSET ?"
        );
        let mut args = args.clone();
        args.push(Value::Integer(limit));
        args.push(Value::Integer(offset));
        let mut items = query_items(&self.conn, &sql, &args, media_from_row)?;
        self.fill_media_paths(&mut items)?;
        Ok(Page::new(items, total, offset, limit))
    }

    pub fn descendants(&self, parent: Option<i64>, sort: SortSpec) -> Result<Vec<BrowseItem>> {
        let cte = desc_cte(parent);
        let order = sort::folder_first_order(sort, "n");
        let sql = format!(
            "{cte} SELECT {BROWSE_COLUMNS} FROM nodes n JOIN desc d ON n.id = d.id \
             WHERE n.kind IN (2,4) \
             ORDER BY {order}"
        );
        let args = scope_args(parent);
        let mut items = query_items(&self.conn, &sql, &args, browse_from_row)?;
        self.fill_browse_paths(&mut items)?;
        Ok(items)
    }

    pub fn albums(&self, scope: Option<i64>) -> Result<Vec<AlbumCard>> {
        let cte = desc_cte(scope);
        let args = scope_args(scope);
        // 系统相册 = 直接包含普通媒体文件的真实文件夹；统计与封面都只取该文件夹的直接
        // 普通媒体，不把子文件夹里的媒体、引用条目计入。
        let sql = format!(
            "{cte}
             SELECT f.id, f.name, f.kind, f.ref_uuid,
                    (SELECT COUNT(*) FROM nodes c2
                     WHERE c2.parent_id = f.id AND c2.kind = 2),
                    cover.id, '' AS cover_path, cover.media_type, cover.missing
             FROM nodes f
             JOIN desc d2 ON d2.id = f.id
             LEFT JOIN nodes cover ON cover.id = (
                 SELECT m.id FROM nodes m
                 WHERE m.parent_id = f.id AND m.kind = 2
                 ORDER BY COALESCE(m.date_taken, m.mtime) DESC, m.id ASC LIMIT 1
             )
             WHERE f.kind = 1
               AND EXISTS (
                   SELECT 1 FROM nodes c3
                   WHERE c3.parent_id = f.id AND c3.kind = 2
               )
             ORDER BY f.name COLLATE NOCASE ASC"
        );
        let mut stmt = self.conn.prepare(&sql).db()?;
        let rows = stmt
            .query_map(params_from_iter(args.iter()), |row| {
                let kind_value: i64 = row.get(2)?;
                let kind = NodeKind::from_i64(kind_value).unwrap_or(NodeKind::RealFolder);
                let media_value: Option<String> = row.get(7)?;
                Ok(AlbumCard {
                    node_id: row.get(0)?,
                    name: row.get(1)?,
                    relative_path: String::new(),
                    count: row.get(4)?,
                    cover_node_id: row.get(5)?,
                    cover_path: row.get::<_, Option<String>>(6)?.unwrap_or_default(),
                    cover_media_type: media_value.as_deref().and_then(MediaType::from_str),
                    cover_missing: row.get::<_, Option<i64>>(8)?.unwrap_or(0) != 0,
                    is_ref: kind.is_virtual() || row.get::<_, Option<String>>(3)?.is_some(),
                })
            })
            .db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        let cover_ids: Vec<i64> = items.iter().filter_map(|card| card.cover_node_id).collect();
        let cover_paths = self.effective_real_paths(&cover_ids)?;
        for card in &mut items {
            card.relative_path = self.relative_path_of(card.node_id)?;
            if let Some(cover_id) = card.cover_node_id {
                if let Some(path) = cover_paths.get(&cover_id) {
                    card.cover_path = resolve_physical_path(&self.root, path);
                }
            }
        }
        Ok(items)
    }

    pub fn search_page(
        &self,
        scope: Option<i64>,
        query: &str,
        sort: SortSpec,
        offset: i64,
        limit: i64,
    ) -> Result<Page<MediaItem>> {
        let cte = desc_cte(scope);
        let order = sort::order_clause(sort, "n");
        let like = format!("%{}%", escape_like(query));
        let filter = format!(
            "n.kind IN (2,4) AND (n.name LIKE ? ESCAPE '\\' OR EXISTS (\
             SELECT 1 FROM file_tags ft JOIN tags t ON t.id = ft.tag_id \
             WHERE ft.node_id = n.id AND t.name LIKE ? ESCAPE '\\'))"
        );

        let mut count_args = scope_args(scope);
        count_args.push(Value::Text(like.clone()));
        count_args.push(Value::Text(like.clone()));
        let count_sql = format!(
            "{cte} SELECT COUNT(*) FROM nodes n JOIN desc d ON n.id = d.id WHERE {filter}"
        );
        let total = query_count(&self.conn, &count_sql, &count_args)?;

        let sql = format!(
            "{cte} SELECT {MEDIA_COLUMNS} FROM nodes n JOIN desc d ON n.id = d.id \
             WHERE {filter} ORDER BY {order} LIMIT ? OFFSET ?"
        );
        let mut args = count_args;
        args.push(Value::Integer(limit));
        args.push(Value::Integer(offset));
        let mut items = query_items(&self.conn, &sql, &args, media_from_row)?;
        self.fill_media_paths(&mut items)?;
        Ok(Page::new(items, total, offset, limit))
    }

    pub fn tagged_media_page(
        &self,
        scope: Option<i64>,
        tag_ids: &[i64],
        match_all: bool,
        sort: SortSpec,
        offset: i64,
        limit: i64,
    ) -> Result<Page<MediaItem>> {
        self.tagged_media_page_scoped(scope, tag_ids, match_all, sort, offset, limit, None, false)
    }

    /// 标签筛选分页；album_id 限定某个相册的来源范围，in_any_album 限定为"任一相册的来源范围"
    #[allow(clippy::too_many_arguments)]
    pub fn tagged_media_page_scoped(
        &self,
        scope: Option<i64>,
        tag_ids: &[i64],
        match_all: bool,
        sort: SortSpec,
        offset: i64,
        limit: i64,
        album_id: Option<i64>,
        in_any_album: bool,
    ) -> Result<Page<MediaItem>> {
        self.filtered_media_page(
            scope, tag_ids, match_all, &[], &[], sort, offset, limit, album_id, in_any_album, false,
        )
    }

    /// 统一媒体筛选分页：标签（交集/并集）、月份（1-12）、扩展名，可同时使用
    ///
    /// `direct_only` 为 true 且限定了 scope 时，只统计该文件夹的直接子媒体，
    /// 不递归包含子文件夹中的媒体。
    #[allow(clippy::too_many_arguments)]
    pub fn filtered_media_page(
        &self,
        scope: Option<i64>,
        tag_ids: &[i64],
        match_all: bool,
        months: &[i64],
        extensions: &[String],
        sort: SortSpec,
        offset: i64,
        limit: i64,
        album_id: Option<i64>,
        in_any_album: bool,
        direct_only: bool,
    ) -> Result<Page<MediaItem>> {
        if tag_ids.is_empty() && months.is_empty() && extensions.is_empty() {
            return Ok(Page::new(Vec::new(), 0, offset, limit));
        }
        let cte = if direct_only && scope.is_some() {
            "WITH desc(id) AS (SELECT id FROM nodes WHERE parent_id = ?) ".to_string()
        } else {
            desc_cte(scope)
        };
        let mut conditions: Vec<String> = Vec::new();
        let mut base_args = scope_args(scope);

        if !tag_ids.is_empty() {
            let placeholders = std::iter::repeat("?")
                .take(tag_ids.len())
                .collect::<Vec<_>>()
                .join(",");
            if match_all {
                conditions.push(format!(
                    "(SELECT COUNT(DISTINCT ft.tag_id) FROM file_tags ft \
                     WHERE ft.node_id = n.id AND ft.tag_id IN ({placeholders})) = ?"
                ));
            } else {
                conditions.push(format!(
                    "EXISTS (SELECT 1 FROM file_tags ft WHERE ft.node_id = n.id \
                     AND ft.tag_id IN ({placeholders}))"
                ));
            }
            for id in tag_ids {
                base_args.push(Value::Integer(*id));
            }
            if match_all {
                base_args.push(Value::Integer(tag_ids.len() as i64));
            }
        }

        if !months.is_empty() {
            let placeholders = std::iter::repeat("?")
                .take(months.len())
                .collect::<Vec<_>>()
                .join(",");
            conditions.push(format!(
                "CAST(strftime('%m', COALESCE(n.date_taken, n.mtime)/1000, 'unixepoch', \
                 'localtime') AS INTEGER) IN ({placeholders})"
            ));
            for month in months {
                base_args.push(Value::Integer(*month));
            }
        }

        if !extensions.is_empty() {
            let placeholders = std::iter::repeat("?")
                .take(extensions.len())
                .collect::<Vec<_>>()
                .join(",");
            conditions.push(format!("n.extension IN ({placeholders})"));
            for extension in extensions {
                base_args.push(Value::Text(extension.clone()));
            }
        }

        // 相册范围：与相册媒体列表保持一致——来源节点本身，或来源文件夹的直接子节点
        if album_id.is_some() {
            conditions.push(
                "EXISTS (SELECT 1 FROM album_sources a \
                 WHERE a.album_id = ? AND (a.node_id = n.id OR a.node_id = n.parent_id))"
                    .to_string(),
            );
        } else if in_any_album {
            conditions.push(
                "EXISTS (SELECT 1 FROM album_sources a \
                 WHERE a.node_id = n.id OR a.node_id = n.parent_id)"
                    .to_string(),
            );
        }
        if let Some(aid) = album_id {
            base_args.push(Value::Integer(aid));
        }

        let filter = conditions.join(" AND ");
        let order = sort::order_clause(sort, "n");

        // 不再存储物理路径，按节点去重；引用子树内的条目各自是独立节点。
        let kind_filter = if direct_only {
            "n.kind = 2"
        } else {
            "n.kind IN (2,4)"
        };
        let count_sql = format!(
            "{cte} SELECT COUNT(*) FROM nodes n JOIN desc d ON n.id = d.id \
             WHERE {kind_filter} AND {filter}"
        );
        let total = query_count(&self.conn, &count_sql, &base_args)?;

        let sql = format!(
            "{cte} SELECT {MEDIA_COLUMNS} FROM nodes n JOIN desc d ON n.id = d.id \
             WHERE {kind_filter} AND {filter} \
             ORDER BY {order} LIMIT ? OFFSET ?"
        );
        let mut args = base_args;
        args.push(Value::Integer(limit));
        args.push(Value::Integer(offset));
        let mut items = query_items(&self.conn, &sql, &args, media_from_row)?;
        self.fill_media_paths(&mut items)?;
        Ok(Page::new(items, total, offset, limit))
    }

    pub fn direct_media_count(&self, node_id: i64) -> Result<i64> {
        query_count(
            &self.conn,
            "SELECT COUNT(*) FROM nodes WHERE parent_id = ?1 AND kind IN (2,4)",
            &[Value::Integer(node_id)],
        )
    }

    pub fn descendant_media_count(&self, scope: Option<i64>) -> Result<i64> {
        let cte = desc_cte(scope);
        query_count(
            &self.conn,
            &format!("{cte} SELECT COUNT(*) FROM nodes n JOIN desc d ON n.id = d.id WHERE n.kind IN (2,4)"),
            &scope_args(scope),
        )
    }

    pub fn find_reference_root_by_target(&self, target: &Path) -> Result<Option<NodeRecord>> {
        let value = target.to_string_lossy().to_string();
        Ok(self
            .conn
            .query_row(
                &format!(
                    "SELECT {NODE_COLUMNS} FROM nodes n WHERE n.is_ref_root = 1 AND n.ref_target = ?1 LIMIT 1"
                ),
                [value],
                node_from_row,
            )
            .optional()
            .db()?)
    }

    pub fn parent_relative_path(&self, node_id: i64) -> Result<String> {
        let parent = self.node_by_id_raw(node_id)?.and_then(|node| node.parent_id);
        match parent {
            Some(id) => self.relative_path_of(id),
            None => Ok(String::new()),
        }
    }

    pub fn display_parent_path(&self, node_id: i64) -> Result<String> {
        let parent = self.parent_relative_path(node_id)?;
        if parent.is_empty() {
            Ok("/".to_string())
        } else {
            Ok(format!("/{parent}"))
        }
    }
}
