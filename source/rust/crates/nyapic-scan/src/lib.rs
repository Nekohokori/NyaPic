use std::collections::{HashMap, HashSet};
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::time::{Instant, UNIX_EPOCH};

use chrono::{Local, NaiveDateTime, TimeZone};
use nyapic_core::media::{
    directory_has_nomedia, extension_lower, is_ignored_name, is_rust_thumbnail_supported,
    media_type_for_path, system_time_ms, unix_ms_now,
};
use nyapic_core::path_util::{join_relative, relative_string};
use nyapic_core::{
    AppError, MediaType, NodeKind, ReferenceResult, Result, ScanSummary,
};
use nyapic_db::{LibraryDb, NodeRecord, NodeUpsert};
use rayon::prelude::*;
use walkdir::WalkDir;

pub mod trash;

#[derive(Debug, Clone, Copy, Default)]
struct Extras {
    width: Option<i64>,
    height: Option<i64>,
    duration_ms: Option<i64>,
    date_taken: Option<i64>,
}

#[derive(Debug, Clone)]
struct FsEntry {
    relative: String,
    parent_relative: String,
    name: String,
    is_dir: bool,
    real_path: PathBuf,
    size: i64,
    mtime: i64,
}

fn walk_physical(root: &Path, errors: &mut Vec<String>) -> Vec<FsEntry> {
    let mut entries = Vec::new();
    let walker = WalkDir::new(root)
        .follow_links(false)
        .min_depth(1)
        .into_iter()
        .filter_entry(|entry| {
            if entry.depth() == 0 {
                return true;
            }
            let name = entry.file_name().to_string_lossy();
            if entry.file_type().is_dir() {
                if is_ignored_name(&name) {
                    return false;
                }
                if directory_has_nomedia(entry.path()) {
                    return false;
                }
                true
            } else {
                !is_ignored_name(&name)
            }
        });

    for item in walker {
        match item {
            Ok(entry) => {
                if entry.file_type().is_symlink() {
                    continue;
                }
                let path = entry.path();
                let metadata = match entry.metadata() {
                    Ok(value) => value,
                    Err(error) => {
                        if errors.len() < 100 {
                            errors.push(format!("{}: {error}", path.to_string_lossy()));
                        }
                        continue;
                    }
                };
                let is_dir = entry.file_type().is_dir();
                if !is_dir && media_type_for_path(path).is_none() {
                    continue;
                }
                let relative = relative_string(root, path);
                if relative.is_empty() {
                    continue;
                }
                let parent_relative = path
                    .parent()
                    .map(|parent| relative_string(root, parent))
                    .unwrap_or_default();
                entries.push(FsEntry {
                    name: entry.file_name().to_string_lossy().to_string(),
                    relative,
                    parent_relative,
                    is_dir,
                    real_path: path.to_path_buf(),
                    size: if is_dir { 0 } else { metadata.len() as i64 },
                    mtime: system_time_ms(
                        metadata.modified().unwrap_or(UNIX_EPOCH),
                    ),
                });
            }
            Err(error) => {
                if errors.len() < 100 {
                    errors.push(error.to_string());
                }
            }
        }
    }
    entries.sort_by(|left, right| left.relative.cmp(&right.relative));
    entries
}

fn parse_exif_time(value: &str) -> Option<i64> {
    let trimmed = value.trim_end_matches('\0').trim();
    for format in ["%Y:%m:%d %H:%M:%S", "%Y-%m-%d %H:%M:%S"] {
        if let Ok(naive) = NaiveDateTime::parse_from_str(trimmed, format) {
            return Local
                .from_local_datetime(&naive)
                .earliest()
                .map(|value| value.timestamp_millis());
        }
    }
    None
}

fn exif_date_taken(path: &Path) -> Option<i64> {
    let file = fs::File::open(path).ok()?;
    let mut reader = std::io::BufReader::new(file);
    let exif = exif::Reader::new().read_from_container(&mut reader).ok()?;
    let field = exif
        .get_field(exif::Tag::DateTimeOriginal, exif::In::PRIMARY)
        .or_else(|| exif.get_field(exif::Tag::DateTime, exif::In::PRIMARY))?;
    match &field.value {
        exif::Value::Ascii(values) => {
            let raw = values.first()?;
            let text = String::from_utf8_lossy(raw);
            parse_exif_time(&text)
        }
        _ => None,
    }
}

fn extract_extras(path: &Path, media_type: MediaType, extension: &str) -> Extras {
    let mut extras = Extras::default();
    if media_type == MediaType::Image {
        if is_rust_thumbnail_supported(extension) {
            if let Ok((width, height)) = image::image_dimensions(path) {
                extras.width = Some(width as i64);
                extras.height = Some(height as i64);
            }
        }
        extras.date_taken = exif_date_taken(path);
    }
    extras
}

fn media_signature_matches(entry: &FsEntry, node: &NodeRecord) -> bool {
    !node.missing
        && node.mtime == entry.mtime
        && node.size == entry.size
        && node.media_type.is_some()
}

pub fn scan_library(root: impl AsRef<Path>, full: bool) -> Result<ScanSummary> {
    let started = Instant::now();
    let root = root.as_ref();
    let db = LibraryDb::open(root)?;
    let mut summary = ScanSummary {
        scanned: 0,
        media: 0,
        added: 0,
        updated: 0,
        removed: 0,
        errors: Vec::new(),
        elapsed_ms: 0,
    };

    // WebDAV 库的节点由远端索引写入，本地目录仅含 webdav.json / lib.db 等元数据，
    // 没有媒体文件。执行本地扫描会把所有远端节点当作“已删除”清除，因此跳过。
    let is_webdav = root.join("webdav.json").is_file();
    if !is_webdav {
        scan_real_scope(&db, full, &mut summary)?;
    }
    // 库内引用按目标相对路径重新解析，保证目标移动/跨设备后仍指向正确位置
    resolve_library_references(&db)?;
    // 清理挂错父节点的孤儿引用节点，使扫描能修复历史遗留的重复条目
    summary.removed += prune_orphan_ref_nodes(&db)? as i64;
    scan_all_references(&db, full, &mut summary)?;

    db.set_last_scan_at(unix_ms_now())?;
    summary.elapsed_ms = started.elapsed().as_millis() as i64;
    Ok(summary)
}

/// 节点是否属于某个引用：引用节点本身、引用根，或挂在引用下的条目。
/// 这类节点只由引用子系统维护，文件系统/远端列表的对账不能覆盖或清理它们，
/// 否则会出现"刷新后引用消失"或"ref_uuid/is_ref_root 被抹掉后提示引用不存在"。
fn ref_related(node: &NodeRecord) -> bool {
    node.kind.is_virtual() || node.is_ref_root || node.ref_uuid.is_some()
}

/// 清理祖先链上找不到所属引用根的引用节点（例如还原时误挂到同名真实文件夹下）。
/// 这类节点既不在所属引用的子树内，也不是真实节点，普通扫描两边都不会处理，
/// 会形成永久残留的重复条目；清理后引用扫描会按目标目录把它们重建到正确位置。
fn prune_orphan_ref_nodes(db: &LibraryDb) -> Result<usize> {
    let mut stmt = db
        .conn()
        .prepare("SELECT id, parent_id, is_ref_root, ref_uuid FROM nodes")
        .map_err(|error| AppError::Db(error.to_string()))?;
    let rows = stmt
        .query_map([], |row| {
            Ok((
                row.get::<_, i64>(0)?,
                row.get::<_, Option<i64>>(1)?,
                row.get::<_, i64>(2)? != 0,
                row.get::<_, Option<String>>(3)?,
            ))
        })
        .map_err(|error| AppError::Db(error.to_string()))?;
    let mut nodes: HashMap<i64, (Option<i64>, bool, Option<String>)> = HashMap::new();
    for row in rows {
        let (id, parent_id, is_ref_root, ref_uuid) =
            row.map_err(|error| AppError::Db(error.to_string()))?;
        nodes.insert(id, (parent_id, is_ref_root, ref_uuid));
    }
    let mut orphans: Vec<i64> = Vec::new();
    for (&id, (parent_id, is_ref_root, ref_uuid)) in &nodes {
        let Some(uuid) = ref_uuid.as_deref() else {
            continue;
        };
        if *is_ref_root {
            continue;
        }
        let mut current = *parent_id;
        let mut matched = false;
        let mut guard = 0;
        while let Some(cid) = current {
            guard += 1;
            if guard > 512 {
                break;
            }
            let Some((next_parent, ancestor_is_root, ancestor_uuid)) = nodes.get(&cid) else {
                break;
            };
            // 嵌套引用使用不同 uuid，祖先链上需继续向上找到本引用的根
            if *ancestor_is_root && ancestor_uuid.as_deref() == Some(uuid) {
                matched = true;
                break;
            }
            current = *next_parent;
        }
        if !matched {
            orphans.push(id);
        }
    }
    if !orphans.is_empty() {
        db.delete_nodes(&orphans)?;
    }
    Ok(orphans.len())
}

/// 单目录增量扫描：仅对账 [node_id] 对应目录的**直接子项**（不递归子文件夹）。
/// 用于下拉手动刷新与 ContentObserver 静默刷新。WebDAV/远端节点由 Kotlin 侧处理，
/// 这里只负责本地文件系统；传入不存在/远端节点时返回空摘要。
/// [node_id] 为 0 表示库根目录（库根本身没有实体节点，浏览根以 parent_id = NULL 表示）。
pub fn scan_directory(root: impl AsRef<Path>, node_id: i64) -> Result<ScanSummary> {
    let started = Instant::now();
    let root = root.as_ref();
    // WebDAV 库的节点由远端索引驱动，本地目录里没有媒体，跳过
    if root.join("webdav.json").is_file() {
        return Ok(empty_summary(started));
    }
    let db = LibraryDb::open(root)?;

    let (target, parent_id, ref_uuid, ref_root_id) = if node_id == 0 {
        (db.root().to_path_buf(), None, None, None)
    } else {
        let mut node = db
            .node_by_id(node_id)?
            .ok_or_else(|| AppError::Msg("节点不存在".to_string()))?;
        // 选中的是单个媒体文件时，刷新其父目录
        if !node.kind.is_folder() {
            node = match node.parent_id.and_then(|pid| db.node_by_id(pid).transpose()) {
                Some(Ok(parent)) => parent,
                _ => return Ok(empty_summary(started)),
            };
        }
        // 远端引用/WebDAV 库的 real_path 可能是相对路径，按库根目录解析后再判断
        let target = physical_path(root, &node.real_path);
        if !target.is_dir() {
            return Ok(empty_summary(started));
        }
        let ref_root_id = node
            .ref_root_id
            .or(if node.is_ref_root { Some(node.id) } else { None });
        (
            target,
            Some(node.id),
            node.ref_uuid.clone(),
            ref_root_id,
        )
    };

    let in_ref = ref_uuid.is_some();

    let mut summary = empty_summary(started);
    let mut errors = Vec::new();
    let entries = list_direct_children(&target, "", &mut errors);
    summary.scanned = entries.len() as i64;
    summary.media = entries.iter().filter(|e| !e.is_dir).count() as i64;
    summary.errors.extend(errors);

    let existing = db.direct_child_nodes(parent_id)?;
    let existing_map: HashMap<String, NodeRecord> = existing
        .into_iter()
        // 引用节点由引用子系统维护，不参与真实文件对账，避免同名的引用覆盖真实条目
        .filter(|n| in_ref || !ref_related(n))
        .map(|n| (n.name.clone(), n))
        .collect();

    let mut extract_indexes: Vec<usize> = Vec::new();
    for (index, entry) in entries.iter().enumerate() {
        if entry.is_dir {
            continue;
        }
        if media_type_for_path(&entry.real_path).is_none() {
            continue;
        }
        match existing_map.get(&entry.name) {
            Some(node) if media_signature_matches(entry, node) => {}
            _ => extract_indexes.push(index),
        }
    }

    let mut extras: Vec<Option<Extras>> = vec![None; entries.len()];
    if !extract_indexes.is_empty() {
        let computed: Vec<(usize, Extras)> = extract_indexes
            .par_iter()
            .map(|&index| {
                let entry = &entries[index];
                let media_type =
                    media_type_for_path(&entry.real_path).unwrap_or(MediaType::Image);
                let extension = extension_lower(&entry.real_path);
                (
                    index,
                    extract_extras(&entry.real_path, media_type, &extension),
                )
            })
            .collect();
        for (index, value) in computed {
            extras[index] = Some(value);
        }
    }

    let transaction = db.begin()?;
    let mut seen: HashSet<String> = HashSet::with_capacity(entries.len());
    for (index, entry) in entries.iter().enumerate() {
        let name = entry.name.clone();
        seen.insert(name.clone());
        let existing_node = existing_map.get(&name);
        // 引用相关节点只由引用子系统维护，不能用磁盘条目覆盖其引用身份
        if !in_ref && existing_node.map_or(false, |n| ref_related(n)) {
            continue;
        }

        if entry.is_dir {
            if existing_node.is_some() {
                continue;
            }
            let upsert = if in_ref {
                NodeUpsert {
                    parent_id,
                    name,
                    kind: NodeKind::RefFolder,
                    media_type: None,
                    extension: String::new(),
                    size: 0,
                    mtime: entry.mtime,
                    date_taken: None,
                    width: None,
                    height: None,
                    duration_ms: None,
                    ref_uuid: ref_uuid.clone(),
                    ref_root_id,
                    ref_target: None,
                    is_ref_root: false,
                }
            } else {
                NodeUpsert::real_folder(parent_id, name, entry.mtime)
            };
            db.upsert_node(&upsert)?;
            summary.added += 1;
            continue;
        }

        let media_type = match media_type_for_path(&entry.real_path) {
            Some(value) => value,
            None => continue,
        };
        let unchanged = match existing_node {
            Some(node) => media_signature_matches(entry, node),
            _ => false,
        };
        if unchanged {
            continue;
        }
        let mut upsert = NodeUpsert::foldered_file(
            parent_id,
            name,
            entry.size,
            entry.mtime,
            Some(media_type),
            extension_lower(&entry.real_path),
            None,
            None,
        );
        if let Some(value) = extras[index] {
            upsert.width = value.width;
            upsert.height = value.height;
            upsert.duration_ms = value.duration_ms;
            upsert.date_taken = value.date_taken;
        }
        if in_ref {
            upsert.kind = NodeKind::RefFile;
            upsert.ref_uuid = ref_uuid.clone();
            upsert.ref_root_id = ref_root_id;
        }
        db.upsert_node(&upsert)?;
        if existing_node.is_some() {
            summary.updated += 1;
        } else {
            summary.added += 1;
        }
    }

    let mut stale: HashSet<i64> = HashSet::new();
    for (name, node) in &existing_map {
        if seen.contains(name) {
            continue;
        }
        // 引用不在磁盘上，不能因为它没出现在目录列表里就当作已删除
        if !in_ref && ref_related(node) {
            continue;
        }
        if node.kind.is_folder() {
            for id in db.node_ids_in_subtree(node.id)? {
                stale.insert(id);
            }
        } else {
            stale.insert(node.id);
        }
    }
    if !stale.is_empty() {
        let ids: Vec<i64> = stale.into_iter().collect();
        summary.removed += ids.len() as i64;
        db.delete_stale_nodes(&ids)?;
    }

    transaction
        .commit()
        .map_err(|error| AppError::Db(error.to_string()))?;
    summary.elapsed_ms = started.elapsed().as_millis() as i64;
    Ok(summary)
}

fn empty_summary(started: Instant) -> ScanSummary {
    ScanSummary {
        scanned: 0,
        media: 0,
        added: 0,
        updated: 0,
        removed: 0,
        errors: Vec::new(),
        elapsed_ms: started.elapsed().as_millis() as i64,
    }
}

/// 把库内 real_path 解析为本地物理路径：相对路径按库根目录拼接，
/// 绝对路径与网络地址原样返回。这样 WebDAV 创建的库在本地打开时
/// 也能用同一套本地文件逻辑处理。
fn physical_path(root: &Path, real_path: &str) -> PathBuf {
    if real_path.is_empty() {
        return root.to_path_buf();
    }
    if real_path.starts_with('/')
        || real_path.starts_with("http://")
        || real_path.starts_with("https://")
    {
        return PathBuf::from(real_path);
    }
    join_relative(root, real_path)
}

/// 节点的 real_path 是否以库内相对路径存储（WebDAV 创建的库）。
fn is_relative_stored(real_path: &str) -> bool {
    !real_path.is_empty()
        && !real_path.starts_with('/')
        && !real_path.starts_with("http://")
        && !real_path.starts_with("https://")
}

/// 按库原有的存储风格生成 real_path：
/// 相对风格的库写回库内相对路径（保证库可整体迁移），否则写绝对路径。
fn stored_path(root: &Path, path: &Path, relative_style: bool) -> String {
    if relative_style {
        let relative = relative_string(root, path);
        if !relative.is_empty() {
            return relative;
        }
    }
    path.to_string_lossy().to_string()
}

/// 非递归列出某个目录的直接子项（与 walk_physical 共用过滤规则），
/// 每项的 relative 为文件名，parent_relative 为传入的库内前缀。
fn list_direct_children(target: &Path, prefix: &str, errors: &mut Vec<String>) -> Vec<FsEntry> {
    let mut entries = Vec::new();
    let read_dir = match fs::read_dir(target) {
        Ok(value) => value,
        Err(error) => {
            errors.push(format!("{}: {error}", target.to_string_lossy()));
            return entries;
        }
    };
    for item in read_dir {
        let entry = match item {
            Ok(value) => value,
            Err(error) => {
                if errors.len() < 100 {
                    errors.push(error.to_string());
                }
                continue;
            }
        };
        let path = entry.path();
        let name = entry.file_name().to_string_lossy().to_string();
        if is_ignored_name(&name) {
            continue;
        }
        let file_type = match entry.file_type() {
            Ok(value) => value,
            Err(_) => continue,
        };
        if file_type.is_symlink() {
            continue;
        }
        let is_dir = file_type.is_dir();
        if is_dir {
            if directory_has_nomedia(&path) {
                continue;
            }
        } else if media_type_for_path(&path).is_none() {
            continue;
        }
        let metadata = match entry.metadata() {
            Ok(value) => value,
            Err(error) => {
                if errors.len() < 100 {
                    errors.push(format!("{}: {error}", path.to_string_lossy()));
                }
                continue;
            }
        };
        entries.push(FsEntry {
            name,
            relative: String::new(),
            parent_relative: prefix.to_string(),
            is_dir,
            real_path: path,
            size: if is_dir { 0 } else { metadata.len() as i64 },
            mtime: system_time_ms(metadata.modified().unwrap_or(UNIX_EPOCH)),
        });
    }
    entries.sort_by(|left, right| left.name.cmp(&right.name));
    entries
}

fn scan_real_scope(db: &LibraryDb, full: bool, summary: &mut ScanSummary) -> Result<()> {
    let root = db.root().to_path_buf();
    let mut errors = Vec::new();
    let entries = walk_physical(&root, &mut errors);
    summary.scanned += entries.len() as i64;
    summary.errors.extend(errors);
    summary.media += entries.iter().filter(|entry| !entry.is_dir).count() as i64;

    let existing_with_paths = db.all_nodes_with_paths()?;
    let existing_map: HashMap<String, NodeRecord> = existing_with_paths
        .into_iter()
        // 只对真实节点做文件系统对账；引用节点的物化路径可能与真实目录同名
        .filter(|(node, _)| node.ref_uuid.is_none() && !node.is_ref_root)
        .map(|(node, path)| (path, node))
        .collect();

    let mut extract_indexes: Vec<usize> = Vec::new();
    for (index, entry) in entries.iter().enumerate() {
        if entry.is_dir {
            continue;
        }
        if media_type_for_path(&entry.real_path).is_none() {
            continue;
        }
        match existing_map.get(&entry.relative) {
            Some(node) if !full && media_signature_matches(entry, node) => {}
            _ => extract_indexes.push(index),
        }
    }

    let mut extras: Vec<Option<Extras>> = vec![None; entries.len()];
    if !extract_indexes.is_empty() {
        let computed: Vec<(usize, Extras)> = extract_indexes
            .par_iter()
            .map(|&index| {
                let entry = &entries[index];
                let media_type =
                    media_type_for_path(&entry.real_path).unwrap_or(MediaType::Image);
                let extension = extension_lower(&entry.real_path);
                (
                    index,
                    extract_extras(&entry.real_path, media_type, &extension),
                )
            })
            .collect();
        for (index, value) in computed {
            extras[index] = Some(value);
        }
    }

    let transaction = db.begin()?;
    let mut id_map: HashMap<String, i64> = existing_map
        .iter()
        .map(|(relative, node)| (relative.clone(), node.id))
        .collect();
    let mut seen: HashSet<String> = HashSet::with_capacity(entries.len());

    for (index, entry) in entries.iter().enumerate() {
        seen.insert(entry.relative.clone());
        let parent_id = if entry.parent_relative.is_empty() {
            None
        } else {
            id_map.get(&entry.parent_relative).copied()
        };
        let existing_node = existing_map.get(&entry.relative);
        // 引用相关节点只由引用子系统维护：全量扫描若用真实节点覆盖，
        // ref_uuid/is_ref_root 会被抹掉，之后编辑引用会提示"引用不存在"
        if existing_node.map_or(false, |n| ref_related(n)) {
            continue;
        }

        if entry.is_dir {
            if existing_node.is_some() {
                continue;
            }
            let node = NodeUpsert::real_folder(parent_id, entry.name.clone(), entry.mtime);
            let id = db.upsert_node(&node)?;
            id_map.insert(entry.relative.clone(), id);
            summary.added += 1;
            continue;
        }

        let media_type = match media_type_for_path(&entry.real_path) {
            Some(value) => value,
            None => continue,
        };
        let unchanged = match existing_node {
            Some(node) if !full => media_signature_matches(entry, node),
            _ => false,
        };
        if unchanged {
            continue;
        }

        let mut node = NodeUpsert::foldered_file(
            parent_id,
            entry.name.clone(),
            entry.size,
            entry.mtime,
            Some(media_type),
            extension_lower(&entry.real_path),
            None,
            None,
        );
        if let Some(value) = extras[index] {
            node.width = value.width;
            node.height = value.height;
            node.duration_ms = value.duration_ms;
            node.date_taken = value.date_taken;
        }
        let id = db.upsert_node(&node)?;
        id_map.insert(entry.relative.clone(), id);
        if existing_node.is_some() {
            summary.updated += 1;
        } else {
            summary.added += 1;
        }
    }

    let mut stale: HashSet<i64> = HashSet::new();
    for (relative, node) in &existing_map {
        if seen.contains(relative) {
            continue;
        }
        // 引用不在磁盘上，全量扫描不能把它当作已删除
        if ref_related(node) {
            continue;
        }
        if node.kind.is_folder() {
            for id in db.node_ids_in_subtree(node.id)? {
                stale.insert(id);
            }
        } else {
            stale.insert(node.id);
        }
    }
    if !stale.is_empty() {
        let ids: Vec<i64> = stale.into_iter().collect();
        summary.removed += ids.len() as i64;
        db.delete_stale_nodes(&ids)?;
    }

    transaction
        .commit()
        .map_err(|error| AppError::Db(error.to_string()))?;
    Ok(())
}

fn scan_all_references(db: &LibraryDb, full: bool, summary: &mut ScanSummary) -> Result<()> {
    for reference in db.ref_roots()? {
        if let Err(error) = scan_one_reference(db, &reference, full, summary) {
            if summary.errors.len() < 100 {
                summary.errors.push(format!(
                    "引用「{}」扫描失败: {error}",
                    reference.name
                ));
            }
        }
    }
    Ok(())
}

fn scan_one_reference(
    db: &LibraryDb,
    reference: &NodeRecord,
    full: bool,
    summary: &mut ScanSummary,
) -> Result<()> {
    let Some(uuid) = reference.ref_uuid.clone() else {
        return Ok(());
    };
    // 非本地绝对路径（WebDAV 网络引用、WebDAV 库内的相对路径）无法用文件系统扫描，
    // 子条目由调用方（Kotlin 侧）通过 PROPFIND 懒加载后写入索引。
    if !reference.real_path.starts_with('/') {
        return Ok(());
    }
    let target = PathBuf::from(&reference.real_path);

    if !target.exists() {
        db.mark_reference_missing(&uuid, true)?;
        if summary.errors.len() < 100 {
            summary.errors.push(format!("引用未就绪: {}", reference.name));
        }
        return Ok(());
    }

    let root_metadata = fs::metadata(&target)?;
    db.update_node_file_state(
        reference.id,
        if target.is_dir() {
            0
        } else {
            root_metadata.len() as i64
        },
        system_time_ms(root_metadata.modified().unwrap_or(UNIX_EPOCH)),
        false,
    )?;

    if !target.is_dir() {
        return Ok(());
    }

    let mut errors = Vec::new();
    let entries = walk_physical(&target, &mut errors);
    summary.scanned += entries.len() as i64;
    summary.media += entries.iter().filter(|entry| !entry.is_dir).count() as i64;
    summary.errors.extend(errors);

    let anchor = db.relative_path_of(reference.id)?;
    // 只对账属于本引用（同一 ref_uuid）的节点；嵌套引用根及其子树由各自维护。
    let existing_with_paths: Vec<(NodeRecord, String)> = db
        .subtree_nodes_with_paths(reference.id, &anchor)?
        .into_iter()
        .filter(|(node, _)| {
            node.id == reference.id || node.ref_uuid.as_deref() == Some(uuid.as_str())
        })
        .collect();
    let existing_map: HashMap<String, NodeRecord> = existing_with_paths
        .iter()
        .map(|(node, path)| (path.clone(), node.clone()))
        .collect();

    let mut extract_indexes: Vec<usize> = Vec::new();
    for (index, entry) in entries.iter().enumerate() {
        if entry.is_dir {
            continue;
        }
        let full_relative = format!("{anchor}/{}", entry.relative);
        match existing_map.get(&full_relative) {
            Some(node) if !full && media_signature_matches(entry, node) => {}
            _ => extract_indexes.push(index),
        }
    }

    let mut extras: Vec<Option<Extras>> = vec![None; entries.len()];
    if !extract_indexes.is_empty() {
        let computed: Vec<(usize, Extras)> = extract_indexes
            .par_iter()
            .map(|&index| {
                let entry = &entries[index];
                let media_type =
                    media_type_for_path(&entry.real_path).unwrap_or(MediaType::Image);
                let extension = extension_lower(&entry.real_path);
                (
                    index,
                    extract_extras(&entry.real_path, media_type, &extension),
                )
            })
            .collect();
        for (index, value) in computed {
            extras[index] = Some(value);
        }
    }

    let transaction = db.begin()?;
    let mut id_map: HashMap<String, i64> = existing_map
        .iter()
        .map(|(path, node)| (path.clone(), node.id))
        .collect();
    id_map.insert(anchor.clone(), reference.id);
    let mut seen: HashSet<String> = HashSet::with_capacity(entries.len() + 1);
    seen.insert(anchor.clone());

    for (index, entry) in entries.iter().enumerate() {
        let full_relative = format!("{anchor}/{}", entry.relative);
        seen.insert(full_relative.clone());
        let parent_key = if entry.parent_relative.is_empty() {
            anchor.clone()
        } else {
            format!("{anchor}/{}", entry.parent_relative)
        };
        let parent_id = id_map.get(&parent_key).copied().or(Some(reference.id));
        let existing_node = existing_map.get(&full_relative);

        if entry.is_dir {
            if existing_node.is_some() {
                continue;
            }
            let node = NodeUpsert {
                parent_id,
                name: entry.name.clone(),
                kind: NodeKind::RefFolder,
                media_type: None,
                extension: String::new(),
                size: 0,
                mtime: entry.mtime,
                date_taken: None,
                width: None,
                height: None,
                duration_ms: None,
                ref_uuid: Some(uuid.clone()),
                ref_root_id: Some(reference.id),
                ref_target: None,
                is_ref_root: false,
            };
            let id = db.upsert_node(&node)?;
            id_map.insert(full_relative, id);
            summary.added += 1;
            continue;
        }

        let media_type = match media_type_for_path(&entry.real_path) {
            Some(value) => value,
            None => continue,
        };
        let unchanged = match existing_node {
            Some(node) if !full => media_signature_matches(entry, node),
            _ => false,
        };
        if unchanged {
            continue;
        }
        let mut node = NodeUpsert {
            parent_id,
            name: entry.name.clone(),
            kind: NodeKind::RefFile,
            media_type: Some(media_type),
            extension: extension_lower(&entry.real_path),
            size: entry.size,
            mtime: entry.mtime,
            date_taken: None,
            width: None,
            height: None,
            duration_ms: None,
            ref_uuid: Some(uuid.clone()),
            ref_root_id: Some(reference.id),
            ref_target: None,
            is_ref_root: false,
        };
        if let Some(value) = extras[index] {
            node.width = value.width;
            node.height = value.height;
            node.duration_ms = value.duration_ms;
            node.date_taken = value.date_taken;
        }
        let id = db.upsert_node(&node)?;
        id_map.insert(full_relative, id);
        if existing_node.is_some() {
            summary.updated += 1;
        } else {
            summary.added += 1;
        }
    }

    let mut stale: HashSet<i64> = HashSet::new();
    for (relative, node) in &existing_map {
        if seen.contains(relative) || node.id == reference.id {
            continue;
        }
        if node.kind.is_folder() {
            for id in db.node_ids_in_subtree(node.id)? {
                stale.insert(id);
            }
        } else {
            stale.insert(node.id);
        }
    }
    if !stale.is_empty() {
        let ids: Vec<i64> = stale.into_iter().collect();
        summary.removed += ids.len() as i64;
        db.delete_stale_nodes(&ids)?;
    }

    transaction
        .commit()
        .map_err(|error| AppError::Db(error.to_string()))?;
    Ok(())
}

fn reference_depth(db: &LibraryDb, mut parent_id: Option<i64>) -> Result<usize> {
    let mut depth = 0usize;
    let mut guard = 0;
    while let Some(id) = parent_id {
        guard += 1;
        if guard > 256 {
            break;
        }
        match db.node_by_id(id)? {
            Some(node) => {
                if node.is_ref_root {
                    depth += 1;
                }
                parent_id = node.parent_id;
            }
            None => break,
        }
    }
    Ok(depth)
}

/// 引用创建方式：本地绝对路径、库内相对路径、WebDAV 网络地址。
#[derive(Debug, Clone)]
pub enum RefTarget {
    Local { path: String },
    Library { node_id: i64 },
    WebDav { url: String, is_dir: bool },
}

pub fn create_reference(
    root: impl AsRef<Path>,
    parent_id: Option<i64>,
    name: Option<&str>,
    target: RefTarget,
) -> Result<ReferenceResult> {
    let mut db = LibraryDb::open(root)?;

    // 解析目标：得到 (是否文件夹, 解析后的物理/远端路径, 默认名称, 媒体类型, 扩展名, 库内相对路径)
    let (is_dir, resolved_path, default_name, media_type, extension, lib_path) = match target {
        RefTarget::Local { path } => {
            let target = PathBuf::from(&path).canonicalize().map_err(|_| {
                AppError::Msg("引用目标不存在或无法访问".to_string())
            })?;
            let is_dir = target.is_dir();
            if !is_dir && !target.is_file() {
                return Err(AppError::Msg("引用目标不是文件或文件夹".to_string()));
            }
            let media_type = if is_dir {
                None
            } else {
                media_type_for_path(&target)
            };
            if !is_dir && media_type.is_none() {
                return Err(AppError::Msg("不支持引用该类型的文件".to_string()));
            }
            let name = target
                .file_name()
                .and_then(|value| value.to_str())
                .map(|value| value.to_string())
                .unwrap_or_else(|| "引用".to_string());
            let extension = if is_dir {
                String::new()
            } else {
                extension_lower(&target)
            };
            (
                is_dir,
                target.to_string_lossy().to_string(),
                name,
                media_type,
                extension,
                None,
            )
        }
        RefTarget::Library { node_id } => {
            let node = db
                .node_by_id(node_id)?
                .ok_or_else(|| AppError::Msg("引用目标不存在".to_string()))?;
            // 引用子树内的普通条目按实际文件处理，允许再次创建引用；
            // 只有引用根本身不能被二次引用（复制引用请走 duplicate 流程）。
            if node.is_ref_root {
                return Err(AppError::Msg("不能引用引用根".to_string()));
            }
            if node.missing {
                return Err(AppError::Msg("引用目标未就绪".to_string()));
            }
            // 库内引用保存目标条目的库内相对路径，跨设备解析到同一位置。
            // 引用子树内的条目对应真实文件：新引用应指向实际文件本身，
            // 不能把引用逻辑路径当作库内目标（后续无法二次解析）。
            let lib_path = if node.ref_uuid.is_some() && node.real_path.starts_with('/') {
                None
            } else {
                Some(db.relative_path_of(node.id)?)
            };
            (
                node.kind.is_folder(),
                node.real_path.clone(),
                node.name.clone(),
                node.media_type,
                node.extension.clone(),
                lib_path,
            )
        }
        RefTarget::WebDav { url, is_dir } => {
            let trimmed = url.trim().trim_end_matches('/').to_string();
            if !(trimmed.starts_with("http://") || trimmed.starts_with("https://")) {
                return Err(AppError::Msg("请输入有效的 WebDAV 地址".to_string()));
            }
            let segment = trimmed
                .rsplit('/')
                .next()
                .filter(|value| !value.is_empty())
                .unwrap_or("网络位置")
                .to_string();
            // 地址末段可能包含 user:pass@，取 host 之后的路径末段作为默认名称
            let default_name = segment
                .rsplit('@')
                .next()
                .unwrap_or(&segment)
                .to_string();
            // 是否文件夹由用户在输入地址时手动指定，这里以用户选择为准。
            let media_type = if is_dir {
                None
            } else {
                media_type_for_path(Path::new(&trimmed))
            };
            let extension = if is_dir {
                String::new()
            } else {
                extension_lower(Path::new(&trimmed))
            };
            (
                is_dir,
                trimmed,
                default_name,
                media_type,
                extension,
                None,
            )
        }
    };

    if let Some(id) = parent_id {
        let node = db
            .node_by_id(id)?
            .ok_or_else(|| AppError::Msg("父文件夹不存在".to_string()))?;
        if !node.kind.is_folder() {
            return Err(AppError::Msg("只能在文件夹内创建引用".to_string()));
        }
    }

    if reference_depth(&db, parent_id)? >= 32 {
        return Err(AppError::Msg("引用嵌套层级过深".to_string()));
    }

    if db.has_reference_to_in_parent(parent_id, &resolved_path)? {
        return Err(AppError::Msg("此文件夹内已存在指向该位置的引用".to_string()));
    }

    let uuid = uuid::Uuid::new_v4().to_string();

    let display_name = name
        .map(|value| value.trim().to_string())
        .filter(|value| !value.is_empty())
        .unwrap_or(default_name);

    let extras = match (is_dir, media_type) {
        (false, Some(kind)) if resolved_path.starts_with('/') => {
            extract_extras(Path::new(&resolved_path), kind, &extension)
        }
        _ => Extras::default(),
    };
    let (size, mtime) = if resolved_path.starts_with('/') {
        let metadata = fs::metadata(&resolved_path)?;
        (
            if is_dir { 0 } else { metadata.len() as i64 },
            system_time_ms(metadata.modified().unwrap_or(UNIX_EPOCH)),
        )
    } else {
        (0, unix_ms_now())
    };

    let node = NodeUpsert {
        parent_id,
        name: display_name.clone(),
        kind: if is_dir {
            NodeKind::RefFolder
        } else {
            NodeKind::RefFile
        },
        media_type,
        extension,
        size,
        mtime,
        date_taken: extras.date_taken,
        width: extras.width,
        height: extras.height,
        duration_ms: extras.duration_ms,
        ref_uuid: Some(uuid.clone()),
        ref_root_id: None,
        ref_target: Some(resolved_path.clone()),
        is_ref_root: true,
    };
    let node_id = db.upsert_node(&node)?;
    db.set_ref_root_self(node_id)?;
    if let Some(value) = lib_path.as_deref() {
        db.set_ref_lib_path(node_id, Some(value))?;
    }

    let mut summary = ScanSummary {
        scanned: 0,
        media: 0,
        added: 0,
        updated: 0,
        removed: 0,
        errors: Vec::new(),
        elapsed_ms: 0,
    };
    let stored = db
        .node_by_id(node_id)?
        .ok_or_else(|| AppError::Msg("引用创建失败".to_string()))?;
    // 只有本地绝对路径可以立即扫描子项；库内/WebDAV 远端条目由调用方懒加载。
    if resolved_path.starts_with('/') {
        scan_one_reference(&db, &stored, true, &mut summary)?;
    }
    db.touch_library()?;

    Ok(ReferenceResult {
        node_id,
        name: display_name,
        kind: stored.kind,
        physical_path: nyapic_db::query::resolve_physical_path(db.root(), &resolved_path),
    })
}

/// 解析单个库内引用：按目标相对路径重新定位真实路径。
/// 引用根是路径锚点，更新它即可；其子项路径由父链推导。
fn resolve_one_library_ref(db: &LibraryDb, node_id: i64, lib_path: &str) -> Result<()> {
    match db.node_by_relative_path(lib_path)? {
        Some(target) if !target.kind.is_virtual() => {
            db.update_ref_resolved(node_id, &target.real_path, target.missing)?;
        }
        _ => {
            if let Ok(Some(node)) = db.node_by_id(node_id) {
                if let Some(uuid) = node.ref_uuid.as_deref() {
                    db.mark_reference_missing(uuid, true)?;
                }
            }
        }
    }
    Ok(())
}

/// 重新解析库中所有库内引用（目标可能在另一台设备上被移动或删除）。
pub fn resolve_library_references(db: &LibraryDb) -> Result<()> {
    for (node_id, _uuid, _old_real, lib_path, _name) in db.library_ref_roots()? {
        resolve_one_library_ref(db, node_id, &lib_path)?;
    }
    Ok(())
}

/// 解析指定引用（若它是库内引用）。
pub fn resolve_reference(db: &LibraryDb, node_id: i64) -> Result<()> {
    let Some(lib_path) = db.ref_lib_path(node_id)? else {
        return Ok(());
    };
    resolve_one_library_ref(db, node_id, &lib_path)
}

pub fn rescan_reference(root: impl AsRef<Path>, node_id: i64) -> Result<ScanSummary> {
    let started = Instant::now();
    let db = LibraryDb::open(root)?;
    let node = db
        .node_by_id(node_id)?
        .ok_or_else(|| AppError::Msg("引用不存在".to_string()))?;
    if !node.is_ref_root {
        return Err(AppError::Msg("该条目不是引用".to_string()));
    }
    // 库内引用先按相对路径重新解析目标位置
    resolve_reference(&db, node_id)?;
    let mut summary = ScanSummary {
        scanned: 0,
        media: 0,
        added: 0,
        updated: 0,
        removed: 0,
        errors: Vec::new(),
        elapsed_ms: 0,
    };
    // 解析后物理路径可能已变化，重新读取节点再扫描
    let node = db.node_by_id(node_id)?.unwrap_or(node);
    scan_one_reference(&db, &node, true, &mut summary)?;
    summary.elapsed_ms = started.elapsed().as_millis() as i64;
    Ok(summary)
}

pub fn delete_reference(root: impl AsRef<Path>, node_id: i64) -> Result<()> {
    let mut db = LibraryDb::open(root)?;
    let node = db
        .node_by_id(node_id)?
        .ok_or_else(|| AppError::Msg("引用不存在".to_string()))?;
    if !node.is_ref_root {
        return Err(AppError::Msg("该条目不是引用".to_string()));
    }
    db.delete_node_subtree(node_id)?;
    db.touch_library()?;
    Ok(())
}

/// 远端（WebDAV）引用的一个子条目。relative_path 为含引用前缀的完整库内路径。
#[derive(Debug, Clone)]
pub struct RemoteRefEntry {
    pub relative_path: String,
    pub name: String,
    pub real_path: String,
    pub is_dir: bool,
    pub size: i64,
    pub mtime: i64,
}

/// 写入远端引用的子条目索引：仅同步该引用子树，不影响库内其它节点。
/// 返回写入的条目数。服务器上已不存在的条目会被移除。
pub fn index_ref_entries(
    root: impl AsRef<Path>,
    ref_node_id: i64,
    entries: &[RemoteRefEntry],
) -> Result<i64> {
    let mut db = LibraryDb::open(root)?;
    let reference = db
        .node_by_id(ref_node_id)?
        .ok_or_else(|| AppError::Msg("引用不存在".to_string()))?;
    // 引用根节点和引用子树内的子文件夹都可以懒加载（远端逐层展开）
    let Some(uuid) = reference.ref_uuid.clone() else {
        return Err(AppError::Msg("该条目不是引用".to_string()));
    };
    let ref_root_id = reference
        .ref_root_id
        .ok_or_else(|| AppError::Msg("引用根节点缺失".to_string()))?;

    let anchor = db.relative_path_of(reference.id)?;
    // 只对账属于本引用（同一 ref_uuid）的节点；嵌套引用根及其子树由各自维护。
    let existing_with_paths: Vec<(NodeRecord, String)> = db
        .subtree_nodes_with_paths(reference.id, &anchor)?
        .into_iter()
        .filter(|(node, _)| {
            node.id == reference.id || node.ref_uuid.as_deref() == Some(uuid.as_str())
        })
        .collect();
    let mut id_map: HashMap<String, i64> = existing_with_paths
        .iter()
        .map(|(node, path)| (path.clone(), node.id))
        .collect();
    id_map.insert(anchor.clone(), reference.id);
    let existing_map: HashMap<String, NodeRecord> = existing_with_paths
        .into_iter()
        .map(|(node, path)| (path, node))
        .collect();

    // 目录优先、层级由浅到深，保证父目录先于子项创建
    let mut sorted: Vec<&RemoteRefEntry> = entries.iter().collect();
    sorted.sort_by_key(|entry| {
        let depth = entry.relative_path.chars().filter(|&c| c == '/').count();
        (if entry.is_dir { 0 } else { 1 }, depth)
    });

    let mut seen: HashSet<String> = HashSet::new();
    seen.insert(anchor.clone());
    let mut written = 0i64;
    for entry in sorted {
        if entry.relative_path.is_empty() || entry.relative_path == anchor {
            continue;
        }
        seen.insert(entry.relative_path.clone());
        let parent_key = entry
            .relative_path
            .rsplit_once('/')
            .map(|(parent, _)| parent)
            .unwrap_or(&anchor);
        let parent_id = id_map
            .get(parent_key)
            .copied()
            .or(Some(reference.id));

        let node = NodeUpsert {
            parent_id,
            name: entry.name.clone(),
            kind: if entry.is_dir {
                NodeKind::RefFolder
            } else {
                NodeKind::RefFile
            },
            media_type: if entry.is_dir {
                None
            } else {
                media_type_for_path(Path::new(&entry.real_path))
            },
            extension: if entry.is_dir {
                String::new()
            } else {
                extension_lower(Path::new(&entry.real_path))
            },
            size: entry.size,
            mtime: entry.mtime,
            date_taken: None,
            width: None,
            height: None,
            duration_ms: None,
            ref_uuid: Some(uuid.clone()),
            ref_root_id: Some(ref_root_id),
            ref_target: None,
            is_ref_root: false,
        };
        let id = db.upsert_node(&node)?;
        id_map.insert(entry.relative_path.clone(), id);
        written += 1;
    }

    // 清理远端已删除的子条目（保留引用自身）
    let mut stale: Vec<i64> = Vec::new();
    for (relative, node) in &existing_map {
        if seen.contains(relative) {
            continue;
        }
        if node.kind.is_folder() {
            for id in db.node_ids_in_subtree(node.id)? {
                stale.push(id);
            }
        } else {
            stale.push(node.id);
        }
    }
    if !stale.is_empty() {
        db.delete_stale_nodes(&stale)?;
    }

    db.mark_reference_missing(&uuid, false)?;
    db.touch_library()?;
    Ok(written)
}

/// 单目录远端（WebDAV）增量索引：仅对账 [parent_node_id] 的**直接子项**，不递归。
/// 父节点带 ref_uuid 时子项写为 RefFolder/RefFile（WebDAV 引用），否则写为
/// RealFolder/RealFile（WebDAV 库内普通目录）。远端已删除的直接子项会被清理。
/// 返回新增/更新/删除的条目总数（用于决定是否通知 UI 刷新）。
pub fn index_remote_dir(
    root: impl AsRef<Path>,
    parent_node_id: Option<i64>,
    entries: &[RemoteRefEntry],
) -> Result<i64> {
    let mut db = LibraryDb::open(root)?;
    // 父节点为 None 时表示库根目录（parent_id = NULL）
    let (parent_id, parent_path, in_ref, ref_uuid, ref_root_id) = match parent_node_id {
        Some(id) => {
            let parent = db
                .node_by_id(id)?
                .ok_or_else(|| AppError::Msg("父节点不存在".to_string()))?;
            if !parent.kind.is_folder() {
                return Err(AppError::Msg("父节点不是文件夹".to_string()));
            }
            let ref_root_id = parent
                .ref_root_id
                .or(if parent.is_ref_root { Some(parent.id) } else { None });
            (
                Some(parent.id),
                db.relative_path_of(parent.id)?,
                parent.ref_uuid.is_some(),
                parent.ref_uuid.clone(),
                ref_root_id,
            )
        }
        None => (None, String::new(), false, None, None),
    };

    let existing = db.direct_child_nodes(parent_id)?;
    let existing_map: HashMap<String, NodeRecord> = existing
        .into_iter()
        .filter(|n| in_ref || !ref_related(n))
        .map(|node| (node.name.clone(), node))
        .collect();

    let transaction = db.begin()?;
    let mut seen: HashSet<String> = HashSet::with_capacity(entries.len());
    let mut changed = 0i64;
    for entry in entries {
        if entry.relative_path.is_empty() || entry.relative_path == parent_path {
            continue;
        }
        seen.insert(entry.name.clone());
        let existing_node = existing_map.get(&entry.name);
        // 远端列表里没有引用：不能用远端条目覆盖库内的引用节点
        if !in_ref && existing_node.map_or(false, |n| ref_related(n)) {
            continue;
        }
        let unchanged = existing_node.map_or(false, |node| {
            !node.missing
                && node.kind.is_folder() == entry.is_dir
                && node.size == entry.size
                && node.mtime == entry.mtime
        });
        if unchanged {
            continue;
        }
        let (kind, node_ref_uuid, node_ref_root) = if in_ref {
            (
                if entry.is_dir {
                    NodeKind::RefFolder
                } else {
                    NodeKind::RefFile
                },
                ref_uuid.clone(),
                ref_root_id,
            )
        } else {
            (
                if entry.is_dir {
                    NodeKind::RealFolder
                } else {
                    NodeKind::RealFile
                },
                None,
                None,
            )
        };
        let node = NodeUpsert {
            parent_id,
            name: entry.name.clone(),
            kind,
            media_type: if entry.is_dir {
                None
            } else {
                media_type_for_path(Path::new(&entry.real_path))
            },
            extension: if entry.is_dir {
                String::new()
            } else {
                extension_lower(Path::new(&entry.real_path))
            },
            size: entry.size,
            mtime: entry.mtime,
            date_taken: None,
            width: None,
            height: None,
            duration_ms: None,
            ref_uuid: node_ref_uuid,
            ref_root_id: node_ref_root,
            ref_target: None,
            is_ref_root: false,
        };
        db.upsert_node(&node)?;
        changed += 1;
    }

    let mut stale: HashSet<i64> = HashSet::new();
    for (name, node) in &existing_map {
        if seen.contains(name) {
            continue;
        }
        // 引用不在远端列表里，不能因此被当作已删除
        if !in_ref && ref_related(node) {
            continue;
        }
        if node.kind.is_folder() {
            for id in db.node_ids_in_subtree(node.id)? {
                stale.insert(id);
            }
        } else {
            stale.insert(node.id);
        }
    }
    if !stale.is_empty() {
        let ids: Vec<i64> = stale.into_iter().collect();
        changed += ids.len() as i64;
        // 远端列表没出现的手动节点（应用内新建的文件夹）不能当作已删除：
        // 否则在 WebDAV 模式下进入该目录刷新一次，本地新建的文件夹就被清掉了
        db.delete_stale_nodes(&ids)?;
    }

    transaction
        .commit()
        .map_err(|error| AppError::Db(error.to_string()))?;
    db.touch_library()?;
    Ok(changed)
}

/// 重命名各阶段耗时（毫秒），用于定位“大文件夹改名卡顿”发生在哪一步。
#[derive(Debug, Clone, serde::Serialize)]
pub struct RenameTiming {
    pub total_ms: f64,
    pub open_db_ms: f64,
    pub load_node_ms: f64,
    pub fs_rename_ms: f64,
    pub rebase_ms: f64,
    pub index_ms: f64,
    pub touch_ms: f64,
    pub is_remote: bool,
}

fn elapsed_ms(start: Instant) -> f64 {
    start.elapsed().as_secs_f64() * 1000.0
}

pub fn rename_node(root: impl AsRef<Path>, node_id: i64, name: &str) -> Result<RenameTiming> {
    let started = Instant::now();
    let root = root.as_ref();
    let step = Instant::now();
    let mut db = LibraryDb::open(root)?;
    let open_db_ms = elapsed_ms(step);
    let step = Instant::now();
    let node = db
        .node_by_id(node_id)?
        .ok_or_else(|| AppError::Msg("条目不存在".to_string()))?;
    let load_node_ms = elapsed_ms(step);
    let trimmed = name.trim();
    if trimmed.is_empty() {
        return Err(AppError::Msg("名称不能为空".to_string()));
    }
    if trimmed.contains('/') || trimmed.contains('\\') {
        return Err(AppError::Msg("名称不能包含路径分隔符".to_string()));
    }
    // 本地库（real_path 为绝对路径）要真正重命名磁盘文件并同步索引路径，
    // 否则重新扫描会按旧路径找回文件、把改名撤销。WebDAV 库的 real_path 是远端地址，
    // 这里保持原有的仅改索引名称行为。
    // 引用根只改显示名；引用文件夹内部的普通条目则对应真实文件，必须实际改名。
    let is_local = node.real_path.starts_with('/');
    let mut fs_rename_ms = 0.0;
    let mut rebase_ms = 0.0;
    if is_local && !node.is_ref_root {
        let step = Instant::now();
        let old_path = PathBuf::from(&node.real_path);
        let parent = old_path
            .parent()
            .ok_or_else(|| AppError::Msg("无法定位所在目录".to_string()))?;
        let new_path = parent.join(trimmed);
        if new_path != old_path {
            if new_path.exists() {
                return Err(AppError::Msg("同名文件已存在".to_string()));
            }
            if old_path.exists() {
                fs::rename(&old_path, &new_path)?;
            }
        }
        fs_rename_ms = elapsed_ms(step);
        let step = Instant::now();
        let new_real = new_path.to_string_lossy().to_string();
        // 邻接表下只需改本节点：子节点路径由父链推导。
        // 引用根是独立锚点，指向本子树的引用需同步目标路径。
        db.rebase_ref_root_real_paths(&node.real_path, &new_real)?;
        rebase_ms = elapsed_ms(step);
    }
    let step = Instant::now();
    db.rename_node(node_id, trimmed)?;
    let index_ms = elapsed_ms(step);
    let step = Instant::now();
    db.touch_library()?;
    let touch_ms = elapsed_ms(step);
    Ok(RenameTiming {
        total_ms: elapsed_ms(started),
        open_db_ms,
        load_node_ms,
        fs_rename_ms,
        rebase_ms,
        index_ms,
        touch_ms,
        is_remote: !is_local,
    })
}

/// 删除一个媒体条目。真实文件会一并从磁盘删除；引用条目只移除索引记录。
pub fn delete_media(root: impl AsRef<Path>, node_id: i64) -> Result<()> {
    delete_media_inner(root.as_ref(), node_id)
}

/// 批量删除。删除被取消时用增量扫描把磁盘与索引重新对齐。
pub fn delete_media_batch(root: impl AsRef<Path>, node_ids: &[i64]) -> Result<usize> {
    let root = root.as_ref();
    reset_transfer();
    let mut deleted = 0usize;
    let mut interrupted = false;
    for node_id in node_ids {
        if transfer_cancelled() {
            interrupted = true;
            break;
        }
        match delete_media_inner(root, *node_id) {
            Ok(()) => deleted += 1,
            // 文件夹删到一半被取消：交给下面的增量扫描对齐
            Err(_) if transfer_cancelled() => {
                interrupted = true;
                break;
            }
            Err(error) => return Err(error),
        }
    }
    if interrupted {
        let _ = scan_library(root, false);
    }
    Ok(deleted)
}

fn delete_media_inner(root: &Path, node_id: i64) -> Result<()> {
    let mut db = LibraryDb::open(root)?;
    let node = db
        .node_by_id(node_id)?
        .ok_or_else(|| AppError::Msg("条目不存在".to_string()))?;
    match node.kind {
        NodeKind::RealFile => {
            // WebDAV 创建的库以库内相对路径存储，必须按库根目录解析后再删物理文件，
            // 否则只删掉索引、文件仍在磁盘上，重新扫描又会出现。
            let path = physical_path(root, &node.real_path);
            if path.exists() {
                fs::remove_file(path)?;
            }
            bump_done(1);
            db.delete_node_subtree(node_id)?;
        }
        NodeKind::RefFile | NodeKind::RefFolder => {
            db.delete_node_subtree(node_id)?;
        }
        NodeKind::RealFolder => {
            let path = physical_path(root, &node.real_path);
            if path.is_dir() && !remove_dir_progress(&path)? {
                return Err(AppError::Msg("已取消".to_string()));
            }
            db.delete_node_subtree(node_id)?;
        }
    }
    db.touch_library()?;
    Ok(())
}

/// 递归删除目录，逐文件上报进度并检查取消。
/// 返回 false 表示被取消，目录只删除了部分内容。
fn remove_dir_progress(path: &Path) -> Result<bool> {
    for entry in fs::read_dir(path)? {
        if transfer_cancelled() {
            return Ok(false);
        }
        let entry = entry?;
        let child = entry.path();
        if child.is_dir() {
            if !remove_dir_progress(&child)? {
                return Ok(false);
            }
        } else {
            fs::remove_file(&child)?;
            bump_done(1);
        }
    }
    fs::remove_dir(path)?;
    Ok(true)
}

/// 当前传输已完成的文件数，由 Kotlin 侧轮询读取。
static TRANSFER_DONE: AtomicU64 = AtomicU64::new(0);
/// 当前传输的取消标记；在文件之间检查，使取消能在复制过程中生效。
static TRANSFER_CANCEL: AtomicBool = AtomicBool::new(false);

/// 当前传输已完成的文件数。
pub fn transfer_done() -> u64 {
    TRANSFER_DONE.load(Ordering::Relaxed)
}

/// 当前传输是否已被请求取消。
pub fn transfer_cancelled() -> bool {
    TRANSFER_CANCEL.load(Ordering::Relaxed)
}

/// 请求中断当前传输，在下一个文件开始前生效。
pub fn cancel_transfer() {
    TRANSFER_CANCEL.store(true, Ordering::Relaxed);
}

pub fn reset_transfer() {
    TRANSFER_DONE.store(0, Ordering::Relaxed);
    TRANSFER_CANCEL.store(false, Ordering::Relaxed);
}

fn bump_done(count: u64) {
    TRANSFER_DONE.fetch_add(count, Ordering::Relaxed);
}

/// 供 WebDAV 传输等非本地复制路径上报进度（本地复制已在内部累加）。
pub fn bump_transfer_done(count: u64) {
    bump_done(count);
}

/// 统计文件（递归）数量，用于剪切时整体重命名后的进度。
fn count_files(path: &Path) -> u64 {
    if path.is_file() {
        return 1;
    }
    match fs::read_dir(path) {
        Ok(entries) => entries
            .filter_map(|entry| entry.ok())
            .map(|entry| {
                let child = entry.path();
                if child.is_dir() {
                    count_files(&child)
                } else {
                    1
                }
            })
            .sum(),
        Err(_) => 0,
    }
}

/// 分块复制单个文件，使大文件复制过程中也能响应取消。
/// 返回 false 表示被取消（已删除未完成的副本）。
fn copy_file(source: &Path, destination: &Path) -> Result<bool> {
    use std::io::{Read, Write};

    let mut input = fs::File::open(source)?;
    let mut output = fs::File::create(destination)?;
    let mut buffer = vec![0u8; 1 << 20];
    loop {
        if transfer_cancelled() {
            drop(output);
            let _ = fs::remove_file(destination);
            return Ok(false);
        }
        let read = input.read(&mut buffer)?;
        if read == 0 {
            break;
        }
        output.write_all(&buffer[..read])?;
    }
    Ok(true)
}

/// 递归复制整个目录。每复制一个文件上报进度并检查取消；
/// 返回 false 表示复制被取消（调用方需清理未完成的副本）。
fn copy_dir_all(source: &Path, destination: &Path) -> Result<bool> {
    fs::create_dir_all(destination)?;
    for entry in fs::read_dir(source)? {
        if transfer_cancelled() {
            return Ok(false);
        }
        let entry = entry?;
        let path = entry.path();
        let target = destination.join(entry.file_name());
        if path.is_dir() {
            if !copy_dir_all(&path, &target)? {
                return Ok(false);
            }
        } else {
            if !copy_file(&path, &target)? {
                return Ok(false);
            }
            bump_done(1);
        }
    }
    Ok(true)
}

/// 在目标目录中生成一个不重名的文件名。
fn unique_destination(dir: &Path, name: &str) -> PathBuf {
    let candidate = dir.join(name);
    if !candidate.exists() {
        return candidate;
    }
    let path = Path::new(name);
    let stem = path
        .file_stem()
        .and_then(|value| value.to_str())
        .unwrap_or("file");
    let extension = path
        .extension()
        .and_then(|value| value.to_str())
        .unwrap_or("");
    for index in 1..10000 {
        let next = if extension.is_empty() {
            format!("{stem} ({index})")
        } else {
            format!("{stem} ({index}).{extension}")
        };
        let candidate = dir.join(next);
        if !candidate.exists() {
            return candidate;
        }
    }
    dir.join(name)
}

/// 在目标文件夹下复制一个引用根节点：生成新 uuid，指向同一目标。
/// 仅创建根节点，子树由后续扫描（本地/库内引用）或懒加载（WebDAV 引用）填充。
/// 返回新节点 id；不是引用时返回 None。
fn duplicate_reference_root(
    db: &LibraryDb,
    source: &NodeRecord,
    target_parent_id: Option<i64>,
) -> Result<Option<i64>> {
    if source.ref_uuid.is_none() {
        return Ok(None);
    }
    let new_uuid = uuid::Uuid::new_v4().to_string();
    let node = NodeUpsert {
        parent_id: target_parent_id,
        name: source.name.clone(),
        kind: source.kind,
        media_type: source.media_type,
        extension: source.extension.clone(),
        size: source.size,
        mtime: source.mtime,
        date_taken: source.date_taken,
        width: source.width,
        height: source.height,
        duration_ms: source.duration_ms,
        ref_uuid: Some(new_uuid),
        ref_root_id: None,
        ref_target: Some(source.real_path.clone()),
        is_ref_root: true,
    };
    let new_id = db.upsert_node(&node)?;
    db.set_ref_root_self(new_id)?;
    // 库内引用需要复制目标相对路径，保证新引用在所有设备上都解析到同一位置
    if let Ok(Some(lib_path)) = db.ref_lib_path(source.id) {
        db.set_ref_lib_path(new_id, Some(&lib_path))?;
    }
    Ok(Some(new_id))
}

/// 在目标文件夹下复制一个引用根节点（新 uuid、指向同一目标），返回新节点 id。
/// 供 WebDAV 库等非本地传输路径调用：子树由调用方触发的扫描或懒加载填充。
pub fn duplicate_reference(
    root: impl AsRef<Path>,
    node_id: i64,
    target_folder_id: Option<i64>,
) -> Result<i64> {
    let mut db = LibraryDb::open(root)?;
    let source = db
        .node_by_id(node_id)?
        .ok_or_else(|| AppError::Msg("引用不存在".to_string()))?;
    if !source.is_ref_root {
        return Err(AppError::Msg("该条目不是引用".to_string()));
    }
    let target_parent_id = resolve_transfer_target(&db, target_folder_id)?;
    if let Some(parent) = target_parent_id {
        if db.is_in_subtree(parent, source.id)? {
            return Err(AppError::Msg("不能把引用复制到其自身内部".to_string()));
        }
    }
    let new_id = duplicate_reference_root(&db, &source, target_parent_id)?
        .ok_or_else(|| AppError::Msg("复制引用失败".to_string()))?;
    db.touch_library()?;
    Ok(new_id)
}

/// 把一个引用根（连同其子树）移动到目标文件夹下，仍保持为引用（不导入物理文件）。
/// 邻接表下只需更新根节点的 parent_id，子树结构天然跟随。
/// 返回是否实际发生了移动（目标为当前所在目录时为 false）。
fn move_reference_root(
    db: &mut LibraryDb,
    source: &NodeRecord,
    target_parent_id: Option<i64>,
) -> Result<bool> {
    if source.parent_id == target_parent_id {
        return Ok(false);
    }
    if let Some(parent) = target_parent_id {
        if db.is_in_subtree(parent, source.id)? {
            return Err(AppError::Msg("不能把引用移动到其自身内部".to_string()));
        }
    }
    db.set_node_parent(source.id, target_parent_id)?;
    Ok(true)
}

/// 把一个引用根（连同其子树）移动到目标文件夹下，仍保持为引用（不导入物理文件）。
pub fn move_reference(
    root: impl AsRef<Path>,
    node_id: i64,
    target_folder_id: Option<i64>,
) -> Result<()> {
    let mut db = LibraryDb::open(root)?;
    let source = db
        .node_by_id(node_id)?
        .ok_or_else(|| AppError::Msg("引用不存在".to_string()))?;
    if !source.is_ref_root {
        return Err(AppError::Msg("该条目不是引用".to_string()));
    }
    let target_parent_id = resolve_transfer_target(&db, target_folder_id)?;
    move_reference_root(&mut db, &source, target_parent_id)?;
    db.touch_library()?;
    Ok(())
}

/// 解析复制/剪切目标文件夹：返回父节点 id（None 表示库根目录）。
fn resolve_transfer_target(
    db: &LibraryDb,
    target_folder_id: Option<i64>,
) -> Result<Option<i64>> {
    match target_folder_id {
        Some(id) => {
            let node = db
                .node_by_id(id)?
                .ok_or_else(|| AppError::Msg("目标文件夹不存在".to_string()))?;
            if !node.kind.is_folder() {
                return Err(AppError::Msg("只能粘贴到文件夹".to_string()));
            }
            Ok(Some(id))
        }
        None => Ok(None),
    }
}

/// 把选中的媒体复制（cut = false）或剪切（cut = true）到目标文件夹。
/// 目标文件夹为 None 时表示媒体库根目录。复制引用根会生成一个指向同一目标的新引用；
/// 剪切引用沿用原逻辑（把指向的实际文件导入媒体库）。
pub fn transfer_media(
    root: impl AsRef<Path>,
    target_folder_id: Option<i64>,
    node_ids: &[i64],
    cut: bool,
) -> Result<usize> {
    let root = root.as_ref();
    let mut db = LibraryDb::open(root)?;
    let (target_dir, target_parent, target_ref_uuid, target_ref_root_id) =
        match target_folder_id {
            Some(id) => {
                let node = db
                    .node_by_id(id)?
                    .ok_or_else(|| AppError::Msg("目标文件夹不存在".to_string()))?;
                if !node.kind.is_folder() {
                    return Err(AppError::Msg("只能粘贴到文件夹".to_string()));
                }
                // 引用根的 real_path 指向实际目录；引用子文件夹的 real_path 也同样是
                // 实际目录。复制进去的文件在下次引用重扫时会按真实内容登记，因此这里
                // 统一使用目标节点的真实路径，不能因为 kind=RefFolder 就拒绝。
                let ref_root_id = node.ref_root_id.or(if node.is_ref_root {
                    Some(node.id)
                } else {
                    None
                });
                (
                    physical_path(root, &node.real_path),
                    Some(id),
                    node.ref_uuid.clone(),
                    ref_root_id,
                )
            }
            None => (root.to_path_buf(), None, None, None),
        };
    if !target_dir.is_dir() {
        fs::create_dir_all(&target_dir)?;
    }

    reset_transfer();
    let mut count = 0usize;
    let mut copied_folder = false;
    for node_id in node_ids {
        if transfer_cancelled() {
            break;
        }
        let Some(node) = db.node_by_id(*node_id)? else {
            continue;
        };
        // 引用根：复制=在目标位置新建一个指向同一目标的引用（新 uuid）；
        // 剪切=把引用本身移动到目标位置（仍保持为引用，不导入物理文件）。
        // 两种都不触碰引用指向的物理文件，与"复制/移动的是引用本身"的语义一致。
        if node.is_ref_root {
            if cut {
                if move_reference_root(&mut db, &node, target_parent)? {
                    bump_done(1);
                    count += 1;
                }
            } else {
                let inside = match target_parent {
                    Some(parent) => db.is_in_subtree(parent, node.id)?,
                    None => false,
                };
                if !inside
                    && duplicate_reference_root(&db, &node, target_parent)?.is_some()
                {
                    bump_done(1);
                    count += 1;
                    // 触发末尾的增量扫描，为新引用填充子树（库内引用还会重新解析目标）
                    copied_folder = true;
                }
            }
            continue;
        }
        // 引用子树内的普通条目现在按实际文件处理（is_ref 仅引用根为 true），
        // 因此这里只拦截真正的远端引用根，避免对非本地路径做文件系统操作。
        let is_ref = node.is_ref_root;
        if is_ref && !node.real_path.starts_with('/') {
            continue;
        }
        if node.kind.is_folder() {
            let source = physical_path(root, &node.real_path);
            if !source.is_dir() {
                continue;
            }
            if !is_ref && cut && source.parent() == Some(target_dir.as_path()) {
                continue;
            }
            if !is_ref && target_dir.starts_with(&source) {
                return Err(AppError::Msg("不能移动到自身内部".to_string()));
            }
            let destination = unique_destination(&target_dir, &node.name);
            let destination_name = destination
                .file_name()
                .map(|value| value.to_string_lossy().to_string())
                .unwrap_or_else(|| node.name.clone());
            // 目标位于引用文件夹内时使用绝对物理路径；否则沿用库原有存储风格。
            let in_ref_target = target_ref_uuid.is_some();
            let destination_real = if in_ref_target {
                destination.to_string_lossy().to_string()
            } else {
                stored_path(root, &destination, is_relative_stored(&node.real_path))
            };
            if in_ref_target {
                // 复制进引用目录：物理复制后交给末尾的引用重扫登记子树；
                // 剪切则是物理搬移，随后由引用重扫重建索引。
                if cut {
                    if fs::rename(&source, &destination).is_err() {
                        if !copy_dir_all(&source, &destination)? {
                            let _ = fs::remove_dir_all(&destination);
                            break;
                        }
                        fs::remove_dir_all(&source)?;
                    }
                    bump_done(count_files(&destination));
                    db.delete_node_subtree(*node_id)?;
                } else if !copy_dir_all(&source, &destination)? {
                    let _ = fs::remove_dir_all(&destination);
                    break;
                }
                copied_folder = true;
                count += 1;
                continue;
            }
            if cut && !is_ref {
                if fs::rename(&source, &destination).is_err() {
                    if !copy_dir_all(&source, &destination)? {
                        let _ = fs::remove_dir_all(&destination);
                        break;
                    }
                    fs::remove_dir_all(&source)?;
                } else {
                    bump_done(count_files(&destination));
                }
                if node.ref_uuid.is_some() {
                    // 引用子树内的文件夹被移出到普通目录：物理内容已搬走，
                    // 删除引用索引后由增量扫描按真实节点重建整棵子树。
                    db.delete_node_subtree(*node_id)?;
                    copied_folder = true;
                } else {
                    // 邻接表下移动只改本节点的 parent_id/name，子节点路径由父链推导；
                    // 引用根指向本子树的，需要同步它们的目标路径。
                    db.rebase_ref_root_real_paths(&node.real_path, &destination_real)?;
                    let metadata = fs::metadata(&destination)?;
                    db.move_node(
                        *node_id,
                        target_parent,
                        &destination_name,
                        node.size,
                        system_time_ms(metadata.modified().unwrap_or(UNIX_EPOCH)),
                    )?;
                }
            } else {
                if !copy_dir_all(&source, &destination)? {
                    // 取消后清理未完成的副本，避免留下半个文件夹
                    let _ = fs::remove_dir_all(&destination);
                    break;
                }
                copied_folder = true;
                // 剪切引用 = 把内容搬进媒体库并移除该引用（源文件保留在原处）
                if cut && is_ref {
                    db.delete_node_subtree(*node_id)?;
                }
            }
            count += 1;
            continue;
        }
        if node.kind.is_folder() {
            continue;
        }
        let source = physical_path(root, &node.real_path);
        if !source.is_file() {
            continue;
        }
        if cut && source.parent() == Some(target_dir.as_path()) {
            continue;
        }
        let destination = unique_destination(&target_dir, &node.name);
        let destination_name = destination
            .file_name()
            .map(|value| value.to_string_lossy().to_string())
            .unwrap_or_else(|| node.name.clone());
        // 引用目录内使用绝对物理路径；否则沿用库原有存储风格。
        let in_ref_target = target_ref_uuid.is_some();

        if in_ref_target {
            if cut {
                if fs::rename(&source, &destination).is_err() {
                    if !copy_file(&source, &destination)? {
                        break;
                    }
                    fs::remove_file(&source)?;
                }
            } else {
                match copy_file(&source, &destination) {
                    Ok(true) => {}
                    Ok(false) => break,
                    Err(_) => continue,
                }
            }
            let metadata = match fs::metadata(&destination) {
                Ok(metadata) => metadata,
                Err(_) => continue,
            };
            // 文件已复制成功，只是类型不在媒体白名单里：跳过索引，交给后续扫描登记
            let Some(media_type) = media_type_for_path(&destination) else {
                bump_done(1);
                count += 1;
                continue;
            };
            let extension = extension_lower(&destination);
            let extras = extract_extras(&destination, media_type, &extension);
            let mut upsert = NodeUpsert::foldered_file(
                target_parent,
                destination_name.clone(),
                metadata.len() as i64,
                system_time_ms(metadata.modified().unwrap_or(UNIX_EPOCH)),
                Some(media_type),
                extension,
                target_ref_uuid.clone(),
                target_ref_root_id,
            );
            upsert.width = extras.width;
            upsert.height = extras.height;
            upsert.duration_ms = extras.duration_ms;
            upsert.date_taken = extras.date_taken;
            let new_id = db.upsert_node(&upsert)?;
            if cut {
                // 剪切到引用目录：节点被重建，标签按 node_id 迁移到新节点。
                db.move_file_tags(*node_id, new_id)?;
                db.delete_node_subtree(*node_id)?;
            }
            bump_done(1);
            count += 1;
            continue;
        }

        if cut && !is_ref {
            if fs::rename(&source, &destination).is_err() {
                if !copy_file(&source, &destination)? {
                    break;
                }
                fs::remove_file(&source)?;
            }
            let metadata = fs::metadata(&destination)?;
            if node.ref_uuid.is_some() {
                // 引用子树内的文件移动到普通目录：转为真实节点（清空引用身份），
                // 这样后续操作针对的就是文件本身而不是引用。
                let upsert = NodeUpsert::foldered_file(
                    target_parent,
                    destination_name,
                    metadata.len() as i64,
                    system_time_ms(metadata.modified().unwrap_or(UNIX_EPOCH)),
                    media_type_for_path(&destination),
                    extension_lower(&destination),
                    None,
                    None,
                );
                let new_id = db.upsert_node(&upsert)?;
                db.move_file_tags(*node_id, new_id)?;
                db.delete_node_subtree(*node_id)?;
            } else {
                db.move_node(
                    *node_id,
                    target_parent,
                    &destination_name,
                    metadata.len() as i64,
                    system_time_ms(metadata.modified().unwrap_or(UNIX_EPOCH)),
                )?;
            }
        } else {
            // 单个文件复制失败（权限/坏文件等）时跳过该项，不中断整批
            match copy_file(&source, &destination) {
                Ok(true) => {}
                Ok(false) => break,
                Err(_) => continue,
            }
            let metadata = match fs::metadata(&destination) {
                Ok(metadata) => metadata,
                Err(_) => continue,
            };
            // 文件已复制成功，只是类型不在媒体白名单里：跳过索引，交给后续扫描登记
            let Some(media_type) = media_type_for_path(&destination) else {
                bump_done(1);
                count += 1;
                continue;
            };
            let extension = extension_lower(&destination);
            let extras = extract_extras(&destination, media_type, &extension);
            let mut upsert = NodeUpsert::foldered_file(
                target_parent,
                destination_name,
                metadata.len() as i64,
                system_time_ms(metadata.modified().unwrap_or(UNIX_EPOCH)),
                Some(media_type),
                extension,
                None,
                None,
            );
            upsert.width = extras.width;
            upsert.height = extras.height;
            upsert.duration_ms = extras.duration_ms;
            upsert.date_taken = extras.date_taken;
            db.upsert_node(&upsert)?;
            // 剪切引用 = 内容已复制进库，移除该引用（源文件保留）
            if cut && is_ref {
                db.delete_node_subtree(*node_id)?;
            }
        }
        bump_done(1);
        count += 1;
    }

    db.touch_library()?;
    drop(db);
    if copied_folder {
        // 复制出的文件夹内容交给增量扫描登记，保持元数据/缩略图与正常扫描一致。
        // 若目标位于引用文件夹内，scan_library 会扫描该引用根并登记新内容。
        scan_library(root, false)?;
    } else {
        // 单文件复制到引用文件夹时，全库扫描不会触发；按需重扫目标引用根，
        // 让新文件立即出现在引用目录中，而不是停留在“复制成功但列表为空”。
        if target_parent.is_some() {
            let db = LibraryDb::open(root)?;
            if let Some(parent) = target_parent.and_then(|id| db.node_by_id(id).ok().flatten()) {
                if let Some(root_id) = parent.ref_root_id.or(if parent.is_ref_root {
                    Some(parent.id)
                } else {
                    None
                }) {
                    if let Ok(Some(root_node)) = db.node_by_id(root_id) {
                        let mut summary = ScanSummary {
                            scanned: 0,
                            media: 0,
                            added: 0,
                            updated: 0,
                            removed: 0,
                            errors: Vec::new(),
                            elapsed_ms: 0,
                        };
                        let _ = scan_one_reference(&db, &root_node, false, &mut summary);
                    }
                }
            }
        }
    }
    Ok(count)
}
