var plugin = {
  id: "bing_cn",
  name: "必应中国版",
  logo: '<svg t="1797698890074" class="icon" viewBox="0 0 1024 1024" version="1.1" xmlns="http://www.w3.org/2000/svg" p-id="7105" xmlns:xlink="http://www.w3.org/1999/xlink" width="200" height="200"><path d="M340.5824 70.109867L102.536533 0.682667v851.217066L340.650667 643.345067V70.109867zM102.536533 851.7632l238.045867 171.6224 580.881067-340.923733V411.784533L102.536533 851.831467z" fill="#409EFF" p-id="7106"></path><path d="M409.463467 255.3856l113.732266 238.933333 138.8544 56.866134 259.413334-139.400534-506.0608-156.330666z" fill="#409EFF" p-id="7107"></path></svg>',
  order: 30,
  defaultView: "wall",
  search: function (keyword, page, api) {
    var UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    var PAGE_SIZE = 30;
    var host = "https://cn.bing.com";
    var mkt = "zh-CN";
    var cc = "CN";
    var language = "zh-CN,zh;q=0.9";

    function fetchPage() {
      var encoded = String(api.encode(keyword)).replace(/\+/g, "%20");
      var first = page * PAGE_SIZE;
      var url = host + "/images/async?q=" + encoded + "&first=" + first + "&count=" + PAGE_SIZE +
        "&mmasync=1&mkt=" + mkt + "&setlang=" + mkt + "&cc=" + cc;
      var headers = JSON.stringify({
        "User-Agent": UA,
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language": language,
        "Referer": host + "/images/search?q=" + encoded + "&mkt=" + mkt
      });
      var res = JSON.parse(String(api.request(url, headers, true)));
      if (res.status < 200 || res.status >= 300) throw new Error("HTTP " + res.status);
      var text = String(res.body || "");
      var out = [];
      var seen = {};
      var itemRegex = /\bm="(\{[^"]*\})"/g;
      var match;
      while ((match = itemRegex.exec(text)) !== null) {
        var raw = String(api.decodeHtml(match[1]));
        var obj;
        try { obj = JSON.parse(raw); } catch (e) { continue; }
        var murl = String(api.decodeHtml(obj.murl || "")).trim();
        var turl = String(api.decodeHtml(obj.turl || "")).trim();
        var imageUrl = murl.indexOf("http") === 0 ? murl : (turl.indexOf("http") === 0 ? turl : "");
        if (!imageUrl || seen[imageUrl]) continue;
        seen[imageUrl] = true;
        var purl = String(api.decodeHtml(obj.purl || "")).trim();
        var title = String(api.decodeHtml(obj.t || "")).replace(/<[^>]+>/g, "").trim();
        out.push({
          imageUrl: imageUrl,
          title: title,
          pageUrl: purl.indexOf("http") === 0 ? purl : "",
          downloadUrl: (murl.indexOf("http") === 0 && murl !== imageUrl) ? murl : ""
        });
      }
      return out;
    }

    return fetchPage();
  }
};
