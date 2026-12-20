# NyaPic v1.0.0

NyaPic is a local-first Android photo/video management and web browsing app. Local media indexing and thumbnails are implemented in Rust, while the UI is built with Kotlin and Jetpack Compose. Web search, gallery parsing, and video resolution are driven by independently installable JavaScript plugins (Rhino engine).

**Supported languages: English, Simplified Chinese**

> [!WARNING]
> This release is still in an early testing stage. **It is not recommended to use NyaPic as your primary gallery/media management app yet.** Features may contain undiscovered bugs, and the plugin execution sandbox is not yet hardened. Back up important data in advance, and install plugins from trusted sources only.

[简体中文说明](README.md)

## Screenshots

<p align="center">
  <img src="promo/1.png" alt="Global media view" width="30%" />
  <img src="promo/2.png" alt="Albums and tags" width="30%" />
  <img src="promo/3.png" alt="Web image viewer" width="30%" />
</p>

## Feature Highlights

### Local Media Management
- **Multiple media libraries**: Add any folder as an independent library and switch between libraries. The media index is stored in `lib.db` inside each library folder; removing a library does not delete the original media files.
- **Incremental / full scans**: The Rust engine recursively scans photos and videos, generates thumbnails, and observes media changes. You can cap thumbnail cache usage in Settings and clear the cache manually.
- **Global view**: Aggregates all photos and videos in the current library, with date grouping, sorting, month/type/tag filtering, and pull-to-refresh.
- **File browser**: Browse media by real folder hierarchy, create folders, reference external files/directories, rename, rescan, search, and perform full multi-select actions (copy, cut, move, delete, tag, share).

### Albums and Tags
- **Custom albums**: Create albums freely and manage their source folders; supports rename, dissolve, and cover replacement. Long-press on the Albums root page enters edit mode for multi-select actions, and covers can be dragged smoothly into a new order that persists.
- **System albums**: Folders containing media are automatically grouped as system albums, supporting both incremental and full scans.
- **Tags**: Batch-tag media, manage tags, filter by multiple tags using intersection, and copy/paste tags. Tag chips with counts appear at the top of relevant pages.

### Viewing, Organizing, and Safe Deletion
- **Photo / video viewer**: Immersive viewing with horizontal paging and video playback; you can share, copy/move, tag, or delete directly from the viewer.
- **Trash**: Deleted items can be moved to the trash first, then restored or permanently deleted. Delete, restore, and permanent-delete operations show a progress sheet with live logs and support cancellation.
- **Theme and display**: Light / dark / system theme, optional media-name display, default sort order, and other personalization settings.

### Remote Media Libraries
- **WebDAV libraries**: Create a new WebDAV library, open an existing WebDAV library, or connect to a remote library. Metadata files `lib.db` / `lib.xml` are synchronized with the remote server, and media can be loaded on demand.

### Web Search and Pluggable Drivers
- **Plugin-based web search**: Web search, gallery parsing, video playback URL resolution, and episode resolution are implemented by independent JavaScript plugins. The app bundles no drivers; plugins can be installed, deleted, or exported on the plugin management page, and plugins and the app can be updated separately.
- **Photo and video browsing**: The plugin ecosystem supports Baidu Images / Bing Images, Bilibili articles, and Bilibili videos. Image results support wall/list view switching, paged viewing, original-image download, batch download, and adding to albums. Videos support playback source resolution, part / collection episode selection, and downloading.
- **Plugin extensibility**: Plugins can declare SVG icons with scaling via `logoScale`, a default result view via `defaultView`, and extend to new sites through the `search`, `gallery`, `play`, and `collection` hooks. See [docs/PLUGIN_GUIDE.md](docs/PLUGIN_GUIDE.md) (currently in Chinese).

### Technical Architecture
- **Kotlin + Jetpack Compose** for UI and interaction animations (edit-mode transitions, bottom bar transitions, page transitions, smooth drag reordering, etc.).
- **Rust + JNI** for high-performance media scanning, thumbnails, database operations, and trash handling.
- **Rhino** runs single-file JS plugins, **Media3 / ExoPlayer** handles video playback, **Coil** loads images, and **AndroidSVG** renders plugin SVG icons.

## Directory Structure

```text
NyaPic-v1.0.0/
├─ builds/                    Build outputs (release / debug APKs)
│  ├─ NyaPic-v1.0.0-release.apk
│  └─ NyaPic-v1.0.0-debug.apk
├─ plugins/                   Optional driver plugins (not bundled in the APK)
│  ├─ baidu.js
│  ├─ bilibili.js
│  ├─ bilibili_article.js
│  ├─ bing.js
│  └─ bing_cn.js
├─ docs/
│  └─ PLUGIN_GUIDE.md         Plugin development guide
├─ promo/                     Promotional screenshots
├─ source/                    Full source code (Android project + Rust workspace + scripts)
├─ README.md                  Simplified Chinese README
├─ README.en.md               English README
└─ .gitignore
```

## Version and Installation

- Package name: `com.nyapic.app`
- Version: `1.0.0` (`versionCode = 1`)
- Minimum OS: Android 11 (API 30)
- Target OS: Android 15 (API 35)
- Architectures: `arm64-v8a`, `x86_64`

| Build | File | Size | SHA256 | Signing |
| --- | --- | --- | --- | --- |
| Release | [NyaPic-v1.0.0-release.apk](builds/NyaPic-v1.0.0-release.apk) | 17,235,209 bytes | `A09EC88CA22459D418BBA7F09CE96F121C77D50C78D49D1CD5B06F1E9354AD51` | Production release key (`CN=NyaPic, O=NyaPic, C=CN`) |
| Debug | [NyaPic-v1.0.0-debug.apk](builds/NyaPic-v1.0.0-debug.apk) | 104,259,173 bytes | `D289E4EBDF7D48BBA863E0B8AA8E9FBBF0A98B9683824F55AA1A0709B99EDFDB` | Repo-provided `app/debug.keystore` |

- Release signing certificate SHA256: `40:BF:41:C4:6F:50:F5:0B:DA:69:16:32:69:D8:D4:73:59:7F:1D:A8:DF:22:02:C9:0E:07:A5:63:B2:06:14:99`
- Because the release APK uses a new production signing key, uninstall any older test-signed build before installing the release APK; uninstalling clears app data.
- **The release signing key and passwords are not included in this package.** Keep them offline; every future update must be signed with the same key to upgrade in place.

## Plugins

The app does not bundle any network driver plugins. To install:

1. Open the **Network** tab at the bottom of the app.
2. Tap the plugin management button in the top-right corner.
3. Tap `+` and choose the `.js` files you need from `plugins/`.

For plugin interfaces, hooks (`search`, `gallery`, `play`, `collection`), and extension parameters, see [docs/PLUGIN_GUIDE.md](docs/PLUGIN_GUIDE.md). Plugins and the app are released separately and can be updated independently; install plugins from trusted sources only.

## Building from Source

### Requirements

- Windows 10/11 (Linux also supported with the provided `.sh` scripts)
- JDK 17
- Android SDK Platform 35, Build-Tools 35, NDK `27.2.12479018`
- Rust toolchain with Android targets: `aarch64-linux-android`, `x86_64-linux-android`
- Gradle 8.14.6 (scripts use `gradle-dist` under `.buildenv`)

Windows build scripts look for `.buildenv` in the parent directory of the project by default:

```text
.buildenv/
├─ jdk/
├─ gradle-dist/
├─ cargo/
├─ rustup/
└─ mingw64/
```

You can override the location with the `BUILD_ENV_ROOT` environment variable.

### Local Configuration

Create `local.properties` under `source/` (this file is ignored by git):

```properties
sdk.dir=D:/Path/To/android-sdk
keystore.file=release-keystore.jks
keystore.password=your-signing-password
keystore.keyAlias=nyapic
keystore.keyPassword=your-signing-password
```

`keystore.file` points to the keystore used for release signing. Keep the keystore and passwords private and never commit them to the repository.

### Build Commands

```powershell
# Debug APK (builds the Rust libraries and invokes Gradle)
.\source\scripts\build-apk.ps1

# Release APK
. .\source\scripts\build-env.ps1
Push-Location .\source
gradle.bat :app:assembleRelease --console=plain
Pop-Location
```

APK output paths:

- Debug: `source/app/build/outputs/apk/debug/app-debug.apk`
- Release: `source/app/build/outputs/apk/release/app-release.apk`

The Gradle task `:app:buildRust` automatically invokes `source/scripts/build-rust.ps1` to generate `rust/jniLibs`, so the first build requires the Rust/NDK environment.

## Third-Party Dependencies and Licenses

- AndroidX / Compose / Material / Media3 / Coil / AndroidSVG: Apache-2.0
- Rhino (JS engine): MPL-2.0
- Rust dependencies: permissive licenses including MIT, Apache-2.0, BSD-2-Clause, BSD-3-Clause, Zlib, and Unlicense; SQLite is Public Domain
- Third-party platform names and icons in plugins belong to their respective owners and are used for identification only. Verify trademark, API, and content usage rights before external distribution.
- Before a public release, add complete third-party open-source notices according to each dependency's license (Apache-2.0 license text and NOTICE contents, MPL-2.0 notices and source availability, MIT/BSD copyright notices, etc.).

## Repository

This directory is initialized as its own Git repository with the default branch `main`. `.gitignore` excludes local build caches, `local.properties`, `*.jks`, and other sensitive/temporary files. `builds/`, `plugins/`, and `docs/` are tracked by the repository.
