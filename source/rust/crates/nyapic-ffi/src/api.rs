use std::fs;
use std::path::{Path, PathBuf};

use nyapic_core::{
    media::{extension_lower, media_type_for_path}, model::MediaDetail, AppError, MediaItem,
    MediaType, Result, SortSpec,
};
use nyapic_db::{LibraryDb, NodeRecord};
use serde_json::{json, Value};

pub fn error_json(message: &str) -> String {
    json!({ "ok": false, "error": message }).to_string()
}

fn to_value<T: serde::Serialize>(value: T) -> Result<Value> {
    serde_json::to_value(value).map_err(|error| AppError::Json(error.to_string()))
}

fn root_param(params: &Value) -> Result<PathBuf> {
    let value = params
        .get("root")
        .and_then(Value::as_str)
        .ok_or_else(|| AppError::Msg("缺少参数 root".to_string()))?;
    Ok(PathBuf::from(value))
}

/// 系统相册始终扫描整个本机内部存储；索引库也放在内部存储根目录，
/// 与用户当前选择的媒体库完全独立（当前库恰好是内部存储时自然复用同一份索引）。
fn system_index_root(params: &Value) -> PathBuf {
    params
        .get("internalRoot")
        .and_then(Value::as_str)
        .filter(|value| !value.is_empty())
        .map(PathBuf::from)
        .unwrap_or_else(nyapic_core::media::internal_storage_root)
}

fn string_param(params: &Value, key: &str) -> Result<String> {
    params
        .get(key)
        .and_then(Value::as_str)
        .map(|value| value.to_string())
        .ok_or_else(|| AppError::Msg(format!("缺少参数 {key}")))
}

fn opt_i64(params: &Value, key: &str) -> Option<i64> {
    params.get(key).and_then(Value::as_i64)
}

fn i64_or(params: &Value, key: &str, default: i64) -> i64 {
    opt_i64(params, key).unwrap_or(default)
}

fn bool_or(params: &Value, key: &str, default: bool) -> bool {
    params
        .get(key)
        .and_then(Value::as_bool)
        .unwrap_or(default)
}

fn id_list(params: &Value, key: &str) -> Vec<i64> {
    params
        .get(key)
        .and_then(Value::as_array)
        .map(|values| values.iter().filter_map(Value::as_i64).collect())
        .unwrap_or_default()
}

fn string_list(params: &Value, key: &str) -> Vec<String> {
    params
        .get(key)
        .and_then(Value::as_array)
        .map(|values| {
            values
                .iter()
                .filter_map(Value::as_str)
                .map(|value| value.to_lowercase())
                .collect()
        })
        .unwrap_or_default()
}

fn sort_param(params: &Value) -> SortSpec {
    params
        .get("sort")
        .and_then(|value| serde_json::from_value(value.clone()).ok())
        .unwrap_or_default()
}

fn media_item(node: &NodeRecord) -> MediaItem {
    let media_type = node
        .media_type
        .unwrap_or_else(|| media_type_for_path(Path::new(&node.real_path)).unwrap_or(MediaType::Image));
    MediaItem {
        node_id: node.id,
        parent_id: node.parent_id,
        name: node.name.clone(),
        kind: node.kind,
        media_type,
        extension: node.extension.clone(),
        physical_path: node.real_path.clone(),
        // 引用文件夹内部的普通子项按实际文件对待；只有引用根（或异常的无 uuid 虚拟节点）
        // 才显示引用角标并走引用专属流程。
        is_ref: node.is_ref_root || (node.kind.is_virtual() && node.ref_uuid.is_none()),
        is_ref_root: node.is_ref_root,
        missing: node.missing,
        outside_library: false,
        width: node.width,
        height: node.height,
        duration_ms: node.duration_ms,
        date_taken: node.date_taken,
        mtime: node.mtime,
        size: node.size,
        tag_colors: Vec::new(),
    }
}

fn detail_for(db: &LibraryDb, node_id: i64) -> Result<MediaDetail> {
    let node = db
        .node_by_id(node_id)?
        .ok_or_else(|| AppError::Msg("条目不存在".to_string()))?;
    let parent_path = match node.parent_id {
        Some(parent_id) => match db.node_by_id(parent_id)? {
            Some(_) => format!("/{}", db.relative_path_of(parent_id)?),
            None => "/".to_string(),
        },
        None => "/".to_string(),
    };
    let tags = db.tags_for_node(node_id)?;
    let mut item = media_item(&node);
    item.physical_path = nyapic_db::query::resolve_physical_path(db.root(), &item.physical_path);
    if !node.is_ref_root {
        item.outside_library = db.node_is_external(node_id).unwrap_or(false);
    }
    Ok(MediaDetail {
        item,
        parent_path,
        tags,
    })
}

fn remove_library(root: &Path) -> Result<()> {
    if !root.is_dir() {
        return Err(AppError::Msg("媒体库目录不存在".to_string()));
    }
    for name in ["lib.db", "lib.db-wal", "lib.db-shm", "lib.xml"] {
        let path = root.join(name);
        if path.exists() {
            fs::remove_file(path)?;
        }
    }
    let thumb_dir = root.join(".nyapic_thumbs");
    if thumb_dir.is_dir() {
        fs::remove_dir_all(thumb_dir)?;
    }
    Ok(())
}

pub fn handle(request: &str) -> String {
    let parsed: Value = match serde_json::from_str(request) {
        Ok(value) => value,
        Err(error) => return error_json(&format!("请求解析失败: {error}")),
    };
    let method = parsed
        .get("method")
        .and_then(Value::as_str)
        .unwrap_or_default();
    let params = parsed.get("params").cloned().unwrap_or_else(|| json!({}));
    match dispatch(method, &params) {
        Ok(data) => json!({ "ok": true, "data": data }).to_string(),
        Err(error) => error_json(&error.to_string()),
    }
}

fn dispatch(method: &str, params: &Value) -> Result<Value> {
    match method {
        "library.info" | "library.create" => {
            let db = LibraryDb::open(root_param(params)?)?;
            to_value(db.info())
        }
        "library.check" => {
            let root = root_param(params)?;
            let exists =
                root.join("lib.db").is_file() || root.join("lib.xml").is_file();
            Ok(json!(exists))
        }
        "library.rename" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            let name = string_param(params, "name")?;
            to_value(db.rename_library(&name)?)
        }
        "library.remove" => {
            remove_library(&root_param(params)?)?;
            Ok(Value::Null)
        }
        "library.lastScanAt" => {
            let db = LibraryDb::open(root_param(params)?)?;
            Ok(json!(db.last_scan_at()?))
        }
        "library.scan" => {
            let root = root_param(params)?;
            let full = bool_or(params, "full", false);
            to_value(nyapic_scan::scan_library(root, full)?)
        }
        "library.indexWebdav" => {
            let root = root_param(params)?;
            let entries = params
                .get("entries")
                .and_then(Value::as_array)
                .ok_or_else(|| AppError::Msg("缺少参数 entries".to_string()))?;
            let mut db = LibraryDb::open(root)?;
            let ref_paths = db.ref_related_paths()?;
            let mut added = 0i64;
            // 确保某个相对路径的所有祖先目录都存在；缺失则创建为 RealFolder。
            // 邻接表下逐级按 (parent_id, name) 下钻，不依赖存储的路径列。
            fn ensure_ancestors(
                db: &mut LibraryDb,
                relative: &str,
            ) -> Result<Option<i64>> {
                let parts: Vec<&str> = relative
                    .split('/')
                    .filter(|value| !value.is_empty())
                    .collect();
                let mut current: Option<i64> = None;
                for name in parts.iter().take(parts.len().saturating_sub(1)) {
                    if let Some(id) = db.child_id_by_name(current, name)? {
                        current = Some(id);
                        continue;
                    }
                    let folder =
                        nyapic_db::NodeUpsert::real_folder(current, (*name).to_string(), 0);
                    current = Some(db.upsert_node(&folder)?);
                }
                Ok(current)
            }
            // 先按"目录优先、路径深度升序"排序，确保父目录在子目录/文件之前创建。
            let mut sorted: Vec<&Value> = entries.iter().collect();
            sorted.sort_by_key(|e| {
                let rel = e.get("relativePath").and_then(Value::as_str).unwrap_or_default();
                let is_dir = e.get("isDir").and_then(Value::as_bool).unwrap_or(false);
                let depth = rel.chars().filter(|&c| c == '/').count();
                (if is_dir { 0 } else { 1 }, depth)
            });
            // 收集本次索引中出现的所有相对路径与节点 id，用于后续清除服务器上已删除的条目。
            let mut seen: std::collections::HashSet<String> = std::collections::HashSet::new();
            let mut seen_ids: std::collections::HashSet<i64> = std::collections::HashSet::new();
            for entry in &sorted {
                let relative = entry
                    .get("relativePath")
                    .and_then(Value::as_str)
                    .unwrap_or_default()
                    .to_string();
                if !relative.is_empty() {
                    seen.insert(relative);
                }
            }
            for entry in sorted {
                let relative = entry
                    .get("relativePath")
                    .and_then(Value::as_str)
                    .unwrap_or_default()
                    .to_string();
                if relative.is_empty() {
                    continue;
                }
                // 引用只存在于数据库、不在远端列表里，不能用远端条目覆盖它的引用身份
                if ref_paths.contains(&relative) {
                    continue;
                }
                let name = entry
                    .get("name")
                    .and_then(Value::as_str)
                    .unwrap_or(&relative)
                    .to_string();
                let real_path = entry
                    .get("realPath")
                    .and_then(Value::as_str)
                    .unwrap_or_default()
                    .to_string();
                let is_dir = entry.get("isDir").and_then(Value::as_bool).unwrap_or(false);
                let size = entry.get("size").and_then(Value::as_i64).unwrap_or(0);
                let mtime = entry.get("mtime").and_then(Value::as_i64).unwrap_or(0);
                let parent_id = ensure_ancestors(&mut db, &relative)?;
                let node = if is_dir {
                    nyapic_db::NodeUpsert::real_folder(parent_id, name, mtime)
                } else {
                    nyapic_db::NodeUpsert::foldered_file(
                        parent_id,
                        name,
                        size,
                        mtime,
                        media_type_for_path(Path::new(&real_path)),
                        extension_lower(Path::new(&real_path)),
                        None,
                        None,
                    )
                };
                // upsert 会保留已存在节点的 ID，确保引用节点的 parent_id 不失效。
                let id = db.upsert_node(&node)?;
                seen_ids.insert(id);
                added += 1;
            }
            // 清除服务器上已删除的真实文件（保留文件夹，避免文件夹下的引用变成孤儿）。
            // 引用节点（ref_uuid IS NOT NULL）始终保留。
            // 注意：部分服务端会忽略 Depth: infinity 只返回第一层（或返回被截断的列表）。
            // 这种"扁平列表"若按"未出现即删除"清理，会把所有深层文件误删（文件夹仍保留），
            // 表现为只剩根目录、深层目录全部变空。检测到列表没有深层条目而索引中已有深层
            // 文件时跳过清理，避免误删。
            let listing_has_nested = seen.iter().any(|path| path.contains('/'));
            if listing_has_nested || !db.has_nested_real_files()? {
                db.remove_stale_webdav_files(&seen_ids)?;
            }
            db.set_last_scan_at(nyapic_core::media::unix_ms_now())?;
            // 回收删除产生的空闲页，压缩 lib.db 体积
            db.vacuum()?;
            Ok(json!({ "indexed": added }))
        }
        "browse.children" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let parent = opt_i64(params, "parentId");
            // 进入库内引用时按目标相对路径重新解析（目标可能已在其它设备上移动）
            if let Some(pid) = parent {
                let _ = nyapic_scan::resolve_reference(&db, pid);
            }
            to_value(db.children(parent, sort_param(params))?)
        }
        "browse.createFolder" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let id = db.create_folder(
                opt_i64(params, "parentId"),
                &string_param(params, "name")?,
            )?;
            to_value(id)
        }
        "browse.media" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let scope = opt_i64(params, "scopeId");
            let page = db.media_page_in_scope(
                scope,
                sort_param(params),
                i64_or(params, "offset", 0),
                i64_or(params, "limit", 200),
            )?;
            to_value(page)
        }
        "browse.descendants" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let parent = opt_i64(params, "parentId");
            to_value(db.descendants(parent, sort_param(params))?)
        }
        "browse.directMedia" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let parent = opt_i64(params, "parentId");
            let page = db.direct_media_page(
                parent,
                sort_param(params),
                i64_or(params, "offset", 0),
                i64_or(params, "limit", 200),
                bool_or(params, "excludeRefs", false),
            )?;
            to_value(page)
        }
        "browse.allMedia" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let page = db.all_media_page(
                sort_param(params),
                i64_or(params, "offset", 0),
                i64_or(params, "limit", 200),
            )?;
            to_value(page)
        }
        "browse.albums" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let scope = opt_i64(params, "scopeId");
            to_value(db.albums(scope)?)
        }
        // 系统相册始终来自整个本机内部存储的独立索引，与当前媒体库位置无关。
        // 当前库就是内部存储根时直接复用，否则使用隐藏索引库。
        "system.albums" => {
            let index_root = system_index_root(params);
            let db = LibraryDb::open(index_root)?;
            to_value(db.albums(None)?)
        }
        "system.scan" => {
            let index_root = system_index_root(params);
            let full = bool_or(params, "full", false);
            to_value(nyapic_scan::scan_library(index_root, full)?)
        }
        "system.directMedia" => {
            let index_root = system_index_root(params);
            let db = LibraryDb::open(index_root)?;
            let parent = opt_i64(params, "scopeId");
            let sort = sort_param(params);
            let offset = i64_or(params, "offset", 0);
            let limit = i64_or(params, "limit", 200);
            to_value(db.direct_media_page(parent, sort, offset, limit, true)?)
        }
        "system.taggedMedia" => {
            let index_root = system_index_root(params);
            let db = LibraryDb::open(index_root)?;
            let scope = opt_i64(params, "scopeId");
            let tag_ids = id_list(params, "tagIds");
            let match_all = bool_or(params, "matchAll", true);
            let months = id_list(params, "months");
            let extensions = string_list(params, "extensions");
            let sort = sort_param(params);
            let offset = i64_or(params, "offset", 0);
            let limit = i64_or(params, "limit", 200);
            to_value(db.filtered_media_page(
                scope,
                &tag_ids,
                match_all,
                &months,
                &extensions,
                sort,
                offset,
                limit,
                None,
                false,
                true,
            )?)
        }
        "system.tags" => {
            let index_root = system_index_root(params);
            let db = LibraryDb::open(index_root)?;
            to_value(db.tags()?)
        }
        "system.rename" => {
            let index_root = system_index_root(params);
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let name = string_param(params, "name")?;
            let timing = nyapic_scan::rename_node(index_root, node_id, &name)?;
            to_value(timing)
        }
        "system.tagsForNode" => {
            let index_root = system_index_root(params);
            let db = LibraryDb::open(index_root)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            to_value(db.tags_for_node(node_id)?)
        }
        "system.setTagsForNode" => {
            let index_root = system_index_root(params);
            let db = LibraryDb::open(index_root)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let tag_ids = id_list(params, "tagIds");
            db.set_node_tags(node_id, &tag_ids)?;
            to_value(db.tags_for_node(node_id)?)
        }
        "system.scanDirectory" => {
            let index_root = system_index_root(params);
            let node_id = opt_i64(params, "nodeId").unwrap_or(0);
            to_value(nyapic_scan::scan_directory(index_root, node_id)?)
        }
        "system.createTag" => {
            let index_root = system_index_root(params);
            let db = LibraryDb::open(index_root)?;
            let name = string_param(params, "name")?;
            let color = i64_or(params, "color", 0xFF5B8DEF);
            let id = db.create_tag(&name, color)?;
            to_value(db.tag_by_id(id)?)
        }
        "system.delete" => {
            let index_root = system_index_root(params);
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            nyapic_scan::delete_media(index_root, node_id)?;
            Ok(Value::Null)
        }
        "system.nodeInfo" => {
            let index_root = system_index_root(params);
            let db = LibraryDb::open(index_root)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            to_value(detail_for(&db, node_id)?)
        }
        "system.nodeRealPath" => {
            let db = LibraryDb::open(system_index_root(params))?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let node = db
                .node_by_id(node_id)?
                .ok_or_else(|| AppError::Msg("相册不存在".to_string()))?;
            let real_path = nyapic_db::query::resolve_physical_path(db.root(), &node.real_path);
            Ok(json!({
                "realPath": real_path,
                "name": node.name,
                "kind": node.kind.as_i64(),
            }))
        }
        "system.nodeByPath" => {
            let index_root = system_index_root(params);
            let db = LibraryDb::open(index_root)?;
            let relative = string_param(params, "relativePath")?;
            match db.node_by_relative(&relative)? {
                Some(node) => Ok(json!({
                    "id": node.id,
                    "parentId": node.parent_id,
                    "relativePath": db.relative_path_of(node.id)?,
                    "realPath": node.real_path,
                    "kind": node.kind.as_i64(),
                    "isRefRoot": node.is_ref_root,
                })),
                None => Ok(Value::Null),
            }
        }
        "system.trashSnapshot" => {
            let index_root = system_index_root(params);
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let detach = bool_or(params, "detach", false);
            nyapic_scan::trash::snapshot(index_root, node_id, detach)
        }
        "system.trashRestore" => {
            let index_root = system_index_root(params);
            let snapshot = params
                .get("snapshot")
                .ok_or_else(|| AppError::Msg("缺少参数 snapshot".to_string()))?;
            nyapic_scan::trash::restore_snapshot(index_root, snapshot)?;
            Ok(Value::Null)
        }
        "album.list" => {
            let db = LibraryDb::open(root_param(params)?)?;
            to_value(db.list_albums()?)
        }
        "album.create" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            let name = string_param(params, "name")?;
            let id = db.create_album(&name)?;
            db.touch_library()?;
            to_value(db.album_info(id)?)
        }
        "album.rename" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            let album_id = opt_i64(params, "albumId")
                .ok_or_else(|| AppError::Msg("缺少参数 albumId".to_string()))?;
            let name = string_param(params, "name")?;
            db.rename_album(album_id, &name)?;
            db.touch_library()?;
            to_value(db.album_info(album_id)?)
        }
        "album.delete" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            let album_id = opt_i64(params, "albumId")
                .ok_or_else(|| AppError::Msg("缺少参数 albumId".to_string()))?;
            db.delete_album(album_id)?;
            db.touch_library()?;
            Ok(Value::Null)
        }
        "album.reorder" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            db.reorder_albums(&id_list(params, "albumIds"))?;
            db.touch_library()?;
            to_value(db.list_albums()?)
        }
        "album.setCover" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            let album_id = opt_i64(params, "albumId")
                .ok_or_else(|| AppError::Msg("缺少参数 albumId".to_string()))?;
            let node_id = opt_i64(params, "nodeId");
            db.set_album_cover(album_id, node_id)?;
            db.touch_library()?;
            to_value(db.album_info(album_id)?)
        }
        "album.sources" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let album_id = opt_i64(params, "albumId")
                .ok_or_else(|| AppError::Msg("缺少参数 albumId".to_string()))?;
            to_value(db.album_sources(album_id)?)
        }
        "album.addSources" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            let album_id = opt_i64(params, "albumId")
                .ok_or_else(|| AppError::Msg("缺少参数 albumId".to_string()))?;
            db.add_album_sources(album_id, &id_list(params, "nodeIds"))?;
            db.touch_library()?;
            to_value(db.album_info(album_id)?)
        }
        "album.setPrimarySource" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            let album_id = opt_i64(params, "albumId")
                .ok_or_else(|| AppError::Msg("缺少参数 albumId".to_string()))?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            db.set_primary_album_source(album_id, node_id)?;
            db.touch_library()?;
            to_value(db.album_sources(album_id)?)
        }
        "album.removeSource" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            let album_id = opt_i64(params, "albumId")
                .ok_or_else(|| AppError::Msg("缺少参数 albumId".to_string()))?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            db.remove_album_source(album_id, node_id)?;
            db.touch_library()?;
            to_value(db.album_info(album_id)?)
        }
        "album.media" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let album_id = opt_i64(params, "albumId")
                .ok_or_else(|| AppError::Msg("缺少参数 albumId".to_string()))?;
            let page = db.album_media_page(
                album_id,
                sort_param(params),
                i64_or(params, "offset", 0),
                i64_or(params, "limit", 200),
            )?;
            to_value(page)
        }
        "browse.search" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let scope = opt_i64(params, "scopeId");
            let query = string_param(params, "query")?;
            let page = db.search_page(
                scope,
                &query,
                sort_param(params),
                i64_or(params, "offset", 0),
                i64_or(params, "limit", 100),
            )?;
            to_value(page)
        }
        "browse.detail" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            to_value(detail_for(&db, node_id)?)
        }
        "tags.list" => {
            let db = LibraryDb::open(root_param(params)?)?;
            to_value(db.tags()?)
        }
        "tags.scoped" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let scope = opt_i64(params, "scopeId").filter(|id| *id > 0);
            to_value(db.scoped_tags(scope, bool_or(params, "directOnly", false))?)
        }
        "system.scopedTags" => {
            let db = LibraryDb::open(system_index_root(params))?;
            let scope = opt_i64(params, "scopeId").filter(|id| *id > 0);
            to_value(db.scoped_tags(scope, true)?)
        }
        "albums.tagCounts" => {
            let db = LibraryDb::open(root_param(params)?)?;
            to_value(db.album_tag_counts(opt_i64(params, "albumId"))?)
        }
        "tags.create" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let name = string_param(params, "name")?;
            let color = i64_or(params, "color", 0xFF5B8DEF);
            let id = db.create_tag(&name, color)?;
            to_value(db.tag_by_id(id)?)
        }
        "tags.update" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let tag_id = opt_i64(params, "tagId")
                .ok_or_else(|| AppError::Msg("缺少参数 tagId".to_string()))?;
            let name = string_param(params, "name")?;
            let color = i64_or(params, "color", 0xFF5B8DEF);
            db.update_tag(tag_id, &name, color)?;
            to_value(db.tag_by_id(tag_id)?)
        }
        "tags.delete" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let tag_id = opt_i64(params, "tagId")
                .ok_or_else(|| AppError::Msg("缺少参数 tagId".to_string()))?;
            db.delete_tag(tag_id)?;
            Ok(Value::Null)
        }
        "tags.forNode" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            to_value(db.tags_for_node(node_id)?)
        }
        "tags.setForNode" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let tag_ids = id_list(params, "tagIds");
            db.set_node_tags(node_id, &tag_ids)?;
            to_value(db.tags_for_node(node_id)?)
        }
        "tags.media" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let scope = opt_i64(params, "scopeId");
            let tag_ids = id_list(params, "tagIds");
            let match_all = bool_or(params, "matchAll", false);
            let page = db.filtered_media_page(
                scope,
                &tag_ids,
                match_all,
                &id_list(params, "months"),
                &string_list(params, "extensions"),
                sort_param(params),
                i64_or(params, "offset", 0),
                i64_or(params, "limit", 200),
                opt_i64(params, "albumId"),
                bool_or(params, "inAnyAlbum", false),
                bool_or(params, "directOnly", false),
            )?;
            to_value(page)
        }
        "ref.create" => {
            let root = root_param(params)?;
            let parent = opt_i64(params, "parentId");
            let name = params.get("name").and_then(Value::as_str);
            let target = match params
                .get("mode")
                .and_then(Value::as_str)
                .unwrap_or("local")
            {
                "library" => nyapic_scan::RefTarget::Library {
                    node_id: opt_i64(params, "targetNodeId")
                        .ok_or_else(|| AppError::Msg("缺少参数 targetNodeId".to_string()))?,
                },
                "webdav" => nyapic_scan::RefTarget::WebDav {
                    url: string_param(params, "targetPath")?,
                    is_dir: bool_or(params, "isDir", true),
                },
                _ => nyapic_scan::RefTarget::Local {
                    path: string_param(params, "targetPath")?,
                },
            };
            to_value(nyapic_scan::create_reference(root, parent, name, target)?)
        }
        "ref.resolve" => {
            let root = root_param(params)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let db = LibraryDb::open(root)?;
            nyapic_scan::resolve_reference(&db, node_id)?;
            Ok(Value::Null)
        }
        "ref.indexEntries" => {
            let root = root_param(params)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let entries = params
                .get("entries")
                .and_then(Value::as_array)
                .ok_or_else(|| AppError::Msg("缺少参数 entries".to_string()))?;
            let list: Vec<nyapic_scan::RemoteRefEntry> = entries
                .iter()
                .filter_map(|entry| {
                    let relative = entry.get("relativePath")?.as_str()?.to_string();
                    if relative.is_empty() {
                        return None;
                    }
                    Some(nyapic_scan::RemoteRefEntry {
                        name: entry
                            .get("name")
                            .and_then(Value::as_str)
                            .unwrap_or(&relative)
                            .to_string(),
                        relative_path: relative,
                        real_path: entry
                            .get("realPath")
                            .and_then(Value::as_str)
                            .unwrap_or_default()
                            .to_string(),
                        is_dir: entry.get("isDir").and_then(Value::as_bool).unwrap_or(false),
                        size: entry.get("size").and_then(Value::as_i64).unwrap_or(0),
                        mtime: entry.get("mtime").and_then(Value::as_i64).unwrap_or(0),
                    })
                })
                .collect();
            to_value(nyapic_scan::index_ref_entries(root, node_id, &list)?)
        }
        "ref.delete" => {
            let root = root_param(params)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            nyapic_scan::delete_reference(root, node_id)?;
            Ok(Value::Null)
        }
        "ref.duplicate" => {
            let root = root_param(params)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let target = opt_i64(params, "targetId");
            to_value(nyapic_scan::duplicate_reference(root, node_id, target)?)
        }
        "ref.move" => {
            let root = root_param(params)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let target = opt_i64(params, "targetId");
            nyapic_scan::move_reference(root, node_id, target)?;
            Ok(Value::Null)
        }
        "ref.rescan" => {
            let root = root_param(params)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            to_value(nyapic_scan::rescan_reference(root, node_id)?)
        }
        "node.realPath" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let node = db
                .node_by_id(node_id)?
                .ok_or_else(|| AppError::Msg("条目不存在".to_string()))?;
            Ok(json!({
                "realPath": node.real_path,
                "kind": node.kind.as_i64(),
                "name": node.name,
                "relativePath": db.relative_path_of(node_id)?,
                "isRefRoot": node.is_ref_root,
                "refRootId": node.ref_root_id,
            }))
        }
        "node.rename" => {
            let root = root_param(params)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let name = string_param(params, "name")?;
            let timing = nyapic_scan::rename_node(root, node_id, &name)?;
            to_value(timing)
        }
        "node.delete" => {
            let root = root_param(params)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            nyapic_scan::delete_media(root, node_id)?;
            Ok(Value::Null)
        }
        // 回收站：删除前快照节点子树与标签；物理移动由 Kotlin 侧完成
        "trash.snapshot" => {
            let root = root_param(params)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let detach = bool_or(params, "detach", false);
            nyapic_scan::trash::snapshot(root, node_id, detach)
        }
        // 回收站：按快照把节点与标签写回数据库
        "trash.restore" => {
            let root = root_param(params)?;
            let snapshot = params
                .get("snapshot")
                .ok_or_else(|| AppError::Msg("缺少参数 snapshot".to_string()))?;
            nyapic_scan::trash::restore_snapshot(root, snapshot)?;
            Ok(Value::Null)
        }
        "file.transfer" => {
            let root = root_param(params)?;
            let target = opt_i64(params, "targetId");
            let ids = id_list(params, "nodeIds");
            let cut = bool_or(params, "cut", false);
            to_value(nyapic_scan::transfer_media(root, target, &ids, cut)?)
        }
        // 传输进行中的轻量轮询：不打开数据库，只读进程级原子状态
        "file.transferProgress" => Ok(json!({
            "done": nyapic_scan::transfer_done(),
            "cancelled": nyapic_scan::transfer_cancelled(),
        })),
        // WebDAV 等非本地传输路径手动上报进度，避免进度条长时间停在 0
        "file.transferStep" => {
            let count = i64_or(params, "count", 1).max(1) as u64;
            nyapic_scan::bump_transfer_done(count);
            Ok(Value::Null)
        }
        "file.cancelTransfer" => {
            nyapic_scan::cancel_transfer();
            Ok(Value::Null)
        }
        "file.resetTransfer" => {
            nyapic_scan::reset_transfer();
            Ok(Value::Null)
        }
        "node.deleteBatch" => {
            let root = root_param(params)?;
            let ids = id_list(params, "nodeIds");
            to_value(nyapic_scan::delete_media_batch(root, &ids)?)
        }
        "node.checkMissing" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            let node = db
                .node_by_id(node_id)?
                .ok_or_else(|| AppError::Msg("条目不存在".to_string()))?;
            let missing = !Path::new(&node.real_path).exists();
            db.set_node_missing(node_id, missing)?;
            Ok(json!(missing))
        }
        "thumb.get" => {
            let root = root_param(params)?;
            let path = string_param(params, "path")?;
            let size = i64_or(params, "size", 200).clamp(64, 2048) as u32;
            to_value(nyapic_thumb::thumbnail_for(
                &root,
                Path::new(&path),
                size,
            )?)
        }
        // 单目录增量扫描：仅对账 nodeId 对应目录的直接子项（不递归）
        "dir.scan" => {
            let root = root_param(params)?;
            // 缺省 nodeId 表示库根目录（node_id = 0）
            let node_id = opt_i64(params, "nodeId").unwrap_or(0);
            to_value(nyapic_scan::scan_directory(root, node_id)?)
        }
        // WebDAV 单目录浅层索引：仅写入 nodeId 的直接子项（不递归）；缺省表示库根目录
        "dir.indexRemote" => {
            let root = root_param(params)?;
            let node_id = opt_i64(params, "nodeId");
            let entries = params
                .get("entries")
                .and_then(Value::as_array)
                .ok_or_else(|| AppError::Msg("缺少参数 entries".to_string()))?;
            let mapped: Vec<nyapic_scan::RemoteRefEntry> = entries
                .iter()
                .map(|entry| nyapic_scan::RemoteRefEntry {
                    relative_path: entry
                        .get("relativePath")
                        .and_then(Value::as_str)
                        .unwrap_or_default()
                        .to_string(),
                    name: entry
                        .get("name")
                        .and_then(Value::as_str)
                        .unwrap_or_default()
                        .to_string(),
                    real_path: entry
                        .get("realPath")
                        .and_then(Value::as_str)
                        .unwrap_or_default()
                        .to_string(),
                    is_dir: entry.get("isDir").and_then(Value::as_bool).unwrap_or(false),
                    size: entry.get("size").and_then(Value::as_i64).unwrap_or(0),
                    mtime: entry.get("mtime").and_then(Value::as_i64).unwrap_or(0),
                })
                .collect();
            let changed = nyapic_scan::index_remote_dir(root, node_id, &mapped)?;
            Ok(json!({ "changed": changed }))
        }
        // 脏标记管理（ContentObserver 静默刷新 / 手动扫描后清除）
        "dirty.mark" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            db.mark_dirty(node_id)?;
            Ok(Value::Null)
        }
        "dirty.clear" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            db.clear_dirty(node_id)?;
            Ok(Value::Null)
        }
        "dirty.clearAll" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            db.clear_all_dirty()?;
            Ok(Value::Null)
        }
        // 保守兜底：无法精确定位变化目录时，把所有已索引目录标脏
        "dirty.markAll" => {
            let mut db = LibraryDb::open(root_param(params)?)?;
            db.mark_all_folders_dirty()?;
            Ok(Value::Null)
        }
        "dirty.list" => {
            let db = LibraryDb::open(root_param(params)?)?;
            to_value(db.dirty_node_ids()?)
        }
        "dirty.isDirty" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let node_id = opt_i64(params, "nodeId")
                .ok_or_else(|| AppError::Msg("缺少参数 nodeId".to_string()))?;
            Ok(json!(db.is_dirty(node_id)?))
        }
        // 按库内相对路径查节点，供 ContentObserver 把变化文件映射到目录
        "node.byPath" => {
            let db = LibraryDb::open(root_param(params)?)?;
            let relative = string_param(params, "relativePath")?;
            match db.node_by_relative(&relative)? {
                Some(node) => Ok(json!({
                    "id": node.id,
                    "parentId": node.parent_id,
                    "relativePath": db.relative_path_of(node.id)?,
                    "realPath": node.real_path,
                    "kind": node.kind.as_i64(),
                    "isRefRoot": node.is_ref_root,
                })),
                None => Ok(Value::Null),
            }
        }
        other => Err(AppError::Msg(format!("未知方法: {other}"))),
    }
}

