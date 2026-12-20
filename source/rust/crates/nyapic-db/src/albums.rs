use nyapic_core::{
    media::unix_ms_now,
    model::{AlbumInfo, AlbumSourceInfo, Page, SortSpec},
    sort, AppError, MediaItem, MediaType, NodeKind, Result,
};
use rusqlite::{params_from_iter, types::Value, OptionalExtension};

use crate::query::resolve_physical_path;
use crate::row::{media_from_row, MEDIA_COLUMNS};
use crate::schema::DbExt;
use crate::LibraryDb;

impl LibraryDb {
    fn ensure_album(&self, album_id: i64) -> Result<()> {
        let exists: Option<i64> = self
            .conn
            .query_row("SELECT id FROM albums WHERE id = ?1", [album_id], |row| {
                row.get(0)
            })
            .optional()
            .db()?;
        exists
            .map(|_| ())
            .ok_or_else(|| AppError::Msg("相册不存在".to_string()))
    }

    pub fn create_album(&self, name: &str) -> Result<i64> {
        let trimmed = name.trim();
        if trimmed.is_empty() {
            return Err(AppError::Msg("相册名称不能为空".to_string()));
        }
        let min_order: i64 = self
            .conn
            .query_row(
                "SELECT COALESCE(MIN(sort_order), 0) FROM albums",
                [],
                |row| row.get(0),
            )
            .db()?;
        self.conn
            .execute(
                "INSERT INTO albums(name, created_at, sort_order) VALUES (?1, ?2, ?3)",
                rusqlite::params![trimmed, unix_ms_now(), min_order - 1],
            )
            .db()?;
        Ok(self.conn.last_insert_rowid())
    }

    pub fn rename_album(&self, album_id: i64, name: &str) -> Result<()> {
        self.ensure_album(album_id)?;
        let trimmed = name.trim();
        if trimmed.is_empty() {
            return Err(AppError::Msg("相册名称不能为空".to_string()));
        }
        self.conn
            .execute(
                "UPDATE albums SET name = ?2 WHERE id = ?1",
                rusqlite::params![album_id, trimmed],
            )
            .db()?;
        Ok(())
    }

    pub fn delete_album(&self, album_id: i64) -> Result<()> {
        self.conn
            .execute("DELETE FROM albums WHERE id = ?1", [album_id])
            .db()?;
        self.conn
            .execute("DELETE FROM album_sources WHERE album_id = ?1", [album_id])
            .db()?;
        Ok(())
    }

    pub fn album_info(&self, album_id: i64) -> Result<AlbumInfo> {
        let mut items = self.list_albums()?;
        let index = items.iter().position(|album| album.id == album_id);
        match index {
            Some(index) => Ok(items.remove(index)),
            None => Err(AppError::Msg("相册不存在".to_string())),
        }
    }

    /// 列出所有相册，附带来源数量、媒体总数与封面。
    pub fn list_albums(&self) -> Result<Vec<AlbumInfo>> {
        let sql = "\
            WITH pair(album_id, media_id) AS (\
                SELECT s.album_id, s.node_id FROM album_sources s \
                JOIN nodes n ON n.id = s.node_id WHERE n.kind IN (2,4) \
                UNION \
                SELECT s.album_id, c.id FROM album_sources s \
                JOIN nodes c ON c.parent_id = s.node_id WHERE c.kind IN (2,4)\
            ),\
            counts AS (\
                SELECT album_id, COUNT(*) AS total FROM pair GROUP BY album_id\
            ) \
            SELECT a.id, a.name, \
                   (SELECT COUNT(*) FROM album_sources s2 WHERE s2.album_id = a.id), \
                   COALESCE(counts.total, 0), \
                   cover.id, '' AS cover_path, cover.media_type, cover.missing, \
                   (SELECT COUNT(*) FROM album_sources sf JOIN nodes nf ON nf.id = sf.node_id \
                    WHERE sf.album_id = a.id AND nf.kind IN (1,3)) \
            FROM albums a \
            LEFT JOIN counts ON counts.album_id = a.id \
            LEFT JOIN nodes cover ON cover.id = COALESCE(\
                (SELECT p.media_id FROM pair p JOIN nodes m ON m.id = p.media_id \
                 WHERE p.album_id = a.id AND p.media_id = a.cover_node_id LIMIT 1),\
                (SELECT p.media_id FROM pair p JOIN nodes m ON m.id = p.media_id \
                 WHERE p.album_id = a.id \
                 ORDER BY COALESCE(m.date_taken, m.mtime) DESC, m.id ASC LIMIT 1)\
            ) \
            ORDER BY a.sort_order ASC, a.created_at DESC, a.id DESC";
        let mut stmt = self.conn.prepare(sql).db()?;
        let rows = stmt
            .query_map([], |row| {
                let media_value: Option<String> = row.get(6)?;
                Ok(AlbumInfo {
                    id: row.get(0)?,
                    name: row.get(1)?,
                    source_count: row.get(2)?,
                    folder_source_count: row.get(8)?,
                    count: row.get(3)?,
                    cover_node_id: row.get(4)?,
                    cover_path: row.get::<_, Option<String>>(5)?.unwrap_or_default(),
                    cover_media_type: media_value.as_deref().and_then(MediaType::from_str),
                    cover_missing: row.get::<_, Option<i64>>(7)?.unwrap_or(0) != 0,
                })
            })
            .db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        let cover_ids: Vec<i64> = items.iter().filter_map(|album| album.cover_node_id).collect();
        let cover_paths = self.effective_real_paths(&cover_ids)?;
        for album in &mut items {
            if let Some(cover_id) = album.cover_node_id {
                if let Some(path) = cover_paths.get(&cover_id) {
                    album.cover_path = resolve_physical_path(&self.root, path);
                }
            }
        }
        Ok(items)
    }

    /// 按给定顺序持久化相册排序（索引即显示顺序）。
    pub fn reorder_albums(&self, album_ids: &[i64]) -> Result<()> {
        let tx = self.conn.unchecked_transaction().db()?;
        for (index, album_id) in album_ids.iter().enumerate() {
            tx.execute(
                "UPDATE albums SET sort_order = ?2 WHERE id = ?1",
                rusqlite::params![album_id, index as i64],
            )
            .db()?;
        }
        tx.commit().db()?;
        Ok(())
    }

    /// 设置相册封面；传入 None 恢复默认封面。
    pub fn set_album_cover(&self, album_id: i64, node_id: Option<i64>) -> Result<()> {
        self.ensure_album(album_id)?;
        if let Some(node_id) = node_id {
            let exists: Option<i64> = self
                .conn
                .query_row(
                    "SELECT id FROM nodes WHERE id = ?1 AND kind IN (2,4)",
                    [node_id],
                    |row| row.get(0),
                )
                .optional()
                .db()?;
            if exists.is_none() {
                return Err(AppError::Msg("封面照片不存在".to_string()));
            }
        }
        self.conn
            .execute(
                "UPDATE albums SET cover_node_id = ?2 WHERE id = ?1",
                rusqlite::params![album_id, node_id],
            )
            .db()?;
        Ok(())
    }

    pub fn album_sources(&self, album_id: i64) -> Result<Vec<AlbumSourceInfo>> {
        self.ensure_album(album_id)?;
        let sql = "\
            SELECT n.id, n.name, '' AS real_path, n.kind, n.missing, \
                   (SELECT COUNT(*) FROM nodes c WHERE c.parent_id = n.id AND c.kind IN (2,4)), \
                   s.is_primary, n.ref_uuid, n.is_ref_root \
            FROM album_sources s JOIN nodes n ON n.id = s.node_id \
            WHERE s.album_id = ?1 \
            ORDER BY n.kind IN (2,4) ASC, n.name COLLATE NOCASE ASC";
        let mut stmt = self.conn.prepare(sql).db()?;
        let rows = stmt
            .query_map([album_id], |row| {
                let kind_value: i64 = row.get(3)?;
                let kind = NodeKind::from_i64(kind_value).unwrap_or(NodeKind::RealFolder);
                let direct: i64 = row.get(5)?;
                let is_ref_root: i64 = row.get(8)?;
                let ref_uuid: Option<String> = row.get(7)?;
                Ok(AlbumSourceInfo {
                    node_id: row.get(0)?,
                    name: row.get(1)?,
                    relative_path: String::new(),
                    physical_path: row.get(2)?,
                    kind,
                    // 只有引用根本身算引用；引用文件夹内部的条目按实际内容对待。
                    is_ref: is_ref_root != 0 || (kind.is_virtual() && ref_uuid.is_none()),
                    missing: row.get::<_, i64>(4)? != 0,
                    count: if kind.is_media() { 1 } else { direct },
                    is_primary: row.get::<_, i64>(6)? != 0,
                })
            })
            .db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        let ids: Vec<i64> = items.iter().map(|source| source.node_id).collect();
        let paths = self.effective_real_paths(&ids)?;
        for source in &mut items {
            if let Some(path) = paths.get(&source.node_id) {
                source.physical_path = resolve_physical_path(&self.root, path);
            }
            source.relative_path = self.relative_path_of(source.node_id)?;
        }
        Ok(items)
    }

    pub fn add_album_sources(&self, album_id: i64, node_ids: &[i64]) -> Result<()> {
        self.ensure_album(album_id)?;
        for node_id in node_ids {
            let exists: Option<i64> = self
                .conn
                .query_row("SELECT id FROM nodes WHERE id = ?1", [*node_id], |row| {
                    row.get(0)
                })
                .optional()
                .db()?;
            if exists.is_none() {
                return Err(AppError::Msg("来源条目不存在".to_string()));
            }
            self.conn
                .execute(
                    "INSERT OR IGNORE INTO album_sources(album_id, node_id) VALUES (?1, ?2)",
                    rusqlite::params![album_id, *node_id],
                )
                .db()?;
        }
        Ok(())
    }

    pub fn remove_album_source(&self, album_id: i64, node_id: i64) -> Result<()> {
        self.conn
            .execute(
                "DELETE FROM album_sources WHERE album_id = ?1 AND node_id = ?2",
                rusqlite::params![album_id, node_id],
            )
            .db()?;
        Ok(())
    }

    /// 指定相册的主来源：同一相册内只保留一个主来源。
    pub fn set_primary_album_source(&self, album_id: i64, node_id: i64) -> Result<()> {
        self.ensure_album(album_id)?;
        self.conn
            .execute(
                "UPDATE album_sources SET is_primary = CASE WHEN node_id = ?2 THEN 1 ELSE 0 END \
                 WHERE album_id = ?1",
                rusqlite::params![album_id, node_id],
            )
            .db()?;
        Ok(())
    }

    /// 相册媒体：所有来源文件夹的本层媒体 + 来源媒体本身，去重后分页。
    pub fn album_media_page(
        &self,
        album_id: i64,
        sort: SortSpec,
        offset: i64,
        limit: i64,
    ) -> Result<Page<MediaItem>> {
        self.ensure_album(album_id)?;
        let cte = "\
            WITH media_ids(id) AS (\
                SELECT s.node_id FROM album_sources s JOIN nodes n ON n.id = s.node_id \
                WHERE s.album_id = ?1 AND n.kind IN (2,4) \
                UNION \
                SELECT c.id FROM album_sources s JOIN nodes c ON c.parent_id = s.node_id \
                WHERE s.album_id = ?1 AND c.kind IN (2,4)\
            ) ";
        let total: i64 = self
            .conn
            .query_row(
                &format!("{cte} SELECT COUNT(*) FROM media_ids"),
                [album_id],
                |row| row.get(0),
            )
            .db()?;
        let order = sort::order_clause(sort, "n");
        let sql = format!(
            "{cte} SELECT {MEDIA_COLUMNS} FROM nodes n JOIN media_ids m ON n.id = m.id \
             ORDER BY {order} LIMIT ?2 OFFSET ?3"
        );
        let args: Vec<Value> = vec![
            Value::Integer(album_id),
            Value::Integer(limit),
            Value::Integer(offset),
        ];
        let mut stmt = self.conn.prepare(&sql).db()?;
        let rows = stmt
            .query_map(params_from_iter(args.iter()), media_from_row)
            .db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        // 物理路径由父链统一填充，否则缩略图与打开都会拿不到真实路径
        self.fill_media_paths(&mut items)?;
        Ok(Page::new(items, total, offset, limit))
    }
}
