use nyapic_core::Result;

use crate::schema::DbExt;
use crate::LibraryDb;

impl LibraryDb {
    /// 标记一个目录节点为“可能已变化”，下次进入时静默刷新。
    pub fn mark_dirty(&mut self, node_id: i64) -> Result<()> {
        self.conn
            .execute(
                "INSERT OR IGNORE INTO dirty_nodes(node_id) VALUES (?1)",
                [node_id],
            )
            .db()?;
        Ok(())
    }

    /// 清除单个目录的脏标记（该目录已被刷新）。
    pub fn clear_dirty(&mut self, node_id: i64) -> Result<()> {
        self.conn
            .execute("DELETE FROM dirty_nodes WHERE node_id = ?1", [node_id])
            .db()?;
        Ok(())
    }

    /// 清除当前库全部脏标记（全量/增量扫描后调用）。
    pub fn clear_all_dirty(&mut self) -> Result<()> {
        self.conn.execute("DELETE FROM dirty_nodes", []).db()?;
        Ok(())
    }

    /// 把所有已索引目录（真实/引用文件夹）标记为脏。
    /// 用于无法精确定位变化文件时（如删除事件、媒体库查询失败）的保守兜底。
    /// 同时标记库根目录（约定 node_id = 0），因为根目录在 nodes 表中没有实体节点。
    pub fn mark_all_folders_dirty(&mut self) -> Result<()> {
        self.conn
            .execute(
                "INSERT OR IGNORE INTO dirty_nodes(node_id) \
                 SELECT id FROM nodes WHERE kind IN (1,3)",
                [],
            )
            .db()?;
        self.conn
            .execute("INSERT OR IGNORE INTO dirty_nodes(node_id) VALUES (0)", [])
            .db()?;
        Ok(())
    }

    pub fn is_dirty(&self, node_id: i64) -> Result<bool> {
        let count: i64 = self
            .conn
            .query_row(
                "SELECT COUNT(*) FROM dirty_nodes WHERE node_id = ?1",
                [node_id],
                |row| row.get(0),
            )
            .db()?;
        Ok(count > 0)
    }

    /// 当前库所有脏目录节点 id。
    pub fn dirty_node_ids(&self) -> Result<Vec<i64>> {
        let mut stmt = self
            .conn
            .prepare("SELECT node_id FROM dirty_nodes ORDER BY node_id")
            .db()?;
        let rows = stmt
            .query_map([], |row| row.get::<_, i64>(0))
            .db()?;
        let mut ids = Vec::new();
        for row in rows {
            ids.push(row.db()?);
        }
        Ok(ids)
    }
}
