/*
 * Remote control input, virtual lists, dialogs and toasts.
 * Key names: up down left right ok back 0-9 chup chdown list prev playpause play pause stop rew ff info guide subs search red green yellow blue done
 */
(function () {
  'use strict';
  var U = IP.util, UI = IP.ui = {}, BASE = { 37: 'left', 38: 'up', 39: 'right', 40: 'down', 13: 'ok' }, stack = [];
  var $ = function (id) { return document.getElementById(id); };

  UI.keyName = function (e) {
    var c = e.keyCode;
    if (c >= 48 && c <= 57) return String(c - 48);
    if (c >= 96 && c <= 105) return String(c - 96);
    return BASE[c] || IP.platform.keys[c] || '';
  };
  UI.press = function (k) {
    if (stack.length) stack[stack.length - 1].key(k);
    else if (IP.player.full) IP.player.key(k);
    else IP.shell.key(k);
  };
  UI.listen = function () {
    document.addEventListener('keydown', function (e) {
      var k = UI.keyName(e), a = document.activeElement;
      if (a && a.tagName === 'INPUT') {
        /* Typing: only the keys that leave the field are ours. */
        if (['up', 'down', 'ok', 'done'].indexOf(k) < 0 && e.keyCode !== 27 && e.keyCode !== 10009) return;
        e.preventDefault();
        a.blur();
        if (k === 'up' || k === 'down') UI.press(k);
        else if (k !== 'back' && a.onsubmitkey) a.onsubmitkey();
        return;
      }
      if (!k || e.ctrlKey || e.metaKey || e.altKey) return;
      e.preventDefault();
      if (e.repeat && (k === 'ok' || k === 'back' || k === 'playpause')) return;
      UI.press(k);
    });
  };

  /* Draws only the rows on screen, so a list of 30,000 channels moves as fast as one of 30. */
  UI.List = function (o) {
    /* o: cls, w, h, rowH, cols, render(cell, item, index), onPick(item, index), onMove(item, index) */
    var L = this, cols = o.cols || 1, vis = Math.floor(o.h / o.rowH), pool = [], top = 0, tick;
    L.items = []; L.i = 0; L.active = false;
    L.el = U.el('div', 'list ' + (o.cls || ''));
    L.el.style.height = vis * o.rowH + 'px';
    if (o.w) L.el.style.width = o.w + 'px';
    var bar = U.el('i', 'thumb');
    for (var n = 0; n < vis * cols; n++) (function (n) {
      var c = U.el('div', 'cell');
      c.style.height = o.rowH + 'px'; c.style.width = 100 / cols + '%';
      c.style.top = Math.floor(n / cols) * o.rowH + 'px'; c.style.left = n % cols * 100 / cols + '%';
      c.onclick = function () {
        var k = top * cols + n;
        if (k >= L.items.length) return;
        if (o.onClick) o.onClick();
        L.go(k);
        if (o.onPick) o.onPick(L.items[k], k);
      };
      pool.push(c); L.el.appendChild(c);
    })(n);
    L.el.appendChild(bar);
    L.el.addEventListener('wheel', function (e) { L.move((e.deltaY > 0 ? 1 : -1) * cols); });
    L.draw = function () {
      var rows = Math.ceil(L.items.length / cols), row = Math.floor(L.i / cols);
      if (row < top) top = row;
      if (row >= top + vis) top = row - vis + 1;
      top = U.clamp(top, 0, Math.max(0, rows - vis));
      pool.forEach(function (c, n) {
        var k = top * cols + n, it = L.items[k];
        c.className = 'cell' + (it === undefined ? ' none' : '') + (k === L.i && it !== undefined ? (L.active ? ' focus' : ' sel') : '');
        U.clear(c);
        if (it !== undefined) o.render(c, it, k);
      });
      bar.style.display = rows > vis ? 'block' : 'none';
      if (rows > vis) {
        bar.style.height = Math.max(40, L.el.clientHeight * vis / rows) + 'px';
        bar.style.top = (vis * o.rowH - Math.max(40, vis * o.rowH * vis / rows)) * top / (rows - vis) + 'px';
      }
      clearTimeout(tick);
      tick = setTimeout(function () { UI.loadImages(L.el); }, 90);
    };
    L.set = function (items, i) { L.items = items; L.i = U.clamp(i || 0, 0, Math.max(0, items.length - 1)); top = Math.max(0, Math.floor(L.i / cols) - (vis >> 1)); L.draw(); };
    L.go = function (i) { L.i = U.clamp(i, 0, Math.max(0, L.items.length - 1)); L.draw(); if (o.onMove) o.onMove(L.items[L.i], L.i); };
    L.move = function (d) {
      var t = L.i + d;
      if (t < 0 || (t >= L.items.length && (d === 1 || Math.floor(L.i / cols) === Math.floor((L.items.length - 1) / cols)))) return false;
      L.go(t);
      return true;
    };
    L.focus = function (on) { L.active = on; L.draw(); };
    L.item = function () { return L.items[L.i]; };
    /* Returns false when the key should leave the list. */
    L.key = function (k) {
      if (k === 'up') return L.move(-cols);
      if (k === 'down') return L.move(cols);
      if (k === 'chup') { L.go(L.i - vis * cols); return true; }
      if (k === 'chdown') { L.go(L.i + vis * cols); return true; }
      if (cols > 1 && k === 'left') return L.i % cols > 0 && L.move(-1);
      if (cols > 1 && k === 'right') return L.i % cols < cols - 1 && L.move(1);
      if (k === 'ok') { if (L.item() !== undefined && o.onPick) o.onPick(L.item(), L.i); return true; }
      return false;
    };
  };

  /* Logos and posters load only once scrolling settles. A name tile shows until then, or if there is no picture. */
  UI.image = function (cls, url, name) {
    var b = U.el('div', 'pic ' + cls);
    b.appendChild(U.el('span', 't' + parseInt(U.hash(name || ''), 36) % 5, cls === 'logo' ? initials(name) : name));
    if (/^https?:/i.test(url || '')) b.setAttribute('data-src', url);
    return b;
  };
  function initials(s) {
    var w = String(s || '').replace(/^[A-Z]{2,3}\s*[:|]\s*/, '').split(/[\s\-_.]+/).filter(Boolean);
    return (w.length > 1 ? w[0].charAt(0) + w[1].charAt(0) : (w[0] || '?').slice(0, 2)).toUpperCase();
  }
  var broken = {};
  UI.loadImages = function (root) {
    var a = root.querySelectorAll('[data-src]');
    for (var i = 0; i < a.length; i++) (function (b) {
      var src = b.getAttribute('data-src'), im = new Image();
      b.removeAttribute('data-src');
      if (broken[src]) return;
      im.onload = function () { U.clear(b); b.appendChild(im); U.toggle(b, 'has', true); };
      im.onerror = function () { broken[src] = 1; };
      im.src = src;
    })(a[i]);
  };

  UI.toast = function (text, ms) {
    var t = U.el('div', 'toast', text), box = $('toasts');
    U.clear(box).appendChild(t);
    setTimeout(function () { if (t.parentNode) t.parentNode.removeChild(t); }, ms || 4500);
  };

  function open(d, el) {
    var wrap = U.el('div', 'scrim');
    wrap.appendChild(el);
    wrap.onclick = function (e) { if (e.target === wrap) d.key('back'); };
    $('dialogs').appendChild(wrap);
    d.close = function () {
      var i = stack.indexOf(d);
      if (i >= 0) { stack.splice(i, 1); wrap.parentNode.removeChild(wrap); }
    };
    stack.push(d);
    return d;
  }
  UI.dialogOpen = function () { return stack.length > 0; };
  /* o: title, text, items [{label, note, on, fn}], index, onBack */
  UI.menu = function (o) {
    var el = U.el('div', 'dialog'), d = {}, rows = Math.min(o.items.length, 8);
    el.appendChild(U.el('h2', '', o.title));
    if (o.text) el.appendChild(U.el('p', '', o.text));
    var l = new UI.List({
      cls: 'menu', h: rows * 72, rowH: 72,
      render: function (c, it) { U.add(c, U.el('span', 'grow', it.label), it.note ? U.el('em', '', it.note) : null, it.on ? U.el('b', 'tick', '\u2713') : null); },
      onPick: function (it) { d.close(); if (it.fn) it.fn(); }
    });
    l.active = true;
    l.set(o.items, o.index || 0);
    el.appendChild(l.el);
    d.key = function (k) { if (k === 'back') { d.close(); if (o.onBack) o.onBack(); } else l.key(k); };
    return open(d, el);
  };
  /* Works with the number-less remote: up and down change a digit. */
  UI.pin = function (title, cb) {
    var v = [0, 0, 0, 0], at = 0, d = {}, el = U.el('div', 'dialog pin'), row = U.el('div', 'digits'), cells = [];
    U.add(el, U.el('h2', '', title), row, U.el('p', '', 'Up and down change a digit. OK moves on.'));
    for (var i = 0; i < 4; i++) { cells.push(U.el('div', 'digit')); row.appendChild(cells[i]); }
    function draw() { cells.forEach(function (c, i) { c.textContent = i === at ? v[i] : i < at ? '\u2022' : ''; U.toggle(c, 'focus', i === at); }); }
    function next() { if (at < 3) at++; else { d.close(); cb(v.join('')); return; } draw(); }
    d.key = function (k) {
      if (k === 'back') { d.close(); return; }
      if (/^\d$/.test(k)) { v[at] = +k; next(); return; }
      if (k === 'up') v[at] = (v[at] + 1) % 10;
      if (k === 'down') v[at] = (v[at] + 9) % 10;
      if (k === 'left' && at) at--;
      if (k === 'ok' || k === 'right') { next(); return; }
      draw();
    };
    draw();
    return open(d, el);
  };
  UI.unlock = function (then) {
    if (IP.lib.unlocked || !IP.store.settings().pin) { then(); return; }
    UI.pin('Enter your PIN', function (p) {
      if (p !== IP.store.settings().pin) { UI.toast('That PIN is not right.'); return; }
      IP.lib.unlocked = true;
      then();
    });
  };
  /* Row of buttons; returns {el, key, focus}. items: [{label, fn, on}] */
  UI.Buttons = function (cls) {
    var B = this, items = [];
    B.i = 0; B.active = false; B.el = U.el('div', 'buttons ' + (cls || ''));
    B.set = function (a) { items = a; B.i = U.clamp(B.i, 0, Math.max(0, a.length - 1)); B.draw(); };
    B.draw = function () {
      U.clear(B.el);
      items.forEach(function (it, n) {
        var b = U.el('div', 'btn' + (it.on ? ' on' : '') + (B.active && n === B.i ? ' focus' : ''), it.label);
        b.onclick = function () { B.i = n; if (B.onClick) B.onClick(); it.fn(); };
        B.el.appendChild(b);
      });
    };
    B.focus = function (on) { B.active = on; B.draw(); };
    B.key = function (k) {
      if (k === 'ok') { if (items[B.i]) items[B.i].fn(); return true; }
      var d = k === (B.vertical ? 'up' : 'left') ? -1 : k === (B.vertical ? 'down' : 'right') ? 1 : 0;
      if (!d || !items[B.i + d]) return false;
      B.i += d; B.draw();
      return true;
    };
    B.count = function () { return items.length; };
  };
  UI.progress = function (frac) {
    var p = U.el('div', 'progress'), f = U.el('i');
    f.style.width = U.clamp(frac * 100, 0, 100) + '%';
    p.appendChild(f);
    return p;
  };
})();
