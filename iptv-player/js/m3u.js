/* Incremental M3U / M3U8 playlist parser. */
(function () {
  'use strict';
  var U = IP.util, M = IP.m3u = {};
  var VOD = /\.(mp4|mkv|avi|mov|m4v|wmv|flv|mpg|mpeg)(\?|$)/i;
  var EP = /^(.*?)[\s._-]*S(\d{1,2})[\s._-]*E(\d{1,3})\b[\s._-]*(.*)$/i;

  M.parser = function () {
    var rest = '', cur = null, group = '', ua = '', seen = {};
    var out = { channels: [], movies: [], series: [], epgUrls: [], playlist: false }, shows = {};

    function id(s) {
      var h = U.hash(s), n = seen[h] = (seen[h] || 0) + 1;
      return n > 1 ? h + '_' + n : h;
    }
    function attrs(s) {
      var o = {}, re = /([\w-]+)=(?:"([^"]*)"|([^\s",]+))/g, m;
      while ((m = re.exec(s))) o[m[1].toLowerCase()] = m[2] !== undefined ? m[2] : m[3];
      return o;
    }
    function info(line) {
      var q = false, cut = -1;
      for (var i = 8; i < line.length; i++) {
        var c = line.charAt(i);
        if (c === '"') q = !q;
        else if (c === ',' && !q) { cut = i; break; }
      }
      var a = attrs(cut < 0 ? line.slice(8) : line.slice(8, cut));
      cur = { name: (cut < 0 ? a['tvg-name'] || '' : line.slice(cut + 1)).trim() || a['tvg-name'] || 'Unnamed', a: a };
    }
    function entry(url) {
      var c = cur || { name: url.split('/').pop(), a: {} }, a = c.a, agent = ua;
      var bar = url.indexOf('|');
      if (bar > 0) {
        var m = /user-agent=([^&]+)/i.exec(url.slice(bar));
        if (m) try { agent = decodeURIComponent(m[1]); } catch (e) { agent = m[1]; }
        url = url.slice(0, bar);
      }
      var grp = a['group-title'] || group || 'Other', logo = a['tvg-logo'] || '';
      cur = null; ua = '';
      if (/\/(movie|series)\//.test(url) || VOD.test(url)) {
        var e = EP.exec(c.name);
        if (e || /\/series\//.test(url)) {
          var show = (e && e[1].trim()) || grp, k = grp + '|' + show, s = shows[k];
          if (!s) { s = shows[k] = { id: id('s|' + k), name: show, cat: grp, poster: logo, episodes: [] }; out.series.push(s); }
          s.episodes.push({
            id: id(c.name), title: (e && e[4]) || c.name, season: e ? +e[2] : 1,
            num: e ? +e[3] : s.episodes.length + 1, url: url, ua: agent
          });
        } else {
          out.movies.push({ id: id('m|' + c.name), name: c.name, cat: grp, poster: logo, url: url, ua: agent });
        }
        return;
      }
      out.channels.push({
        id: id((a['tvg-id'] || '') + '|' + c.name + '|' + grp), name: c.name, cat: grp, logo: logo,
        num: parseInt(a['tvg-chno'], 10) || out.channels.length + 1,
        epgId: (a['tvg-id'] || '').toLowerCase(), epgName: a['tvg-name'] || '', url: url, ua: agent,
        archive: a.catchup || a['catchup-type'] || (+a['tvg-rec'] > 0 ? 'shift' : ''),
        archiveDays: +(a['catchup-days'] || a['tvg-rec'] || 0), archiveSrc: a['catchup-source'] || ''
      });
    }
    function line(l) {
      l = l.trim();
      if (!l) return;
      if (l.charCodeAt(0) === 0xfeff) l = l.slice(1);
      if (l.charAt(0) !== '#') { if (out.playlist) entry(l); return; }
      if (/^#EXTM3U/i.test(l)) {
        out.playlist = true;
        var a = attrs(l), u = a['url-tvg'] || a['x-tvg-url'] || a['tvg-url'] || '';
        out.epgUrls = u.split(',').map(function (x) { return x.trim(); }).filter(Boolean);
      } else if (/^#EXTINF:/i.test(l)) { out.playlist = true; info(l); }
      else if (/^#EXTGRP:/i.test(l)) group = l.slice(8).trim();
      else if (/^#EXTVLCOPT:http-user-agent=/i.test(l)) ua = l.slice(l.indexOf('=') + 1).trim();
    }
    return {
      push: function (t) {
        var a = (rest + t).split('\n');
        rest = a.pop();
        for (var i = 0; i < a.length; i++) line(a[i]);
      },
      finish: function () {
        line(rest);
        if (!out.playlist) throw new Error('That address did not return an M3U playlist.');
        return out;
      }
    };
  };

  /* Provider links of the form get.php?username=…&password=… are Xtream logins in disguise. */
  M.asXtream = function (url) {
    var m = /^(https?:\/\/[^/]+(?:\/[^?]*)?)\/get\.php\?(.*)$/i.exec(url);
    if (!m) return null;
    var u = /(?:^|&)username=([^&]+)/.exec(m[2]), p = /(?:^|&)password=([^&]+)/.exec(m[2]);
    if (!u || !p) return null;
    try { return { url: m[1], user: decodeURIComponent(u[1]), pass: decodeURIComponent(p[1]) }; } catch (e) { return null; }
  };
})();
