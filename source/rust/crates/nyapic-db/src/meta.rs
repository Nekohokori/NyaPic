use std::fs;
use std::path::Path;

use nyapic_core::{media::unix_ms_now, AppError, Result};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

pub const XML_FILE: &str = "lib.xml";
pub const SCHEMA_VERSION: i64 = 1;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename = "library", rename_all = "camelCase")]
pub struct LibraryMeta {
    pub display_name: String,
    pub library_id: String,
    pub schema_version: i64,
    pub created_at: i64,
    pub updated_at: i64,
}

impl LibraryMeta {
    pub fn new(display_name: impl Into<String>) -> Self {
        let now = unix_ms_now();
        Self {
            display_name: display_name.into(),
            library_id: Uuid::new_v4().to_string(),
            schema_version: SCHEMA_VERSION,
            created_at: now,
            updated_at: now,
        }
    }
}

pub fn path_for(root: &Path) -> std::path::PathBuf {
    root.join(XML_FILE)
}

pub fn read(root: &Path) -> Result<Option<LibraryMeta>> {
    let path = path_for(root);
    if !path.is_file() {
        return Ok(None);
    }
    let text = fs::read_to_string(&path)?;
    let meta: LibraryMeta = quick_xml::de::from_str(&text)
        .map_err(|error| AppError::Msg(format!("lib.xml: {error}")))?;
    Ok(Some(meta))
}

pub fn write(root: &Path, meta: &LibraryMeta) -> Result<()> {
    let body = quick_xml::se::to_string(meta)
        .map_err(|error| AppError::Msg(format!("lib.xml: {error}")))?;
    let text = format!("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n{body}\n");
    fs::write(path_for(root), text)?;
    Ok(())
}

pub fn ensure(root: &Path, fallback_name: &str) -> Result<LibraryMeta> {
    if let Some(meta) = read(root)? {
        return Ok(meta);
    }
    let meta = LibraryMeta::new(fallback_name);
    write(root, &meta)?;
    Ok(meta)
}

pub fn rename(root: &Path, name: &str) -> Result<LibraryMeta> {
    let mut meta = ensure(root, "NyaPic")?;
    meta.display_name = name.to_string();
    meta.updated_at = unix_ms_now();
    write(root, &meta)?;
    Ok(meta)
}
