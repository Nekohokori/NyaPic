use nyapic_core::Result;
use rusqlite::{Connection, OptionalExtension};

pub const SCHEMA_VERSION: i64 = 6;

const DDL: &str = r#"
CREATE TABLE IF NOT EXISTS meta (
    key   TEXT PRIMARY KEY,
    value TEXT NOT NULL
);

-- 纯邻接表模型：树结构只由 parent_id 表达，节点不存储任何路径。
-- 真实节点的物理位置由「库根目录 + 名称链」推导；引用根单独用
-- ref_target（目标物理路径/URL）或 ref_lib_path（库内相对路径）定位目标。
CREATE TABLE IF NOT EXISTS nodes (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    parent_id     INTEGER,
    name          TEXT NOT NULL,
    kind          INTEGER NOT NULL,
    media_type    TEXT,
    extension     TEXT,
    size          INTEGER NOT NULL DEFAULT 0,
    mtime         INTEGER NOT NULL DEFAULT 0,
    date_taken    INTEGER,
    width         INTEGER,
    height        INTEGER,
    duration_ms   INTEGER,
    missing       INTEGER NOT NULL DEFAULT 0,
    manual        INTEGER NOT NULL DEFAULT 0,
    ref_uuid      TEXT,
    ref_root_id   INTEGER,
    ref_lib_path  TEXT,
    ref_target    TEXT,
    is_ref_root   INTEGER NOT NULL DEFAULT 0,
    created_at    INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_nodes_parent ON nodes(parent_id);
CREATE INDEX IF NOT EXISTS idx_nodes_parent_name ON nodes(parent_id, name);
CREATE INDEX IF NOT EXISTS idx_nodes_kind ON nodes(kind);
CREATE INDEX IF NOT EXISTS idx_nodes_ref_uuid ON nodes(ref_uuid);
CREATE INDEX IF NOT EXISTS idx_nodes_ref_target ON nodes(ref_target);

CREATE TABLE IF NOT EXISTS tags (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    name       TEXT NOT NULL UNIQUE COLLATE NOCASE,
    color      INTEGER NOT NULL,
    created_at INTEGER NOT NULL DEFAULT 0
);

-- 标签直接挂在节点上：移动/重命名不会丢失标签，引用子树天然与源文件独立。
CREATE TABLE IF NOT EXISTS file_tags (
    node_id INTEGER NOT NULL REFERENCES nodes(id) ON DELETE CASCADE,
    tag_id  INTEGER NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
    PRIMARY KEY (node_id, tag_id)
);

CREATE INDEX IF NOT EXISTS idx_file_tags_tag ON file_tags(tag_id);

CREATE TABLE IF NOT EXISTS albums (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    name          TEXT NOT NULL,
    created_at    INTEGER NOT NULL DEFAULT 0,
    sort_order    INTEGER NOT NULL DEFAULT 0,
    cover_node_id INTEGER
);

CREATE TABLE IF NOT EXISTS album_sources (
    album_id   INTEGER NOT NULL REFERENCES albums(id) ON DELETE CASCADE,
    node_id    INTEGER NOT NULL REFERENCES nodes(id) ON DELETE CASCADE,
    is_primary INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (album_id, node_id)
);

CREATE INDEX IF NOT EXISTS idx_album_sources_node ON album_sources(node_id);

-- 被 ContentObserver 标记为“可能已变化”的目录节点；下次进入时静默刷新，
-- 或在全量/增量扫描后整体清除。每个库独立一份 lib.db，故无需 root 列。
CREATE TABLE IF NOT EXISTS dirty_nodes (
    node_id INTEGER NOT NULL PRIMARY KEY
);
"#;

fn has_column(conn: &Connection, table: &str, column: &str) -> Result<bool> {
    let mut stmt = conn
        .prepare(&format!("PRAGMA table_info({table})"))
        .map_err(|error| nyapic_core::AppError::Db(error.to_string()))?;
    let mut rows = stmt
        .query([])
        .map_err(|error| nyapic_core::AppError::Db(error.to_string()))?;
    while let Some(row) = rows
        .next()
        .map_err(|error| nyapic_core::AppError::Db(error.to_string()))?
    {
        let name: String = row
            .get(1)
            .map_err(|error| nyapic_core::AppError::Db(error.to_string()))?;
        if name.eq_ignore_ascii_case(column) {
            return Ok(true);
        }
    }
    Ok(false)
}

pub fn configure(conn: &Connection) -> Result<()> {
    conn.execute_batch(
        "PRAGMA journal_mode=WAL;\
         PRAGMA synchronous=NORMAL;\
         PRAGMA foreign_keys=ON;\
         PRAGMA temp_store=MEMORY;\
         PRAGMA busy_timeout=5000;",
    )
    .db()?;
    Ok(())
}

pub fn ensure(conn: &Connection) -> Result<()> {
    // debug 阶段不做数据迁移：检测到旧的路径枚举结构（nodes.relative_path /
    // file_tags.file_path）时直接丢弃节点与关联数据，按邻接表重建即可。
    let legacy = has_column(conn, "nodes", "relative_path")?
        || has_column(conn, "nodes", "real_path")?
        || has_column(conn, "file_tags", "file_path")?;
    if legacy {
        conn.execute_batch(
            "DROP TABLE IF EXISTS file_tags; \
             DROP TABLE IF EXISTS album_sources; \
             DROP TABLE IF EXISTS dirty_nodes; \
             DROP TABLE IF EXISTS nodes;",
        )
        .db()?;
    }
    conn.execute_batch(DDL).db()?;
    // 旧库补充 manual 列：应用内新建的文件夹即使没有媒体也不在浏览视图中隐藏
    let _ = conn.execute(
        "ALTER TABLE nodes ADD COLUMN manual INTEGER NOT NULL DEFAULT 0",
        [],
    );
    // 旧库补充 is_primary 列：用于标记相册的主来源
    let _ = conn.execute(
        "ALTER TABLE album_sources ADD COLUMN is_primary INTEGER NOT NULL DEFAULT 0",
        [],
    );
    // 旧库补充相册排序与自定义封面列
    let _ = conn.execute(
        "ALTER TABLE albums ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0",
        [],
    );
    let _ = conn.execute(
        "ALTER TABLE albums ADD COLUMN cover_node_id INTEGER",
        [],
    );
    // 旧库补充 ref_lib_path 列：库内引用记录目标条目的库内相对路径，
    // 使得同一引用在所有设备上都解析到同一位置；为空表示本地绝对路径/WebDAV 引用。
    let _ = conn.execute(
        "ALTER TABLE nodes ADD COLUMN ref_lib_path TEXT",
        [],
    );
    let current: Option<String> = conn
        .query_row(
            "SELECT value FROM meta WHERE key = 'schema_version'",
            [],
            |row| row.get(0),
        )
        .optional()
        .db()?;
    if let Some(value) = current {
        let version: i64 = value.parse().unwrap_or(0);
        if version > SCHEMA_VERSION {
            return Err(nyapic_core::AppError::Db(format!(
                "database schema version {version} is newer than supported {SCHEMA_VERSION}"
            )));
        }
    }
    // debug 阶段不做数据迁移：仅清理旧版遗留的 node_tags 表（若存在）。
    conn.execute_batch(
        "DROP TABLE IF EXISTS node_tags; \
         DROP INDEX IF EXISTS idx_node_tags_tag;",
    )
    .db()?;
    set_meta(conn, "schema_version", &SCHEMA_VERSION.to_string())?;
    Ok(())
}

pub fn get_meta(conn: &Connection, key: &str) -> Result<Option<String>> {
    Ok(conn
        .query_row("SELECT value FROM meta WHERE key = ?1", [key], |row| {
            row.get(0)
        })
        .optional()
        .db()?)
}

pub fn set_meta(conn: &Connection, key: &str, value: &str) -> Result<()> {
    conn.execute(
        "INSERT INTO meta(key, value) VALUES (?1, ?2) \
         ON CONFLICT(key) DO UPDATE SET value = excluded.value",
        [key, value],
    )
    .db()?;
    Ok(())
}

pub(crate) trait DbExt<T> {
    fn db(self) -> Result<T>;
}

impl<T> DbExt<T> for rusqlite::Result<T> {
    fn db(self) -> Result<T> {
        self.map_err(|error| nyapic_core::AppError::Db(error.to_string()))
    }
}
