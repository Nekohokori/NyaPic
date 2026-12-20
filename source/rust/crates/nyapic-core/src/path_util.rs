use std::path::{Path, PathBuf};

pub fn relative_string(root: &Path, path: &Path) -> String {
    path.strip_prefix(root)
        .ok()
        .map(|relative| {
            relative
                .components()
                .filter_map(|component| component.as_os_str().to_str())
                .collect::<Vec<_>>()
                .join("/")
        })
        .unwrap_or_default()
}

pub fn logical_path_for_real(relative: &str) -> String {
    if relative.is_empty() {
        "/".to_string()
    } else {
        format!("/{relative}")
    }
}

pub fn logical_path_for_reference(reference_uuid: &str, relative: &str) -> String {
    if relative.is_empty() {
        format!("ref:{reference_uuid}")
    } else {
        format!("ref:{reference_uuid}/{relative}")
    }
}

pub fn join_relative(root: &Path, relative: &str) -> PathBuf {
    if relative.is_empty() {
        root.to_path_buf()
    } else {
        let mut value = root.to_path_buf();
        for part in relative.split('/') {
            if !part.is_empty() {
                value.push(part);
            }
        }
        value
    }
}

pub fn display_join(parts: &[String]) -> String {
    parts
        .iter()
        .filter(|value| !value.is_empty())
        .cloned()
        .collect::<Vec<_>>()
        .join("/")
}
