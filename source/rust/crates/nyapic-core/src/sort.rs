use crate::model::{SortField, SortSpec};

pub fn order_clause(sort: SortSpec, prefix: &str) -> String {
    let direction = if sort.ascending { "ASC" } else { "DESC" };
    match sort.field {
        SortField::Name => format!(
            "{prefix}.name COLLATE NOCASE {direction}, {prefix}.id ASC"
        ),
        SortField::Time => format!(
            "COALESCE({prefix}.date_taken, {prefix}.mtime) {direction}, {prefix}.name COLLATE NOCASE ASC"
        ),
        SortField::Size => {
            format!("{prefix}.size {direction}, {prefix}.name COLLATE NOCASE ASC")
        }
        SortField::Type => format!(
            "{prefix}.media_type {direction}, {prefix}.name COLLATE NOCASE ASC"
        ),
    }
}

pub fn folder_first_order(sort: SortSpec, prefix: &str) -> String {
    format!(
        "CASE WHEN {prefix}.kind IN (1, 3) THEN 0 ELSE 1 END ASC, {}",
        order_clause(sort, prefix)
    )
}
