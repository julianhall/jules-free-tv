/* Programme guide: downloads XMLTV, keeps only what the channel list needs, answers "what is on". */
(function () {
  'use strict';
  var U = IP.util, E = IP.epg = { data: {}, names: {}, updated: 0, busy: false, progress: 0, error: '' };
  /* Programme tuple: [start, stop, title, description, category] */
  var TEXT_BUDGET = 30e6;

  function time(s) {
    var m = /^(\d{4})(\d\d)(\d\d)(\d\d)(\d\d)(\d\d)?\s*(?:([+-])(\d\d):?(\d\d))?/.exec(s);
    if (!m) return 0;
    var t = Date.UTC(+m[1], m[2] - 1, +m[3], +m[4], +m[5], +(m[6] || 0));
    return m[7] ? t - (m[7] === '-' ? -1 : 1) * (m[8] * 60 + +m[9]) * 60000 : t;
  }
  function attr(tag, name) {
    var m = new RegExp('\\b' + name + '\\s*=\\s*(?:"([^"]*)"|\'([^\']*)\')').exec(tag);
    return m ? U.unxml(m[1] !== undefined ? m[1] : m[2]) : '';
  }
  function child(x, name) {
    var m = new RegExp('<' + name + '(?:\\s[^>]*)?>([\\s\\S]*?)</' + name + '>').exec(x);
    return m ? U.unxml(m[1]) : '';
  }

  E.parser = function (channels, now, days) {
    var ids = {}, names = {}, keepUntil = now + days * U.DAY, buf = '', text = 0;
    var out = { data: {}, names: {}, count: 0 };
    channels.forEach(function (c) {
      var back = c.archive ? Math.min(c.archiveDays || 1, 3) * U.DAY : 4 * U.HOUR;
      function want(map, k) { if (k) map[k] = Math.max(map[k] || 0, back); }
      want(ids, c.epgId); want(names, U.normName(c.name)); want(names, U.normName(c.epgName));
    });
    function channel(x) {
      var id = attr(x.slice(0, x.indexOf('>')), 'id').toLowerCase(), re = /<display-name[^>]*>([\s\S]*?)<\/display-name>/g, m;
      if (!id) return;
      while ((m = re.exec(x))) {
        var n = U.normName(U.unxml(m[1]));
        if (n && names[n]) { if (!out.names[n]) out.names[n] = id; ids[id] = Math.max(ids[id] || 0, names[n]); }
      }
    }
    function programme(x) {
      var head = x.slice(0, x.indexOf('>')), id = attr(head, 'channel').toLowerCase();
      if (!ids[id]) return;
      var a = time(attr(head, 'start')), b = time(attr(head, 'stop'));
      if (!a || a > keepUntil || (b && b < now - ids[id])) return;
      var t = child(x, 'title') || 'Untitled', d = text < TEXT_BUDGET ? child(x, 'desc').slice(0, 400) : '', c = child(x, 'category');
      text += d.length;
      /* The round trip copies the strings; otherwise each one would keep its whole download chunk in memory. */
      var s = JSON.parse(JSON.stringify([t, d, c]));
      (out.data[id] || (out.data[id] = [])).push([a, b, s[0], s[1], s[2]]);
      out.count++;
    }
    return {
      push: function (t) {
        buf += t;
        var pos = 0, re = /<(channel|programme)[\s>]/g, m;
        while (true) {
          re.lastIndex = pos;
          m = re.exec(buf);
          if (!m) { pos = Math.max(pos, buf.length - 12); break; }
          var close = '</' + m[1] + '>', end = buf.indexOf(close, m.index);
          if (end < 0) { pos = m.index; break; }
          var x = buf.slice(m.index, end);
          if (m[1] === 'channel') channel(x); else programme(x);
          pos = end + close.length;
        }
        buf = buf.slice(pos);
        if (buf.length > 4e6) buf = '';
      },
      finish: function () {
        Object.keys(out.data).forEach(function (id) { out.data[id] = tidy(out.data[id]); });
        return out;
      }
    };
  };
  /* Sort, fill missing stop times and drop overlaps. */
  function tidy(a) {
    a.sort(function (x, y) { return x[0] - y[0]; });
    var r = [];
    for (var i = 0; i < a.length; i++) {
      var p = a[i], n = a[i + 1], last = r[r.length - 1];
      if (!p[1] || p[1] <= p[0]) p[1] = n && n[0] > p[0] ? n[0] : p[0] + U.HOUR;
      if (last && p[0] < last[1]) { if (p[0] === last[0]) continue; last[1] = p[0]; }
      r.push(p);
    }
    return r;
  }
  E.tidy = tidy;

  E.reset = function () { E.gen = (E.gen || 0) + 1; E.data = {}; E.names = {}; E.updated = 0; E.error = ''; E.busy = false; E.short = {}; };
  /* Saved in slices: writing a big guide in one go would freeze the picture for a moment on a TV. */
  function save(src) {
    var gen = E.gen, data = E.data, ids = Object.keys(data), n = Math.ceil(ids.length / 150), meta = { parts: n, names: E.names, updated: E.updated };
    function part(i) {
      if (i === n) return IP.store.dbSet('epg:' + src.id, meta);
      if (gen !== E.gen) return Promise.resolve();
      var o = {};
      ids.slice(i * 150, (i + 1) * 150).forEach(function (k) { o[k] = data[k]; });
      return IP.store.dbSet('epg:' + src.id + ':' + i, o).then(function () { return part(i + 1); });
    }
    IP.store.dbDel('epg:' + src.id).then(function () { return part(0); });
  }
  E.restore = function (src) {
    var gen = E.gen;
    return IP.store.dbGet('epg:' + src.id).then(function (r) {
      if (!r) return undefined;
      var all = {}, jobs = [];
      function take(o) { for (var k in o) all[k] = o[k]; }
      for (var i = 0; i < r.parts; i++) jobs.push(IP.store.dbGet('epg:' + src.id + ':' + i).then(take));
      return Promise.all(jobs).then(function () {
        if (gen === E.gen && !E.updated) { E.data = all; E.names = r.names; E.updated = r.updated; }
      });
    });
  };
  E.download = function (src, channels, urls) {
    if (E.busy) return Promise.resolve(false);
    var gen = E.gen, days = IP.store.settings().epgDays, got = { data: {}, names: {}, count: 0 }, fail = '';
    E.busy = true; E.progress = 0; E.error = '';
    IP.emit('epg');
    var run = src.type === 'demo' ? Promise.resolve().then(function () { got.data = IP.demo.epg(channels); got.count = 1; }) :
      urls.reduce(function (p, url) {
        return p.then(function () {
          var ps = E.parser(channels, Date.now(), days);
          return IP.net.stream(url, ps.push, function (n) { if (gen === E.gen) { E.progress = n; IP.emit('epgprogress'); } }).then(function () {
            var r = ps.finish(), k;
            for (k in r.data) if (!got.data[k]) got.data[k] = r.data[k];
            for (k in r.names) if (!got.names[k]) got.names[k] = r.names[k];
            got.count += r.count;
          });
        })['catch'](function (e) { fail = e.message; });
      }, Promise.resolve());
    return run.then(function () {
      if (gen !== E.gen) return false;
      E.busy = false;
      if (!urls.length && src.type !== 'demo') E.error = 'This playlist does not name a guide. Add a guide address in Settings.';
      else if (!got.count) E.error = fail || 'The guide downloaded, but none of it matches your channels.';
      if (got.count) {
        E.data = got.data; E.names = got.names; E.updated = Date.now();
        save(src);
      }
      IP.emit('epg');
      return !E.error;
    });
  };

  function listFor(c) {
    if (!c) return null;
    return (c.epgId && E.data[c.epgId]) || E.data[E.names[U.normName(c.name)]] || E.data[E.names[U.normName(c.epgName)]] || (E.short && E.short[c.id]) || null;
  }
  E.has = function (c) { return !!listFor(c); };
  function shift() { return IP.store.settings().epgShift * U.HOUR; }
  function view(p, s) { return { start: p[0] + s, stop: p[1] + s, title: p[2], desc: p[3], cat: p[4] }; }
  /* Programmes overlapping [from, to). */
  E.range = function (c, from, to) {
    var a = listFor(c), s = shift(), r = [];
    if (!a) return r;
    from -= s; to -= s;
    var lo = 0, hi = a.length;
    while (lo < hi) { var mid = (lo + hi) >> 1; if (a[mid][1] <= from) lo = mid + 1; else hi = mid; }
    for (; lo < a.length && a[lo][0] < to; lo++) r.push(view(a[lo], s));
    return r;
  };
  E.at = function (c, t) { return E.range(c, t, t + 1)[0] || null; };
  E.next = function (c, t) {
    var p = E.at(c, t), from = p ? p.stop : t;
    return E.range(c, from, from + 12 * U.HOUR)[0] || null;
  };
  /* Fills in a single channel from the provider when the full guide has nothing for it. */
  E.fetchShort = function (src, c) {
    E.short = E.short || {};
    if (!c || IP.lib.api !== 'xtream' || E.has(c) || E.short[c.id] !== undefined) return;
    var gen = E.gen;
    E.short[c.id] = null;
    IP.xtream.shortEpg(IP.lib.login, c.id).then(function (a) {
      if (gen === E.gen && a.length) { E.short[c.id] = tidy(a); IP.emit('epg'); }
    }, function () { /* optional extra: no guide for this channel */ });
  };
  E.search = function (q, channels, max) {
    var now = Date.now(), r = [];
    for (var i = 0; i < channels.length && r.length < max; i++) {
      var a = E.range(channels[i], now, now + 2 * U.DAY);
      for (var k = 0; k < a.length && r.length < max; k++) if (a[k].title.toLowerCase().indexOf(q) >= 0) r.push({ ch: channels[i], p: a[k] });
    }
    return r;
  };
})();
