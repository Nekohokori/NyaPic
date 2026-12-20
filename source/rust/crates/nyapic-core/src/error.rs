use thiserror::Error;

#[derive(Debug, Error)]
pub enum AppError {
    #[error("io: {0}")]
    Io(String),
    #[error("database: {0}")]
    Db(String),
    #[error("json: {0}")]
    Json(String),
    #[error("image: {0}")]
    Image(String),
    #[error("exif: {0}")]
    Exif(String),
    #[error("{0}")]
    Msg(String),
}

impl From<std::io::Error> for AppError {
    fn from(value: std::io::Error) -> Self {
        Self::Io(value.to_string())
    }
}

impl From<serde_json::Error> for AppError {
    fn from(value: serde_json::Error) -> Self {
        Self::Json(value.to_string())
    }
}

impl From<image::ImageError> for AppError {
    fn from(value: image::ImageError) -> Self {
        Self::Image(value.to_string())
    }
}

pub type Result<T> = std::result::Result<T, AppError>;
