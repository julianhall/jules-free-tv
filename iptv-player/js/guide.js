/* The channel guide: channels down the side, time across the top. */
(function () {
  'use strict';
  var U = IP.util, L = IP.lib, UI = IP.ui, H = IP.shell, E = IP.epg;
  var ROWS = 8, ROW_H = 78, LEFT = 340, SPAN = 150, WIDTH = 1324, PX = WIDTH / SPAN, SLOT = 30 * U.MIN;
  var G = IP.screens.guide = { preview: [1400, 40, 480, 270] };
  var head, body, times, hole, about, state, cat = 'all', list = [], row = 0, top = 0, t = 0, from = 0, onName = false, active = false;

  G.build = function (el) {
    var upper = U.el('div', 'upper');
    hole = H.hole(G.preview, [200, 0]);
    about = U.el('div', 'about');
    U.add(upper, hole, about);
    head = U.el('div', 'timeline'); times = U.el('div', 'slots'); state = U.el('div', 'daycat');
    U.add(head, state, times);
    body = U.el('div', 'rows');
    body.addEventListener('wheel', function (e) { move(e.deltaY > 0 ? 1 : -1); });
    U.add(el, upper, head, body);
  };
  function slot(ms) { return Math.floor(ms / SLOT) * SLOT; }
  function setChannels(c, ch) {
    cat = c; list = L.list(cat);
    if (!list.length) { cat = 'all'; list = L.list('all'); }
    row = Math.max(0, ch ? list.indexOf(ch) : 0);
    top = Math.max(0, row - 2);
  }
  function jump(ms) { from = slot(ms); t = ms; onName = false; }
  G.goTo = function (ch, c) { G.want = { ch: ch, cat: c }; H.show('guide'); };
  G.show = function (back) {
    var cur = IP.player.cur, ch = G.want ? G.want.ch : cur && cur.ch ? cur.ch : list[row];
    setChannels(G.want ? G.want.cat : back || list.length ? cat : IP.store.get('cat', 'all'), ch);
    G.want = null;
    if (!back || Math.abs(t - Date.now()) > 3 * U.HOUR) jump(Date.now());
    draw();
  };
  G.refresh = function () { var ch = list[row]; setChannels(cat, ch); draw(); };
  G.focus = function (on) { active = on; if (head) draw(); };
  G.tick = function () { draw(); };

  /* Programmes across the visible span, with gaps filled so focus always has somewhere to land. */
  function cells(ch, a, b) {
    var out = [], at = a, p = E.range(ch, a, b);
    function gap(to) { while (at < to) { var e = Math.min(to, slot(at) + 2 * SLOT); out.push({ start: at, stop: e, blank: true }); at = e; } }
    p.forEach(function (x) { if (x.start > at) gap(x.start); out.push(x); at = x.stop; });
    gap(b);
    return out;
  }
  function current() {
    var ch = list[row];
    if (!ch) return null;
    return cells(ch, slot(t), slot(t) + SLOT).filter(function (c) { return c.start <= t && c.stop > t; })[0] || null;
  }
  function draw() {
    var now = Date.now(), end = from + SPAN * U.MIN, i;
    H.fillHole(hole);
    top = U.clamp(top, Math.max(0, row - ROWS + 1), row);
    state.textContent = U.dayLabel(from + U.HOUR);
    U.clear(times);
    for (i = 0; i < SPAN / 30; i++) { var s = U.el('span', '', U.clock(from + i * SLOT)); s.style.left = i * 30 * PX + 'px'; times.appendChild(s); }
    U.clear(body);
    if (!list.length) { body.appendChild(U.el('div', 'empty', 'No channels yet.')); return; }
    for (i = top; i < Math.min(list.length, top + ROWS); i++) body.appendChild(line(list[i], i, now, end));
    if (now >= from && now < end) { var n = U.el('div', 'nowline'); n.style.left = LEFT + (now - from) / U.MIN * PX + 'px'; n.style.height = Math.min(ROWS, list.length - top) * ROW_H + 'px'; body.appendChild(n); }
    describe(now);
    UI.loadImages(body);
  }
  function line(ch, i, now, end) {
    var r = U.el('div', 'line'), c = U.el('div', 'who' + (i === row && onName ? (active ? ' focus' : ' sel') : ''));
    U.add(c, U.el('span', 'no', ch.num), UI.image('logo', ch.logo, ch.name), U.el('span', 'grow', ch.name));
    c.onclick = function () { H.grab(); row = i; onName = true; draw(); G.key('ok'); };
    r.appendChild(c);
    cells(ch, from, end).forEach(function (p) {
      var a = Math.max(p.start, from), b = Math.min(p.stop, end), on = i === row && !onName && p.start <= t && p.stop > t;
      var d = U.el('div', 'prog' + (p.blank ? ' blank' : '') + (p.stop <= now ? ' past' : p.start <= now && !p.blank ? ' live' : '') + (on ? (active ? ' focus' : ' sel') : ''));
      d.style.left = LEFT + (a - from) / U.MIN * PX + 'px';
      d.style.width = Math.max(4, (b - a) / U.MIN * PX - 4) + 'px';
      d.appendChild(U.el('span', '', p.blank ? 'No information' : (p.start < from ? '\u2039 ' : '') + p.title));
      if (!p.blank && IP.reminders.has(ch, p)) d.appendChild(U.el('b', 'bell', '\u25cf'));
      if (!p.blank && p.stop <= now && L.canArchive(ch, p)) d.appendChild(U.el('b', 'again', '\u21ba'));
      d.onclick = function () { H.grab(); var was = on; row = i; onName = false; t = Math.max(a, Math.min(now, b - 1)); if (now < a) t = a; draw(); if (was) G.key('ok'); };
      r.appendChild(d);
    });
    return r;
  }
  function describe(now) {
    var ch = list[row], p = onName ? E.at(ch, now) : current();
    U.clear(about);
    U.add(about, U.el('div', 'over', ch.num + '  ' + ch.name + '   \u00b7   ' + L.catName(cat)));
    if (p && !p.blank) U.add(about, U.el('h1', '', p.title), U.el('div', 'times', IP.when(p) + (p.cat ? '  \u00b7  ' + p.cat : '')), U.el('p', 'desc', p.desc));
    else U.add(about, U.el('h1', '', ch.name), U.el('p', 'desc', E.busy ? 'The guide is downloading\u2026 ' + (E.progress ? (E.progress / 1048576).toFixed(1) + ' MB' : '') : E.error || 'No guide information for this channel.'));
  }
  function move(d) { var n = U.clamp(row + d, 0, list.length - 1); if (n === row) return false; row = n; draw(); return true; }
  function oldest() { var ch = list[row]; return Date.now() - (ch && ch.archive ? Math.min(ch.archiveDays || 1, 3) * U.DAY : 2 * U.HOUR); }
  /* A programme longer than the view scrolls before focus leaves it. */
  function across(d) {
    var c = current(), view = SPAN * U.MIN, lim = Date.now() + IP.store.settings().epgDays * U.DAY, first = slot(oldest());
    if (!c) return;
    if (d > 0) {
      if (c.stop > from + view) { if (from < lim) from += 2 * SLOT; t = Math.max(t, from); return; }
      if (c.stop >= lim) return;
      t = c.stop;
      if (t >= from + view - SLOT) from = slot(t) - SLOT;
      return;
    }
    /* From "now", left goes to the channel name. Earlier programmes are reached through its menu. */
    if (c.start <= from && (from <= first || from === slot(Date.now()))) { onName = true; return; }
    if (c.start < from) { from = Math.max(first, from - 2 * SLOT); t = Math.max(from, c.start); return; }
    t = c.start - 1;
    if (t < from) from = Math.max(first, slot(t) - SLOT);
    t = Math.max(from, (current() || c).start);
  }
  function nameMenu() {
    var ch = list[row], now = Date.now(), ev = new Date();
    ev.setHours(20, 0, 0, 0);
    UI.menu({
      title: ch.name, items: [
        { label: 'Watch', fn: function () { IP.player.live(ch, list, L.catName(cat)); } },
        { label: 'Change category', note: L.catName(cat), fn: categories },
        { label: ch.archive ? 'Earlier programmes (catch-up)' : 'Earlier programmes', fn: function () { jump(Math.max(oldest() + U.HOUR, now - 2 * U.HOUR)); draw(); } },
        { label: 'Jump to now', fn: function () { jump(Date.now()); draw(); } },
        { label: 'Jump to this evening', fn: function () { jump(Math.max(+ev, now)); draw(); } },
        { label: 'Jump ahead one day', fn: function () { jump(Math.min(t + U.DAY, now + (IP.store.settings().epgDays - 0.2) * U.DAY)); draw(); } },
        { label: IP.store.isFav(ch.key) ? 'Remove from favorites' : 'Add to favorites', fn: function () { IP.store.toggleFav(ch.key); G.refresh(); } }
      ]
    });
  }
  function categories() {
    var cats = [{ id: 'fav' }, { id: 'recent' }, { id: 'all' }].concat(L.visibleCats('live', L.cats)), at = 0;
    cats.forEach(function (c, i) { if (c.id === cat) at = i; });
    UI.menu({
      title: 'Category', index: at, items: cats.map(function (c) {
        return {
          label: L.catName(c.id), on: c.id === cat, fn: function () {
            function go() { if (!L.list(c.id).length) UI.toast('There are no channels here yet.'); setChannels(c.id); draw(); }
            if (L.catState('live', c.id) === 'locked') UI.unlock(go); else go();
          }
        };
      })
    });
  }
  G.key = function (k) {
    var ch = list[row], now = Date.now();
    if (!ch) return false;
    if (k === 'up' || k === 'down') { move(k === 'up' ? -1 : 1); return true; }
    if (k === 'chup' || k === 'chdown') { move(k === 'chup' ? -ROWS : ROWS); return true; }
    if (k === 'rew' || k === 'ff') { jump(U.clamp(t + (k === 'ff' ? 1 : -1) * U.DAY, oldest(), now + (IP.store.settings().epgDays - 0.2) * U.DAY)); draw(); return true; }
    if (k === 'red' || k === 'list') { categories(); return true; }
    if (k === 'yellow') { IP.store.toggleFav(ch.key); G.refresh(); return true; }
    if (k === 'guide') { jump(now); draw(); return true; }
    if (onName) {
      if (k === 'right') { onName = false; t = Math.max(from, Math.min(now, from + SPAN * U.MIN - 1)); draw(); return true; }
      if (k === 'ok' || k === 'info') { nameMenu(); return true; }
      return false;
    }
    if (k === 'left' || k === 'right') { across(k === 'left' ? -1 : 1); draw(); return true; }
    if (k === 'ok' || k === 'info') {
      var p = current();
      if (k === 'ok' && (!p || p.blank || (p.start <= now && p.stop > now))) IP.player.live(ch, list, L.catName(cat));
      else IP.programmeMenu(ch, p && !p.blank ? p : null, list, L.catName(cat));
      return true;
    }
    if (k === 'back' && Math.abs(from - slot(now)) > SLOT) { jump(now); draw(); return true; }
    return false;
  };
})();
