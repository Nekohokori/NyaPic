# NyaPic v1.0.0

NyaPic 是一个本地优先的 Android 图片/视频管理与网络浏览应用。本地媒体索引与缩略图由 Rust 实现，界面使用 Kotlin + Jetpack Compose；网络搜索、图集解析和视频解析由可独立安装的 JavaScript 插件驱动（Rhino 引擎）。

**支持语言：简体中文、English**

> [!WARNING]
> 当前版本仍处于早期测试阶段，**建议暂时不要将 NyaPic 作为主力相册/媒体管理应用**。功能可能存在未发现的 bug，且插件运行沙箱尚未完善。请提前备份重要数据，并仅安装可信来源的插件。

[English README](README.en.md)

## 界面预览

<p align="center">
  <img src="promo/1.png" alt="全局媒体视图" width="30%" />
  <img src="promo/2.png" alt="相册与标签" width="30%" />
  <img src="promo/3.png" alt="网络图片查看" width="30%" />
</p>

## 特色功能

### 本地媒体管理
- **媒体库管理**：可将任意文件夹添加为独立媒体库，支持多库切换；媒体索引保存在库目录下的 `lib.db`，移除媒体库不会删除原始媒体文件。
- **增量 / 全量扫描**：Rust 引擎递归扫描图片和视频、生成缩略图并监听媒体变化；支持在系统设置中限制缩略图缓存上限并手动清理。
- **全局视图**：聚合当前媒体库的全部图片与视频，支持按日期分组、排序、月份/类型/标签筛选以及下拉刷新。
- **文件浏览**：按真实文件夹层级浏览媒体，支持新建文件夹、引用外部文件/目录、重命名、重新扫描、搜索，以及完整的多选管理操作（复制、剪切、移动、删除、打标签、分享）。

### 相册与标签
- **自建相册**：自由创建相册并管理来源文件夹，支持重命名、解散、更换封面；相册根页面长按进入编辑模式，可多选操作，并支持长按拖动封面平滑排序与顺序持久化。
- **系统相册**：自动将包含媒体的文件夹归类为系统相册，支持增量扫描和全量扫描。
- **标签体系**：支持给媒体批量打标签、标签管理、多标签交集筛选、复制/粘贴标签；各页面顶部以标签胶囊展示当前范围内标签及数量。

### 查看、整理与安全删除
- **图片 / 视频查看器**：沉浸式查看媒体，支持横向翻页、视频播放与批量操作，可在查看器中直接分享、复制/移动、打标签或删除。
- **回收站**：删除操作支持先移入回收站，可还原或彻底删除；删除、还原和彻底删除均带有进度抽屉与实时日志，并支持取消。
- **主题与显示**：支持浅色 / 深色 / 跟随系统主题、显示媒体名称、默认排序方式等个性化设置。

### 远程媒体库
- **WebDAV 媒体库**：支持创建新的 WebDAV 媒体库、打开已有 WebDAV 媒体库或连接远端库；元数据 `lib.db` / `lib.xml` 与远端同步，媒体可按需加载浏览。

### 网络搜索与可插拔驱动
- **插件化网络搜索**：网络搜索、图集解析、视频播放地址和选集解析全部由独立的 JavaScript 插件实现，App 不内置任何驱动；可在插件管理页安装、删除、导出插件，插件与 App 可分别更新。
- **图片与视频浏览**：内置插件生态支持百度图片 / 必应图片、Bilibili 图文与 Bilibili 视频；图片结果支持媒体墙 / 列表视图切换、翻页查看、原图下载、批量下载、添加至相册；视频支持线路解析、分 P / 合集选集与下载。
- **插件能力扩展**：插件可声明 SVG 图标及缩放 `logoScale`、默认结果视图 `defaultView`，并通过 `search`、`gallery`、`play`、`collection` 钩子扩展新站点；接口说明见 [docs/PLUGIN_GUIDE.md](docs/PLUGIN_GUIDE.md)。

### 技术架构
- **Kotlin + Jetpack Compose** 构建界面与交互动画（编辑模式切换、底栏过渡、页面切换、平滑拖动排序等）。
- **Rust + JNI** 实现高性能媒体扫描、缩略图、数据库与回收站操作。
- **Rhino** 执行单文件 JS 插件，**Media3 / ExoPlayer** 负责视频播放，**Coil** 负责图片加载，**AndroidSVG** 渲染插件 SVG 图标。

## 目录结构

```text
NyaPic-v1.0.0/
├─ builds/                    构建产物（release / debug APK）
│  ├─ NyaPic-v1.0.0-release.apk
│  └─ NyaPic-v1.0.0-debug.apk
├─ plugins/                   可选驱动插件（不随 APK 内置）
│  ├─ baidu.js
│  ├─ bilibili.js
│  ├─ bilibili_article.js
│  ├─ bing.js
│  └─ bing_cn.js
├─ docs/
│  └─ PLUGIN_GUIDE.md         插件开发文档
├─ promo/                     宣传图（界面预览）
├─ source/                    完整源代码（Android 工程 + Rust workspace + 构建脚本）
├─ README.md                  简体中文说明
├─ README.en.md               英文说明
└─ .gitignore
```

## 版本与安装

- 包名：`com.nyapic.app`
- 版本：`1.0.0`（`versionCode = 1`）
- 最低系统：Android 11（API 30）
- 目标系统：Android 15（API 35）
- 架构：`arm64-v8a`、`x86_64`

| 构建 | 文件 | 大小 | SHA256 | 签名 |
| --- | --- | --- | --- | --- |
| Release | [NyaPic-v1.0.0-release.apk](builds/NyaPic-v1.0.0-release.apk) | 17,235,209 字节 | `A09EC88CA22459D418BBA7F09CE96F121C77D50C78D49D1CD5B06F1E9354AD51` | 正式发行签名（`CN=NyaPic, O=NyaPic, C=CN`） |
| Debug | [NyaPic-v1.0.0-debug.apk](builds/NyaPic-v1.0.0-debug.apk) | 104,259,173 字节 | `D289E4EBDF7D48BBA863E0B8AA8E9FBBF0A98B9683824F55AA1A0709B99EDFDB` | 仓库内置 `app/debug.keystore` |

- Release 签名证书 SHA256：`40:BF:41:C4:6F:50:F5:0B:DA:69:16:32:69:D8:D4:73:59:7F:1D:A8:DF:22:02:C9:0E:07:A5:63:B2:06:14:99`
- 由于 release 使用了新的正式签名，若手机中装过旧的测试签名版本，安装 release 前需要先卸载旧版；卸载会清除应用数据。
- **发行签名密钥和密码不包含在本发行包中**，请由发行方离线保管。后续每个版本必须使用同一签名才能覆盖升级。

## 插件

应用不内置任何网络驱动插件。安装方式：

1. 打开应用底部“网络”页；
2. 点击右上角插件管理按钮；
3. 点击 `+`，选择 `plugins/` 中需要的 `.js` 文件安装。

插件接口、钩子（`search`、`gallery`、`play`、`collection`）和扩展参数说明见 [docs/PLUGIN_GUIDE.md](docs/PLUGIN_GUIDE.md)。插件与 App 分离发布，可单独更新；请仅安装可信来源的插件。

## 从源码构建

### 环境要求

- Windows 10/11（或 Linux，仓库提供对应 `.sh` 脚本）
- JDK 17
- Android SDK Platform 35、Build-Tools 35、NDK `27.2.12479018`
- Rust 工具链及 Android 目标：`aarch64-linux-android`、`x86_64-linux-android`
- Gradle 8.14.6（仓库脚本通过 `.buildenv` 下的 `gradle-dist` 调用）

Windows 构建脚本默认在工程上级目录查找 `.buildenv`：

```text
.buildenv/
├─ jdk/
├─ gradle-dist/
├─ cargo/
├─ rustup/
└─ mingw64/
```

可通过环境变量 `BUILD_ENV_ROOT` 指定其他位置。

### 本地配置

在 `source/` 下创建 `local.properties`（该文件已被 git 忽略）：

```properties
sdk.dir=D:/Path/To/android-sdk
keystore.file=release-keystore.jks
keystore.password=你的签名密码
keystore.keyAlias=nyapic
keystore.keyPassword=你的签名密码
```

`keystore.file` 指向用于 release 签名的 keystore。请自行保管 keystore 与密码，不要提交到仓库。

### 构建命令

```powershell
# Debug APK（自动编译 Rust 库并调用 Gradle）
.\source\scripts\build-apk.ps1

# Release APK
. .\source\scripts\build-env.ps1
Push-Location .\source
gradle.bat :app:assembleRelease --console=plain
Pop-Location
```

APK 输出位置：

- Debug：`source/app/build/outputs/apk/debug/app-debug.apk`
- Release：`source/app/build/outputs/apk/release/app-release.apk`

Gradle 的 `:app:buildRust` 任务会自动调用 `source/scripts/build-rust.ps1` 生成 `rust/jniLibs`，因此首次构建需要 Rust/NDK 环境。

## 第三方依赖与许可

- AndroidX / Compose / Material / Media3 / Coil / AndroidSVG：Apache-2.0
- Rhino（JS 引擎）：MPL-2.0
- Rust 依赖：MIT、Apache-2.0、BSD-2-Clause、BSD-3-Clause、Zlib、Unlicense 等宽松协议；SQLite 为 Public Domain
- 插件中的第三方平台名称和图标属于各自权利人，仅作识别用途；对外分发前请确认相应商标、接口与内容的使用授权。
- 对外公开发行前，请按各依赖协议补充完整的第三方开源许可声明（Apache-2.0 许可证文本及 NOTICE、MPL-2.0 声明与源码获取方式、MIT/BSD 版权声明等）。

## 仓库

本目录已初始化为独立 Git 仓库，默认分支 `main`。`.gitignore` 已排除本地构建缓存、`local.properties`、`*.jks` 等敏感/临时文件；`builds/`、`plugins/` 和 `docs/` 会随仓库一起管理。
