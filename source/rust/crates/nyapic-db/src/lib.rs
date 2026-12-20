pub mod meta;
pub mod albums;
pub mod dirty;
pub mod nodes;
pub mod query;
pub mod row;
pub mod schema;
pub mod tags;

pub use meta::LibraryMeta;
pub use nodes::NodeUpsert;
pub use row::NodeRecord;

use std::path::{Path, PathBuf};

use nyapic_core::{media::unix_ms_now, AppError, LibraryInfo, Result};
use rusqlite::Connection;

use crate::schema::DbExt;

pub const DB_FILE: &str = "lib.db";
pub const THUMB_DIR: &str = ".nyapic_thumbs";

pub struct LibraryDb {
    conn: Connection,
    root: PathBuf,
    meta: LibraryMeta,
}

impl LibraryDb {
    pub fn open(root: impl AsRef<Path>) -> Result<Self> {
        let root = root.as_ref();
        if !root.is_dir() {
            return Err(AppError::Io(format!(
                "媒体库根目录不存在: {}",
                root.to_string_lossy()
            )));
        }
        let root = root.canonicalize()?;
        let conn = Connection::open(root.join(DB_FILE)).db()?;
        schema::configure(&conn)?;
        schema::ensure(&conn)?;

        let fallback = root
            .file_name()
            .and_then(|value| value.to_str())
            .filter(|value| !value.is_empty())
            .unwrap_or("NyaPic")
            .to_string();
        let table_id = schema::get_meta(&conn, "library_id")?;
        let xml_meta = meta::read(&root)?;

        let library_meta = match (xml_meta, table_id) {
            (Some(meta), Some(id)) if meta.library_id != id => {
                schema::set_meta(&conn, "library_id", &meta.library_id)?;
                meta
            }
            (Some(meta), _) => {
                schema::set_meta(&conn, "library_id", &meta.library_id)?;
                meta
            }
            (None, Some(id)) => {
                let now = unix_ms_now();
                let meta = LibraryMeta {
                    display_name: fallback,
                    library_id: id,
                    schema_version: meta::SCHEMA_VERSION,
                    created_at: now,
                    updated_at: now,
                };
                meta::write(&root, &meta)?;
                meta
            }
            (None, None) => {
                let meta = LibraryMeta::new(fallback);
                meta::write(&root, &meta)?;
                schema::set_meta(&conn, "library_id", &meta.library_id)?;
                meta
            }
        };
        schema::set_meta(
            &conn,
            "schema_version",
            &meta::SCHEMA_VERSION.to_string(),
        )?;

        Ok(Self {
            conn,
            root,
            meta: library_meta,
        })
    }

    pub fn root(&self) -> &Path {
        &self.root
    }

    pub fn db_path(&self) -> PathBuf {
        self.root.join(DB_FILE)
    }

    pub fn thumb_dir(&self) -> PathBuf {
        self.root.join(THUMB_DIR)
    }

    pub fn conn(&self) -> &Connection {
        &self.conn
    }

    pub fn meta(&self) -> &LibraryMeta {
        &self.meta
    }

    pub fn info(&self) -> LibraryInfo {
        LibraryInfo {
            root_path: self.root.to_string_lossy().to_string(),
            library_id: self.meta.library_id.clone(),
            display_name: self.meta.display_name.clone(),
            schema_version: self.meta.schema_version,
            created_at: self.meta.created_at,
            updated_at: self.meta.updated_at,
        }
    }

    pub fn rename_library(&mut self, name: &str) -> Result<LibraryInfo> {
        let trimmed = name.trim();
        if trimmed.is_empty() {
            return Err(AppError::Msg("媒体库名称不能为空".into()));
        }
        self.meta.display_name = trimmed.to_string();
        self.meta.updated_at = unix_ms_now();
        meta::write(&self.root, &self.meta)?;
        Ok(self.info())
    }

    pub fn touch_library(&mut self) -> Result<()> {
        self.meta.updated_at = unix_ms_now();
        meta::write(&self.root, &self.meta)
    }

    pub fn last_scan_at(&self) -> Result<Option<i64>> {
        Ok(schema::get_meta(&self.conn, "last_scan_at")?.and_then(|v| v.parse().ok()))
    }

    pub fn set_last_scan_at(&self, value: i64) -> Result<()> {
        schema::set_meta(&self.conn, "last_scan_at", &value.to_string())
    }

    /// 清空所有真实节点（保留引用节点），用于 WebDAV 全量重建索引。
    pub fn clear_real_nodes(&mut self) -> Result<()> {
        self.conn
            .execute("DELETE FROM nodes WHERE ref_uuid IS NULL", [])
            .db()?;
        Ok(())
    }

    /// 是否存在位于子目录中的真实文件（用于判断索引里是否已有深层内容）。
    pub fn has_nested_real_files(&self) -> Result<bool> {
        let exists: i64 = self
            .conn
            .query_row(
                "SELECT EXISTS(SELECT 1 FROM nodes WHERE kind = 2 AND ref_uuid IS NULL \
                  AND parent_id IS NOT NULL)",
                [],
                |row| row.get(0),
            )
            .db()?;
        Ok(exists != 0)
    }

    /// 删除服务器上已不存在的真实文件节点（保留文件夹与引用节点）。
    /// 不删除文件夹是为了避免文件夹下的引用节点变成孤儿（parent_id 失效）。
    pub fn remove_stale_webdav_files(
        &mut self,
        seen: &std::collections::HashSet<i64>,
    ) -> Result<()> {
        // 用临时表存放本次索引到的节点 id，避免 NOT IN 参数过多
        self.conn
            .execute_batch("CREATE TEMP TABLE IF NOT EXISTS _webdav_seen (id INTEGER PRIMARY KEY)")
            .db()?;
        self.conn
            .execute("DELETE FROM _webdav_seen", [])
            .db()?;
        {
            let mut stmt = self
                .conn
                .prepare("INSERT OR IGNORE INTO _webdav_seen(id) VALUES (?1)")
                .db()?;
            for id in seen {
                stmt.execute([id]).db()?;
            }
        }
        self.conn
            .execute(
                "DELETE FROM nodes WHERE kind = 2 AND ref_uuid IS NULL AND is_ref_root = 0 \
                 AND id NOT IN (SELECT id FROM _webdav_seen)",
                [],
            )
            .db()?;
        self.conn
            .execute_batch("DROP TABLE IF EXISTS _webdav_seen")
            .db()?;
        Ok(())
    }

    /// 执行 VACUUM 回收空闲页，压缩数据库文件体积。
    pub fn vacuum(&mut self) -> Result<()> {
        self.conn.execute_batch("VACUUM;").db()?;
        Ok(())
    }
}
