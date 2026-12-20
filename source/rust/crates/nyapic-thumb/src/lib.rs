use std::fs;
use std::path::{Path, PathBuf};

use image::imageops;
use nyapic_core::{
    media::{extension_lower, is_heic, is_rust_thumbnail_supported, system_time_ms},
    AppError, Result, ThumbResult,
};
use sha2::{Digest, Sha256};

static TEMP_COUNTER: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);

pub const THUMB_CACHE_DIR: &str = ".nyapic_thumbs";

fn read_orientation(path: &Path) -> u32 {
    let Ok(file) = fs::File::open(path) else {
        return 1;
    };
    let mut reader = std::io::BufReader::new(file);
    let Ok(exif) = exif::Reader::new().read_from_container(&mut reader) else {
        return 1;
    };
    exif.get_field(exif::Tag::Orientation, exif::In::PRIMARY)
        .and_then(|field| match field.value {
            exif::Value::Short(ref values) => values.first().copied(),
            _ => None,
        })
        .map(|value| value as u32)
        .unwrap_or(1)
}

fn apply_orientation(image: image::DynamicImage, orientation: u32) -> image::DynamicImage {
    match orientation {
        2 => image::DynamicImage::ImageRgba8(imageops::flip_horizontal(&image)),
        3 => image::DynamicImage::ImageRgba8(imageops::rotate180(&image)),
        4 => image::DynamicImage::ImageRgba8(imageops::flip_vertical(&image)),
        5 => image::DynamicImage::ImageRgba8(imageops::flip_horizontal(&imageops::rotate90(
            &image,
        ))),
        6 => image::DynamicImage::ImageRgba8(imageops::rotate90(&image)),
        7 => image::DynamicImage::ImageRgba8(imageops::flip_horizontal(&imageops::rotate270(
            &image,
        ))),
        8 => image::DynamicImage::ImageRgba8(imageops::rotate270(&image)),
        _ => image,
    }
}

fn cache_key(real_path: &Path, mtime: i64, size: i64, max_dim: u32) -> String {
    let mut hasher = Sha256::new();
    hasher.update(real_path.to_string_lossy().as_bytes());
    hasher.update(mtime.to_le_bytes());
    hasher.update(size.to_le_bytes());
    hasher.update(max_dim.to_le_bytes());
    let digest = hasher.finalize();
    hex::encode(&digest[..12])
}

pub fn thumbnail_for(root: &Path, real_path: &Path, max_dim: u32) -> Result<ThumbResult> {
    let extension = extension_lower(real_path);
    if is_heic(&extension) || !is_rust_thumbnail_supported(&extension) {
        return Ok(ThumbResult {
            path: String::new(),
            fallback: true,
        });
    }
    if !real_path.is_file() {
        return Err(AppError::Msg("文件不存在".to_string()));
    }
    let metadata = fs::metadata(real_path)?;
    let mtime = metadata
        .modified()
        .map(system_time_ms)
        .unwrap_or(0);
    let cache_dir = root.join(THUMB_CACHE_DIR);
    fs::create_dir_all(&cache_dir)?;
    let key = cache_key(real_path, mtime, metadata.len() as i64, max_dim);
    let output = cache_dir.join(format!("{key}.jpg"));
    if output.is_file() {
        return Ok(ThumbResult {
            path: output.to_string_lossy().to_string(),
            fallback: false,
        });
    }

    let image = image::open(real_path)?;
    let orientation = read_orientation(real_path);
    let image = apply_orientation(image, orientation);
    // 原图大于目标尺寸时才缩小，小图保持原分辨率（不放大）
    let thumbnail = if image.width().max(image.height()) > max_dim {
        image.thumbnail(max_dim, max_dim)
    } else {
        image
    };
    // 唯一临时文件名，避免同一文件被并发生成时互相覆盖写坏
    let temp = cache_dir.join(format!(
        "{key}-{}-{}.tmp",
        std::process::id(),
        TEMP_COUNTER.fetch_add(1, std::sync::atomic::Ordering::Relaxed)
    ));
    {
        let file = fs::File::create(&temp)?;
        let mut writer = std::io::BufWriter::new(file);
        let mut encoder =
            image::codecs::jpeg::JpegEncoder::new_with_quality(&mut writer, 82);
        encoder.encode_image(&thumbnail)?;
    }
    fs::rename(&temp, &output)?;
    Ok(ThumbResult {
        path: output.to_string_lossy().to_string(),
        fallback: false,
    })
}

pub fn clear_cache(root: &Path) -> Result<()> {
    let cache_dir = root.join(THUMB_CACHE_DIR);
    if cache_dir.is_dir() {
        fs::remove_dir_all(cache_dir)?;
    }
    Ok(())
}

pub fn cache_dir(root: &Path) -> PathBuf {
    root.join(THUMB_CACHE_DIR)
}
