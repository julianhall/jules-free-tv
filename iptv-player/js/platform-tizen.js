/* Samsung TV: remote control keys, screen saver, and video through AVPlay. Inactive on other devices. */
(function () {
  'use strict';
  if (typeof webapis === 'undefined' || !webapis.avplay) return;
  var av = webapis.avplay;
  var REG = ['ChannelUp', 'ChannelDown', 'ChannelList', 'PreviousChannel', 'MediaPlayPause', 'MediaPlay', 'MediaPause', 'MediaStop',
    'MediaRewind', 'MediaFastForward', 'MediaTrackPrevious', 'MediaTrackNext', 'Info', 'Guide', 'Caption', 'Search',
    'ColorF0Red', 'ColorF1Green', 'ColorF2Yellow', 'ColorF3Blue', '0', '1', '2', '3', '4', '5', '6', '7', '8', '9'];

  function quiet(fn) { try { return fn(); } catch (e) { return undefined; } }

  IP.engines.avplay = function (cb) {
    var E = {}, gen = 0, obj = null, r = [0, 0, 1920, 1080], mode = 0, now = 0, picked = {}, adaptive = false;
    function state() { return quiet(function () { return av.getState(); }) || 'NONE'; }
    function live() { var s = state(); return s === 'PLAYING' || s === 'PAUSED'; }
    function size() {
      if (obj) { obj.style.left = r[0] + 'px'; obj.style.top = r[1] + 'px'; obj.style.width = r[2] + 'px'; obj.style.height = r[3] + 'px'; }
      if (state() !== 'NONE') quiet(function () { av.setDisplayRect(r[0], r[1], r[2], r[3]); });
    }
    function method() {
      if (state() === 'NONE') return;
      quiet(function () { av.setDisplayMethod(['PLAYER_DISPLAY_MODE_LETTER_BOX', 'PLAYER_DISPLAY_MODE_FULL_SCREEN', 'PLAYER_DISPLAY_MODE_AUTO_ASPECT_RATIO'][mode]); });
    }
    E.open = function (o) {
      E.stop();
      var g = ++gen;
      function mine(fn) { return function (a, b, c, d) { if (g === gen) fn(a, b, c, d); }; }
      if (!obj) {
        obj = document.createElement('object');
        obj.type = 'application/avplayer';
        document.getElementById('video').appendChild(obj);
      }
      now = o.at || 0; picked = {}; adaptive = /\.m3u8|\.mpd/i.test(o.url);
      try {
        av.open(o.url);
        av.setListener({
          onbufferingstart: mine(function () { cb.state('buffering'); }),
          onbufferingprogress: function () {},
          onbufferingcomplete: mine(function () { cb.state('playing'); }),
          oncurrentplaytime: mine(function (t) { now = +t; }),
          onstreamcompleted: mine(function () { cb.state('ended'); }),
          onevent: function () {},
          onerror: mine(function (e) { cb.error(reason(e), String(e)); }),
          onsubtitlechange: mine(function (ms, text) { cb.subtitle(String(text || ''), +ms); })
        });
        size(); method();
        /* These only tune playback, so an older TV that rejects one should still play. */
        quiet(function () { av.setTimeoutForBuffering(10); });
        quiet(function () { av.setBufferingParam('PLAYER_BUFFER_FOR_PLAY', 'PLAYER_BUFFER_SIZE_IN_SECOND', Math.max(4, o.buffer || 5)); });
        if (o.ua) quiet(function () { av.setStreamingProperty('USER_AGENT', o.ua); });
        av.prepareAsync(mine(function () {
          function start() {
            try { av.play(); cb.state('playing'); } catch (e) { cb.error(reason(e.name), e.name); }
          }
          size();
          if (o.at > 0) quiet(function () { av.seekTo(Math.floor(o.at), mine(start), mine(start)); }) ;
          else start();
        }), mine(function (e) { cb.error(reason(e && (e.name || e)), String(e && (e.name || e))); }));
      } catch (e) { cb.error(reason(e.name), e.name); }
    };
    function reason(e) {
      e = String(e || '');
      if (/CONNECTION|NETWORK|HTTP/i.test(e)) return 'The connection to this stream failed.';
      if (/NOT_SUPPORTED|NotSupported/i.test(e)) return 'The TV cannot play this stream\u2019s format.';
      if (/NO_SUCH_FILE|URI/i.test(e)) return 'This stream is not available right now.';
      return 'This stream could not be played.';
    }
    E.stop = function () {
      gen++;
      if (state() !== 'NONE') { quiet(function () { av.stop(); }); quiet(function () { av.close(); }); }
      if (obj) { obj.parentNode.removeChild(obj); obj = null; }
    };
    E.pause = function () { if (live()) quiet(function () { av.pause(); }); };
    E.play = function () { if (live()) quiet(function () { av.play(); }); };
    E.seek = function (ms) { if (live()) { now = ms; quiet(function () { av.seekTo(Math.floor(ms), function () {}, function () {}); }); } };
    /* Read from the player as well as the event, so a missed event cannot look like a frozen stream. */
    E.time = function () { var t = live() ? +quiet(function () { return av.getCurrentTime(); }) || 0 : 0; return t || now; };
    E.duration = function () { return live() ? +quiet(function () { return av.getDuration(); }) || 0 : 0; };
    /* Adaptive streams change size on their own, so their format says nothing. */
    E.format = function () {
      if (adaptive || !live()) return '';
      var v = '', a = '';
      (quiet(function () { return av.getCurrentStreamInfo(); }) || []).forEach(function (t) {
        var x = quiet(function () { return JSON.parse(t.extra_info); });
        if (!x) return;
        if (t.type === 'VIDEO' && +x.Width > 0) v = x.Width + 'x' + x.Height + ' ' + (x.fourCC || '');
        if (t.type === 'AUDIO' && +x.sample_rate > 0 && !('AUDIO' in picked)) a = ' ' + x.sample_rate + '/' + x.channels;
      });
      return v && v + a;
    };
    E.tracks = function () {
      if (!live()) return [];
      var all = quiet(function () { return av.getTotalTrackInfo(); }) || [], cur = quiet(function () { return av.getCurrentStreamInfo(); }) || [], on = {}, n = {}, out = [];
      var i, t, x;
      for (i = 0; i < cur.length; i++) on[cur[i].type] = cur[i].index;
      for (i = 0; i < all.length; i++) {
        t = all[i];
        if (t.type !== 'AUDIO' && t.type !== 'TEXT') continue;
        x = quiet(function () { return JSON.parse(t.extra_info); }) || {};
        n[t.type] = (n[t.type] || 0) + 1;
        var lang = (x.language || x.track_lang || '').replace(/^und$/i, '');
        out.push({ type: t.type, index: t.index, label: [lang ? lang.toUpperCase() : 'Track ' + n[t.type], x.fourCC || '', +x.channels > 2 ? 'Surround' : ''].filter(Boolean).join(' \u00b7 '), on: t.type in picked ? picked[t.type] === t.index : on[t.type] === t.index });
      }
      return out;
    };
    E.setTrack = function (type, i) {
      picked[type] = i;
      if (type === 'TEXT') quiet(function () { av.setSilentSubtitle(i < 0); });
      if (i >= 0) quiet(function () { av.setSelectTrack(type, i); });
    };
    E.aspect = function (m) { mode = m; method(); };
    E.rect = function (x, y, w, h) { r = [x, y, w, h].map(Math.round); size(); };
    return E;
  };

  IP.platform = {
    name: 'tizen',
    keys: {
      10009: 'back', 427: 'chup', 428: 'chdown', 10073: 'list', 10190: 'prev', 10252: 'playpause', 415: 'play', 19: 'pause', 413: 'stop',
      412: 'rew', 417: 'ff', 10232: 'rew', 10233: 'ff', 457: 'info', 458: 'guide', 10221: 'subs', 10225: 'search',
      403: 'red', 404: 'green', 405: 'yellow', 406: 'blue', 65376: 'done', 65385: 'done'
    },
    init: function () { REG.forEach(function (k) { quiet(function () { tizen.tvinputdevice.registerKey(k); }); }); },
    exit: function () { quiet(function () { tizen.application.getCurrentApplication().exit(); }); },
    awake: function (on) {
      quiet(function () {
        var s = webapis.appcommon.AppCommonScreenSaverState;
        webapis.appcommon.setScreenSaver(on ? s.SCREEN_SAVER_OFF : s.SCREEN_SAVER_ON, function () {}, function () {});
      });
    },
    engine: function (cb) { return IP.engines.avplay(cb); }
  };
})();
