use std::fs;
use std::path::Path;

use nyapic_db::LibraryDb;

fn write_png(path: &Path) {
    let image = image::RgbaImage::from_pixel(8, 8, image::Rgba([200, 30, 30, 255]));
    image.save(path).unwrap();
}

fn main() {
    let base = std::env::temp_dir().join(format!("nyapic-test-{}", std::process::id()));
    let root = base.join("library");
    let outside = base.join("outside");
    fs::create_dir_all(root.join("foo/bar")).unwrap();
    fs::create_dir_all(root.join("empty")).unwrap();
    fs::create_dir_all(outside.join("nested")).unwrap();
    write_png(&root.join("foo/a.png"));
    write_png(&root.join("foo/bar/b.png"));
    write_png(&outside.join("nested/c.png"));
    write_png(&outside.join("d.png"));

    let db = LibraryDb::open(&root).unwrap();
    println!("info: {:?}", db.info());

    let summary = nyapic_scan::scan_library(&root, true).unwrap();
    println!("scan: {summary:?}");

    let db = LibraryDb::open(&root).unwrap();
    let children = db.children(None, Default::default()).unwrap();
    println!("root children: {children:?}");

    let albums = db.albums(None).unwrap();
    println!("albums: {albums:?}");

    let page = db.all_media_page(Default::default(), 0, 10).unwrap();
    println!("all media: {:?}", page.items.len());

    let tag = db.create_tag("红色", 0xFFE91E63).unwrap();
    let first = page.items.first().unwrap().node_id;
    db.set_node_tags(first, &[tag]).unwrap();
    let tagged = db
        .tagged_media_page(None, &[tag], false, Default::default(), 0, 10)
        .unwrap();
    println!("tagged: {:?}", tagged.items.len());

    let search = db
        .search_page(None, "b", Default::default(), 0, 10)
        .unwrap();
    println!("search b: {:?}", search.items.iter().map(|i| &i.name).collect::<Vec<_>>());

    let reference = nyapic_scan::create_reference(&root, None, &outside).unwrap();
    println!("reference: {reference:?}");
    let db = LibraryDb::open(&root).unwrap();
    let refs = db.children(None, Default::default()).unwrap();
    println!("root children with ref: {:?}", refs.iter().map(|i| (&i.name, &i.kind)).collect::<Vec<_>>());
    let children = db.children(Some(reference.node_id), Default::default()).unwrap();
    println!("ref children: {:?}", children.iter().map(|i| &i.name).collect::<Vec<_>>());

    let detail = db.node_by_id(first).unwrap();
    println!("node detail: {detail:?}");

    drop(db);
    fs::remove_dir_all(&base).unwrap();
}
