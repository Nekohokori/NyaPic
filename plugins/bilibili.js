var plugin = {
  id: "bilibili",
  name: "Bilibili",
  logo: '<svg id="_图层_1" data-name="图层_1" xmlns="http://www.w3.org/2000/svg" version="1.1" viewBox="0 0 159.4 71"> <path fill="#ff6b86" d="M44.2,36.9s7.9-1.6,9.1-.6l3.9,28.8-6.5.8s-6.5-29-6.5-29ZM47.3,21.1h4.5l1.3,11.2h-4.2l-1.6-11.2ZM42.1,22.2l4.2-.4,1.3,10.9-3.7.6s-1.8-11.2-1.8-11.2ZM53.1,8.6s9.2-1,9.6,0l4.5,54.4h-7.1l-7-54.4ZM69.3,37.2h8.9v29.3h-6.5l-2.4-29.3ZM73.8,22.3h4.5v11h-4.5s0-11,0-11ZM68.4,22.3h3.9v11h-3.9v-11ZM14.7,44.5L12.3,0C10.9,1.3,0,4.9,0,4.9c3.7,12.8,8.8,66.1,8.8,66.1,25.5.8,36.1-10.4,36.8-12.9.4-1.5.4-3.2,0-4.7-6.1-10.2-30.8-8.7-30.8-8.7h0ZM22.5,63.8l-1.6-12.7,11.8,5-10.2,7.7ZM126.7,53.3c-6.2-10.2-30.8-8.7-30.8-8.7L93.5,0c-1.4,1.3-12.3,4.9-12.3,4.9,3.7,12.8,8.7,66.1,8.7,66.1,25.5.8,36.1-10.4,36.8-12.9.4-1.6.4-3.2,0-4.7h0ZM103.6,63.8l-1.6-12.7,11.8,5-10.2,7.7ZM125.4,36.9s7.9-1.6,9.1-.6l3.9,28.8-6.5.8-6.5-29h0ZM128.5,21.1h4.5l1.3,11.2h-4.2l-1.6-11.2ZM123.3,22.2l4.2-.4,1.3,10.9-3.7.6-1.8-11.2h0ZM134.3,8.6s9.2-1,9.6,0l4.5,54.4h-7.1l-7-54.4h0ZM150.5,37.2h8.9v29.3h-6.5l-2.4-29.3h0ZM154.9,22.3h4.5v11h-4.5v-11ZM149.5,22.3h3.9v11h-3.9v-11Z"/> </svg>',
  order: 40,
  logoScale: 2,
  defaultView: "list",
  search: function (keyword, page, api) {
    var UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    var PAGE_SIZE = 30;

    function parseDuration(raw) {
      var text = String(raw || "").trim();
      if (!text) return 0;
      var parts = text.split(":");
      var total = 0;
      for (var i = 0; i < parts.length; i++) {
        var value = parseInt(parts[i], 10);
        if (isNaN(value)) return 0;
        total = total * 60 + value;
      }
      return total;
    }

    function fetchPage() {
      var encoded = String(api.encode(keyword)).replace(/\+/g, "%20");
      var url = "https://api.bilibili.com/x/web-interface/search/type?search_type=video" +
        "&keyword=" + encoded + "&page=" + (page + 1) + "&page_size=" + PAGE_SIZE;
      var headers = JSON.stringify({
        "User-Agent": UA,
        "Accept": "application/json, text/plain, */*",
        "Accept-Language": "zh-CN,zh;q=0.9",
        "Referer": "https://search.bilibili.com/"
      });
      var text = String(api.httpGet(url, headers));
      var root = JSON.parse(text);
      if (root.code !== 0) {
        var message = root.message || "搜索失败";
        if (root.code === -412) message += " (HTTP 412)";
        throw new Error(message);
      }
      var result = (root.data && root.data.result) ? root.data.result : [];
      var out = [];
      var seen = {};
      for (var i = 0; i < result.length; i++) {
        var obj = result[i];
        if (!obj) continue;
        var bvid = String(obj.bvid || "").trim();
        var cover = String(api.normalizeUrl(String(obj.pic || "")));
        if (!bvid && !cover) continue;
        var key = bvid || cover;
        if (seen[key]) continue;
        seen[key] = true;
        var title = String(api.decodeHtml(String(obj.title || ""))).replace(/<[^>]+>/g, "").trim();
        var pageUrl = String(api.normalizeUrl(String(obj.arcurl || "")));
        if (!pageUrl && bvid) pageUrl = "https://www.bilibili.com/video/" + bvid;
        var author = String(api.decodeHtml(String(obj.author || ""))).replace(/<[^>]+>/g, "").trim();
        out.push({
          imageUrl: cover,
          title: title,
          pageUrl: pageUrl.indexOf("http") === 0 ? pageUrl : "",
          isVideo: true,
          bvid: bvid,
          durationSeconds: parseDuration(obj.duration),
          author: author
        });
      }
      return out;
    }

    // 遇到 412 风控时自动重试，最多重试 3 次（共 4 次请求）
    var retryDelays = [0, 600, 1200, 2000];
    var lastError = null;
    for (var attempt = 0; attempt < retryDelays.length; attempt++) {
      if (retryDelays[attempt] > 0) api.sleep(retryDelays[attempt]);
      try {
        return fetchPage();
      } catch (err) {
        lastError = err;
        var errorText = String((err && err.message) ? err.message : err) + " " + String(err || "");
        if (errorText.indexOf("412") < 0 || attempt >= retryDelays.length - 1) throw err;
      }
    }
    throw lastError || new Error("搜索失败");
  },

  play: function (media, api) {
    var bvid = String((media && media.bvid) || "").trim();
    var direct = String((media && media.videoUrl) || "").trim();
    if (!bvid) {
      if (direct.indexOf("http") === 0) {
        return {
          url: direct,
          width: parseInt(media.width, 10) || 0,
          height: parseInt(media.height, 10) || 0,
          durationSeconds: parseInt(media.durationSeconds, 10) || 0
        };
      }
      throw new Error("无法解析视频信息");
    }
    var cidHint = media && media.videoCid ? parseInt(media.videoCid, 10) : 0;
    if (isNaN(cidHint) || cidHint < 0) cidHint = 0;
    var UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    var headers = JSON.stringify({
      "User-Agent": UA,
      "Referer": "https://www.bilibili.com/",
      "Accept": "application/json, text/plain, */*",
      "Accept-Language": "zh-CN,zh;q=0.9"
    });
    var delays = [0, 400, 900];
    var lastError = null;

    for (var attempt = 0; attempt < delays.length; attempt++) {
      if (delays[attempt] > 0) api.sleep(delays[attempt]);
      try {
        var encodedBvid = String(api.encode(bvid)).replace(/\+/g, "%20");
        var viewUrl = "https://api.bilibili.com/x/web-interface/view?bvid=" + encodedBvid;
        var view = JSON.parse(String(api.httpGet(viewUrl, headers)));
        if (view.code !== 0) throw new Error(view.message || "无法解析视频信息");
        var data = view.data || {};
        var dataCid = parseInt(data.cid, 10) || 0;
        var cid = cidHint > 0 ? cidHint : dataCid;
        if (isNaN(cid) || cid <= 0) throw new Error("无法解析视频信息");

        var dimension = data.dimension || {};
        var width = parseInt(dimension.width, 10) || parseInt(media.width, 10) || 0;
        var height = parseInt(dimension.height, 10) || parseInt(media.height, 10) || 0;
        var mediaDuration = media && media.durationSeconds ? parseInt(media.durationSeconds, 10) : 0;
        var duration = parseInt(data.duration, 10) || 0;
        if (cidHint > 0 && mediaDuration > 0) duration = mediaDuration;
        if (isNaN(duration) || duration <= 0) duration = (mediaDuration > 0 ? mediaDuration : 0);

        var playUrl = "https://api.bilibili.com/x/player/playurl?bvid=" + encodedBvid +
          "&cid=" + cid + "&qn=16&fnval=1&platform=html5&high_quality=1";
        var play = JSON.parse(String(api.httpGet(playUrl, headers)));
        if (play.code !== 0) throw new Error(play.message || "视频加载失败");
        var durl = play.data && play.data.durl ? play.data.durl : [];
        var url = durl.length && durl[0] ? String(durl[0].url || "").trim() : "";
        if (!url || url.indexOf("http") !== 0) throw new Error("视频加载失败");
        return {
          url: url,
          width: width,
          height: height,
          durationSeconds: duration
        };
      } catch (err) {
        lastError = err;
      }
    }
    throw new Error(lastError && lastError.message ? lastError.message : "视频加载失败");
  },

  collection: function (media, api) {
    var bvid = String((media && media.bvid) || "").trim();
    if (!bvid) return null;
    var UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    var headers = JSON.stringify({
      "User-Agent": UA,
      "Accept": "application/json, text/plain, */*",
      "Accept-Language": "zh-CN,zh;q=0.9",
      "Referer": "https://www.bilibili.com/video/" + bvid
    });
    var delays = [0, 400, 900];

    for (var attempt = 0; attempt < delays.length; attempt++) {
      if (delays[attempt] > 0) api.sleep(delays[attempt]);
      try {
        var url = "https://api.bilibili.com/x/web-interface/view?bvid=" +
          String(api.encode(bvid)).replace(/\+/g, "%20");
        var text = String(api.httpGet(url, headers));
        var root = JSON.parse(text);
        if (root.code !== 0) throw new Error(root.message || "无法解析选集");
        var data = root.data || {};

        var currentCid = parseInt(data.cid, 10) || 0;
        var mediaCid = media && media.videoCid ? parseInt(media.videoCid, 10) : 0;
        if (mediaCid > 0) currentCid = mediaCid;

        var season = data.ugc_season;
        if (season && season.sections && season.sections.length) {
          var episodes = [];
          for (var s = 0; s < season.sections.length; s++) {
            var section = season.sections[s];
            if (!section || !section.episodes) continue;
            for (var i = 0; i < section.episodes.length; i++) {
              var ep = section.episodes[i];
              if (!ep) continue;
              var epBvid = String(ep.bvid || "").trim();
              if (!epBvid) continue;
              var arc = ep.arc || {};
              var page = ep.page || {};
              var cid = parseInt(ep.cid, 10);
              if (isNaN(cid) || cid <= 0) cid = parseInt(page.cid, 10);
              if (isNaN(cid) || cid <= 0) continue;
              var pageNumber = parseInt(page.page, 10);
              if (isNaN(pageNumber) || pageNumber <= 0) pageNumber = 1;
              var epTitle = String(ep.title || "").trim() ||
                String(arc.title || "").trim() || "视频";
              var epDuration = parseInt(arc.duration, 10);
              if (isNaN(epDuration) || epDuration <= 0) epDuration = parseInt(page.duration, 10);
              if (isNaN(epDuration) || epDuration <= 0) epDuration = 0;
              episodes.push({
                title: epTitle,
                bvid: epBvid,
                cid: cid,
                pageUrl: "https://www.bilibili.com/video/" + epBvid +
                  (pageNumber > 1 ? ("?p=" + pageNumber) : ""),
                durationSeconds: epDuration
              });
            }
          }
          if (episodes.length > 1) {
            var active = -1;
            for (var k = 0; k < episodes.length; k++) {
              if (episodes[k].bvid === bvid && episodes[k].cid === currentCid) {
                active = k;
                break;
              }
            }
            if (active < 0) {
              for (var k2 = 0; k2 < episodes.length; k2++) {
                if (episodes[k2].bvid === bvid) {
                  active = k2;
                  break;
                }
              }
            }
            if (active < 0) active = 0;
            return {
              title: String(season.title || "").trim() || "集合",
              activeIndex: active,
              episodes: episodes
            };
          }
        }

        var pages = data.pages;
        if (pages && pages.length > 1) {
          var pageEpisodes = [];
          for (var p = 0; p < pages.length; p++) {
            var pg = pages[p];
            if (!pg) continue;
            var pCid = parseInt(pg.cid, 10);
            if (isNaN(pCid) || pCid <= 0) continue;
            var pNumber = parseInt(pg.page, 10);
            if (isNaN(pNumber) || pNumber <= 0) pNumber = p + 1;
            var pTitle = String(pg.part || "").trim() || ("P" + pNumber);
            var pDuration = parseInt(pg.duration, 10);
            if (isNaN(pDuration) || pDuration <= 0) pDuration = 0;
            pageEpisodes.push({
              title: pTitle,
              bvid: bvid,
              cid: pCid,
              pageUrl: "https://www.bilibili.com/video/" + bvid +
                (pNumber > 1 ? ("?p=" + pNumber) : ""),
              durationSeconds: pDuration
            });
          }
          if (pageEpisodes.length > 1) {
            var pActive = 0;
            for (var q = 0; q < pageEpisodes.length; q++) {
              if (pageEpisodes[q].cid === currentCid) {
                pActive = q;
                break;
              }
            }
            return {
              title: "分P",
              activeIndex: pActive,
              episodes: pageEpisodes
            };
          }
        }
        return null;
      } catch (err) {
        // 重试
      }
    }
    return null;
  }
};
