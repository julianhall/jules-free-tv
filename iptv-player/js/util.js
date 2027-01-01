/* Shared helpers. Everything in this app is ES5 so it runs on old TV web engines without a build step. */
var IP = {};
(function () {
  'use strict';
  var U = IP.util = {};
  U.MIN = 60000; U.HOUR = 3600000; U.DAY = 86400000;
  U.pad = function (n, w) { n = String(n); while (n.length < (w || 2)) n = '0' + n; return n; };
  U.el = function (tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text !== undefined && text !== null) e.textContent = text;
    return e;
  };
  U.add = function (parent) {
    for (var i = 1; i < arguments.length; i++) if (arguments[i]) parent.appendChild(arguments[i]);
    return parent;
  };
  U.clear = function (e) { while (e.firstChild) e.removeChild(e.firstChild); return e; };
  U.toggle = function (e, cls, on) { if (on) e.classList.add(cls); else e.classList.remove(cls); };
  U.clamp = function (v, a, b) { return Math.max(a, Math.min(b, v)); };
  U.clock = function (ms) {
    var d = new Date(ms), h = d.getHours(), m = U.pad(d.getMinutes());
    if (IP.store.settings().clock24) return U.pad(h) + ':' + m;
    return (h % 12 || 12) + ':' + m + (h < 12 ? ' am' : ' pm');
  };
  var DAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
  U.dayLabel = function (ms) {
    var a = new Date(ms), b = new Date();
    a.setHours(0, 0, 0, 0); b.setHours(0, 0, 0, 0);
    var n = Math.round((a - b) / U.DAY);
    if (n === 0) return 'Today';
    if (n === 1) return 'Tomorrow';
    if (n === -1) return 'Yesterday';
    return DAYS[a.getDay()] + ' ' + a.getDate();
  };
  U.dur = function (ms) {
    var s = Math.max(0, Math.floor(ms / 1000)), h = Math.floor(s / 3600), m = Math.floor(s % 3600 / 60);
    return (h ? h + ':' + U.pad(m) : m) + ':' + U.pad(s % 60);
  };
  U.hash = function (s) {
    var h = 5381;
    for (var i = 0; i < s.length; i++) h = ((h << 5) + h + s.charCodeAt(i)) | 0;
    return (h >>> 0).toString(36);
  };
  /* Providers base64-encode titles in the short guide. */
  U.b64 = function (s) {
    try { return decodeURIComponent(escape(atob(s))); } catch (e) { return s || ''; }
  };
  var ENT = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ' };
  U.unxml = function (s) {
    if (s.indexOf('<![CDATA[') >= 0) return s.replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, '$1').trim();
    if (s.indexOf('&') < 0) return s.trim();
    return s.replace(/&(#x?[0-9a-f]+|\w+);/gi, function (m, k) {
      if (k.charAt(0) === '#') {
        var n = /^#x/i.test(k) ? parseInt(k.slice(2), 16) : parseInt(k.slice(1), 10);
        return n > 0 && n <= 0xffff ? String.fromCharCode(n) :
          n <= 0x10ffff ? String.fromCharCode(0xd800 + ((n - 0x10000) >> 10), 0xdc00 + ((n - 0x10000) & 0x3ff)) : '';
      }
      return ENT[k.toLowerCase()] || m;
    }).trim();
  };
  /* "UK: BBC One FHD" and "bbc one" should match when a playlist has no guide ids. */
  U.normName = function (s) {
    return String(s || '').toLowerCase()
      .replace(/^\s*[a-z]{2,3}\s*[:|]\s*/, '')
      .replace(/\b(uhd|fhd|hd|sd|4k|hevc|h265|raw|1080p|720p)\b/g, '')
      .replace(/[^a-z0-9\u00c0-\uffff+]/g, '');
  };
  U.once = function (fn) { var done = false; return function () { if (!done) { done = true; fn.apply(null, arguments); } }; };
})();
