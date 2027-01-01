/* The shell (menu on the left, one screen on the right) and the Live, Movies, Series and Search screens. */
(function () {
  'use strict';
  var U = IP.util, S = IP.store, L = IP.lib, UI = IP.ui, screens = IP.screens = {};
  var H = IP.shell = { zone: 'nav', name: '' }, nav, main, root;
  var ICON = {
    live: 'M3 6h18v12H3zM8 21h8M8 2l4 4 4-4', guide: 'M3 5h18v15H3zM3 10h18M9 10v10M9 15h12', movies: 'M3 5h18v14H3zM7 5v14M17 5v14M3 12h4M17 12h4',
    series: 'M5 8h14v12H5zM7 5h10M9 2h6', search: 'M10 4a6 6 0 1 0 0 12a6 6 0 0 0 0-12M15 15l6 6', settings: 'M4 7h9M17 7h3M4 17h3M11 17h9M15 4v6M9 14v6'
  };
  var NAV = [['live', 'Live TV'], ['guide', 'Guide'], ['movies', 'Movies'], ['series', 'Series'], ['search', 'Search'], ['settings', 'Settings']];

  function icon(n) {
    var ns = 'http://www.w3.org/2000/svg', s = document.createElementNS(ns, 'svg'), p = document.createElementNS(ns, 'path');
    s.setAttribute('viewBox', '0 0 24 24'); p.setAttribute('d', ICON[n]); s.appendChild(p);
    return s;
  }
  IP.logo = function () {
    var b = U.el('div', 'brand'), s = U.el('div', 'stripes');
    for (var i = 0; i < 4; i++) s.appendChild(U.el('i', 's' + i));
    return U.add(b, U.el('strong', '', IP.brand.first), U.el('span', '', IP.brand.rest), s);
  };

  H.init = function () {
    root = document.getElementById('shell');
    var side = U.el('div', 'nav');
    side.appendChild(IP.logo());
    nav = new UI.List({
      h: 600, rowH: 84,
      render: function (c, it) { U.add(c, icon(it[0]), U.el('span', '', it[1])); U.toggle(c, 'here', it[0] === H.name); },
      onClick: function () { setZone('nav'); },
      onPick: function (it) { H.show(it[0]); setZone('main'); }
    });
    H.clock = U.el('div', 'clock');
    U.add(side, nav.el, H.clock);
    main = U.el('div', 'main');
    U.add(root, side, main);
    function tick() { H.clock.textContent = U.clock(Date.now()); }
    tick(); setInterval(tick, 5000);
  };
  function items() { return NAV.filter(function (n) { return S.settings().showVod || (n[0] !== 'movies' && n[0] !== 'series'); }); }
  function setZone(z) {
    H.zone = z;
    nav.focus(z === 'nav');
    var s = screens[H.name];
    if (s) s.focus(z === 'main');
  }
  H.zoneTo = setZone;
  H.grab = function () { if (H.zone !== 'main') setZone('main'); };
  H.show = function (name) {
    var old = screens[H.name], s = screens[name];
    if (old && old.hide && old !== s) old.hide();
    H.name = name;
    var a = items(), i;
    for (i = 0; i < a.length; i++) if (a[i][0] === name) break;
    U.toggle(root, 'bare', i === a.length);
    if (!s.el) { s.el = U.el('div', 'screen ' + name); s.build(s.el); }
    U.clear(main).appendChild(s.el);
    if (!s.preview && IP.player.cur) IP.player.stop();
    s.show();
    nav.set(a, Math.min(i, a.length - 1));
    setZone('main');
    IP.player.place();
  };
  /* Called when full-screen playback ends. */
  H.resume = function () { var s = screens[H.name]; if (s) { s.show(true); setZone('main'); } };
  H.preview = function () {
    var s = screens[H.name];
    return s && s.preview && s.el && s.el.parentNode ? s.preview : null;
  };
  H.key = function (k) {
    var s = screens[H.name];
    if (!s) return;
    if (k === 'guide' && !s.modal) { H.show('guide'); return; }
    if (k === 'search' && !s.modal) { H.show('search'); return; }
    if (H.zone === 'nav') {
      if (k === 'back') {
        UI.menu({ title: 'Close ' + IP.brand.name + '?', items: [{ label: 'Keep watching' }, { label: 'Close the app', fn: function () { IP.player.stop(); IP.platform.exit(); } }] });
      } else if (k === 'right') setZone('main');
      else if (k === 'up' || k === 'down') nav.key(k);
      else if (k === 'ok') { H.show(nav.item()[0]); }
      return;
    }
    if (k === 'stop' && IP.player.cur) { IP.player.stop(); return; }
    if (k === 'playpause' && IP.player.cur) { IP.player.pause(!IP.player.paused); return; }
    if (s.key(k)) return;
    if ((k === 'left' || k === 'back') && !s.modal) setZone('nav');
  };
  H.hole = function (r, origin) {
    var h = U.el('div', 'hole');
    h.style.left = r[0] - origin[0] + 'px'; h.style.top = r[1] - origin[1] + 'px'; h.style.width = r[2] + 'px'; h.style.height = r[3] + 'px';
    h.onclick = function () { if (IP.player.cur) IP.player.live(IP.player.cur.ch); };
    return h;
  };
  H.fillHole = function (h) {
    var c = IP.player.cur;
    U.toggle(h, 'on', !!c);
    U.clear(h);
    if (!c) h.appendChild(U.el('span', '', 'Nothing playing'));
    else if (IP.player.status !== 'playing') h.appendChild(U.el('span', '', IP.player.status === 'waiting' ? 'Restarting\u2026' : 'Loading\u2026'));
  };

  /* ---- shared rows ---- */
  IP.rows = {
    channel: function (c, ch) {
      var now = Date.now(), p = IP.epg.at(ch, now), m = U.el('div', 'grow');
      U.add(m, U.el('div', 'name', ch.name), U.el('div', 'now', p ? p.title : ''));
      U.add(c, U.el('span', 'no', ch.num), UI.image('logo', ch.logo, ch.name), m);
      if (S.isFav(ch.key)) c.appendChild(U.el('span', 'star', '\u2605'));
      if (p) c.appendChild(UI.progress((now - p.start) / (p.stop - p.start)));
    },
    category: function (c, it) { U.add(c, U.el('span', 'grow', it.name), it.locked ? U.el('em', '', 'Locked') : it.count !== undefined ? U.el('em', '', it.count) : null); }
  };
  function catRows(type, cats, count) {
    return L.visibleCats(type, cats).map(function (c) {
      var locked = L.catState(type, c.id) === 'locked' && !L.unlocked;
      return { id: c.id, name: c.name, locked: locked, count: locked ? undefined : count[c.id] || 0 };
    });
  }
  function tally(items) { var n = {}; items.forEach(function (i) { n[i.cat] = (n[i.cat] || 0) + 1; }); return n; }
  function when(p) { return U.dayLabel(p.start) + ', ' + U.clock(p.start) + ' \u2013 ' + U.clock(p.stop); }
  IP.when = when;

  /* Actions for one programme; used by Live, Guide and Search. */
  IP.programmeMenu = function (ch, p, from, name) {
    var now = Date.now(), a = [], live = p && p.start <= now && p.stop > now;
    if (!p || live || p.start > now) a.push({ label: p && !live ? 'Watch ' + ch.name + ' now' : 'Watch', fn: function () { IP.player.live(ch, from, name); } });
    if (L.canArchive(ch, p)) a.unshift({ label: live ? 'Watch from the start' : 'Watch this again', fn: function () { IP.player.archive(ch, p); } });
    if (live) a.reverse();
    if (p && p.start > now) {
      var on = IP.reminders.has(ch, p);
      a.unshift({ label: on ? 'Cancel reminder' : 'Remind me when it starts', fn: function () { IP.reminders.toggle(ch, p); UI.toast(on ? 'Reminder cancelled.' : 'You will get a reminder if the app is open.'); IP.shell.refresh(); } });
    }
    if (!a.length) a.push({ label: 'Watch ' + ch.name + ' now', fn: function () { IP.player.live(ch, from, name); } });
    a.push({ label: S.isFav(ch.key) ? 'Remove channel from favorites' : 'Add channel to favorites', fn: function () { S.toggleFav(ch.key); IP.shell.refresh(); } });
    UI.menu({ title: p ? p.title : ch.name, text: p ? when(p) + (p.cat ? ' \u00b7 ' + p.cat : '') + (p.desc ? '\n' + p.desc : '') : 'No guide information.', items: a });
  };
  H.refresh = function () { var s = screens[H.name]; if (s && s.refresh && !IP.player.full) s.refresh(); };
  IP.reminders = {
    id: function (ch, p) { return ch.key + '@' + p.start; },
    has: function (ch, p) { var id = this.id(ch, p); return S.get('remind', []).some(function (r) { return r.id === id; }); },
    toggle: function (ch, p) {
      var id = this.id(ch, p), a = S.get('remind', []), b = a.filter(function (r) { return r.id !== id; });
      if (b.length === a.length) b.push({ id: id, key: ch.key, start: p.start, title: p.title, name: ch.name });
      S.set('remind', b);
    },
    check: function () {
      var now = Date.now(), a = S.get('remind', []), due = a.filter(function (r) { return r.start - now < 60000; });
      if (!due.length) return;
      S.set('remind', a.filter(function (r) { return r.start - now >= 60000; }));
      due.forEach(function (r) {
        var ch = L.byKey && L.byKey[r.key];
        if (!ch || now - r.start > 10 * U.MIN) return;
        UI.menu({ title: r.title, text: 'Starts at ' + U.clock(r.start) + ' on ' + r.name, items: [{ label: 'Watch', fn: function () { IP.player.live(ch, L.list('all'), 'All channels'); } }, { label: 'Dismiss' }] });
      });
    }
  };

  /* ---- Live TV ---- */
  screens.live = (function () {
    var X = { preview: [1284, 40, 596, 335] }, cats, chans, acts, detail, hole, text, zone = 'chans', cat = 'all', gate;
    X.build = function (el) {
      cats = new UI.List({
        cls: 'cats', w: 360, h: 1000, rowH: 68, render: IP.rows.category,
        onClick: function () { H.grab(); to('cats'); },
        onMove: function (c) { clearTimeout(gate); gate = setTimeout(function () { open(c); }, 140); },
        onPick: function (c) { clearTimeout(gate); pick(c); }
      });
      chans = new UI.List({
        cls: 'chan', w: 680, h: 1000, rowH: 100, render: IP.rows.channel,
        onClick: function () { H.grab(); to('chans'); },
        onMove: info,
        onPick: function (ch) { IP.player.live(ch, chans.items, L.catName(cat)); }
      });
      detail = U.el('div', 'detail');
      hole = H.hole(X.preview, [1240, 0]);
      text = U.el('div', 'about');
      acts = new UI.Buttons('stack'); acts.vertical = true;
      acts.onClick = function () { H.grab(); to('acts'); };
      U.add(detail, hole, U.add(U.el('div', 'below'), text, acts.el));
      U.add(el, cats.el, chans.el, detail);
    };
    function to(z) { zone = z; X.focus(H.zone === 'main'); }
    function open(c) {
      cat = c.id;
      S.set('cat', cat);
      chans.set(c.locked ? [] : L.list(cat), 0);
      info();
    }
    function pick(c) {
      function go() { open({ id: c.id }); if (chans.items.length) to('chans'); }
      if (!c.locked) { go(); return; }
      UI.unlock(function () { X.refresh(); go(); });
    }
    function info() {
      var ch = chans.item(), now = Date.now();
      H.fillHole(hole);
      U.clear(text);
      if (!ch) {
        var c = cats.item();
        text.appendChild(U.el('p', '', c && c.locked ? 'This category is locked. Press OK to enter your PIN.' :
          cat === 'fav' ? 'Choose a channel, press Right, then Add to favorites.' : 'No channels here.'));
        acts.set([]);
        return;
      }
      var p = IP.epg.at(ch, now);
      U.add(text, U.el('h2', '', ch.name));
      if (p) U.add(text, U.el('h3', '', p.title), U.el('div', 'times', U.clock(p.start) + ' \u2013 ' + U.clock(p.stop)), U.el('p', 'desc', p.desc));
      else text.appendChild(U.el('p', '', IP.epg.busy ? 'The guide is downloading.' : 'No guide information for this channel.'));
      IP.epg.range(ch, p ? p.stop : now, now + 12 * U.HOUR).slice(0, 2).forEach(function (n) {
        U.add(text, U.add(U.el('div', 'later'), U.el('span', '', U.clock(n.start)), U.el('b', '', n.title)));
      });
      var a = [
        { label: 'Watch', fn: function () { IP.player.live(ch, chans.items, L.catName(cat)); } },
        { label: S.isFav(ch.key) ? 'Remove from favorites' : 'Add to favorites', fn: function () { S.toggleFav(ch.key); X.refresh(); } },
        { label: 'Show in guide', fn: function () { IP.screens.guide.goTo(ch, cat); } }
      ];
      if (L.canArchive(ch, p)) a.splice(1, 0, { label: 'Watch from the start', fn: function () { IP.player.archive(ch, p); } });
      acts.set(a);
      clearTimeout(X.t);
      X.t = setTimeout(function () { IP.epg.fetchShort(L.source, ch); }, 500);
    }
    X.refresh = function () {
      var n = tally(L.list('all')), rows = [
        { id: 'fav', name: 'Favorites', count: L.list('fav').length }, { id: 'recent', name: 'Recently watched', count: L.list('recent').length },
        { id: 'all', name: 'All channels', count: L.list('all').length }
      ].concat(catRows('live', L.cats, n)), i;
      for (i = 0; i < rows.length; i++) if (rows[i].id === cat) break;
      if (i === rows.length) { i = 2; cat = 'all'; }
      cats.set(rows, i);
      var keep = chans.item(), l = rows[i].locked ? [] : L.list(cat), k = keep ? l.indexOf(keep) : -1;
      if (k < 0) k = Math.min(chans.i, l.length - 1);
      chans.set(l, k);
      if (!l.length && zone !== 'cats') zone = 'cats';
      X.focus(H.zone === 'main');
      info();
    };
    X.show = function (back) {
      if (!back) cat = S.get('cat', 'all');
      X.refresh();
      var cur = IP.player.cur, i = cur && cur.ch ? chans.items.indexOf(cur.ch) : -1;
      if (i >= 0) { chans.set(chans.items, i); info(); }
      if (chans.items.length && zone === 'acts') zone = 'chans';
      if (chans.items.length && !back) zone = 'chans';
    };
    X.focus = function (on) { cats.focus(on && zone === 'cats'); chans.focus(on && zone === 'chans'); acts.focus(on && zone === 'acts'); };
    X.key = function (k) {
      if (zone === 'cats') {
        if (k === 'right') { if (cats.item().locked) cats.key('ok'); else if (chans.items.length) to('chans'); return true; }
        return cats.key(k) || k === 'up' || k === 'down';
      }
      if (zone === 'chans') {
        if (k === 'left') { to('cats'); return true; }
        if (k === 'back') { to('cats'); return true; }
        if (k === 'right') { acts.i = 0; to('acts'); return true; }
        if (k === 'info') { IP.programmeMenu(chans.item(), IP.epg.at(chans.item(), Date.now()), chans.items, L.catName(cat)); return true; }
        if (k === 'yellow') { S.toggleFav(chans.item().key); X.refresh(); return true; }
        return chans.key(k) || k === 'up' || k === 'down';
      }
      if (k === 'left' || k === 'back') { to('chans'); return true; }
      acts.key(k);
      return true;
    };
    X.tick = info;
    return X;
  })();

  /* ---- Movies and Series ---- */
  function vodScreen(kind) {
    var X = {}, el, cats, grid, page, zone = 'cats', all = { cats: [], items: [] }, msg, busy, gate;
    X.build = function (e) {
      el = e;
      cats = new UI.List({
        cls: 'cats', w: 360, h: 1000, rowH: 68, render: IP.rows.category,
        onClick: function () { H.grab(); to('cats'); },
        onMove: function (c) { clearTimeout(gate); gate = setTimeout(function () { open(c); }, 160); },
        onPick: function (c) {
          clearTimeout(gate);
          function go() { open(c); if (grid.items.length) to('grid'); }
          if (c.locked) UI.unlock(function () { c.locked = false; go(); }); else go();
        }
      });
      grid = new UI.List({
        cls: 'grid', w: 1290, h: 990, rowH: 495, cols: 5,
        render: function (c, it) {
          var d = S.resumeOf(it.key || L.vodKey(kind, it));
          U.add(c, UI.image('poster', it.poster, it.name || it.title), U.el('div', 'name', it.name || it.title));
          if (d && d.d) c.appendChild(UI.progress(d.t / d.d));
        },
        onClick: function () { H.grab(); to('grid'); },
        onPick: function (it) { if (it.url && it.key) resume(it); else openPage(it); }
      });
      msg = U.el('div', 'empty');
      U.add(el, cats.el, grid.el, msg);
    };
    function to(z) { zone = z; X.focus(H.zone === 'main'); }
    function say(t) { msg.textContent = t; msg.style.display = t ? 'block' : 'none'; }
    function continuing() {
      return S.get('resume', []).filter(function (r) { return r.key.indexOf(L.source.id + ':' + (kind === 'movies' ? 'movies' : 'episode') + ':') === 0; })
        .map(function (r) { return r.item; });
    }
    function favs() {
      var f = {};
      S.get('favs', []).forEach(function (k) { f[k] = 1; });
      return all.items.filter(function (i) { return f[L.vodKey(kind, i)] && L.allowed(kind, i.cat); });
    }
    function open(c) {
      X.cat = c.id;
      var l = c.locked ? [] : c.id === 'cont' ? continuing() : c.id === 'fav' ? favs() :
        all.items.filter(function (i) { return (c.id === 'all' || i.cat === c.id) && L.allowed(kind, i.cat); });
      grid.set(l, 0);
      say(l.length ? '' : c.locked ? 'This category is locked. Press OK to enter your PIN.' : c.id === 'cont' ? 'Anything you start watching appears here.' : 'Nothing here yet.');
    }
    X.refresh = function () {
      if (busy) return;
      var ok = all.items.filter(function (i) { return L.allowed(kind, i.cat); });
      var rows = [{ id: 'cont', name: 'Continue watching', count: continuing().length }, { id: 'fav', name: 'Favorites', count: favs().length }, { id: 'all', name: 'Everything', count: ok.length }]
        .concat(catRows(kind, all.cats, tally(ok))), i;
      for (i = 0; i < rows.length; i++) if (rows[i].id === X.cat) break;
      if (i === rows.length) i = 2;
      var at = grid.i;
      cats.set(rows, i); open(rows[i]);
      if (at < grid.items.length) grid.set(grid.items, at);
    };
    X.show = function (back) {
      if (back) { X.refresh(); return; }
      closePage(); zone = 'cats'; busy = true; X.cat = X.cat || 'all';
      cats.set([], 0); grid.set([], 0); say('Loading\u2026');
      var src = L.source;
      L.loadVod(kind).then(function (d) {
        if (src !== L.source) return;
        busy = false; all = d; say('');
        if (!d.items.length) { say('This playlist has no ' + kind + '.'); return; }
        X.refresh();
        if (H.name === kind && H.zone === 'main') to('grid');
      }, function (e) { busy = false; say(e.message + ' Choose ' + (kind === 'movies' ? 'Movies' : 'Series') + ' again to retry.'); });
    };
    X.focus = function (on) { cats.focus(on && zone === 'cats'); grid.focus(on && zone === 'grid'); if (page) page.focus(on); };
    X.openItem = function (it) { openPage(it); };

    function resume(item) {
      var r = S.resumeOf(item.key);
      if (!r) { IP.player.vod(item); return; }
      UI.menu({ title: item.title, text: item.sub, items: [{ label: 'Resume from ' + U.dur(r.t), fn: function () { IP.player.vod(item, r.t); } }, { label: 'Play from the start', fn: function () { IP.player.vod(item); } }] });
    }
    function closePage() { if (page) { el.removeChild(page.el); page = null; X.modal = false; } }
    function openPage(it) {
      closePage();
      var key = L.vodKey(kind, it), b = new UI.Buttons(), eps = null, seasons = null, pz = 'btn', box = U.el('div', 'page'), info = U.el('div', 'grow'), facts = U.el('div', 'facts'), plot = U.el('p', 'desc'), extra = U.el('div', 'episodes'), data = [];
      U.add(info, U.el('h1', '', it.name), facts, plot, b.el, extra);
      U.add(box, UI.image('poster', it.poster, it.name), info);
      el.appendChild(box);
      UI.loadImages(box);
      page = { el: box, focus: function (on) { b.focus(on && pz === 'btn'); if (seasons) { seasons.focus(on && pz === 'sea'); eps.focus(on && pz === 'eps'); } } };
      X.modal = true;
      function describe(d) {
        facts.textContent = [d.year || it.year, d.genre || it.genre, d.duration || it.duration ? Math.round((d.duration || it.duration) / 60000) + ' min' : '', it.rating ? '\u2605 ' + (+it.rating).toFixed(1) : ''].filter(Boolean).join('  \u00b7  ');
        plot.textContent = d.plot || it.plot || '';
        if (d.cast) plot.textContent += '\nWith ' + d.cast;
      }
      function buttons() {
        var a = [], r;
        if (kind === 'movies') {
          var item = { key: key, title: it.name, poster: it.poster, ua: it.ua, url: it.url || IP.xtream.movieUrl(L.login, it.id, it.ext) };
          r = S.resumeOf(key);
          if (r) a.push({ label: 'Resume from ' + U.dur(r.t), fn: function () { IP.player.vod(item, r.t); } });
          a.push({ label: r ? 'Play from the start' : 'Play', fn: function () { IP.player.vod(item); } });
        } else if (data.length) {
          var last = S.get('lastEp', {})[key], n = 0;
          data.forEach(function (e, i) { if (e.id === last) n = i; });
          a.push({ label: (last ? 'Continue' : 'Play') + ' S' + data[n].season + ' E' + data[n].num, fn: function () { playEpisode(n); } });
        }
        a.push({ label: S.isFav(key) ? 'Remove from favorites' : 'Add to favorites', fn: function () { S.toggleFav(key); buttons(); } });
        b.set(a);
      }
      function episode(n) {
        var e = data[n];
        if (!e) return null;
        return {
          key: L.source.id + ':episode:' + e.id, title: e.title, name: it.name, sub: it.name + ' \u00b7 S' + e.season + ' E' + e.num, poster: it.poster, ua: e.ua,
          url: e.url || IP.xtream.episodeUrl(L.login, e.id, e.ext),
          next: function () { var x = episode(n + 1); if (x) mark(n + 1); return x; }
        };
      }
      function mark(n) { var m = S.get('lastEp', {}); m[key] = data[n].id; S.set('lastEp', m); }
      function playEpisode(n) { mark(n); resume(episode(n)); }
      function episodes(list) {
        if (!page || page.el !== box) return;
        data = list.slice().sort(function (x, y) { return x.season - y.season || x.num - y.num; });
        U.clear(extra);
        if (!data.length) { extra.textContent = 'No episodes were found.'; return; }
        var nums = [];
        data.forEach(function (e) { if (nums.indexOf(e.season) < 0) nums.push(e.season); });
        eps = new UI.List({
          cls: 'eps', w: 900, h: 420, rowH: 70,
          render: function (c, e) {
            var r = S.resumeOf(L.source.id + ':episode:' + e.id);
            U.add(c, U.el('span', 'no', e.num), U.el('span', 'grow', e.title), r ? U.el('em', '', U.dur(r.t)) : null);
          },
          onClick: function () { pz = 'eps'; page.focus(true); },
          onPick: function (e) { playEpisode(data.indexOf(e)); }
        });
        function season(n) { eps.set(data.filter(function (e) { return e.season === n; }), 0); }
        seasons = new UI.List({ cls: 'cats', w: 220, h: 420, rowH: 70, render: function (c, n) { c.appendChild(U.el('span', 'grow', 'Season ' + n)); }, onMove: season, onPick: function (n) { season(n); pz = 'eps'; page.focus(true); }, onClick: function () { pz = 'sea'; page.focus(true); } });
        U.add(extra, seasons.el, eps.el);
        seasons.set(nums, 0); season(nums[0]);
        buttons();
      }
      describe({});
      buttons();
      if (kind === 'movies' && L.api === 'xtream') IP.xtream.movieInfo(L.login, it.id).then(describe, function () { /* details are optional */ });
      if (kind === 'series') {
        if (it.episodes) episodes(it.episodes);
        else { extra.textContent = 'Loading episodes\u2026'; IP.xtream.episodes(L.login, it.id).then(episodes, function (e) { extra.textContent = e.message; }); }
      }
      page.refresh = buttons;
      page.key = function (k) {
        if (k === 'back') { closePage(); X.focus(true); return; }
        if (pz === 'btn') { if (k === 'down' && seasons) pz = 'eps'; else b.key(k); }
        else if (pz === 'eps') { if (k === 'left') pz = 'sea'; else if (k === 'up' && eps.i === 0) pz = 'btn'; else eps.key(k); }
        else if (k === 'right') pz = 'eps';
        else if (k === 'up' && seasons.i === 0) pz = 'btn';
        else seasons.key(k);
        if (page) page.focus(true);
      };
      page.focus(true);
    }
    X.key = function (k) {
      if (page) { page.key(k); return true; }
      if (zone === 'cats') {
        if (k === 'right') { if (cats.item() && cats.item().locked) cats.key('ok'); else if (grid.items.length) to('grid'); return true; }
        return cats.key(k) || k === 'up' || k === 'down';
      }
      if (grid.key(k)) return true;
      if (k === 'left' || k === 'back') to('cats');
      return true;
    };
    var base = X.refresh;
    X.refresh = function () { base(); if (page) page.refresh(); };
    return X;
  }
  screens.movies = vodScreen('movies');
  screens.series = vodScreen('series');

  /* ---- Search ---- */
  screens.search = (function () {
    var X = {}, input, list, note, zone = 'input', t;
    X.build = function (el) {
      input = U.el('input', 'field');
      input.placeholder = 'Channels, programmes, movies, series';
      input.oninput = function () { clearTimeout(t); t = setTimeout(run, 350); };
      input.onsubmitkey = function () { run(); if (list.items.length) to('list'); };
      input.onfocus = function () { H.grab(); zone = 'input'; list.focus(false); };
      note = U.el('div', 'hint');
      list = new UI.List({
        cls: 'results', h: 800, rowH: 80,
        render: function (c, r) { U.add(c, U.el('span', 'kind', r.type), U.el('span', 'grow', r.label), U.el('em', '', r.note || '')); },
        onClick: function () { H.grab(); to('list'); },
        onPick: function (r) { r.go(); }
      });
      U.add(el, U.el('h1', '', 'Search'), input, note, list.el);
    };
    function to(z) { zone = z; X.focus(H.zone === 'main'); }
    function run() {
      var q = input.value.trim().toLowerCase(), out = [];
      if (q.length < 2) { note.textContent = 'Type at least two letters.'; list.set([], 0); return; }
      var all = L.list('all');
      all.filter(function (c) { return c.name.toLowerCase().indexOf(q) >= 0; }).slice(0, 40).forEach(function (c) {
        var p = IP.epg.at(c, Date.now());
        out.push({ type: 'Channel', label: c.name, note: p ? p.title : '', go: function () { IP.player.live(c, all, 'All channels'); } });
      });
      IP.epg.search(q, all, 40).sort(function (a, b) { return a.p.start - b.p.start; }).forEach(function (r) {
        out.push({ type: 'Programme', label: r.p.title, note: r.ch.name + ' \u00b7 ' + U.dayLabel(r.p.start) + ' ' + U.clock(r.p.start), go: function () { IP.programmeMenu(r.ch, r.p, all, 'All channels'); } });
      });
      ['movies', 'series'].forEach(function (k) {
        if (!L.vod[k] || !S.settings().showVod) return;
        L.vod[k].items.filter(function (i) { return i.name.toLowerCase().indexOf(q) >= 0 && L.allowed(k, i.cat); }).slice(0, 40).forEach(function (i) {
          out.push({ type: k === 'movies' ? 'Movie' : 'Series', label: i.name, note: i.year || '', go: function () { H.show(k); setTimeout(function () { screens[k].openItem(i); }, 60); } });
        });
      });
      note.textContent = out.length ? out.length + ' results' : 'Nothing matches \u201c' + input.value.trim() + '\u201d.';
      list.set(out, 0);
    }
    X.show = function (back) {
      if (back) return;
      zone = list.items.length ? 'list' : 'input';
      if (!note.textContent) note.textContent = 'Press OK to type.';
      if (S.settings().showVod) ['movies', 'series'].forEach(function (k) { L.loadVod(k)['catch'](function () { /* search still covers live TV */ }); });
    };
    X.hide = function () { input.blur(); };
    X.focus = function (on) { U.toggle(input, 'focus', on && zone === 'input'); list.focus(on && zone === 'list'); };
    X.key = function (k) {
      if (zone === 'input') {
        if (k === 'ok') { input.focus(); return true; }
        if (k === 'down') { if (list.items.length) to('list'); return true; }
        return k === 'up';
      }
      if (list.key(k)) return true;
      if (k === 'up') { to('input'); return true; }
      return k === 'down';
    };
    return X;
  })();
})();
