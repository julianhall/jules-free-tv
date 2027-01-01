/* Settings, favourites and history in localStorage; large caches in IndexedDB. */
(function () {
  'use strict';
  var S = IP.store = {}, mem = {}, P = 'iptv.';
  S.get = function (k, def) {
    if (k in mem) return mem[k];
    var v = null;
    try { v = JSON.parse(localStorage.getItem(P + k)); } catch (e) { /* corrupt or blocked storage */ }
    return (mem[k] = v === null || v === undefined ? def : v);
  };
  S.set = function (k, v) {
    mem[k] = v;
    try { localStorage.setItem(P + k, JSON.stringify(v)); } catch (e) { /* full or blocked: keep in memory */ }
  };
  var DEF = {
    clock24: true, format: 'ts', epgDays: 2, epgHours: 12, epgShift: 0, buffer: 5,
    autoplay: false, stall: 8, reload: true, aspect: 0, catState: {}, pin: '', showVod: true, hintSeen: false
  };
  S.settings = function () {
    var s = S.get('settings', null);
    if (!s) S.set('settings', s = {});
    for (var k in DEF) if (!(k in s)) s[k] = typeof DEF[k] === 'object' ? {} : DEF[k];
    return s;
  };
  S.setting = function (k, v) { var s = S.settings(); s[k] = v; S.set('settings', s); };

  S.sources = function () { return S.get('sources', []); };
  S.source = function () {
    var id = S.get('current', ''), a = S.sources();
    for (var i = 0; i < a.length; i++) if (a[i].id === id) return a[i];
    return a[0] || null;
  };
  S.saveSource = function (src) {
    var a = S.sources().slice(), i;
    for (i = 0; i < a.length; i++) if (a[i].id === src.id) break;
    a[i] = src;
    S.set('sources', a);
  };
  S.removeSource = function (id) {
    S.set('sources', S.sources().filter(function (s) { return s.id !== id; }));
    return S.dbGet('epg:' + id).then(function (m) {
      for (var i = 0; m && i < m.parts; i++) S.dbDel('epg:' + id + ':' + i);
      return Promise.all(['lib:', 'vod:', 'series:', 'epg:'].map(function (p) { return S.dbDel(p + id); }));
    });
  };

  /* Favourites: ordered list of keys "<source>:<type>:<id>". */
  S.isFav = function (k) { return S.get('favs', []).indexOf(k) >= 0; };
  S.toggleFav = function (k) {
    var f = S.get('favs', []).slice(), i = f.indexOf(k);
    if (i >= 0) f.splice(i, 1); else f.push(k);
    S.set('favs', f);
    return i < 0;
  };
  S.pushRecent = function (k) {
    var r = S.get('recent', []).filter(function (x) { return x !== k; });
    r.unshift(k);
    S.set('recent', r.slice(0, 40));
  };
  /* Resume points for films and episodes, newest first. */
  S.resumeOf = function (k) {
    var r = S.get('resume', []);
    for (var i = 0; i < r.length; i++) if (r[i].key === k) return r[i];
    return null;
  };
  S.saveResume = function (item, t, d) {
    var r = S.get('resume', []).filter(function (x) { return x.key !== item.key; });
    if (t > 60000 && !(d > 0 && t > d * 0.95)) r.unshift({ key: item.key, t: t, d: d, item: item });
    S.set('resume', r.slice(0, 40));
  };

  var dbp = null;
  function db() {
    return dbp || (dbp = new Promise(function (ok) {
      try {
        var q = indexedDB.open('iptv', 1);
        q.onupgradeneeded = function () { q.result.createObjectStore('kv'); };
        q.onsuccess = function () { ok(q.result); };
        q.onerror = function () { ok(null); };
      } catch (e) { ok(null); }
    }));
  }
  function tx(mode, fn) {
    return db().then(function (d) {
      if (!d) return undefined;
      return new Promise(function (ok) {
        try {
          var t = d.transaction('kv', mode), q = fn(t.objectStore('kv'));
          t.oncomplete = function () { ok(q && q.result); };
          t.onerror = t.onabort = function () { ok(undefined); };
        } catch (e) { ok(undefined); }
      });
    });
  }
  S.dbGet = function (k) { return tx('readonly', function (s) { return s.get(k); }); };
  S.dbSet = function (k, v) { return tx('readwrite', function (s) { return s.put(v, k); }); };
  S.dbDel = function (k) { return tx('readwrite', function (s) { return s['delete'](k); }); };
})();
