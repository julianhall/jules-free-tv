/* Settings, and the forms for adding a provider. */
(function () {
  'use strict';
  var U = IP.util, S = IP.store, L = IP.lib, UI = IP.ui, H = IP.shell;

  IP.screens.settings = (function () {
    var X = {}, list, hint;
    X.build = function (el) {
      hint = U.el('div', 'hint');
      list = new UI.List({
        cls: 'results', h: 800, rowH: 80,
        render: function (c, r) { U.add(c, U.el('span', 'grow', r.label), U.el('em', '', r.value ? r.value() : '')); },
        onClick: function () { H.grab(); },
        onPick: function (r) { r.go(); }
      });
      U.add(el, U.el('h1', '', 'Settings'), hint, list.el);
    };
    function choice(label, key, opts, after) {
      function name() { var v = S.settings()[key]; for (var i = 0; i < opts.length; i++) if (opts[i][0] === v) return opts[i][1]; return String(v); }
      return {
        label: label, value: name, go: function () {
          var at = 0;
          UI.menu({
            title: label, items: opts.map(function (o, i) {
              var on = S.settings()[key] === o[0];
              if (on) at = i;
              return { label: o[1], on: on, fn: function () { S.setting(key, o[0]); if (after) after(); X.refresh(); } };
            }), index: at
          });
        }
      };
    }
    function rows() {
      var src = L.source, a = [];
      a.push({ label: 'Playlists', value: function () { return src ? src.name : 'None'; }, go: playlists });
      a.push({ label: 'Update channels now', value: function () { return L.updated ? U.dayLabel(L.updated) + ' ' + U.clock(L.updated) : ''; }, go: function () { UI.toast('Updating channels\u2026'); L.reload().then(function () { UI.toast(L.channels.length + ' channels updated.'); X.refresh(); }, function (e) { UI.toast(e.message); }); } });
      a.push({ label: 'Download the guide now', value: epgState, go: function () { L.refreshEpg(true).then(function (ok) { if (ok) UI.toast('The guide is up to date.'); else if (IP.epg.error) UI.toast(IP.epg.error); }); } });
      a.push(choice('Update the guide every', 'epgHours', [[6, '6 hours'], [12, '12 hours'], [24, '24 hours']]));
      a.push(choice('Days of guide to keep', 'epgDays', [[1, '1 day'], [2, '2 days'], [3, '3 days'], [5, '5 days'], [7, '7 days']], function () { L.refreshEpg(true); }));
      var sh = [];
      for (var i = -12; i <= 12; i++) sh.push([i, i ? (i > 0 ? '+' : '\u2212') + Math.abs(i) + (Math.abs(i) === 1 ? ' hour' : ' hours') : 'None']);
      a.push(choice('Shift guide times', 'epgShift', sh));
      a.push(choice('Restart a frozen stream after', 'stall', [[5, '5 seconds'], [8, '8 seconds'], [15, '15 seconds'], [30, '30 seconds']]));
      a.push(choice('Reload live TV after an interruption', 'reload', [[true, 'On'], [false, 'Off']]));
      if (L.api === 'xtream') a.push(choice('Live stream format', 'format', [['ts', 'MPEG-TS (faster channel changes)'], ['hls', 'HLS (steadier on slow networks)']]));
      a.push(choice('Buffer before playing', 'buffer', [[4, '4 seconds'], [5, '5 seconds'], [8, '8 seconds'], [12, '12 seconds']]));
      a.push(choice('When the app opens', 'autoplay', [[false, 'Show the channel list'], [true, 'Play the last channel']]));
      a.push({ label: 'Hide or lock categories', value: function () { return ''; }, go: function () { UI.unlock(types); } });
      a.push({ label: 'PIN', value: function () { return S.settings().pin ? 'On' : 'Off'; }, go: pin });
      a.push(choice('Movies and Series', 'showVod', [[true, 'Shown'], [false, 'Hidden']], function () { H.show('settings'); }));
      a.push(choice('Clock', 'clock24', [[true, '24-hour'], [false, '12-hour']]));
      a.push({ label: 'Playback log', value: function () { return ''; }, go: function () { UI.menu({ title: 'Playback log', text: IP.player.log.slice(-16).join('\n') || 'Nothing has played yet.', items: [{ label: 'Close' }] }); } });
      a.push({ label: 'About', value: function () { return 'Version ' + IP.brand.version; }, go: about });
      return a;
    }
    function epgState() {
      var E = IP.epg;
      if (E.busy) return 'Downloading' + (E.progress ? ' ' + (E.progress / 1048576).toFixed(1) + ' MB' : '\u2026');
      if (E.error) return 'Problem: ' + E.error;
      return E.updated ? U.dayLabel(E.updated) + ' ' + U.clock(E.updated) : 'Not downloaded yet';
    }
    function about() {
      var a = L.account, n = 0;
      L.channels.forEach(function (c) { if (IP.epg.has(c)) n++; });
      UI.menu({
        title: IP.brand.name, text: L.channels.length + ' channels, ' + n + ' with guide information.' +
          (a && a.expires ? '\nYour provider account runs until ' + new Date(a.expires).toDateString() + '.' : '') + (a && a.max ? '\nIt allows ' + a.max + (a.max === 1 ? ' stream' : ' streams') + ' at a time.' : ''),
        items: [{ label: 'Close' }]
      });
    }
    function pin() {
      function set() { UI.pin('Choose a PIN', function (p) { S.setting('pin', p); L.unlocked = false; UI.toast('PIN saved.'); X.refresh(); }); }
      if (!S.settings().pin) { set(); return; }
      UI.unlock(function () {
        UI.menu({ title: 'PIN', items: [{ label: 'Lock again now', fn: function () { L.unlocked = false; UI.toast('Locked categories need the PIN again.'); } }, { label: 'Change the PIN', fn: set }, { label: 'Turn the PIN off', fn: function () { S.setting('pin', ''); X.refresh(); } }] });
      });
    }
    function types() {
      UI.menu({ title: 'Hide or lock categories', items: [['live', 'Live TV'], ['movies', 'Movies'], ['series', 'Series']].map(function (t) { return { label: t[1], fn: function () { load(t[0], t[1]); } }; }) });
    }
    function load(type, name) {
      (type === 'live' ? Promise.resolve(L) : L.loadVod(type)).then(function (d) { cats(type, name, d.cats, 0); }, function (e) { UI.toast(e.message); });
    }
    function cats(type, name, all, at) {
      if (!all.length) { UI.toast('There are no categories here.'); return; }
      UI.menu({
        title: name, text: 'OK switches between shown, hidden and locked.', index: at, onBack: function () { X.refresh(); },
        items: all.map(function (c, i) {
          var st = L.catState(type, c.id);
          return {
            label: c.name, note: st === 'hidden' ? 'Hidden' : st === 'locked' ? 'Locked' : 'Shown', fn: function () {
              var next = st === '' ? 'hidden' : st === 'hidden' ? 'locked' : '';
              L.setCatState(type, c.id, next);
              if (next === 'locked' && !S.settings().pin) UI.toast('Set a PIN in Settings for locks to work.');
              cats(type, name, all, i);
            }
          };
        })
      });
    }
    function playlists() {
      UI.menu({
        title: 'Playlists', items: S.sources().map(function (s) {
          return { label: s.name, note: s.type === 'xtream' ? 'Xtream login' : s.type === 'm3u' ? 'M3U link' : 'Sample', on: L.source && s.id === L.source.id, fn: function () { one(s); } };
        }).concat([{ label: 'Add a playlist', fn: function () { H.show('setup'); } }])
      });
    }
    function one(s) {
      var a = [];
      if (!L.source || s.id !== L.source.id) a.push({ label: 'Switch to this playlist', fn: function () { IP.openSource(s); } });
      if (s.type !== 'demo') a.push({ label: 'Edit', fn: function () { IP.screens.setup.edit = s; H.show('setup'); } });
      a.push({
        label: 'Remove', fn: function () {
          UI.menu({ title: 'Remove ' + s.name + '?', items: [{ label: 'Keep it' }, { label: 'Remove', fn: function () {
            S.removeSource(s.id);
            var n = S.source();
            if (n && L.source && L.source.id !== s.id) { X.refresh(); return; }
            IP.player.stop();
            if (n) IP.openSource(n); else H.show('setup');
          } }] });
        }
      });
      UI.menu({ title: s.name, items: a });
    }
    X.refresh = function () { if (list) { var i = list.i; list.set(rows(), i); } };
    X.show = function () { hint.textContent = ''; X.refresh(); };
    X.tick = X.refresh;
    X.focus = function (on) { list.focus(on); };
    X.key = function (k) { return list.key(k) || k === 'up' || k === 'down'; };
    return X;
  })();

  /* Add or edit a provider. Also the welcome screen on first run. */
  IP.screens.setup = (function () {
    var X = { modal: true }, el, f = {}, type = 'xtream', order = [], at = 0, active = false, say, busy = false, editing = null, box, tabs, go, more;
    var FIELDS = {
      xtream: [['url', 'Server address', 'http://example.com:8080'], ['user', 'Username', ''], ['pass', 'Password', ''], ['name', 'Name (optional)', 'My provider'], ['epg', 'Guide address (optional)', 'Found automatically']],
      m3u: [['url', 'Playlist address', 'http://example.com/playlist.m3u'], ['name', 'Name (optional)', 'My playlist'], ['epg', 'Guide address (optional)', 'Found automatically if the playlist names one']]
    };
    X.build = function (e) { el = e; };
    function form() {
      U.clear(el); order = []; f = {};
      var left = U.el('div', 'welcome'), right = U.el('div', 'form');
      U.add(left, IP.logo(), U.el('p', '', editing ? 'Change the details of this playlist.' : 'Connect your IPTV provider with the login or the link they sent you. Channels and the guide download on their own.'), U.el('p', 'small', 'Typing is easier with the SmartThings app on your phone: open the TV there and its keyboard types here.'));
      tabs = new UI.Buttons('tabs');
      function tab(t, l) { return { label: l, on: type === t, fn: function () { var v = values(); type = t; form(); fill(v); at = 0; X.focus(true); } }; }
      tabs.set([tab('xtream', 'Username and password'), tab('m3u', 'M3U link')]);
      tabs.i = type === 'xtream' ? 0 : 1;
      box = U.el('div', 'fields');
      U.add(right, tabs.el, box);
      order.push(tabs);
      FIELDS[type].forEach(function (d) {
        var i = U.el('input', 'field' + (d[0] === 'pass' ? ' secret' : '')), w = { key: null };
        i.placeholder = d[2]; i.spellcheck = false; i.setAttribute('autocomplete', 'off'); i.setAttribute('autocapitalize', 'off');
        f[d[0]] = i;
        U.add(box, U.el('label', '', d[1]), i);
        w.focus = function (on) { U.toggle(i, 'focus', on); };
        w.key = function (k) { if (k === 'ok') { i.focus(); return true; } return false; };
        i.onfocus = function () { at = order.indexOf(w); X.focus(true); };
        i.onsubmitkey = function () { step(1); };
        order.push(w);
      });
      go = new UI.Buttons(); more = [{ label: editing ? 'Save' : 'Connect', fn: submit }];
      if (S.sources().length) more.push({ label: 'Cancel', fn: leave });
      else more.push({ label: 'Try it with sample channels', fn: demo });
      go.set(more);
      go.onClick = function () { at = order.indexOf(go); X.focus(true); };
      say = U.el('div', 'say');
      U.add(right, go.el, say);
      order.push(go);
      U.add(el, left, right);
    }
    function values() { var v = {}; for (var k in f) v[k] = f[k].value.trim(); return v; }
    function fill(v) { for (var k in f) if (v[k]) f[k].value = v[k]; }
    function step(d) { var n = at + d; if (n < 0 || n >= order.length) return; at = n; X.focus(true); }
    function leave() { editing = null; X.edit = null; H.show('settings'); }
    function demo() { var s = { id: 'demo', type: 'demo', name: 'Sample channels' }; S.saveSource(s); IP.openSource(s); }
    function submit() {
      if (busy) return;
      var v = values();
      if (!v.url) { say.textContent = 'Enter the address first.'; return; }
      if (type === 'xtream' && (!v.user || !v.pass)) { say.textContent = 'Enter the username and password.'; return; }
      if (!/^https?:\/\//i.test(v.url)) v.url = 'http://' + v.url;
      var m = type === 'm3u' ? IP.m3u.asXtream(v.url) : null, host = /^https?:\/\/([^/:?]+)/i.exec(v.url);
      var s = { id: editing ? editing.id : 's' + Date.now().toString(36), type: type, name: v.name || (host ? host[1] : 'My playlist'), url: v.url, user: v.user || '', pass: v.pass || '', epg: v.epg || '' };
      busy = true; say.textContent = 'Connecting\u2026';
      L.fetch(s, function (t) { say.textContent = t; }).then(function (d) {
        busy = false;
        S.saveSource(s); X.edit = null; editing = null;
        L.adopt(s, d);
        UI.toast(d.channels.length + ' channels added' + (m && d.api === 'xtream' ? ', with movies and series.' : '.'));
        H.show(d.channels.length ? 'live' : 'movies');
      }, function (e) { busy = false; say.textContent = e.message; });
    }
    X.show = function () {
      editing = X.edit || null;
      type = editing ? editing.type : 'xtream';
      form();
      if (editing) fill(editing);
      at = editing ? 1 : 0; say.textContent = '';
    };
    X.focus = function (on) { active = on; order.forEach(function (o, i) { o.focus(active && i === at); }); };
    X.key = function (k) {
      if (order[at].key(k)) return true;
      if (k === 'down') step(1);
      else if (k === 'up') step(-1);
      else if (k === 'back') {
        if (S.sources().length) leave();
        else UI.menu({ title: 'Close ' + IP.brand.name + '?', items: [{ label: 'Stay here' }, { label: 'Close the app', fn: IP.platform.exit }] });
      }
      return true;
    };
    return X;
  })();
})();
