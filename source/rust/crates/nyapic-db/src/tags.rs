use nyapic_core::{media::unix_ms_now, AppError, Result, TagInfo};
use rusqlite::{params_from_iter, types::Value, OptionalExtension};

use crate::query::desc_cte;
use crate::schema::DbExt;
use crate::LibraryDb;

impl LibraryDb {
    pub fn tags(&self) -> Result<Vec<TagInfo>> {
        let mut stmt = self
            .conn
            .prepare(
                "SELECT t.id, t.name, t.color, \
                 (SELECT COUNT(*) FROM file_tags ft WHERE ft.tag_id = t.id) \
                 FROM tags t ORDER BY t.name COLLATE NOCASE ASC",
            )
            .db()?;
        let rows = stmt
            .query_map([], |row| {
                Ok(TagInfo {
                    id: row.get(0)?,
                    name: row.get(1)?,
                    color: row.get(2)?,
                    count: row.get(3)?,
                })
            })
            .db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        Ok(items)
    }

    /// 统计指定范围内的标签及数量。
    ///
    /// - `scope`：目录节点 id；`None` 表示库根（所有顶层目录的子树）。
    /// - `direct_only`：为 true 时只统计 scope 的直接子节点（系统相册文件夹使用），
    ///   否则统计整个子树（文件浏览页使用）。
    pub fn scoped_tags(&self, scope: Option<i64>, direct_only: bool) -> Result<Vec<TagInfo>> {
        let sql = if direct_only {
            "SELECT t.id, t.name, t.color, COUNT(ft.node_id) \
             FROM tags t JOIN file_tags ft ON ft.tag_id = t.id \
             JOIN nodes n ON n.id = ft.node_id AND n.parent_id IS ? \
             GROUP BY t.id, t.name, t.color \
             ORDER BY t.name COLLATE NOCASE ASC"
                .to_string()
        } else {
            format!(
                "{}SELECT t.id, t.name, t.color, COUNT(DISTINCT ft.node_id) \
                 FROM tags t JOIN file_tags ft ON ft.tag_id = t.id \
                 JOIN desc d ON d.id = ft.node_id \
                 GROUP BY t.id, t.name, t.color \
                 ORDER BY t.name COLLATE NOCASE ASC",
                desc_cte(scope)
            )
        };
        let mut stmt = self.conn.prepare(&sql).db()?;
        let rows = stmt
            .query_map(params_from_iter(scope.map(Value::Integer)), |row| {
                Ok(TagInfo {
                    id: row.get(0)?,
                    name: row.get(1)?,
                    color: row.get(2)?,
                    count: row.get(3)?,
                })
            })
            .db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        Ok(items)
    }

    /// 统计相册内（`album_id` 非空）或任意相册内（`None`）的标签及数量。
    ///
    /// 范围与相册媒体列表、标签筛选保持一致：来源节点本身或其直接子节点。
    pub fn album_tag_counts(&self, album_id: Option<i64>) -> Result<Vec<TagInfo>> {
        let (album_filter, args) = match album_id {
            Some(id) => (
                "AND a.album_id = ?".to_string(),
                vec![Value::Integer(id)],
            ),
            None => (String::new(), Vec::new()),
        };
        let sql = format!(
            "SELECT t.id, t.name, t.color, COUNT(DISTINCT ft.node_id) \
             FROM tags t JOIN file_tags ft ON ft.tag_id = t.id \
             JOIN nodes n ON n.id = ft.node_id AND n.kind IN (2,4) \
             WHERE EXISTS (SELECT 1 FROM album_sources a \
                WHERE (a.node_id = n.id OR a.node_id = n.parent_id) {album_filter}) \
             GROUP BY t.id, t.name, t.color \
             ORDER BY t.name COLLATE NOCASE ASC"
        );
        let mut stmt = self.conn.prepare(&sql).db()?;
        let rows = stmt
            .query_map(params_from_iter(args), |row| {
                Ok(TagInfo {
                    id: row.get(0)?,
                    name: row.get(1)?,
                    color: row.get(2)?,
                    count: row.get(3)?,
                })
            })
            .db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        Ok(items)
    }

    pub fn tags_for_node(&self, node_id: i64) -> Result<Vec<TagInfo>> {
        let mut stmt = self
            .conn
            .prepare(
                "SELECT t.id, t.name, t.color, \
                 (SELECT COUNT(*) FROM file_tags ft2 WHERE ft2.tag_id = t.id) \
                 FROM tags t JOIN file_tags ft ON ft.tag_id = t.id \
                 WHERE ft.node_id = ?1 ORDER BY t.name COLLATE NOCASE ASC",
            )
            .db()?;
        let rows = stmt
            .query_map([node_id], |row| {
                Ok(TagInfo {
                    id: row.get(0)?,
                    name: row.get(1)?,
                    color: row.get(2)?,
                    count: row.get(3)?,
                })
            })
            .db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        Ok(items)
    }

    pub fn tag_by_id(&self, tag_id: i64) -> Result<Option<TagInfo>> {
        Ok(self
            .conn
            .query_row(
                "SELECT t.id, t.name, t.color, \
                 (SELECT COUNT(*) FROM file_tags ft WHERE ft.tag_id = t.id) \
                 FROM tags t WHERE t.id = ?1",
                [tag_id],
                |row| {
                    Ok(TagInfo {
                        id: row.get(0)?,
                        name: row.get(1)?,
                        color: row.get(2)?,
                        count: row.get(3)?,
                    })
                },
            )
            .optional()
            .db()?)
    }

    pub fn create_tag(&self, name: &str, color: i64) -> Result<i64> {
        let trimmed = name.trim();
        if trimmed.is_empty() {
            return Err(AppError::Msg("标签名称不能为空".into()));
        }
        let exists: Option<i64> = self
            .conn
            .query_row(
                "SELECT id FROM tags WHERE name = ?1 COLLATE NOCASE",
                [trimmed],
                |row| row.get(0),
            )
            .optional()
            .db()?;
        if exists.is_some() {
            return Err(AppError::Msg(format!("标签「{trimmed}」已存在")));
        }
        self.conn
            .execute(
                "INSERT INTO tags(name, color, created_at) VALUES (?1, ?2, ?3)",
                rusqlite::params![trimmed, color, unix_ms_now()],
            )
            .db()?;
        Ok(self.conn.last_insert_rowid())
    }

    pub fn update_tag(&self, tag_id: i64, name: &str, color: i64) -> Result<()> {
        let trimmed = name.trim();
        if trimmed.is_empty() {
            return Err(AppError::Msg("标签名称不能为空".into()));
        }
        let duplicate: Option<i64> = self
            .conn
            .query_row(
                "SELECT id FROM tags WHERE name = ?1 COLLATE NOCASE AND id <> ?2",
                rusqlite::params![trimmed, tag_id],
                |row| row.get(0),
            )
            .optional()
            .db()?;
        if duplicate.is_some() {
            return Err(AppError::Msg(format!("标签「{trimmed}」已存在")));
        }
        self.conn
            .execute(
                "UPDATE tags SET name = ?2, color = ?3 WHERE id = ?1",
                rusqlite::params![tag_id, trimmed, color],
            )
            .db()?;
        Ok(())
    }

    pub fn delete_tag(&self, tag_id: i64) -> Result<()> {
        self.conn
            .execute("DELETE FROM tags WHERE id = ?1", [tag_id])
            .db()?;
        Ok(())
    }

    pub fn set_node_tags(&self, node_id: i64, tag_ids: &[i64]) -> Result<()> {
        let tx = self.begin()?;
        self.conn
            .execute("DELETE FROM file_tags WHERE node_id = ?1", [node_id])
            .db()?;
        {
            let mut stmt = self
                .conn
                .prepare("INSERT OR IGNORE INTO file_tags(node_id, tag_id) VALUES (?1, ?2)")
                .db()?;
            for tag_id in tag_ids {
                stmt.execute(rusqlite::params![node_id, tag_id]).db()?;
            }
        }
        tx.commit().db()?;
        Ok(())
    }

    /// 节点被删除后重建（剪切到引用目录等场景）时，把标签迁移到新节点。
    pub fn move_file_tags(&self, old_node_id: i64, new_node_id: i64) -> Result<()> {
        if old_node_id == new_node_id {
            return Ok(());
        }
        let tx = self.begin()?;
        self.conn
            .execute(
                "INSERT OR IGNORE INTO file_tags(node_id, tag_id) \
                 SELECT ?2, tag_id FROM file_tags WHERE node_id = ?1",
                rusqlite::params![old_node_id, new_node_id],
            )
            .db()?;
        self.conn
            .execute("DELETE FROM file_tags WHERE node_id = ?1", [old_node_id])
            .db()?;
        tx.commit().db()?;
        Ok(())
    }

    pub fn add_tag(&self, node_id: i64, tag_id: i64) -> Result<()> {
        self.conn
            .execute(
                "INSERT OR IGNORE INTO file_tags(node_id, tag_id) VALUES (?1, ?2)",
                rusqlite::params![node_id, tag_id],
            )
            .db()?;
        Ok(())
    }

    pub fn remove_tag(&self, node_id: i64, tag_id: i64) -> Result<()> {
        self.conn
            .execute(
                "DELETE FROM file_tags WHERE node_id = ?1 AND tag_id = ?2",
                rusqlite::params![node_id, tag_id],
            )
            .db()?;
        Ok(())
    }

    pub fn tag_colors_for_node(&self, node_id: i64) -> Result<Vec<i64>> {
        let mut stmt = self
            .conn
            .prepare(
                "SELECT t.color FROM tags t JOIN file_tags ft ON ft.tag_id = t.id \
                 WHERE ft.node_id = ?1 ORDER BY t.id ASC",
            )
            .db()?;
        let rows = stmt.query_map([node_id], |row| row.get::<_, i64>(0)).db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        Ok(items)
    }

    pub fn remove_tag_from_all(&self, tag_id: i64) -> Result<()> {
        self.conn
            .execute("DELETE FROM file_tags WHERE tag_id = ?1", [tag_id])
            .db()?;
        Ok(())
    }

    pub fn node_has_any_tag(&self, node_id: i64) -> Result<bool> {
        let count: i64 = self
            .conn
            .query_row(
                "SELECT COUNT(*) FROM file_tags WHERE node_id = ?1",
                [node_id],
                |row| row.get(0),
            )
            .db()?;
        Ok(count > 0)
    }

    pub fn tags_by_ids(&self, tag_ids: &[i64]) -> Result<Vec<TagInfo>> {
        if tag_ids.is_empty() {
            return Ok(Vec::new());
        }
        let placeholders = std::iter::repeat("?")
            .take(tag_ids.len())
            .collect::<Vec<_>>()
            .join(",");
        let sql = format!(
            "SELECT t.id, t.name, t.color, \
             (SELECT COUNT(*) FROM file_tags ft WHERE ft.tag_id = t.id) \
             FROM tags t WHERE t.id IN ({placeholders}) ORDER BY t.name COLLATE NOCASE ASC"
        );
        let mut stmt = self.conn.prepare(&sql).db()?;
        let args: Vec<Value> = tag_ids.iter().copied().map(Value::Integer).collect();
        let rows = stmt
            .query_map(params_from_iter(args.iter()), |row| {
                Ok(TagInfo {
                    id: row.get(0)?,
                    name: row.get(1)?,
                    color: row.get(2)?,
                    count: row.get(3)?,
                })
            })
            .db()?;
        let mut items = Vec::new();
        for row in rows {
            items.push(row.db()?);
        }
        Ok(items)
    }
}
