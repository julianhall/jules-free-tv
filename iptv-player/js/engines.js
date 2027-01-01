/*
 * Playback engines and the default (browser) platform.
 *
 * A platform is the only place that touches device APIs. To port the app, set IP.platform to an object with:
 *   keys       {keyCode: name}; names are listed in ui.js
 *   init()     called once at start-up
 *   exit()     closes the app
 *   awake(on)  holds off the screen saver
 *   engine(cb) returns a video engine
 * An engine has open({url, live, ua, at}), stop(), pause(), play(), seek(ms), time(), duration(),
 * tracks() -> [{type:'AUDIO'|'TEXT', index, label, on}], setTrack(type, index|-1), aspect(0..2), rect(x, y, w, h).
 * Optionally format() -> a short text naming the picture and sound format, '' if unknown or if it may change normally.
 * It reports through cb.state('playing'|'buffering'|'ended'), cb.error(message, code) and cb.subtitle(text, ms).
 */
(function () {
  'use strict';
  var U = IP.util;
  IP.engines = {};

  /* Moving test card for the built-in sample channels. */
  IP.engines.demo = function (cb) {
    var box = null, t0 = 0, base = 0, run = false, dur = 0, fmt = '', r = [0, 0, 1920, 1080], timer, E = {};
    function time() { return base + (run ? Date.now() - t0 : 0); }
    function size() {
      if (!box) return;
      box.style.left = r[0] + 'px'; box.style.top = r[1] + 'px';
      box.firstChild.style.transform = 'scale(' + r[2] / 1920 + ',' + r[3] / 1080 + ')';
      box.style.width = r[2] + 'px'; box.style.height = r[3] + 'px';
    }
    E.open = function (o) {
      E.stop();
      box = U.el('div', 'demo-video');
      var card = U.el('div', 'demo-card');
      for (var i = 0; i < 7; i++) card.appendChild(U.el('i', 'bar b' + i));
      card.appendChild(U.el('b', 'demo-sun'));
      card.appendChild(U.el('span', '', o.url.replace('demo:', '')));
      box.appendChild(card);
      document.getElementById('video').appendChild(box);
      size();
      base = o.at || 0; dur = o.live ? 0 : 95 * U.MIN; fmt = '1920x1080';
      timer = setTimeout(function () { t0 = Date.now(); run = true; cb.state('playing'); }, 500);
    };
    E.stop = function () { clearTimeout(timer); run = false; base = 0; if (box) { box.parentNode.removeChild(box); box = null; } };
    E.pause = function () { base = time(); run = false; U.toggle(box, 'still', true); };
    E.play = function () { t0 = Date.now(); run = true; U.toggle(box, 'still', false); };
    E.seek = function (ms) { base = ms; t0 = Date.now(); };
    E.time = time;
    E.duration = function () { return dur; };
    var audio = 0;
    E.tracks = function () { return [{ type: 'AUDIO', index: 0, label: 'English', on: audio === 0 }, { type: 'AUDIO', index: 1, label: 'French', on: audio === 1 }]; };
    E.setTrack = function (t, i) { audio = i; };
    E.aspect = function () {};
    E.rect = function (x, y, w, h) { r = [x, y, w, h]; size(); };
    E.format = function () { return fmt; };
    E.standIn = function () { fmt = '1280x720'; }; /* used by the tests */
    E.freeze = function () { base = time(); run = false; }; /* used by the tests */
    return E;
  };

  /* Plain <video>. Plays what the browser can: MP4, WebM and, in some browsers, HLS. */
  IP.engines.html = function (cb) {
    var v = null, r = [0, 0, 1920, 1080], mode = 0, E = {};
    function size() {
      if (!v) return;
      v.style.left = r[0] + 'px'; v.style.top = r[1] + 'px'; v.style.width = r[2] + 'px'; v.style.height = r[3] + 'px';
      v.style.objectFit = ['contain', 'fill', 'cover'][mode];
    }
    E.open = function (o) {
      E.stop();
      var me = v = document.createElement('video');
      function on(ev, fn) { me.addEventListener(ev, function () { if (me === v) fn(); }); }
      on('playing', function () { cb.state('playing'); });
      on('waiting', function () { cb.state('buffering'); });
      on('ended', function () { cb.state('ended'); });
      on('error', function () { cb.error('This stream could not be played.'); });
      if (o.at) on('loadedmetadata', function () { me.currentTime = o.at / 1000; });
      document.getElementById('video').appendChild(v);
      size();
      v.src = o.url;
      var p = v.play();
      if (p && p['catch']) p['catch'](function (e) { if (me === v && e.name === 'NotAllowedError') { me.muted = true; me.play(); } });
    };
    E.stop = function () { var o = v; v = null; if (o) { o.pause(); o.removeAttribute('src'); o.load(); o.parentNode.removeChild(o); } };
    E.pause = function () { if (v) v.pause(); };
    E.play = function () { if (v) v.play(); };
    E.seek = function (ms) { if (v) v.currentTime = ms / 1000; };
    E.time = function () { return v ? v.currentTime * 1000 : 0; };
    E.duration = function () { return v && isFinite(v.duration) ? v.duration * 1000 : 0; };
    E.tracks = function () { return []; };
    E.setTrack = function () {};
    E.aspect = function (m) { mode = m; size(); };
    E.rect = function (x, y, w, h) { r = [x, y, w, h]; size(); };
    return E;
  };

  IP.platform = {
    name: 'browser',
    keys: { 27: 'back', 33: 'chup', 34: 'chdown', 32: 'playpause', 71: 'guide', 73: 'info', 76: 'list', 80: 'prev', 82: 'rew', 70: 'ff' },
    init: function () {},
    exit: function () { location.reload(); },
    awake: function () {},
    engine: function (cb) { return IP.engines.html(cb); }
  };
})();
