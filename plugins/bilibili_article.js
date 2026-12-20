var plugin = {
  id: "bilibili_article",
  name: "Bilibili图文",
  logo: '<svg id="_图层_1" data-name="图层_1" xmlns="http://www.w3.org/2000/svg" version="1.1" viewBox="0 0 159.4 71"> <path fill="#ff6b86" d="M44.2,36.9s7.9-1.6,9.1-.6l3.9,28.8-6.5.8s-6.5-29-6.5-29ZM47.3,21.1h4.5l1.3,11.2h-4.2l-1.6-11.2ZM42.1,22.2l4.2-.4,1.3,10.9-3.7.6s-1.8-11.2-1.8-11.2ZM53.1,8.6s9.2-1,9.6,0l4.5,54.4h-7.1l-7-54.4ZM69.3,37.2h8.9v29.3h-6.5l-2.4-29.3ZM73.8,22.3h4.5v11h-4.5s0-11,0-11ZM68.4,22.3h3.9v11h-3.9v-11ZM14.7,44.5L12.3,0C10.9,1.3,0,4.9,0,4.9c3.7,12.8,8.8,66.1,8.8,66.1,25.5.8,36.1-10.4,36.8-12.9.4-1.5.4-3.2,0-4.7-6.1-10.2-30.8-8.7-30.8-8.7h0ZM22.5,63.8l-1.6-12.7,11.8,5-10.2,7.7ZM126.7,53.3c-6.2-10.2-30.8-8.7-30.8-8.7L93.5,0c-1.4,1.3-12.3,4.9-12.3,4.9,3.7,12.8,8.7,66.1,8.7,66.1,25.5.8,36.1-10.4,36.8-12.9.4-1.6.4-3.2,0-4.7h0ZM103.6,63.8l-1.6-12.7,11.8,5-10.2,7.7ZM125.4,36.9s7.9-1.6,9.1-.6l3.9,28.8-6.5.8-6.5-29h0ZM128.5,21.1h4.5l1.3,11.2h-4.2l-1.6-11.2ZM123.3,22.2l4.2-.4,1.3,10.9-3.7.6-1.8-11.2h0ZM134.3,8.6s9.2-1,9.6,0l4.5,54.4h-7.1l-7-54.4h0ZM150.5,37.2h8.9v29.3h-6.5l-2.4-29.3h0ZM154.9,22.3h4.5v11h-4.5v-11ZM149.5,22.3h3.9v11h-3.9v-11Z"/> </svg>',
  order: 50,
  logoScale: 2,
  defaultView: "wall",
  search: function (keyword, page, api) {
    var UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    var PAGE_SIZE = 30;
    var encoded = String(api.encode(keyword)).replace(/\+/g, "%20");
    var url = "https://api.bilibili.com/x/web-interface/wbi/search/type?search_type=article" +
      "&keyword=" + encoded + "&page=" + (page + 1) + "&page_size=" + PAGE_SIZE;
    var headers = JSON.stringify({
      "User-Agent": UA,
      "Accept": "application/json, text/plain, */*",
      "Accept-Language": "zh-CN,zh;q=0.9",
      "Referer": "https://search.bilibili.com/"
    });
    var text = String(api.httpGet(url, headers));
    var root = JSON.parse(text);
    if (root.code !== 0) throw new Error(root.message || "搜索失败");
    var result = (root.data && root.data.result) ? root.data.result : [];
    var out = [];
    var seen = {};
    for (var i = 0; i < result.length; i++) {
      var obj = result[i];
      if (!obj || obj.type !== "article") continue;
      var id = String(obj.id || "").trim();
      var images = [];
      var seenImages = {};
      var rawImages = obj.image_urls || [];
      for (var j = 0; j < rawImages.length; j++) {
        var imageUrl = String(api.normalizeUrl(String(rawImages[j] || "")));
        if (imageUrl.indexOf("http") === 0 && !seenImages[imageUrl]) {
          seenImages[imageUrl] = true;
          images.push(imageUrl);
        }
      }
      if (!images.length) continue;
      var key = id || images[0];
      if (seen[key]) continue;
      seen[key] = true;
      var title = String(api.decodeHtml(String(obj.title || ""))).replace(/<[^>]+>/g, "").trim();
      var author = String(api.decodeHtml(String(obj.author || ""))).replace(/<[^>]+>/g, "").trim();
      out.push({
        imageUrl: images[0],
        title: title,
        pageUrl: id ? ("https://www.bilibili.com/read/cv" + id) : "",
        author: author,
        imageUrls: images,
        articleId: id
      });
    }
    return out;
  },

  gallery: function (articleId, api) {
    var UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    var MOBILE_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
    var DELTA_IMAGE_KEYS = ["native-image", "image", "picture", "img"];
    var opusIdRegex = /\/opus\/(\d+)/;

    function sleep(ms) {
      if (ms > 0) api.sleep(ms);
    }

    function hdrs(ua, extra) {
      var headers = {"User-Agent": ua, "Accept-Language": "zh-CN,zh;q=0.9"};
      for (var key in extra) headers[key] = extra[key];
      return JSON.stringify(headers);
    }

    function decodeEscaped(raw) {
      return String(raw || "").replace(/\\u002F/g, "/").replace(/\\u002f/g, "/").replace(/\\\//g, "/");
    }

    function decodeHtml(raw) {
      return String(api.decodeHtml(String(raw || "")));
    }

    function addImageUrl(raw, images, seen) {
      var url = String(api.normalizeUrl(decodeHtml(decodeEscaped(raw))));
      if (url.indexOf("http") === 0 && url.indexOf("data:") !== 0 && !seen[url]) {
        seen[url] = true;
        images.push(url);
      }
    }

    function headerLocation(res) {
      var headers = res.headers || {};
      for (var name in headers) {
        if (String(name).toLowerCase() === "location") {
          var values = headers[name] || [];
          if (values.length) return String(values[0] || "");
        }
      }
      return "";
    }

    function parseJsonLoose(text) {
      try { return JSON.parse(text); } catch (e) { }
      try {
        var fixed = text
          .replace(/:\s*undefined/g, ":null")
          .replace(/,\s*undefined/g, ",null")
          .replace(/\[\s*undefined/g, "[null");
        return JSON.parse(fixed);
      } catch (e2) {
        return null;
      }
    }

    function extractBalancedJson(text, startIndex) {
      var start = text.indexOf("{", startIndex);
      if (start < 0) return null;
      var depth = 0;
      var inString = false;
      var escaped = false;
      for (var i = start; i < text.length; i++) {
        var c = text.charAt(i);
        if (inString) {
          if (escaped) escaped = false;
          else if (c === "\\") escaped = true;
          else if (c === '"') inString = false;
        } else {
          if (c === '"') inString = true;
          else if (c === "{") depth++;
          else if (c === "}") {
            depth--;
            if (depth === 0) return text.substring(start, i + 1);
          }
        }
      }
      return null;
    }

    function collectPics(node, images, seen) {
      if (!node || typeof node !== "object") return;
      if (Object.prototype.toString.call(node) === "[object Array]") {
        for (var i = 0; i < node.length; i++) collectPics(node[i], images, seen);
        return;
      }
      if (node.pics && Object.prototype.toString.call(node.pics) === "[object Array]") {
        for (var p = 0; p < node.pics.length; p++) {
          var pic = node.pics[p];
          if (pic && typeof pic === "object") {
            addImageUrl(pic.url || pic.src || "", images, seen);
          } else if (typeof pic === "string") {
            addImageUrl(pic, images, seen);
          }
        }
      }
      for (var key in node) {
        if (key === "pics") continue;
        collectPics(node[key], images, seen);
      }
    }

    function parseStateImages(html) {
      var images = [];
      var seen = {};
      var marker = "__INITIAL_STATE__=";
      var markerIndex = html.indexOf(marker);
      if (markerIndex >= 0) {
        var json = extractBalancedJson(html, markerIndex + marker.length);
        if (json) {
          var state = parseJsonLoose(json);
          if (state) collectPics(state, images, seen);
        }
      }
      if (!images.length) {
        var regex = /"url"\s*:\s*"(https:[^"]+?)"/g;
        var match;
        while ((match = regex.exec(html)) !== null) {
          var raw = decodeEscaped(match[1]);
          if (raw.indexOf("/bfs/new_dyn/") >= 0 || raw.indexOf("/bfs/article/") >= 0) {
            addImageUrl(raw, images, seen);
          }
        }
      }
      return images;
    }

    function resolveOpusId() {
      var userAgents = ["Mozilla/5.0", UA];
      var delays = [0, 300, 700, 1200];
      for (var i = 0; i < delays.length; i++) {
        sleep(delays[i]);
        var location = "";
        try {
          var res = JSON.parse(String(api.request("https://www.bilibili.com/read/cv" + articleId + "/",
            hdrs(userAgents[i % userAgents.length], {"Accept": "text/html,application/xhtml+xml,*/*;q=0.8"}), false)));
          location = res.location || headerLocation(res);
        } catch (e) {
          location = "";
        }
        var match = opusIdRegex.exec(location || "");
        if (match && match[1]) return match[1];
      }
      return null;
    }

    function fetchGalleryViaOpusPage() {
      var opusId = resolveOpusId();
      if (!opusId) throw new Error("无法解析图文页面地址");
      var delays = [0, 400, 800];
      var sawState = false;
      var lastError = null;
      for (var i = 0; i < delays.length; i++) {
        sleep(delays[i]);
        try {
          var html = String(api.httpGet("https://m.bilibili.com/opus/" + opusId,
            hdrs(MOBILE_UA, {"Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"})));
          var images = parseStateImages(html);
          if (images.length) return images;
          if (html.indexOf("__INITIAL_STATE__=") >= 0) sawState = true;
          lastError = new Error("图文页面中没有图片");
        } catch (e) {
          lastError = e;
        }
      }
      if (sawState) return [];
      throw lastError || new Error("无法解析图文页面");
    }

    function getCookie() {
      try {
        var text = String(api.httpGet("https://api.bilibili.com/x/frontend/finger/spi",
          hdrs(UA, {"Referer": "https://www.bilibili.com/", "Accept": "application/json, text/plain, */*"})));
        var data = JSON.parse(text).data || {};
        if (data.b_3) {
          return "buvid3=" + data.b_3 + (data.b_4 ? ("; buvid4=" + data.b_4) : "");
        }
      } catch (e) { }
      try {
        var res = JSON.parse(String(api.request("https://www.bilibili.com/",
          hdrs(UA, {"Accept": "text/html,application/xhtml+xml,*/*;q=0.8"}), true)));
        var headers = res.headers || {};
        var pairs = [];
        var seen = {};
        for (var name in headers) {
          if (String(name).toLowerCase() !== "set-cookie") continue;
          var values = headers[name] || [];
          for (var i = 0; i < values.length; i++) {
            var pair = String(values[i]).split(";")[0].trim();
            var eq = pair.indexOf("=");
            if (eq <= 0) continue;
            var key = pair.substring(0, eq);
            if ((key === "buvid3" || key === "buvid4" || key === "b_nut") && !seen[key]) {
              seen[key] = true;
              pairs.push(pair);
            }
          }
        }
        return pairs.join("; ");
      } catch (e) {
        return "";
      }
    }

    function fetchArticle(withCookie, withJsonp) {
      var cookie = withCookie ? getCookie() : "";
      var query = withJsonp ? ("id=" + articleId + "&jsonp=jsonp") : ("id=" + articleId);
      var res = JSON.parse(String(api.request("https://api.bilibili.com/x/article/view?" + query,
        hdrs(UA, {
          "Referer": "https://www.bilibili.com/read/cv" + articleId + "/",
          "Origin": "https://www.bilibili.com",
          "Accept": "application/json, text/plain, */*",
          "Cookie": cookie
        }), true)));
      if (res.status === 412) {
        var risk = new Error("请求过于频繁，请稍后重试");
        risk.risk = true;
        throw risk;
      }
      if (res.status < 200 || res.status >= 300) throw new Error("HTTP " + res.status);
      var root = JSON.parse(res.body || "{}");
      var code = root.code;
      if (code === -412) {
        var risk2 = new Error("请求过于频繁，请稍后重试");
        risk2.risk = true;
        throw risk2;
      }
      if (code === -352) throw new Error(root.message || "风控校验失败");
      if (code !== 0) throw new Error(root.message || "加载图文失败");
      if (!root.data) throw new Error("无法解析图文内容");
      return root.data;
    }

    function collectDeltaImageNodes(node, images, seen) {
      if (node === null || node === undefined) return;
      if (typeof node === "string") {
        addImageUrl(node, images, seen);
        return;
      }
      if (typeof node === "object") {
        if (Object.prototype.toString.call(node) === "[object Array]") {
          for (var i = 0; i < node.length; i++) collectDeltaImageNodes(node[i], images, seen);
          return;
        }
        if (typeof node.url === "string" && node.url) addImageUrl(node.url, images, seen);
        for (var key in node) {
          if (key === "url") continue;
          collectDeltaImageNodes(node[key], images, seen);
        }
      }
    }

    function parseHtmlImages(html, images, seen) {
      if (!html || html.toLowerCase().indexOf("<img") < 0) return;
      var imgRegex = /<img[^>]*>/gi;
      var lazyRegex = /data-src\s*=\s*["']([^"']+)["']/i;
      var srcRegex = /src\s*=\s*["']([^"']+)["']/i;
      var match;
      while ((match = imgRegex.exec(html)) !== null) {
        var tag = match[0];
        if (tag.toLowerCase().indexOf("cut-off") >= 0) continue;
        var lazy = lazyRegex.exec(tag);
        var src = lazy ? lazy[1] : null;
        if (!src) {
          var plain = srcRegex.exec(tag);
          if (plain) src = plain[1];
        }
        if (src) addImageUrl(src, images, seen);
      }
    }

    function parseDeltaImages(raw, images, seen) {
      var trimmed = String(raw || "").trim();
      if (trimmed.charAt(0) !== "{") return;
      var delta = parseJsonLoose(trimmed);
      if (!delta || !delta.ops) return;
      for (var i = 0; i < delta.ops.length; i++) {
        var op = delta.ops[i];
        if (!op || !op.insert || typeof op.insert !== "object") continue;
        for (var k = 0; k < DELTA_IMAGE_KEYS.length; k++) {
          var key = DELTA_IMAGE_KEYS[k];
          if (key in op.insert) collectDeltaImageNodes(op.insert[key], images, seen);
        }
      }
    }

    function parseArticleImages(data) {
      var images = [];
      var seen = {};
      var content = String(data.content || "");
      var opus = data.opus || {};
      var opusHtml = String(opus.h5_content || "");
      var opusContent = String(opus.content || "");

      parseHtmlImages(content, images, seen);
      parseHtmlImages(opusHtml, images, seen);
      parseDeltaImages(content, images, seen);
      parseDeltaImages(opusHtml, images, seen);
      parseDeltaImages(opusContent, images, seen);

      if (opus.pics && Object.prototype.toString.call(opus.pics) === "[object Array]") {
        for (var i = 0; i < opus.pics.length; i++) {
          var pic = opus.pics[i];
          if (pic && typeof pic === "object") addImageUrl(pic.url || pic.src || "", images, seen);
        }
      }

      if (!images.length) {
        var lists = [data.origin_image_urls, data.image_urls];
        for (var l = 0; l < lists.length; l++) {
          if (!lists[l]) continue;
          for (var j = 0; j < lists[l].length; j++) addImageUrl(lists[l][j], images, seen);
        }
      }
      return images;
    }

    var lastError = null;

    try {
      var viaPage = fetchGalleryViaOpusPage();
      if (viaPage.length) return viaPage;
    } catch (e) {
      lastError = e;
    }

    var delays = [0, 400, 900];
    for (var attempt = 0; attempt < delays.length; attempt++) {
      sleep(delays[attempt]);
      try {
        var data = fetchArticle(attempt !== 1, attempt % 2 === 0);
        var images = parseArticleImages(data);
        if (images.length) return images;
        lastError = new Error("图文内容中没有图片");
      } catch (e) {
        lastError = e;
        if (e.risk) break;
      }
    }

    try {
      var html = String(api.httpGet("https://www.bilibili.com/read/cv" + articleId + "/",
        hdrs(MOBILE_UA, {"Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"})));
      var pageImages = parseStateImages(html);
      if (pageImages.length) return pageImages;
    } catch (e) {
      if (!lastError) lastError = e;
    }
    throw lastError || new Error("无法解析图文图片");
  }
};
