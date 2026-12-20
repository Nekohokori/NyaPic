use std::path::Path;
use std::time::{SystemTime, UNIX_EPOCH};

use crate::model::MediaType;

pub const IMAGE_EXTENSIONS: &[&str] = &[
    "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif",
];
pub const VIDEO_EXTENSIONS: &[&str] = &["mp4", "mov", "mkv", "webm", "m4v", "3gp"];

pub fn extension_lower(path: &Path) -> String {
    path.extension()
        .and_then(|value| value.to_str())
        .map(|value| value.to_ascii_lowercase())
        .unwrap_or_default()
}

pub fn media_type_for_path(path: &Path) -> Option<MediaType> {
    let ext = extension_lower(path);
    if IMAGE_EXTENSIONS.contains(&ext.as_str()) {
        Some(MediaType::Image)
    } else if VIDEO_EXTENSIONS.contains(&ext.as_str()) {
        Some(MediaType::Video)
    } else {
        None
    }
}

pub fn is_rust_thumbnail_supported(ext: &str) -> bool {
    matches!(ext, "jpg" | "jpeg" | "png" | "webp" | "gif" | "bmp")
}

pub fn is_heic(ext: &str) -> bool {
    matches!(ext, "heic" | "heif")
}

pub fn is_library_metadata_name(name: &str) -> bool {
    matches!(name, "lib.db" | "lib.db-wal" | "lib.db-shm" | "lib.xml")
        || name.starts_with("lib.db-")
}

/// 本机内部存储根目录（Android 上由 `Environment.getExternalStorageDirectory()` 提供）。
/// 未设置环境变量时退回 `/storage/emulated/0`，仅供原生测试/桌面调试使用。
pub fn internal_storage_root() -> std::path::PathBuf {
    std::env::var_os("NYAPIC_INTERNAL_ROOT")
        .map(std::path::PathBuf::from)
        .unwrap_or_else(|| std::path::PathBuf::from("/storage/emulated/0"))
}

pub fn is_ignored_name(name: &str) -> bool {
    name.starts_with('.') || is_library_metadata_name(name)
}

pub fn directory_has_nomedia(path: &Path) -> bool {
    path.join(".nomedia").is_file()
}

pub fn unix_ms_now() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|value| value.as_millis() as i64)
        .unwrap_or(0)
}

pub fn system_time_ms(value: SystemTime) -> i64 {
    value
        .duration_since(UNIX_EPOCH)
        .map(|duration| duration.as_millis() as i64)
        .unwrap_or(0)
}

pub fn canonicalize(path: &Path) -> std::io::Result<std::path::PathBuf> {
    std::fs::canonicalize(path)
}
