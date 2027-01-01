/* The open playlist: channels, films and series from whichever source is selected. */
(function () {
  'use strict';
  var U = IP.util, S = IP.store, L = IP.lib = { source: null, cats: [], channels: [], unlocked: false };
  var STALE = 12 * U.HOUR, subs = {};

  IP.on = function (ev, fn) { (subs[ev] || (subs[ev] = [])).push(fn); };
  IP.emit = function (ev, arg) { (subs[ev] || []).forEach(function (f) { f(arg); }); };

  function reset(src) {
    L.gen = (L.gen || 0) + 1;
    L.source = src; L.login = null; L.api = src ? src.type : ''; L.account = null;
    L.cats = []; L.channels = []; L.byKey = {}; L.epgUrls = []; L.updated = 0;
    L.vod = {}; L.vodLoad = {};
    IP.epg.reset();
  }
  function catsOf(items) {
    var seen = {}, r = [];
    items.forEach(function (c) { if (!seen['$' + c.cat]) { seen['$' + c.cat] = 1; r.push({ id: c.cat, name: c.cat }); } });
    return r;
  }
  function apply(d) {
    L.cats = d.cats; L.channels = d.channels; L.account = d.account || null; L.api = d.api;
    L.login = d.login || null; L.epgUrls = d.epgUrls || []; L.updated = d.updated;
    L.byKey = {};
    L.channels.forEach(function (c) { c.key = L.source.id + ':live:' + c.id; L.byKey[c.key] = c; });
    if (d.movies) L.vod.movies = { cats: catsOf(d.movies), items: d.movies };
    if (d.series) L.vod.series = { cats: catsOf(d.series), items: d.series };
  }
  function fetchXtream(login) {
    return IP.xtream.login(login).then(function (acct) {
      return IP.xtream.live(login).then(function (r) {
        return { api: 'xtream', login: login, account: acct, cats: r.cats, channels: r.channels, epgUrls: [IP.xtream.epgUrl(login)] };
      });
    });
  }
  function fetchM3u(src, note) {
    var p = IP.m3u.parser();
    return IP.net.stream(src.url, p.push, function (n) { note('Downloading playlist\u2026 ' + (n / 1048576).toFixed(1) + ' MB'); }).then(function () {
      var r = p.finish();
      if (!r.channels.length && !r.movies.length && !r.series.length) throw new Error('The playlist is empty.');
      return { api: 'm3u', cats: catsOf(r.channels), channels: r.channels, movies: r.movies, series: r.series, epgUrls: r.epgUrls };
    });
  }
  /* Downloads a source without touching what is on screen. Also used to check a new login. */
  L.fetch = function (src, note) {
    note = note || function () {};
    note('Connecting\u2026');
    if (src.type === 'demo') return Promise.resolve(IP.demo.load()).then(function (d) { return { api: 'demo', cats: d.cats, channels: d.channels }; });
    if (src.type === 'xtream') return fetchXtream({ url: IP.xtream.base(src.url), user: src.user, pass: src.pass });
    var x = IP.m3u.asXtream(src.url);
    return x ? fetchXtream(x)['catch'](function () { return fetchM3u(src, note); }) : fetchM3u(src, note);
  };
  function save(src, d) { d.updated = Date.now(); return S.dbSet('lib:' + src.id, d); }

  L.adopt = function (src, d) {
    reset(src);
    save(src, d);
    apply(d);
    S.set('current', src.id);
    IP.emit('library');
    L.refreshEpg(false);
  };
  L.open = function (src, note) {
    reset(src);
    var gen = L.gen;
    S.set('current', src.id);
    return S.dbGet('lib:' + src.id).then(function (d) {
      if (gen !== L.gen) return;
      if (!d) return L.reload(note);
      apply(d);
      return IP.epg.restore(src).then(function () {
        if (gen !== L.gen) return;
        IP.emit('library');
        if (Date.now() - L.updated > STALE) L.reload()['catch'](function (e) { IP.ui.toast('Using the saved channel list. ' + e.message); });
        else L.refreshEpg(false);
      });
    });
  };
  L.reload = function (note) {
    var src = L.source, gen = L.gen;
    return L.fetch(src, note).then(function (d) {
      if (gen !== L.gen) return;
      save(src, d);
      L.vod = {}; L.vodLoad = {};
      S.dbDel('vod:' + src.id); S.dbDel('series:' + src.id);
      apply(d);
      IP.emit('library');
      L.refreshEpg(false);
    });
  };
  L.refreshEpg = function (force) {
    if (!L.source || !L.channels.length) return Promise.resolve(false);
    if (!force && Date.now() - IP.epg.updated < S.settings().epgHours * U.HOUR) return Promise.resolve(true);
    var own = (L.source.epg || '').split(/[\s,]+/).filter(Boolean);
    return IP.epg.download(L.source, L.channels, own.length ? own : L.epgUrls);
  };

  /* Films ("movies") and series load the first time they are opened. */
  L.loadVod = function (kind) {
    if (L.vod[kind]) return Promise.resolve(L.vod[kind]);
    if (L.vodLoad[kind]) return L.vodLoad[kind];
    var gen = L.gen, src = L.source, k = (kind === 'movies' ? 'vod:' : 'series:') + src.id, p;
    if (L.api === 'demo') p = Promise.resolve(IP.demo[kind]());
    else if (L.api === 'xtream') {
      p = S.dbGet(k).then(function (c) {
        if (c && Date.now() - c.at < 24 * U.HOUR) return c.d;
        return IP.xtream[kind](L.login).then(function (d) { S.dbSet(k, { at: Date.now(), d: d }); return d; });
      });
    } else p = Promise.resolve({ cats: [], items: [] });
    L.vodLoad[kind] = p.then(function (d) { if (gen === L.gen) L.vod[kind] = d; return d; }, function (e) { delete L.vodLoad[kind]; throw e; });
    return L.vodLoad[kind];
  };
  L.vodKey = function (kind, it) { return L.source.id + ':' + kind + ':' + it.id; };

  /* Category visibility: '' shown, 'hidden', or 'locked' behind the PIN. */
  L.catState = function (type, id) { return S.settings().catState[L.source.id + '|' + type + '|' + id] || ''; };
  L.setCatState = function (type, id, v) {
    var c = S.settings().catState, k = L.source.id + '|' + type + '|' + id;
    if (v) c[k] = v; else delete c[k];
    S.setting('catState', c);
  };
  L.allowed = function (type, cat) {
    var s = L.catState(type, cat);
    return !s || (s === 'locked' && L.unlocked);
  };
  L.visibleCats = function (type, cats) {
    return cats.filter(function (c) { return L.catState(type, c.id) !== 'hidden'; });
  };
  L.list = function (cat) {
    var memo = {};
    function ok(c) {
      if (!c) return false;
      if (!(c.cat in memo)) memo[c.cat] = L.allowed('live', c.cat);
      return memo[c.cat];
    }
    function keys(a) { return a.map(function (k) { return L.byKey[k]; }).filter(ok); }
    if (cat === 'fav') return keys(S.get('favs', []));
    if (cat === 'recent') return keys(S.get('recent', []));
    if (cat === 'all') return L.channels.filter(ok);
    return L.channels.filter(function (c) { return c.cat === cat && ok(c); });
  };
  L.catName = function (cat) {
    if (cat === 'all') return 'All channels';
    if (cat === 'fav') return 'Favorites';
    if (cat === 'recent') return 'Recently watched';
    for (var i = 0; i < L.cats.length; i++) if (L.cats[i].id === cat) return L.cats[i].name;
    return '';
  };

  L.urls = function (c) { return L.api === 'xtream' ? IP.xtream.liveUrls(L.login, c.id) : [c.url]; };
  L.canArchive = function (c, p) {
    return !!(c && p && c.archive && p.start < Date.now() && p.start > Date.now() - (c.archiveDays || 1) * U.DAY);
  };
  L.archiveUrl = function (c, start, stop) {
    if (L.api === 'demo') return c.url;
    if (c.archive === 'xtream') return IP.xtream.archiveUrl(L.login, c.id, start, stop, L.account ? L.account.tz : 0);
    var s = Math.floor(start / 1000), e = Math.floor(stop / 1000), now = Math.floor(Date.now() / 1000), d = new Date(start);
    var v = {
      start: s, utc: s, end: e, utcend: e, timestamp: now, lutc: now, now: now, duration: e - s, offset: now - s,
      Y: d.getUTCFullYear(), m: U.pad(d.getUTCMonth() + 1), d: U.pad(d.getUTCDate()), H: U.pad(d.getUTCHours()), M: U.pad(d.getUTCMinutes()), S: U.pad(d.getUTCSeconds())
    };
    function fill(t) { return t.replace(/\$?\{(\w+)(?::[^}]*)?\}/g, function (m, k) { return k in v ? v[k] : m; }); }
    if (c.archiveSrc) return /^https?:/i.test(c.archiveSrc) ? fill(c.archiveSrc) : c.url + fill(c.archiveSrc);
    if (/^(flussonic|fs)/.test(c.archive)) return c.url.replace(/\/[^/?]*(\?|$)/, '/timeshift_abs-' + s + '.ts$1');
    return c.url + (c.url.indexOf('?') < 0 ? '?' : '&') + 'utc=' + s + '&lutc=' + now;
  };
})();
