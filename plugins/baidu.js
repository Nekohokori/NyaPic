var plugin = {
  id: "baidu",
  name: "百度",
  logo: '<svg id="_图层_1" data-name="图层_1" xmlns="http://www.w3.org/2000/svg" version="1.1" viewBox="0 0 172.6 55.4"> <path fill="#252cff" d="M96.2,55.4c-1.3-.2-2.6-.1-3.8-.5-5.3-1.7-10.5-1.3-15.8-.3-1.9.3-4,.4-5.9.2-6-.5-9.8-7.8-6.9-13.6.9-1.9,2.5-3.6,4.1-5,3.5-3,6.8-6.1,9.4-10,3.4-5,9.7-5.4,13.4-.7,3.9,5,8.1,9.6,12.9,13.7,3,2.6,3.3,7.1,1.4,11.4-1.6,3.8-4.9,4.7-8.8,4.8h0ZM79,36.3h-3.7c-3.1,0-6,3-6.2,6.1-.3,4.2,1.4,7.5,4.9,7.9,3,.4,6.1.1,9.1.1v-18.9h-4.1s0,4.8,0,4.8ZM93.7,36.8v10c-4.5.5-4.7.4-4.7-3.8v-6.2h-4.3v9.2c0,2.3,1.1,4.1,3.3,4.3,3.3.3,6.6.1,9.9.1v-13.5c-1.3-.1-2.6-.1-4.2-.1h0Z"/> <path fill="#e50613" d="M0,25.3c5.4,0,10.6,0,15.8,0,3.4,0,6.7,1.1,8,4.7,1.4,3.6.6,6.9-2.5,9.6,2.3,1.5,4,3.4,4.1,6.3,0,4-1.9,6.9-5.9,7.7-1.8.3-3.7.4-5.5.4-4.6.1-9.2,0-13.9,0-.1-9.7-.1-19.1-.1-28.8ZM6,48.7h9.8c1.9,0,3.1-1.2,3.3-3,0-1.6-1.2-3.2-3-3.2-3.3-.1-6.6,0-10.1,0v6.2h0ZM5.9,36.8c3.3,0,6.5.1,9.6,0,1.9-.1,3-1.4,3.1-3.2,0-1.5-.7-2.5-2.1-2.6-3.5,0-7,0-10.6,0,0,0,0,5.8,0,5.8ZM139.9,32.6v19c0,1.4-.9,2.3-2.3,2.4h-23.7v-21.3c2.6,0,5.2,0,7.8,0,1.8,0,2.7-.6,3-2.5h-11.5v-4h27.5v3.9h-8q-2.2,0-2.8,2.5h10ZM134.8,45.5h-16.1v4.9h12.1q4.7,0,4.2-4.6c0-.1-.1-.1-.2-.3h0ZM118.6,41.2h16.3v-4.3h-16.3v4.3ZM48.2,54c-5.5,0-10.7.1-15.9,0-3.1-.1-5.7-2.9-5.7-5.9s2.7-6.6,6.1-6.7c2.9,0,5.9,0,8.8-.1,0,0,.2-.1.4-.2.4-2.8-.6-4-3.4-4h-10.3v-4.3c4.6,0,9.2-.2,13.7,0,3.5.2,6.2,3.9,6.2,7.3,0,4.5,0,9,.1,13.8ZM42.1,45.4c-2.6,0-5-.2-7.4.1-.9.1-2.3.2-2.3,2.1s.9,1.8,1.6,1.9c2.7.2,5.4.1,8.1.1v-4.2h0ZM148.2,53.9h-4.3v-27.7h12.1c.1-.8.1-1.4.2-2h4.9c.1.5.3,1.2.4,1.9h10.7v3.6h-24.1c.1,8.1.1,16.1.1,24.2Z"/> <path fill="#e50613" d="M171.8,42.3c.5,1.5.1,2.5-1.3,3.2-2.2,1.2-4.3,2.5-6.5,3.8,0,.2,0,.4.1.6,1.2.2,2.4.4,3.7.5s2.6,0,4,0v3.1c-3.4-.1-6.9.7-10.3-1.1-.5-.3-1.5-.4-2-.1-3.2,1.9-6.6,1.9-10.3,1.6v-2.8c2-.2,3.9-.5,5.9-.8.4-.1.8-.5,1.4-.9-1.8-1-3.3-2.1-5-2.8-2-.9-2.5-2.2-1.9-4.3h22.2ZM163.7,45.5h-6.6c2.1,2.5,4.2,1.8,6.6,0Z"/> <path fill="#252cff" d="M97.5,24.9c0-1.2.3-2.5.5-3.7.5-2.4,1.8-4.1,4.3-4.6,2.5-.4,4.6.4,6.2,2.4,2.1,2.7,2.2,8.3.3,11.1-1.6,2.3-4,2.5-6.4,2.1-2.2-.3-3.9-1.4-4.4-3.8-.2-1.1-.5-1.7-.5-3.5ZM72,21c0,4.6-1.9,7.4-5.2,7.9-4,.6-7.3-2.4-7.2-7.2,0-2.2.8-4.6,1.9-6.6,1.4-2.7,4.5-3.2,7.1-1.4,2.4,1.8,3.7,4.3,3.4,7.3ZM100.4,8.9c-.4,2.8-1.4,5.5-3.8,7.3-3.2,2.4-7.3,1-8.5-2.8-1.3-4,.4-8.9,3.9-11.2,1.7-1.2,3.4-1.2,5.1,0,2.1,1.7,3.2,3.8,3.3,6.6ZM84.1,8.3c0,2.5-.5,4.8-2.2,6.7-2,2.3-5.1,2.4-7.2,0-3.1-3.3-3.1-10.1,0-13.4,2.2-2.3,5-2.3,7.1,0,1.7,1.8,2.3,4,2.3,6.5Z"/> <path fill="#e50613" d="M57.2,53.9h-5.8v-20.6h5.8v20.6ZM51.3,30.4v-5h5.8v5h-5.8Z"/> <path fill="#fff" d="M79,36.3v-4.8h4.1v18.9c-3,0-6.1.3-9.1-.1-3.4-.4-5.2-3.7-4.9-7.9.2-3.1,3.2-6,6.2-6.1,1.2,0,2.3,0,3.7,0ZM78.9,46.9v-6.7c-1.9.2-4-.7-5.2,1.3-.8,1.3-.9,2.9,0,4.3,1.3,1.8,3.2,1,5.1,1.1Z"/> <path fill="#e50613" d="M157,45.5h6.6"/> <path fill="#252cff" d="M78.9,46.9c-1.8,0-3.8.7-5.1-1.2-1-1.4-.9-2.9,0-4.3,1.2-1.9,3.3-1.1,5.2-1.3v6.8Z"/> <path fill="#e50613" d="M171.6,31.9c-.5,0-1.4,0-2,0v-1.6h-5.5v1.5h-.3c-2.3,0-4.7,0-6.9,0v-1.5h-5.5v1.5h-1.3c-.4,0-.7.4-.7.7v1.7c0,.4.3.7.7.7h.9c.4,0,.7.5.7.8v4.2c0,.4.3.7.8.7h14.5c1.5,0,2.3-1,2.4-2.5v-2.4c0-.4.3-.7.7-.8h1.8c.4,0,.7-.5.7-.8v-1.5c-.3-.4-.6-.8-1-.8ZM162.2,38h-5.4c-.4,0-.8-.3-.8-.7v-1.3c0-.4.3-.7.7-.7h7c.4,0,.7.3.7.7.4,1.9.1,2-2.2,2Z"/> </svg>',
  order: 10,
  logoScale: 3,
  defaultView: "wall",
  search: function (keyword, page, api) {
    var UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    var HOME = "https://image.baidu.com/";
    var PAGE_SIZE = 30;

    function headersJson(extra) {
      var h = {"User-Agent": UA, "Accept-Language": "zh-CN,zh;q=0.9"};
      for (var key in extra) h[key] = extra[key];
      return JSON.stringify(h);
    }

    function stringOf(obj, key) {
      if (!obj || !(key in obj) || obj[key] === null || obj[key] === undefined) return "";
      var value = String(obj[key]);
      return value === "null" ? "" : value;
    }

    function intOf(obj, key) {
      if (!obj || !(key in obj) || obj[key] === null || obj[key] === undefined) return 0;
      var value = parseInt(obj[key], 10);
      return isNaN(value) ? 0 : value;
    }

    function decodeJsonUrl(raw) {
      return String(raw || "")
        .replace(/\\\//g, "/")
        .replace(/\\u002F/g, "/")
        .replace(/\\u002f/g, "/")
        .replace(/\\u0026/g, "&")
        .trim();
    }

    function fetchCookie() {
      try {
        var res = JSON.parse(api.request(HOME, headersJson({}), true));
        var headers = res.headers || {};
        var cookies = [];
        var seen = {};
        for (var name in headers) {
          if (String(name).toLowerCase() !== "set-cookie") continue;
          var values = headers[name] || [];
          for (var i = 0; i < values.length; i++) {
            var pair = String(values[i]).split(";")[0].trim();
            if (pair.indexOf("=") >= 0 && !seen[pair]) {
              seen[pair] = true;
              cookies.push(pair);
            }
          }
        }
        return cookies.join("; ");
      } catch (e) {
        return "";
      }
    }

    function parseItems(text) {
      // 百度接口有时返回非法转义 \'（如 cat 结果里的 hill\'s pet），先修复再解析
      var root = JSON.parse(String(text).replace(/\\'/g, "'"));
      var data = root.data || [];
      var out = [];
      var seen = {};
      for (var i = 0; i < data.length; i++) {
        var obj = data[i];
        if (!obj || typeof obj !== "object") continue;
        var replace = obj.replaceUrl && obj.replaceUrl.length ? obj.replaceUrl[0] : null;
        var imageUrl = "";
        var candidates = [stringOf(obj, "middleURL"), stringOf(obj, "thumbURL"), stringOf(obj, "hoverURL"), replace ? stringOf(replace, "ObjURL") : ""];
        for (var c = 0; c < candidates.length; c++) {
          var decoded = decodeJsonUrl(candidates[c]);
          if (decoded.indexOf("http") === 0) { imageUrl = decoded; break; }
        }
        if (!imageUrl || seen[imageUrl]) continue;
        seen[imageUrl] = true;

        var pageUrl = "";
        var pages = [stringOf(obj, "fromURL"), replace ? stringOf(replace, "FromURL") : "", stringOf(obj, "fromURLHost")];
        for (var p = 0; p < pages.length; p++) {
          var pUrl = decodeJsonUrl(pages[p]);
          if (pUrl.indexOf("http") === 0) { pageUrl = pUrl; break; }
        }

        var title = "";
        var titles = [stringOf(obj, "fromPageTitle"), stringOf(obj, "fromPageTitleEnc")];
        for (var t = 0; t < titles.length; t++) {
          var decodedTitle = String(api.decodeHtml(titles[t])).replace(/<[^>]+>/g, "").trim();
          if (decodedTitle) { title = decodedTitle; break; }
        }

        var width = intOf(obj, "width") || (replace ? intOf(replace, "Width") : 0);
        var height = intOf(obj, "height") || (replace ? intOf(replace, "Height") : 0);

        var downloadUrl = "";
        var downloads = [stringOf(obj, "objURL"), replace ? stringOf(replace, "ObjURL") : "", stringOf(obj, "hoverURL")];
        for (var d = 0; d < downloads.length; d++) {
          var dUrl = decodeJsonUrl(downloads[d]);
          if (dUrl.indexOf("http") === 0 && dUrl !== imageUrl) { downloadUrl = dUrl; break; }
        }

        out.push({
          imageUrl: imageUrl,
          title: title,
          pageUrl: pageUrl,
          width: width,
          height: height,
          downloadUrl: downloadUrl
        });
      }
      return out;
    }

    function fetchPage(cookie) {
      var encoded = String(api.encode(keyword));
      var url = "https://image.baidu.com/search/acjson?tn=resultjson_com&ipn=rj&ct=201326592" +
        "&is=&fp=result&word=" + encoded + "&queryWord=" + encoded + "&cl=2&lm=-1&ie=utf-8&oe=utf-8" +
        "&st=-1&z=&ic=&hd=&latest=&copyright=&s=&se=&tab=&width=&height=&face=&istype=" +
        "&qc=&nc=1&expermode=&nojc=&isAsync=&pn=" + (page * PAGE_SIZE) + "&rn=" + PAGE_SIZE + "&gsm=1e";
      var res = JSON.parse(api.request(url, headersJson({
        "Accept": "application/json, text/plain, */*",
        "Referer": HOME,
        "Cookie": cookie
      }), true));
      if (res.status < 200 || res.status >= 300) throw new Error("HTTP " + res.status);
      var text = res.body || "";
      if (text.indexOf("Forbid spider access") >= 0) throw new Error("百度接口拒绝访问");

      var parsed = [];
      try { parsed = parseItems(text); } catch (e) { parsed = []; }
      if (parsed.length) return parsed;

      var fallback = [];
      var seen = {};
      var regex = /"(middleURL|thumbURL)"\s*:\s*"([^"]+)"/g;
      var match;
      while ((match = regex.exec(text)) !== null) {
        var urlValue = decodeJsonUrl(match[2]);
        if (urlValue.indexOf("http") === 0 && !seen[urlValue]) {
          seen[urlValue] = true;
          fallback.push({imageUrl: urlValue});
        }
      }
      return fallback;
    }

    var cookie = fetchCookie();
    try {
      return fetchPage(cookie);
    } catch (first) {
      cookie = fetchCookie();
      return fetchPage(cookie);
    }
  }
};
