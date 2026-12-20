# NyaPic 驱动插件开发指南

本文档面向开发者与 AI 助手，说明如何为 NyaPic 编写一个**单文件驱动插件**。读完即可直接写出可安装、可搜索、可查看/播放结果的插件。

---

## 1. 插件是什么

- 一个驱动插件就是**一个 `.js` 文件**（UTF-8 编码），没有目录结构、没有 `package.json`、没有 `require`/`import`。
- 插件在 app 内置的 Rhino JavaScript 引擎中执行（Rhino 1.7.15，解释模式）。
- 插件负责自己的爬虫/解析逻辑，通过 app 提供的 `api` 对象发起同步网络请求，并把结果以统一媒体对象输出到：
  - Tab4 搜索结果列表（媒体墙 / 列表视图）；
  - Internet 图片查看页；
  - Internet 视频播放页；
  - 图文多图查看（通过可选的 `gallery` 钩子）。
- 插件安装后会保存到 app 的 data 目录 `files/plugins/<id>.js`。
- App 不内置插件，插件单独存放在工作区根目录 `plugins/` 文件夹中，需要时通过插件管理页右上角 `+` 手动安装。

> 安全边界：插件只能通过 `api` 发网络请求和输出结果，不能读写本地文件、不能访问 Android API、不能加载其他脚本或库。

---

## 2. 文件结构（必须）

单个 JS 文件顶层必须定义一个全局变量 `plugin`，结构如下：

```js
var plugin = {
  id: "example",              // 必填，唯一 id
  name: "示例图片",            // 必填，显示在驱动菜单
  logo: "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 64 64'>...</svg>", // 推荐，内嵌 SVG 代码
  logoScale: 1,               // 可选，网络根页面图标缩放倍数，默认 1
  defaultView: "wall",        // 可选，搜索结果默认视图：wall（媒体墙）或 list（列表），默认 wall
  order: 100,                 // 可选，菜单排序，越小越靠前，默认 100
  search: function (keyword, page, api) {
    // 必填：搜索逻辑，返回媒体对象数组（或通过 api.emit 输出）
    return [];
  },
  gallery: function (articleId, api) {
    // 可选：图文完整图集钩子，返回图片 URL 字符串数组
    return [];
  },
  play: function (media, api) {
    // 可选：视频播放地址解析钩子，返回播放信息或 null
    return null;
  },
  collection: function (media, api) {
    // 可选：视频选集钩子，返回集合对象或 null
    return null;
  }
};
```

文件末尾不要调用 `console.log` 以外有副作用的顶层逻辑（`console.log` 在部分环境不可用，调试请用 `api.log`）。

### 2.1 元数据字段

| 字段 | 必填 | 说明 |
| --- | --- | --- |
| `id` | 是 | 插件唯一标识。安装时文件名会使用其安全化后的 id（仅保留 `A-Za-z0-9_-`），同 id 再次安装会覆盖旧文件。 |
| `name` | 是 | 驱动菜单与插件管理页显示的名称。 |
| `logo` | 推荐 | 内嵌 SVG 图标代码（包含 `<svg ...>...</svg>` 的字符串，推荐单行）。app 使用 AndroidSVG 渲染，支持常见 SVG 元素、路径、填充/描边。缺失或解析失败时显示默认拼图图标。 |
| `logoScale` | 否 | 数字，仅作用于网络根页面（Tab4）logo 的显示缩放倍数，默认 `1`；插件管理页图标固定按 40dp 展示，不受此参数影响。例如百度为 `3`，Bilibili/Bilibili图文为 `2`，必应为 `1`。 |
| `defaultView` | 否 | 字符串，搜索结果默认视图：`"wall"` 为媒体墙、`"list"` 为列表，默认 `"wall"`。图片搜索驱动一般用 `"wall"`，视频驱动一般用 `"list"`。 |
| `order` | 否 | 数字，驱动菜单按 `order` 升序、再按 `name` 排序；`plugins/` 目录内的插件为 10/20/30/40/50。其他插件建议 60 以上或 100。 |
| `search` | 是 | `function(keyword, page, api)`，缺少则插件安装校验不通过。 |
| `gallery` | 否 | `function(articleId, api)`，存在时图文进入查看页后会调用它加载完整图集。 |
| `play` | 否 | `function(media, api)`，存在时视频播放和下载会优先调用它解析可播放地址，返回 `{ url, width, height, durationSeconds }` 或 `null`。 |
| `collection` | 否 | `function(media, api)`，存在时视频播放页在加载播放地址后调用它获取选集/合集，返回集合对象或 `null`。 |

### 2.2 内嵌 SVG logo 的写法

将 SVG 代码直接写成单行字符串放进 `logo` 字段即可。推荐使用单引号包裹 JS 字符串，SVG 属性使用双引号；不要包含 XML 声明和 DOCTYPE：

```js
var plugin = {
  id: "mysite",
  name: "MySite",
  logo: '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64"><rect width="64" height="64" rx="14" fill="#FF6A00"/><circle cx="28" cy="28" r="13" fill="none" stroke="#FFFFFF" stroke-width="5"/><path d="M38 38L52 52" stroke="#FFFFFF" stroke-width="6" stroke-linecap="round"/></svg>',
  order: 100,
  search: function (keyword, page, api) { /* ... */ }
};
```

注意：
- SVG 代码需要写在一行内（或使用 `\n` 转义），不要直接在单引号字符串里换行；
- 如果 SVG 中包含单引号，请改用双引号包裹 JS 字符串并转义内部双引号，或统一使用双引号属性；
- 画布可以是任意比例（推荐裁切到图案边缘），app 会按 `viewBox` 比例渲染并紧贴图案计算点击区域；插件管理页按 40dp 等比展示且不受 `logoScale` 影响，网络根页面按 `64dp × logoScale` 为基准边长等比展示；
- 图标在网络根页面偏小时，用 `logoScale` 放大（如 `logoScale: 2` 或 `3`）；
- 控制插件文件体积（安装限制约 512KB），不要把整页大图塞进 `logo`；
- 不要依赖 app 内置图标名，`logo` 就是 SVG 代码本身；不再支持 base64 图片。

---

## 3. 执行环境限制（重要，写代码前必读）

### 3.1 JavaScript 版本与能力

- 使用 **ES5 风格**最安全：`var`、`function`、`for` 循环。
- 支持：`JSON.parse` / `JSON.stringify`、`RegExp`、`Math`、`Date`、`Array`、`Object`、`String` 等标准能力。
- **不支持**：
  - `async` / `await` / `Promise` / 回调式异步；
  - `fetch`、`XMLHttpRequest`、`WebSocket`；
  - `require`、`import`、`module.exports`、npm 包；
  - DOM、`window`、`document`、`localStorage`；
  - `setTimeout` / `setInterval`（重试间隔使用 `api.sleep(ms)`）。
- 插件的 `search` 和 `gallery` 都是**同步阻塞函数**，直接完成请求、解析并返回结果即可。

### 3.2 Java 字符串互操作陷阱（最常见报错）

`api` 方法是 Kotlin/Java 实现的，返回值在 Rhino 中可能表现为 Java `String` 对象。对它们直接调用 JS 字符串方法（尤其是带正则的 `replace(/.../g, ...)`）会出现：

```
The choice of Java method java.lang.String.replace matching JavaScript argument types ... is ambiguous
```

**规则：所有来自 `api.*` 的字符串，先套一层 `String(...)` 再调用 JS 方法。**

```js
// 正确
var encoded = String(api.encode(keyword)).replace(/\+/g, "%20");
var html = String(api.httpGet(url, headers));
var title = String(api.decodeHtml(rawTitle)).replace(/<[^>]+>/g, "").trim();
var url = String(api.normalizeUrl(rawUrl));

// 错误：可能报 Java 方法重载歧义
// var encoded = api.encode(keyword).replace(/\+/g, "%20");
// var title = api.decodeHtml(rawTitle).replace(/<[^>]+>/g, "");
```

更保险的写法是定义辅助函数：

```js
function asString(value) {
  return String(value || "");
}
```

---

## 4. `api` 对象参考

`api` 由 app 注入到 `search(keyword, page, api)` 和 `gallery(articleId, api)` 的参数中。

### 4.1 `api.encode(value)`

对文本做 UTF-8 URL 编码（等同 Java `URLEncoder.encode`，空格编码为 `+`）。

```js
var q = String(api.encode(keyword)).replace(/\+/g, "%20");
```

### 4.2 `api.decodeHtml(raw)`

解码常见 HTML 实体：`&quot;` `&#39;` `&lt;` `&gt;` `&amp;` `&nbsp;`。返回 Java 字符串，后续要调用 JS 方法请套 `String(...)`。

```js
var title = String(api.decodeHtml(rawTitle)).trim();
```

### 4.3 `api.normalizeUrl(raw)`

- 去掉首尾空白，`&amp;` 转为 `&`；
- `//host/...` 补成 `https://host/...`；
- `http://` 转成 `https://`；
- 其他原样返回。

```js
var imageUrl = String(api.normalizeUrl(rawUrl));
```

### 4.4 `api.httpGet(url)` / `api.httpGet(url, headersJson)`

同步 GET，**跟随重定向**。返回响应体字符串；HTTP 状态不在 200~299 或网络异常时直接抛出错误（错误信息如 `HTTP 403`）。

- `headersJson` 是 JSON 字符串（推荐始终用 `JSON.stringify(obj)` 生成）。
- 连接超时 10 秒，读取超时 12 秒。
- 返回 Java 字符串，调用 JS 方法前请套 `String(...)`。

```js
var headers = JSON.stringify({
  "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
  "Accept": "application/json, text/plain, */*",
  "Accept-Language": "zh-CN,zh;q=0.9",
  "Referer": "https://example.com/"
});
var body = String(api.httpGet(url, headers));
var data = JSON.parse(body);
```

### 4.5 `api.request(url, headersJson, followRedirects)`

更底层的同步请求，用于需要**状态码、重定向 Location 或 Set-Cookie**的场景。第三个参数为布尔值（是否自动跟随重定向）。

返回值是一个 **JSON 字符串**，结构：

```json
{
  "status": 200,
  "location": "",
  "body": "响应体文本",
  "headers": {
    "Content-Type": ["application/json"],
    "Set-Cookie": ["a=1; Path=/", "b=2; Path=/"]
  }
}
```

- `headers` 中每个值是字符串数组；
- 不同服务器/网络栈返回的 header 名大小写不固定，查找时请忽略大小写遍历；
- 重定向状态（301/302/303/307/308）时可在 `location` 或 `headers` 的 `Location` 里取跳转地址；
- 返回 Java 字符串，请套 `String(...)` 后再 `JSON.parse`：

```js
var res = JSON.parse(String(api.request(url, headers, true)));
if (res.status < 200 || res.status >= 300) throw new Error("HTTP " + res.status);
var body = String(res.body || "");
```

取 Cookie 示例：

```js
function collectCookies(res) {
  var cookies = [];
  var seen = {};
  var headers = res.headers || {};
  for (var name in headers) {
    if (String(name).toLowerCase() !== "set-cookie") continue;
    var values = headers[name] || [];
    for (var i = 0; i < values.length; i++) {
      var pair = String(values[i]).split(";")[0].trim();
      if (pair.indexOf("=") > 0 && !seen[pair]) {
        seen[pair] = true;
        cookies.push(pair);
      }
    }
  }
  return cookies.join("; ");
}
```

### 4.6 `api.redirectLocation(url, userAgent)`

不跟随重定向，直接请求一次，返回 3xx 的 `Location` 响应头；不是重定向或失败返回空字符串。适合解析短链/跳转后的 id。

```js
var location = String(api.redirectLocation("https://example.com/read/123", ua));
```

### 4.7 `api.sleep(ms)`

阻塞等待指定毫秒（`ms` 为整数）。用于失败重试和反爬间隔，不要滥用（会阻塞搜索/图集加载）。

```js
api.sleep(300);
```

### 4.8 `api.log(message)`

写入 logcat，TAG 为 `NyaPicPlugin`，用于调试。

```js
api.log("results=" + out.length);
```

### 4.9 输出方法：`return` / `api.emit(item)` / `api.emitJson(json)`

搜索函数支持三种输出方式（`api.emit` 的结果会排在返回值之前，最终都会合并）：

1. **推荐：直接 `return` 媒体对象数组**；
2. 调用 `api.emit({ imageUrl: "...", title: "..." })` 传入 JS 对象；
3. 调用 `api.emitJson('{"imageUrl":"..."}')` 传入 JSON 字符串。

```js
function search(keyword, page, api) {
  var out = [];
  // ...
  api.emit({ imageUrl: "https://...", title: "也可以这样输出" });
  return out; // 也可以全部通过 return 输出
}
```

> 注意：`gallery(articleId, api)` **只读取返回值**，必须 `return` 一个字符串数组；在 gallery 中调用 `api.emit` 无效。

---

## 5. 搜索函数：`search(keyword, page, api)`

### 5.1 参数

- `keyword`：用户输入的搜索词（原始字符串，未编码）；
- `page`：页码，整型，**从 0 开始**（首次搜索是 0，加载更多依次 1、2、3…）；
- `api`：见第 4 节。

### 5.2 返回值

返回媒体对象数组。每个对象字段如下（camelCase）：

#### 图片 / 通用媒体对象

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `imageUrl` | string | 缩略图/展示图 URL。搜索结果卡片、查看页初始图都用它。 |
| `title` | string | 标题，列表与查看页显示；纯文本即可（自行去掉 HTML 标签）。 |
| `pageUrl` | string | 原站页面链接，查看页“原站链接”字段显示并可复制。 |
| `width` | number | 可选，原图宽度像素，用于分辨率显示。 |
| `height` | number | 可选，原图高度像素，用于分辨率显示。 |
| `downloadUrl` | string | 可选，更优先下载的原图地址（不填则使用 `imageUrl`）。 |
| `imageUrls` | string[] | 可选，同一图文的多张预览图 URL 数组；查看页会直接作为初始多图页使用。 |
| `articleId` | string | 可选，图文 id；存在且插件提供 `gallery` 时，查看页会异步调用 `gallery(articleId, api)` 加载完整图集。 |

#### 视频媒体对象（在通用字段基础上增加）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `isVideo` | boolean | 必须为 `true` 才会打开 Internet 视频播放页。 |
| `bvid` | string | Bilibili BV 号；由插件的 `play` 钩子解析播放地址与清晰度，分 P/合集由 `collection` 钩子提供。 |
| `videoUrl` | string | 直接视频文件地址（如 mp4/webm）；没有 `play` 钩子或钩子返回 `null` 时 app 会回退使用它。 |
| `durationSeconds` | number | 视频时长（秒），用于时长显示。 |
| `author` | string | UP 主/作者名称。 |

> 视频搜索请提供封面图 `imageUrl`、标题 `title`、`pageUrl` 以及 `bvid`（或 `videoUrl`）。Bilibili 合集/分 P 由 `plugins/bilibili.js` 插件的 `collection` 钩子解析；其他插件的视频如需选集，也在自己的 `collection` 钩子中返回集合对象。

### 5.3 分页规则

- app 会把新一页结果与已有结果按去重键合并；若合并后没有新增条目，会停止继续分页。
- 返回空数组表示没有更多结果。
- 翻页偏移量根据你的数据源自行计算，例如：
  - 页码从 0 开始：`start = page * PAGE_SIZE`
  - 接口页码从 1 开始：`pageParam = page + 1`
- `PAGE_SIZE` 建议 30~50。

### 5.4 去重与校验

app 会按 `imageUrl`（为空时回退 `bvid` / `pageUrl`）去重；同时会忽略 `imageUrl`、`pageUrl`、`bvid`、`videoUrl` 全部为空的条目。仍建议插件内先自行去重，减少无效图片加载。

---

## 6. 图集函数：`gallery(articleId, api)`

当搜索条目带有 `articleId`，且当前插件定义了 `gallery` 函数时：

1. 用户点击该条目进入图片查看页，先显示 `imageUrl` / `imageUrls`；
2. 查看页显示遮罩与加载圈，同时后台调用 `gallery(articleId, api)`；
3. 若返回非空 URL 数组，则替换为完整图集并支持翻页、圆点指示、全部下载；
4. 若返回空、抛错或超时，则结束加载并回退显示搜索结果自带的预览图；
5. 成功结果会按 `pluginId + articleId` 在 app 内缓存，同一图文再次打开不重复请求；
6. 返回结果自动去重，URL 需为可直接访问的 http/https 地址。

```js
gallery: function (articleId, api) {
  var headers = JSON.stringify({ "User-Agent": UA, "Referer": "https://example.com/" });
  var html = String(api.httpGet("https://example.com/article/" + articleId, headers));
  var out = [];
  var seen = {};
  var re = /data-src="(https?:\/\/[^"]+)"/g;
  var m;
  while ((m = re.exec(html)) !== null) {
    var url = String(api.normalizeUrl(String(api.decodeHtml(m[1]))));
    if (!seen[url]) {
      seen[url] = true;
      out.push(url);
    }
  }
  return out;
}
```

阅读正文 HTML 时常见注意点：

- 图片可能在 `data-src`（懒加载）或 `src` 中，优先取 `data-src`；
- 需要去掉装饰图/占位图（例如 Bilibili 图文里的 `cut-off` class）；
- 正文可能是 HTML、Quill Delta JSON（`{ "ops": [...] }`）或页面内嵌状态对象（如 `window.__INITIAL_STATE__`），可能需要多路解析兜底；
- 提取 JSON 时如果页面状态含有 `undefined`，可先尝试 `JSON.parse`，失败后做必要清洗再解析；
- 网络反爬时可使用多组 UA、`api.sleep` 间隔重试，但 `gallery` 调用不宜过长；可限制重试次数（例如 2~3 次）。

---

## 6.4 视频播放解析函数：`play(media, api)`

视频播放和视频下载都会优先调用当前插件的 `play` 钩子来获取可播放地址；只有插件没有 `play` 函数或它返回 `null` 时，app 才回退到 `media.videoUrl`、下载直链或带视频扩展名的 `pageUrl/imageUrl`。

```js
play: function (media, api) {
  // media 是普通 JS 对象，字段与搜索结果媒体对象一致，另含 videoCid（数字，无则 0）
  return {
    url: "https://.../video.mp4", // 必填，可直接访问的 http/https 媒体地址
    width: 1920,                  // 可选，像素
    height: 1080,                 // 可选，像素
    durationSeconds: 123          // 可选，秒
  };
}
```

- `media` 输入字段：`title`、`imageUrl`、`pageUrl`、`downloadUrl`、`videoUrl`、`bvid`、`videoCid`、`width`、`height`、`durationSeconds`、`author`、`articleId`。
- 返回 `null` 表示走 app 的直链回退；抛 `new Error("中文错误")` 会直接作为播放/下载失败原因显示。
- 返回对象不是合法 `url`（非 http/https）时视为解析失败。
- 插件可以在这里请求接口、解析签名、选择清晰度或合并音视频地址；只要最终返回一个可直接播放的媒体 URL 即可。
- [bilibili.js](file:///d:/Space/Trae/NyaPic/plugins/bilibili.js) 的 `play` 会先用 `media.bvid`（以及 `media.videoCid`）请求 `view` 获取 `cid`/`dimension`/`duration`，再请求 `playurl` 返回 mp4 地址。
- 选集切换、单视频下载、添加到/复制到（包括批量下载）都会通过同一个 `play` 钩子解析每个条目。

---

## 6.5 视频选集函数：`collection(media, api)`

视频播放页解析到可用播放地址后，如果当前插件定义了 `collection` 函数，会调用：

```js
collection(media, api)
```

- `media` 是一个普通 JS 对象，包含该视频条目的：`title`、`imageUrl`、`pageUrl`、`downloadUrl`、`videoUrl`、`bvid`、`videoCid`、`width`、`height`、`durationSeconds`、`author`、`articleId`。
- `api` 同第 4 节。
- 返回 `null` 表示不可选集/无需显示集合区。
- 返回集合对象结构：

```js
{
  title: "合集名称",        // 可选，默认“集合”
  activeIndex: 0,          // 当前播放集在 episodes 中的下标，越界会被修正
  episodes: [
    {
      title: "第 1 集",      // 必填，最多显示 2 行
      bvid: "BVxxxx",       // Bilibili 视频需要 bvid（可同时带 cid）
      cid: 123456,          // 可选，Bilibili 分 P/合集集数的 cid；不填时按 bvid 第一 P
      videoUrl: "https://...", // 非 Bilibili 视频使用直接视频地址
      pageUrl: "https://...",  // 可选，该集原站页面链接
      durationSeconds: 123  // 可选，时长（秒）
    }
  ]
}
```

规则：

- `episodes` 中每一项至少要有 `videoUrl`（http/https）或 `bvid` 之一，否则该集会被忽略；
- 有效集数不超过 1 时 app 视为不可选集，不显示集合区；
- 点击某集时，app 会把该集字段（`videoUrl`/`bvid`/`cid`/`durationSeconds`/`pageUrl` 等）组装成媒体对象，再调用同一插件的 `play` 钩子解析播放地址；如果插件没有 `play` 钩子或返回 `null`，则回退使用该集的 `videoUrl`；
- 集合钩子返回失败/抛错时不影响播放，只是不显示集合区；
- 示例可参考 [bilibili.js](file:///d:/Space/Trae/NyaPic/plugins/bilibili.js) 的 `collection` 实现（`ugc_season` 合集与 `pages` 分 P）。

---

## 7. 错误处理与用户体验

- 搜索失败时直接 `throw new Error("给用户看的中文错误信息")`，app 会在结果页显示该信息并提供「重试」。
- 不要用 `try { ... } catch (e) { throw new Error("搜索失败") }` 把所有错误吞掉；如需兜底，至少保留原因：

```js
try {
  return fetchPage();
} catch (e) {
  throw new Error("搜索失败：" + (e && e.message ? e.message : e));
}
```

- 单条解析失败不要影响整页：循环内对单条 `try/catch` 或字段做空值判断，继续解析下一条。
- HTTP 非 2xx、JSON 解析失败、页面结构变化都要给出明确错误信息。
- 不建议在搜索时请求过多详情页；列表页能拿到的字段尽量直接从列表接口获取。需要详情（如完整图集）时交给 `gallery` 懒加载。

---

## 8. 安装、校验与调试

### 8.1 安装

1. 在 Tab4 顶部点击插件图标 → 进入「驱动插件」页面；
2. 点击右上角 `+`，通过系统文件选择器选择单个 `.js` 文件；
3. 安装校验：
   - 文件 UTF-8 文本，大小不超过约 512KB；
   - 脚本可正常执行且定义了 `plugin` 对象；
   - 必须有非空 `id`、`name` 和 `search` 函数（`gallery` 可选）；
   - 校验通过后写入 `files/plugins/<安全id>.js`；重复 id 会覆盖旧插件。
4. 安装成功后驱动菜单会立即刷新（按 `order`、`name` 排序）。

### 8.2 插件管理页

- 每项左侧为图标与名称/文件名，右侧依次是删除按钮和分享（导出）按钮；
- 删除会移除插件文件；若删除的是当前选中的驱动，驱动菜单会回退到剩余的第一个插件；
- 分享按钮会把插件原文件导出到系统 `Download` 文件夹（MIME 为 `text/javascript`）；
- 无有效插件时，搜索会提示「暂无可用驱动插件」，可点击菜单项跳转插件管理页。

### 8.3 调试建议

- 插件在 app 内执行，无法直接在浏览器 DOM 环境运行；可先在 Node/本地用 mock 的 `api` 验证 parsing 逻辑，再装到 app 验证 Rhino 兼容性；
- 用 `api.log(...)` + `adb logcat -s NyaPicPlugin` 查看调试输出；
- 常见 Rhino 问题排查顺序：
  1. 是否用了 `let/const/箭头函数/模板字符串/async`？（改回 ES5）
  2. 是否对 `api.*` 返回值直接调用 `.replace(/.../g, ...)`？（套 `String(...)`）
  3. 是否调用了不存在的 `fetch/window/document/require`？（改用 `api.httpGet/api.request`）
  4. 是否把同步函数写成了异步/Promise？（改为同步直接 return）
  5. 是否返回了非法对象（例如直接返回 Java 对象）？（返回纯 JS 对象数组）

---

## 9. 完整示例：最小图片搜索插件

```js
var plugin = {
  id: "demoimg",
  name: "示例图片",
  logo: '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64"><rect width="64" height="64" rx="14" fill="#409EFF"/><circle cx="32" cy="32" r="16" fill="#FFFFFF"/></svg>',
  logoScale: 1,
  defaultView: "wall",
  order: 100,

  search: function (keyword, page, api) {
    var UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    var PAGE_SIZE = 30;
    var encoded = String(api.encode(keyword)).replace(/\+/g, "%20");
    var url = "https://example.com/api/search?q=" + encoded +
      "&offset=" + (page * PAGE_SIZE) + "&limit=" + PAGE_SIZE;
    var headers = JSON.stringify({
      "User-Agent": UA,
      "Accept": "application/json, text/plain, */*",
      "Accept-Language": "zh-CN,zh;q=0.9",
      "Referer": "https://example.com/"
    });

    var text = String(api.httpGet(url, headers));
    var root = JSON.parse(text);
    if (root.code !== 0) throw new Error(root.message || "搜索失败");
    var list = root.data || [];
    var out = [];
    var seen = {};

    for (var i = 0; i < list.length; i++) {
      var item = list[i] || {};
      var imageUrl = String(api.normalizeUrl(String(item.thumb || item.original || "")));
      if (imageUrl.indexOf("http") !== 0 || seen[imageUrl]) continue;
      seen[imageUrl] = true;

      var original = String(api.normalizeUrl(String(item.original || "")));
      var pageUrl = String(api.normalizeUrl(String(item.pageUrl || "")));
      var title = String(api.decodeHtml(String(item.title || "")))
        .replace(/<[^>]+>/g, "")
        .trim();

      out.push({
        imageUrl: imageUrl,
        title: title,
        pageUrl: pageUrl.indexOf("http") === 0 ? pageUrl : "",
        width: parseInt(item.width, 10) || 0,
        height: parseInt(item.height, 10) || 0,
        downloadUrl: original.indexOf("http") === 0 && original !== imageUrl ? original : ""
      });
    }
    return out;
  },

  gallery: function (articleId, api) {
    var UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    var html = String(api.httpGet(
      "https://example.com/article/" + articleId,
      JSON.stringify({ "User-Agent": UA, "Referer": "https://example.com/" })
    ));
    var out = [];
    var seen = {};
    var re = /<img[^>]+(?:data-src|src)="([^"]+)"/g;
    var match;
    while ((match = re.exec(html)) !== null) {
      var pic = String(api.normalizeUrl(String(api.decodeHtml(match[1]))));
      if (pic.indexOf("http") === 0 && !seen[pic]) {
        seen[pic] = true;
        out.push(pic);
      }
    }
    return out;
  }
};
```

---

## 10. 完整示例：Bilibili 视频搜索插件的输出约定

返回带 `bvid` 的媒体对象即可搜索；播放地址与清晰度由插件的 `play(media, api)` 钩子解析，合集/分 P 由 `collection(media, api)` 钩子提供（`plugins/bilibili.js` 已实现）：

```js
{
  imageUrl: coverUrl,
  title: title,
  pageUrl: "https://www.bilibili.com/video/" + bvid,
  isVideo: true,
  bvid: bvid,
  durationSeconds: seconds,
  author: author
}
```

可从工作区根目录 `plugins/` 文件夹获取参考插件源码（app 不再内置插件，需要单独安装）：
- `baidu.js`
- `bing.js`
- `bing_cn.js`
- `bilibili.js`
- `bilibili_article.js`

---

## 11. 提交前检查清单

- [ ] 单文件、UTF-8、ES5 兼容，无 `require/import/fetch/window/document/async/Promise`；
- [ ] 顶层定义 `var plugin = { id, name, logo, order, search, gallery? }`；
- [ ] `logo` 为内嵌 SVG 代码字符串（推荐单行 `<svg ...>...</svg>`，无则接受默认图标）；图标在网络根页面视觉大小不合适时已设置 `logoScale`；已按类型设置 `defaultView`（图片 `"wall"` / 视频 `"list"`）；
- [ ] 所有 `api.*` 返回的字符串均用 `String(...)` 包装后再调用 JS 字符串方法；
- [ ] `keyword` 已 URL 编码，`page` 从 0 开始换算为数据源偏移；
- [ ] 返回数组只包含纯 JS 对象，字段名使用 camelCase，空字段可省略或给空值；
- [ ] 图片条目提供 `imageUrl`；视频条目 `isVideo: true` 且提供可解析的 `bvid`（配 `play`/`collection` 钩子）或 `videoUrl`；图文多图提供 `articleId` + `gallery`；
- [ ] 单条解析失败不会中断整页；整体失败给出明确中文错误；
- [ ] 已装入 app 并通过驱动菜单搜索验证结果及翻页，必要时验证查看/播放页和 `gallery`。
