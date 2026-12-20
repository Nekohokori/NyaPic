# NyaPic v1.0.0

NyaPic 是一个本地优先的 Android 图片/视频管理与网络浏览应用。本地媒体索引、缩略图与去重由 Rust 实现，界面使用 Kotlin + Jetpack Compose；网络搜索、图集解析和视频解析由可独立安装的 JavaScript 插件驱动（Rhino 引擎）。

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
├─ source/                    完整源代码（Android 工程 + Rust workspace + 构建脚本）
├─ README.md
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
