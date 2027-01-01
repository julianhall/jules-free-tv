/* Start-up and background work. */
(function () {
  'use strict';
  var U = IP.util, S = IP.store, L = IP.lib, H = IP.shell, UI = IP.ui;

  IP.openSource = function (src, first) {
    IP.player.stop();
    var n = U.el('div', 'loading', 'Loading ' + src.name + '\u2026');
    document.getElementById('app').appendChild(n);
    function done() { if (n.parentNode) n.parentNode.removeChild(n); }
    return L.open(src, function (t) { n.textContent = t; }).then(function () {
      done();
      H.show(L.channels.length || !L.vod.movies ? 'live' : 'movies');
      var ch = L.byKey[S.get('last', '')];
      if (first && S.settings().autoplay && ch && L.allowed('live', ch.cat)) IP.player.live(ch, L.list('all'), 'All channels');
    }, function (e) {
      done();
      H.show('settings');
      UI.menu({
        title: 'Could not open ' + src.name, text: e.message,
        items: [{ label: 'Try again', fn: function () { IP.openSource(src, first); } }, { label: 'Edit the login', fn: function () { IP.screens.setup.edit = src; H.show('setup'); } }, { label: 'Close' }]
      });
    });
  };

  /* The layout is drawn at 1920x1080. On anything that is not a TV, scale it to the window. */
  function fit() {
    var a = document.getElementById('app'), b = a.parentNode, w = b.clientWidth, h = b.clientHeight, k = Math.min(w / 1920, h / 1080);
    a.style.transform = Math.abs(k - 1) < 0.002 ? '' : 'translate(' + (w - 1920 * k) / 2 + 'px,' + (h - 1080 * k) / 2 + 'px) scale(' + k + ')';
  }

  IP.start = function () {
    document.title = IP.brand.name;
    IP.platform.init();
    H.init();
    IP.player.init();
    UI.listen();
    fit();
    addEventListener('resize', fit);
    document.addEventListener('visibilitychange', function () { if (IP.platform.name === 'tizen') IP.player.visibility(document.hidden); });

    var soon = 0;
    function refresh() { clearTimeout(soon); soon = setTimeout(function () { H.refresh(); }, 50); }
    IP.on('epg', refresh);
    IP.on('library', refresh);
    IP.on('player', function () { var s = IP.screens[H.name]; if (s && s.preview && s.tick && !IP.player.full) s.tick(); });
    setInterval(function () {
      var s = IP.screens[H.name];
      if (s && s.tick && !IP.player.full && !UI.dialogOpen()) s.tick();
    }, 30000);
    setInterval(IP.reminders.check, 15000);
    setInterval(function () {
      if (!L.source || !navigator.onLine) return;
      if (L.updated && Date.now() - L.updated > U.DAY) L.reload()['catch'](function () { /* tried again next time */ });
      else L.refreshEpg(false);
    }, 30 * U.MIN);

    var src = S.source();
    if (src) IP.openSource(src, true); else H.show('setup');
  };
  IP.start();
})();
