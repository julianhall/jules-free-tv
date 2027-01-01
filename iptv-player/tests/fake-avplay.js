/* Stands in for Samsung's AVPlay in the tests. Throws when a method is called in a state Samsung's documentation does not allow. */
(function () {
  var st = 'NONE', li = {}, t = 0, tick, F = window.fakeTV = { opened: [], bad: [], frozen: false, dead: false, noClock: false, dur: 0, keys: [], rect: null, seeks: [] };
  function need(m, ok) { if (ok.split(' ').indexOf(st) < 0) { F.bad.push(m + ' in ' + st); var e = new Error(m); e.name = 'InvalidStateError'; throw e; } }
  F.jump = function (ms) { t += ms; };
  F.fire = function (n, a, b) { li[n](a, b); };
  F.state = function () { return st; };
  window.webapis = {
    appcommon: { AppCommonScreenSaverState: { SCREEN_SAVER_OFF: 0, SCREEN_SAVER_ON: 1 }, setScreenSaver: function (s) { F.saver = s; } },
    avplay: {
      open: function (u) { need('open', 'NONE IDLE'); st = 'IDLE'; t = 0; F.opened.push(u); if (!F.down) F.slate = false; else F.slate = true; },
      close: function () { clearInterval(tick); st = 'NONE'; },
      stop: function () { clearInterval(tick); st = 'IDLE'; },
      setListener: function (l) { li = l; },
      setDisplayRect: function (x, y, w, h) { need('setDisplayRect', 'IDLE READY PLAYING PAUSED'); F.rect = [x, y, w, h]; },
      setDisplayMethod: function () { need('setDisplayMethod', 'IDLE READY PLAYING PAUSED'); },
      setTimeoutForBuffering: function () { need('setTimeoutForBuffering', 'IDLE READY PLAYING PAUSED'); },
      setBufferingParam: function () { need('setBufferingParam', 'IDLE'); },
      setStreamingProperty: function () { need('setStreamingProperty', 'IDLE'); },
      prepareAsync: function (ok) { need('prepareAsync', 'IDLE READY'); if (!F.dead) setTimeout(function () { if (st === 'IDLE') { st = 'READY'; ok(); } }, 50); },
      play: function () { need('play', 'READY PLAYING PAUSED'); st = 'PLAYING'; clearInterval(tick); tick = setInterval(function () { if (st === 'PLAYING' && !F.frozen && !F.noClock) { t += 100; li.oncurrentplaytime(t); } }, 100); },
      pause: function () { need('pause', 'PLAYING PAUSED'); st = 'PAUSED'; },
      seekTo: function (ms, ok) { need('seekTo', 'IDLE READY PLAYING PAUSED'); t = ms; F.seeks.push(ms); setTimeout(ok, 20); },
      getState: function () { return st; }, getCurrentTime: function () { return t; }, getDuration: function () { return F.dur; },
      getTotalTrackInfo: function () { need('getTotalTrackInfo', 'READY PLAYING PAUSED'); return [{ index: 1, type: 'AUDIO', extra_info: '{"language":"eng","channels":"6"}' }, { index: 2, type: 'AUDIO', extra_info: '{"language":"fra"}' }, { index: 3, type: 'TEXT', extra_info: '{"track_lang":"eng"}' }]; },
      getCurrentStreamInfo: function () { return [{ index: 0, type: 'VIDEO', extra_info: JSON.stringify(F.slate ? { fourCC: 'H264', Width: '1280', Height: '720' } : { fourCC: 'H264', Width: '1920', Height: '1080' }) }, { index: 1, type: 'AUDIO', extra_info: '{}' }]; },
      setSelectTrack: function (ty, i) { need('setSelectTrack', 'PLAYING PAUSED'); F.track = [ty, i]; }, setSilentSubtitle: function () {}
    }
  };
  window.tizen = { tvinputdevice: { registerKey: function (k) { F.keys.push(k); } }, application: { getCurrentApplication: function () { return { exit: function () { F.exited = true; } }; } } };
})();
