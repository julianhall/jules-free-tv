/* Playback control: what is playing, recovery from frozen streams, and the on-screen controls. */
(function () {
  'use strict';
  var U = IP.util, S = IP.store, P = IP.player = { full: false, cur: null, status: 'idle', restarts: 0 };
  /* The first wait gives the provider time to release the old connection; many accounts allow only one or two. */
  var WAIT = [1000, 2000, 3000, 5000, 8000, 15000], OPEN_LIMIT = 20000, REOPEN_LIMIT = 12000, GAPS = [0, 10000, 20000, 40000, 60000, 120000];
  var eng, engName = '', root, ui = {}, w = {}, list = [], listName = '', lastCh = null, digits = '', timers = {}, mode = '', seekTo = null, subGen = 0;

  function timer(name, fn, ms) { clearTimeout(timers[name]); timers[name] = fn ? setTimeout(fn, ms) : 0; }

  /* Recent playback events, shown in Settings so a problem on the TV can be read back. Never holds addresses or logins. */
  P.log = [];
  function note(text) { P.log.push(U.clock(Date.now()) + ':' + U.pad(new Date().getSeconds()) + '  ' + text); if (P.log.length > 60) P.log.shift(); }

  /* ---- engine and recovery ---- */
  function engine() {
    var want = IP.lib.api === 'demo' ? 'demo' : 'platform';
    if (eng && engName === want) return eng;
    if (eng) eng.stop();
    engName = want;
    var cb = { state: onState, error: function (m, code) { if (code) note('Player error ' + code); w.reason = m; recover(m); }, subtitle: subtitle };
    return (P.engine = eng = want === 'demo' ? IP.engines.demo(cb) : IP.platform.engine(cb));
  }
  function setStatus(s) { P.status = s; drawStatus(); IP.emit('player'); }
  function onState(s) {
    if (!P.cur || P.status === 'waiting') return;
    var now = Date.now();
    if (s === 'ended') {
      if (!P.cur.live) finished(); else recover('The stream ended.');
      return;
    }
    if (s === 'buffering' && P.status !== 'buffering' && P.status !== 'opening') { w.since = now; note('Buffering'); setStatus('buffering'); }
    if (s === 'playing' && P.status !== 'playing') {
      if (P.status === 'buffering') {
        note('Buffering ended after ' + Math.round((now - w.since) / 1000) + ' s');
        if (now - w.since > 1000 && now - w.openedAt > 6000) hiccup('buffering');
      } else note('Playing');
      w.played = w.move = now;
      eng.aspect(S.settings().aspect);
      setStatus('playing');
      IP.platform.awake(true);
      if (P.full) drawBar();
    }
  }
  function begin(at) {
    var c = P.cur, e = engine();
    timer('retry');
    w.openedAt = w.since = w.move = Date.now();
    w.last = -1; w.moved = 0; w.played = 0; w.lag = 0; w.tick = 0; w.hiccup = '';
    P.paused = false;
    setStatus('opening');
    place();
    e.open({ url: c.urls[w.url % c.urls.length], live: !!c.live, ua: c.ua, at: c.seekByUrl ? 0 : at || 0, buffer: S.settings().buffer });
  }
  function load(cur, at) {
    savePosition();
    if (P.cur && eng) eng.stop();
    P.cur = cur; seekTo = null; subtitle('');
    w = { url: 0, fails: 0, pos: at || 0, soft: 0, softAt: 0 };
    note(cur.live ? 'Opening channel ' + cur.ch.num : 'Opening a recording or film');
    begin(at);
  }
  /*
   * Runs twice a second. A stream counts as frozen when its clock falls behind real time by the limit, when buffering
   * never ends, or when it never starts. Falling behind, rather than standing still, also catches a clock that twitches
   * during endless buffering. It only applies once the clock has been seen moving, since a few streams never report one.
   */
  function watch() {
    if (!P.cur || P.paused || P.status === 'waiting' || P.status === 'idle') return;
    var now = Date.now(), t = eng.time(), limit = S.settings().stall * 1000;
    var real = w.tick ? now - w.tick : 0, step = w.last >= 0 ? t - w.last : 0;
    w.tick = now;
    if (P.cur.live && w.moved > 4 && (step < -2000 || step > real + 5000)) hiccup('clock jump');
    w.lag = Math.max(0, w.lag + real - 2 * U.clamp(step, 0, real));
    if (t !== w.last) { if (w.last >= 0 && P.status === 'playing') w.moved++; w.last = t; w.move = now; if (!P.cur.live && t > 0) w.pos = P.time(); }
    if (P.status === 'playing' && w.fails && now - w.played > 15000 && now - w.move < 2000) w.fails = 0;
    if (w.moved > 4) w.good = w.url;
    var frozen = P.status === 'opening' ? now - w.openedAt > (w.good === undefined ? OPEN_LIMIT : REOPEN_LIMIT) :
      P.status === 'buffering' ? now - w.since > limit && (w.moved < 2 || w.lag > limit / 2) :
        w.moved > 1 && w.lag > limit;
    if (!frozen) { if (P.cur.live && P.status === 'playing') standIn(now); return; }
    var d = P.duration();
    if (!P.cur.live && d && P.time() > d - 3000) { finished(); return; }
    recover(P.status === 'opening' ? 'The stream did not start.' : 'The stream froze.');
  }
  /*
   * When a channel drops, some providers keep the connection open and send a stand-in video ("the stream will resume
   * shortly"). To the player that is a healthy stream, and it never switches back on that connection. An app cannot see
   * the picture, so this looks for the traces of the switch: a long buffering pause, a jump in the clock, or a picture
   * or sound format that differs from the channel's own. Any of these opens a fresh connection, as Reload stream does.
   * The gaps between attempts grow, and a format that keeps coming back is accepted as the channel's new one.
   */
  function hiccup(why) {
    if (!P.cur || !P.cur.live || !S.settings().reload || w.hiccup) return;
    w.hiccup = why;
    note('Possible stand-in video: ' + why);
  }
  function standIn(now) {
    if (!S.settings().reload) return;
    var sig = now - w.played > 3000 && eng.format ? eng.format() : '';
    if (sig) {
      if (!w.sig) { if (now - w.played > 8000 && !w.hiccup) { w.sig = sig; note('Format ' + sig); } }
      else if (sig !== w.sig) {
        if (w.odd >= 8) { w.sig = sig; w.odd = 0; w.hiccup = ''; note('Accepted new format ' + sig); } else hiccup('format ' + sig);
      } else w.odd = 0;
    }
    if (w.soft && !w.hiccup && now - w.softAt > 300000) w.soft = 0;
    if (!w.hiccup || now - w.softAt < GAPS[Math.min(w.soft, GAPS.length - 1)]) return;
    if (w.hiccup.indexOf('format') === 0) w.odd = (w.odd || 0) + 1;
    w.soft++; w.softAt = now;
    w.reason = 'The channel was interrupted.';
    P.restarts++;
    note('Reloading the stream');
    reopen(1000);
  }
  function reopen(ms) {
    eng.stop();
    setStatus('waiting');
    timer('retry', function () { begin(w.pos); }, ms);
  }
  function recover(why) {
    if (!P.cur || P.status === 'waiting') return;
    w.reason = why;
    /* Try the provider's other format only while none has worked. Once one has, stay with it. */
    if (w.good === undefined) w.url++; else w.url = w.good;
    w.fails++;
    P.restarts++;
    note(why + ' Restart ' + w.fails);
    reopen(WAIT[Math.min(w.fails - 1, WAIT.length - 1)]);
  }
  P.retry = function () { if (P.cur) { eng.stop(); P.status = 'idle'; w.fails = 0; w.sig = ''; w.odd = 0; note('Reload stream pressed'); begin(w.pos); } };

  function savePosition() {
    var c = P.cur;
    if (c && c.item && w.pos) S.saveResume(c.item, w.pos, P.duration() || c.duration || 0);
  }
  function finished() {
    var c = P.cur, next = c.next && c.next();
    w.pos = 0;
    if (c.item) S.saveResume(c.item, 0, 0);
    P.cur = null;
    eng.stop();
    if (next) { P.vod(next); return; }
    P.cur = c; P.minimize();
  }
  P.stop = function () {
    savePosition();
    timer('retry');
    if (eng) eng.stop();
    P.cur = null;
    setStatus('idle');
    IP.platform.awake(false);
  };
  P.time = function () { return eng ? (P.cur && P.cur.seekByUrl ? P.cur.offset : 0) + eng.time() : 0; };
  P.duration = function () { var c = P.cur; return !c || c.live ? 0 : c.seekByUrl ? c.stop - c.start : eng.duration(); };

  /* ---- what to play ---- */
  P.live = function (ch, from, name) {
    if (from) { list = from; listName = name || ''; }
    var old = P.cur && P.cur.live ? P.cur.ch : null;
    if (old !== ch) {
      if (old) lastCh = old;
      load({ live: true, ch: ch, urls: IP.lib.urls(ch), ua: ch.ua, title: ch.name });
      S.pushRecent(ch.key);
      S.set('last', ch.key);
    }
    enter();
  };
  /* item: {key, title, sub, poster, url, ua, duration}; at: start position */
  P.vod = function (item, at, next) {
    load({ item: item, urls: [item.url], ua: item.ua, title: item.title, sub: item.sub, duration: item.duration, next: next || item.next }, at || 0);
    enter();
  };
  P.archive = function (ch, p) {
    load({ ch: ch, urls: [IP.lib.archiveUrl(ch, p.start, p.stop)], ua: ch.ua, title: p.title, sub: ch.name + ' \u00b7 ' + U.dayLabel(p.start) + ' ' + U.clock(p.start), start: p.start, stop: p.stop, offset: 0, seekByUrl: true });
    enter();
  };
  function enter() {
    P.full = true;
    document.body.className = 'full';
    mode = '';
    U.toggle(ui.side, 'open', false);
    place();
    showBar(5000);
    if (P.cur.live && !S.settings().hintSeen) {
      S.setting('hintSeen', true);
      IP.ui.toast('OK shows the controls. Up and down change channel. Left opens the channel list.', 8000);
    }
  }
  P.minimize = function () {
    P.full = false;
    document.body.className = '';
    U.clear(document.getElementById('toasts'));
    mode = ''; digits = ''; timer('bar'); timer('digits');
    U.toggle(ui.bar, 'open', false); U.toggle(ui.side, 'open', false); ui.num.textContent = '';
    if (P.cur && !P.cur.live) P.stop();
    IP.shell.resume();
    place();
  };
  function place() {
    if (!eng) return;
    var r = P.full ? [0, 0, 1920, 1080] : IP.shell.preview();
    if (r) eng.rect(r[0], r[1], r[2], r[3]);
  }
  P.place = place;
  P.zap = function (d) {
    if (!P.cur || !P.cur.live || !list.length) return;
    var i = list.indexOf(P.cur.ch);
    P.live(list[(i + d + list.length) % list.length]);
  };
  P.last = function () { if (lastCh) P.live(lastCh); };
  P.pause = function (on) {
    if (!P.cur || P.status === 'waiting' || P.status === 'opening' || on === P.paused) return;
    P.paused = on;
    w.move = w.since = Date.now(); w.lag = w.tick = 0;
    if (on) { eng.pause(); savePosition(); } else if (P.cur.live && Date.now() - w.pausedAt > 30000) begin(0); else eng.play();
    if (on) w.pausedAt = Date.now();
    drawStatus(); showBar(on ? 0 : 3000);
  };
  function seekBy(ms) {
    var d = P.duration();
    if (!P.cur || P.cur.live || !d) return;
    seekTo = U.clamp((seekTo === null ? P.time() : seekTo) + ms, 0, d - 5000);
    showBar(4000);
    timer('seek', function () {
      var t = seekTo, c = P.cur;
      seekTo = null;
      if (!c) return;
      w.move = w.since = Date.now(); w.lag = 0;
      w.pos = t;
      if (c.seekByUrl) {
        c.offset = Math.floor(t / 60000) * 60000;
        c.urls = [IP.lib.archiveUrl(c.ch, c.start + c.offset, c.stop)];
        eng.stop(); begin(0);
      } else eng.seek(t);
      if (P.paused) P.pause(false);
    }, 700);
  }

  /* The TV takes the video decoder away from hidden apps, so let go of the stream and reopen it on return. */
  P.visibility = function (hidden) {
    if (!P.cur) return;
    if (hidden) { savePosition(); timer('retry'); eng.stop(); P.status = 'idle'; }
    else begin(w.pos);
  };
  P.sleep = function (min) {
    P.sleepAt = min ? Date.now() + min * 60000 : 0;
    timer('sleepWarn', min ? function () { IP.ui.toast('Going to sleep in one minute. Press OK to keep watching.', 55000); P.sleepSoon = true; } : null, (min - 1) * 60000);
    timer('sleep', min ? function () { P.sleepSoon = false; P.sleepAt = 0; if (P.full) P.minimize(); P.stop(); IP.shell.resume(); } : null, min * 60000);
  };

  /* ---- on-screen controls ---- */
  P.init = function () {
    root = document.getElementById('player');
    ui.subs = U.el('div', 'subs'); ui.status = U.el('div', 'status'); ui.num = U.el('div', 'num'); ui.bar = U.el('div', 'osd'); ui.side = U.el('div', 'side');
    U.add(root, ui.subs, ui.status, ui.num, ui.bar, ui.side);
    ui.info = U.el('div', 'osd-info'); ui.ctl = new IP.ui.Buttons('controls');
    U.add(ui.bar, ui.info, ui.ctl.el);
    ui.sideHead = U.el('h2');
    ui.list = new IP.ui.List({
      cls: 'chan', h: 900, rowH: 90,
      render: function (c, ch) { IP.rows.channel(c, ch); },
      onPick: function (ch) { closeSide(); P.live(ch); }
    });
    U.add(ui.side, ui.sideHead, ui.list.el);
    document.getElementById('player').addEventListener('click', function (e) { if (e.target === root) P.key('ok'); });
    setInterval(watch, 500);
    setInterval(function () { if (P.full && ui.bar.classList.contains('open') && mode !== 'controls') drawInfo(); }, 1000);
    setInterval(savePosition, 30000);
  };
  function subtitle(text, ms) {
    var g = ++subGen;
    if (!ui.subs) return;
    ui.subs.textContent = text.replace(/<br\s*\/?>/gi, '\n').replace(/<[^>]+>/g, '');
    if (text && ms) setTimeout(function () { if (g === subGen) ui.subs.textContent = ''; }, ms);
  }
  function drawStatus() {
    var s = P.status, e = U.clear(ui.status);
    U.toggle(ui.status, 'open', s === 'opening' || s === 'buffering' || s === 'waiting' || !!(P.paused && P.cur));
    if (P.paused) { e.appendChild(U.el('div', 'big', 'Paused')); return; }
    e.appendChild(U.el('div', 'spinner'));
    if (w.fails > 5) { U.add(e, U.el('div', 'big', w.reason), U.el('p', '', 'Trying again every 15 seconds. Press OK to try now.')); return; }
    if (w.fails || (s === 'waiting' && w.reason)) e.appendChild(U.el('div', 'big', s === 'waiting' ? w.reason + ' Restarting\u2026' : 'Restarting\u2026'));
  }
  function showBar(ms) {
    drawBar();
    U.toggle(ui.bar, 'open', true);
    timer('bar', ms ? function () { if (P.paused) return; mode = mode === 'controls' ? '' : mode; ui.ctl.focus(false); U.toggle(ui.bar, 'open', false); U.toggle(ui.bar, 'ctl', false); } : null, ms);
  }
  function drawBar() { drawInfo(); ui.ctl.set(controls()); U.toggle(ui.bar, 'ctl', mode === 'controls'); }
  function drawInfo() {
    var c = P.cur, e = U.clear(ui.info), now = Date.now();
    if (!c) return;
    var mid = U.el('div', 'grow'), right = U.el('div', 'right', U.clock(now));
    if (c.live) {
      var p = IP.epg.at(c.ch, now), n = IP.epg.next(c.ch, now);
      e.appendChild(IP.ui.image('logo', c.ch.logo, c.ch.name));
      U.add(mid, U.el('div', 'over', c.ch.num + '  ' + c.ch.name + (S.isFav(c.ch.key) ? '  \u2605' : '')), U.el('div', 'title', p ? p.title : c.ch.name));
      if (p) {
        var row = U.el('div', 'times');
        U.add(row, U.el('span', '', U.clock(p.start)), IP.ui.progress((now - p.start) / (p.stop - p.start)), U.el('span', '', U.clock(p.stop)));
        mid.appendChild(row);
      }
      mid.appendChild(U.el('div', 'next', n ? 'Next, ' + U.clock(n.start) + ': ' + n.title : p ? '' : 'No guide information for this channel'));
    } else {
      var t = seekTo === null ? P.time() : seekTo, d = P.duration(), r2 = U.el('div', 'times');
      U.add(mid, U.el('div', 'over', c.sub || ''), U.el('div', 'title', c.title));
      U.add(r2, U.el('span', '', U.dur(t)), IP.ui.progress(d ? t / d : 0), U.el('span', '', d ? U.dur(d) : ''));
      mid.appendChild(r2);
    }
    U.add(e, mid, right);
    IP.ui.loadImages(ui.info);
  }
  function controls() {
    var c = P.cur, a = [], b;
    function add(label, fn, on) { a.push({ label: label, fn: function () { fn(); if (mode === 'controls' && P.cur) { showBar(8000); } }, on: on }); }
    if (!c) return a;
    add(P.paused ? 'Play' : 'Pause', function () { P.pause(!P.paused); });
    if (c.live) {
      add('Channels', openSide);
      add('Guide', function () { P.minimize(); IP.shell.show('guide'); });
      add(S.isFav(c.ch.key) ? 'Remove favorite' : 'Add favorite', function () { S.toggleFav(c.ch.key); });
      b = IP.epg.at(c.ch, Date.now());
      if (IP.lib.canArchive(c.ch, b)) add('Start over', function () { P.archive(c.ch, b); });
    } else {
      add('From the start', function () { seekTo = 0; seekBy(0); });
      if (c.next) add('Next episode', function () { var n = c.next(); if (n) P.vod(n); else IP.ui.toast('This is the last episode.'); });
      if (c.seekByUrl) add('Go live', function () { P.live(c.ch); });
    }
    add('Audio', function () { tracks('AUDIO', 'Audio'); });
    add('Subtitles', function () { tracks('TEXT', 'Subtitles'); });
    add('Picture', function () {
      IP.ui.menu({ title: 'Picture size', index: S.settings().aspect, items: ['Original shape', 'Stretch to fill', 'Automatic'].map(function (l, i) { return { label: l, on: S.settings().aspect === i, fn: function () { S.setting('aspect', i); eng.aspect(i); } }; }) });
    });
    add(P.sleepAt > Date.now() ? 'Sleep in ' + Math.ceil((P.sleepAt - Date.now()) / 60000) + ' min' : 'Sleep timer', function () {
      IP.ui.menu({ title: 'Sleep timer', items: [0, 15, 30, 45, 60, 90, 120].map(function (m) { return { label: m ? m + ' minutes' : 'Off', on: !m && !P.sleepAt, fn: function () { P.sleep(m); } }; }) });
    }, P.sleepAt > Date.now());
    add('Reload stream', P.retry);
    return a;
  }
  function tracks(type, title) {
    var t = eng.tracks().filter(function (x) { return x.type === type; });
    if (!t.length) { IP.ui.toast('This stream has no ' + (type === 'AUDIO' ? 'other audio tracks.' : 'subtitles.')); return; }
    var items = t.map(function (x) { return { label: x.label, on: x.on, fn: function () { eng.setTrack(type, x.index); } }; });
    if (type === 'TEXT') items.unshift({ label: 'Off', fn: function () { eng.setTrack(type, -1); subtitle(''); } });
    IP.ui.menu({ title: title, items: items });
  }
  function openSide() {
    mode = 'side';
    U.toggle(ui.bar, 'open', false); timer('bar');
    ui.sideHead.textContent = listName || 'Channels';
    ui.list.active = true;
    ui.list.set(list, Math.max(0, list.indexOf(P.cur.ch)));
    U.toggle(ui.side, 'open', true);
  }
  function closeSide() { mode = ''; U.toggle(ui.side, 'open', false); }
  function pickCategory() {
    var cats = [{ id: 'fav' }, { id: 'recent' }, { id: 'all' }].concat(IP.lib.visibleCats('live', IP.lib.cats));
    IP.ui.menu({
      title: 'Categories', items: cats.map(function (c) {
        return {
          label: IP.lib.catName(c.id), on: IP.lib.catName(c.id) === listName, fn: function () {
            function go() { var l = IP.lib.list(c.id); if (!l.length) { IP.ui.toast('There are no channels here yet.'); return; } list = l; listName = IP.lib.catName(c.id); openSide(); }
            if (IP.lib.catState('live', c.id) === 'locked') IP.ui.unlock(go); else go();
          }
        };
      })
    });
  }
  function digit(k) {
    digits = (digits + k).slice(-5);
    ui.num.textContent = digits;
    timer('digits', function () {
      var n = +digits, hit = null;
      digits = ''; ui.num.textContent = '';
      IP.lib.list('all').some(function (c) { if (c.num === n) { hit = c; return true; } return false; });
      if (!hit) { IP.ui.toast('There is no channel ' + n + '.'); return; }
      if (list.indexOf(hit) < 0) { list = IP.lib.list('all'); listName = 'All channels'; }
      P.live(hit);
    }, 1500);
  }
  P.key = function (k) {
    var c = P.cur;
    if (P.sleepSoon) { P.sleepSoon = false; P.sleep(0); IP.ui.toast('Sleep timer off.'); if (k === 'ok') return; }
    if (!c) { P.minimize(); return; }
    if (k === 'playpause') { P.pause(!P.paused); return; }
    if (k === 'play') { P.pause(false); return; }
    if (k === 'pause') { P.pause(true); return; }
    if (k === 'stop') { P.minimize(); P.stop(); IP.shell.resume(); return; }
    if (k === 'guide') { P.minimize(); IP.shell.show('guide'); return; }
    if (k === 'subs') { tracks('TEXT', 'Subtitles'); return; }
    if (k === 'rew') { seekBy(-30000); return; }
    if (k === 'ff') { seekBy(30000); return; }
    if (c.live && (k === 'chup' || k === 'chdown') && mode !== 'side') { P.zap(k === 'chup' ? 1 : -1); return; }
    if (c.live && k === 'prev') { P.last(); return; }
    if (c.live && /^\d$/.test(k)) { digit(k); return; }
    if (k === 'ok' && digits) { return; }
    if (mode === 'side') {
      if (k === 'back' || k === 'right') closeSide();
      else if (k === 'left') pickCategory();
      else ui.list.key(k);
      return;
    }
    if (mode === 'controls') {
      if (k === 'back' || k === 'down' || k === 'up') { mode = ''; ui.ctl.focus(false); showBar(k === 'back' ? 1 : 1500); return; }
      if (ui.ctl.key(k)) { if (k !== 'ok') showBar(8000); }
      return;
    }
    if (k === 'back') { P.minimize(); return; }
    if (k === 'ok' && P.status === 'waiting') { P.retry(); return; }
    if (k === 'info') { showBar(6000); return; }
    if (k === 'ok' || (!c.live && (k === 'up' || k === 'down'))) {
      mode = 'controls'; ui.ctl.i = 0; ui.ctl.active = true; showBar(8000);
      return;
    }
    if (c.live) {
      if (k === 'up') P.zap(1);
      if (k === 'down') P.zap(-1);
      if (k === 'left' || k === 'list') openSide();
      if (k === 'right') showBar(6000);
    } else {
      if (k === 'left') seekBy(-10000);
      if (k === 'right') seekBy(10000);
    }
  };
})();
