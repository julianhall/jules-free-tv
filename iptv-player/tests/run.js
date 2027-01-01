/* node tests/run.js [screenshot folder]   Needs playwright and a Chrome install. */
const { chromium } = require('playwright'), prov = require('./provider'), fs = require('fs'), path = require('path');
const shots = process.argv[2], PORT = 8123, KEY = { left: 37, up: 38, right: 39, down: 40, ok: 13, back: 10009, chup: 427, chdown: 428, guide: 458, playpause: 10252, prev: 10190 };
let fails = 0;
const check = (n, v, x) => { if (!v) fails++; console.log((v ? 'ok    ' : 'FAIL  ') + n + (v || x === undefined ? '' : '  -> ' + JSON.stringify(x))); };
(async () => {
  const srv = await prov.start(PORT);
  const b = await chromium.launch({ executablePath: process.env.CHROME || '/usr/bin/google-chrome', args: ['--no-sandbox'] });
  const errors = [];
  async function open(tv) {
    const c = await b.newContext({ viewport: { width: 1920, height: 1080 } }), p = await c.newPage();
    p.on('pageerror', e => errors.push(e.message));
    await p.route('**/$WEBAPIS/**', r => r.fulfill({ contentType: 'text/javascript', body: tv ? fs.readFileSync(path.join(__dirname, 'fake-avplay.js'), 'utf8') : '' }));
    await p.goto('http://localhost:' + PORT + '/');
    p.k = async (...ks) => { for (const k of ks) { await p.evaluate(c => document.dispatchEvent(new KeyboardEvent('keydown', { keyCode: c, bubbles: true, cancelable: true })), KEY[k] || 48 + +k); await p.waitForTimeout(40); } };
    p.shot = n => shots && p.screenshot({ path: path.join(shots, n + '.png') });
    p.dlg = () => p.evaluate(() => { const d = document.querySelectorAll('.dialog'); return d.length ? d[d.length - 1].innerText : ''; });
    p.is = (f, t = 8000) => p.waitForFunction(f, null, { timeout: t }).then(() => true, () => false);
    return p;
  }
  let p = await open(true);
  const ev = f => p.evaluate(f);

  // --- first run, login ---
  await p.waitForTimeout(300); await p.shot('01-welcome');
  const fill = v => p.evaluate(v => { const f = document.querySelectorAll('.field'); v.forEach((x, i) => { f[i].value = x; }); }, v);
  await fill([`localhost:${PORT}/player_api.php`, 'jules', 'wrong']);
  await p.k('down', 'down', 'down', 'down', 'down', 'down', 'ok');
  check('wrong password is explained', await p.is(() => /not accepted/.test(document.querySelector('.say').textContent)));
  await fill([`localhost:${PORT}`, 'jules', 'p@ss/1']);
  await p.k('ok');
  check('login loads 3000 channels', await p.is(() => IP.lib.channels.length === 3000 && IP.shell.name === 'live'));
  check('gzipped guide downloads and parses', await p.is(() => IP.epg.updated > 0, 30000), await ev(() => IP.epg.error));
  check('guide has the right programme now', await ev(() => { const c = IP.lib.channels[2], e = IP.epg.at(c, Date.now()); return e && /^Show 3-6 & Friends$/.test(e.title) && e.desc === 'Caf\u00e9 description 6' && e.start <= Date.now() && e.stop > Date.now(); }), await ev(() => IP.epg.at(IP.lib.channels[2], Date.now())));
  check('channel without a guide id matches by name', await ev(() => !!IP.epg.at(IP.lib.channels[49], Date.now())));
  check('only visible rows are drawn', await ev(() => document.querySelectorAll('.live .chan .cell').length <= 11));

  // --- playback ---
  await p.k('ok');
  check('OK plays through AVPlay', await p.is(() => IP.player.status === 'playing'));
  check('stream address', await ev(() => fakeTV.opened[0]) === `http://localhost:${PORT}/live/jules/p%40ss%2F1/1001.ts`, await ev(() => fakeTV.opened));
  check('full-screen video, screen saver off', await ev(() => fakeTV.rect.join() === '0,0,1920,1080' && fakeTV.saver === 0));
  await p.k('chup'); check('CH+ changes channel', await ev(() => IP.player.cur.ch.num === 2));
  await p.k('down'); check('Down goes back', await ev(() => IP.player.cur.ch.num === 1));
  await p.k('prev'); check('previous channel', await ev(() => IP.player.cur.ch.num === 2));
  await p.k('1', '2', '3'); check('number entry', await p.is(() => IP.player.cur.ch.num === 123));
  await p.k('left'); await p.shot('02-side-list'); await p.k('down', 'ok'); check('channel list overlay', await ev(() => IP.player.cur.ch.num === 124));
  await p.is(() => IP.player.status === 'playing'); await p.k('back');
  check('Back keeps playing in the corner', await ev(() => !IP.player.full && IP.player.status === 'playing' && fakeTV.rect.join() === '1284,40,596,335'), await ev(() => fakeTV.rect));
  await p.k('right', 'down', 'down', 'ok'); // archive channel 124 is odd index -> no catch-up; third action is the guide
  check('Show in guide', await ev(() => IP.shell.name === 'guide'));
  await p.shot('03-guide');
  check('preview moves with the guide', await ev(() => fakeTV.rect.join() === '1400,40,480,270'), await ev(() => fakeTV.rect));

  // --- hang recovery ---
  await p.k('ok'); await ev(() => IP.store.setting('stall', 2));
  await p.waitForTimeout(1500);
  let n = await ev(() => fakeTV.opened.length);
  await p.waitForTimeout(3500); check('healthy stream is left alone', await ev(() => fakeTV.opened.length) === n);
  await ev(() => { fakeTV.frozen = true; });
  check('frozen stream is noticed and replayed', await p.is(() => IP.player.restarts === 1, 5000));
  await ev(() => { fakeTV.frozen = false; });
  check('and plays again, same address', await p.is(() => IP.player.status === 'playing') && await ev(n => fakeTV.opened.length === n + 1 && fakeTV.opened[n] === fakeTV.opened[n - 1], n).catch(() => false) || await p.evaluate(n => fakeTV.opened.length === n + 1 && fakeTV.opened[n] === fakeTV.opened[n - 1], n));
  await p.waitForTimeout(800); await ev(() => fakeTV.fire('onbufferingstart')); await ev(() => { fakeTV.frozen = true; });
  check('endless buffering is replayed', await p.is(() => IP.player.restarts === 2, 5000)); await ev(() => { fakeTV.frozen = false; });
  await p.is(() => IP.player.status === 'playing'); await p.waitForTimeout(500); await ev(() => fakeTV.fire('onerror', 'PLAYER_ERROR_CONNECTION_FAILED'));
  await p.shot('04-restarting');
  check('dropped connection is replayed', await p.is(() => IP.player.restarts === 3 && IP.player.status === 'playing'));
  await p.waitForTimeout(500); await ev(() => fakeTV.fire('onstreamcompleted')); check('live stream that ends is replayed', await p.is(() => IP.player.restarts === 4 && IP.player.status === 'playing', 12000));
  await p.k('playpause'); await p.waitForTimeout(3200); check('pausing is not a freeze', await ev(() => IP.player.restarts === 4 && fakeTV.state() === 'PAUSED')); await p.k('playpause');
  await ev(() => { fakeTV.noClock = true; }); await p.k('chup'); await p.waitForTimeout(4000);
  check('stream without a clock is not restarted', await ev(() => IP.player.restarts === 4 && IP.player.status === 'playing')); await ev(() => { fakeTV.noClock = false; });
  await p.k('ok'); await p.waitForTimeout(300); await p.shot('05-controls');
  await ev(() => { [].filter.call(document.querySelectorAll('.controls .btn'), b => b.textContent === 'Audio')[0].click(); });
  check('audio tracks listed', /ENG · Surround/.test(await p.dlg()), await p.dlg()); await p.k('down', 'ok'); check('audio track chosen', await ev(() => fakeTV.track.join() === 'AUDIO,2'));

  // --- catch-up ---
  await ev(() => { const c = IP.lib.channels[0]; IP.player.archive(c, IP.epg.range(c, Date.now() - 3 * 36e5, Date.now() - 2 * 36e5)[0]); });
  const arch = await ev(() => { const c = IP.player.cur, d = new Date(c.start + 36e5), z = x => ('0' + x).slice(-2); return [fakeTV.opened.slice(-1)[0], `/60/${d.getUTCFullYear()}-${z(d.getUTCMonth() + 1)}-${z(d.getUTCDate())}:${z(d.getUTCHours())}-${z(d.getUTCMinutes())}/1001.ts`]; });
  check('catch-up address in provider time', arch[0].endsWith(arch[1]), arch);
  await p.is(() => IP.player.status === 'playing'); for (let i = 0; i < 9; i++) await p.k('right');
  check('catch-up seeks by asking for a later start', await p.is(() => /\/59\//.test(fakeTV.opened.slice(-1)[0])), await ev(() => fakeTV.opened.slice(-1)));
  await p.k('back');

  // --- guide keys ---
  await p.k('guide'); const t0 = await p.evaluate(() => document.querySelector('.upper h1').textContent);
  await p.k('right'); check('guide moves to the next programme', await p.evaluate(t => document.querySelector('.upper h1').textContent !== t, t0));
  await p.k('ok'); check('future programme offers a reminder', /Remind me/.test(await p.dlg()), await p.dlg()); await p.shot('06-programme'); await p.k('ok');
  check('reminder saved', await ev(() => IP.store.get('remind', []).length === 1));
  for (let i = 0; i < 60; i++) await p.k('right'); check('guide scrolls to its end without getting stuck', await ev(() => !!document.querySelector('.prog.focus')));
  await p.k('back', 'left'); check('left from now reaches the channel name', await ev(() => !!document.querySelector('.who.focus')));
  await p.k('ok'); await p.k('back', 'left'); check('then the menu', await ev(() => IP.shell.zone === 'nav'));

  // --- films and series ---
  await p.k('down', 'ok'); check('movies load', await p.is(() => document.querySelectorAll('.movies .grid .cell:not(.none)').length === 10));
  await p.waitForTimeout(200); await p.k('ok'); await p.waitForTimeout(300); await p.shot('07-movie');
  await ev(() => { fakeTV.dur = 5400000; }); await p.k('ok'); await p.is(() => IP.player.status === 'playing');
  check('film address', /\/movie\/jules\/.*\/1\.mkv$/.test(await ev(() => fakeTV.opened.slice(-1)[0])));
  for (let i = 0; i < 12; i++) await p.k('right'); await p.waitForTimeout(1500);
  await ev(() => { fakeTV.frozen = true; window.r0 = IP.player.restarts; }); await p.is(() => IP.player.restarts > r0, 5000); await ev(() => { fakeTV.frozen = false; fakeTV.seeks = []; });
  check('frozen film restarts where it was', await p.is(() => IP.player.status === 'playing' && fakeTV.seeks[0] >= 120000), await ev(() => fakeTV.seeks));
  await p.k('back'); check('resume offered', await ev(() => /Resume from 2:/.test(document.querySelector('.page').innerText)));
  await p.k('back');
  await ev(() => IP.shell.show('series')); await p.is(() => document.querySelectorAll('.series .grid .cell:not(.none)').length === 1); await p.waitForTimeout(200); await p.k('ok'); await p.is(() => !!document.querySelector('.eps')); await p.k('down', 'ok'); await p.is(() => IP.player.status === 'playing');
  await ev(() => fakeTV.fire('onstreamcompleted')); check('next episode plays by itself', await p.is(() => /\/72\.mp4$/.test(fakeTV.opened.slice(-1)[0])));
  await p.k('back');

  // --- lock, hide, search ---
  await ev(() => { IP.store.setting('pin', '1234'); IP.lib.setCatState('live', '1', 'locked'); IP.lib.setCatState('live', '2', 'hidden'); });
  check('locked and hidden channels disappear', await ev(() => IP.lib.list('all').length === 2500));
  await ev(() => IP.ui.unlock(() => {})); await p.k('1', '2', '3', '4'); check('PIN unlocks', await ev(() => IP.lib.list('all').length === 2750));
  await ev(() => { IP.shell.show('search'); const i = document.querySelector('.search input'); i.value = 'show 77-'; i.oninput(); }); await p.waitForTimeout(700);
  check('search finds programmes', await ev(() => /Programme/.test(document.querySelector('.results').innerText))); await p.shot('08-search');
  await ev(() => IP.shell.show('settings')); await p.shot('09-settings');

  // --- restart from cache, background ---
  const logs = prov.log.length; await p.reload();
  check('reopens from saved data without downloading', await p.is(() => IP.lib.channels.length === 3000 && IP.epg.updated > 0 && IP.shell.name === 'live') && prov.log.length === logs, prov.log.slice(logs));
  check('no AVPlay call in a forbidden state', (await ev(() => fakeTV.bad)).length === 0, await ev(() => fakeTV.bad));

  // --- M3U ---
  const m = await p.evaluate(async port => { const d = await IP.lib.fetch({ type: 'm3u', url: `http://localhost:${port}/list.m3u` }); IP.lib.adopt({ id: 'm', type: 'm3u', name: 'm' }, d); const c = IP.lib.channels; return { d, arch: IP.lib.archiveUrl(c[1], 1e12, 1e12 + 6e5) }; }, PORT);
  check('M3U: names, groups, user agents', m.d.channels.length === 2 && m.d.channels[0].cat === 'News, World' && m.d.channels[0].ua === 'Foo' && m.d.channels[1].name === 'Eight, the channel' && m.d.channels[1].ua === 'Bar/1', m.d.channels);
  check('M3U: films and episodes split out', m.d.movies.length === 1 && m.d.series[0].name === 'Big Show' && m.d.series[0].episodes[0].season === 2);
  check('M3U: catch-up template', m.arch === 'http://h/8?s=1000000000&d=600', m.arch);
  check('M3U: guide from playlist header, matched by name', await p.is(() => IP.epg.at(IP.lib.channels[0], Date.now()) && IP.epg.at(IP.lib.channels[1], Date.now()), 15000));

  // --- sample mode ---
  p = await open(false);
  await p.evaluate(() => [].filter.call(document.querySelectorAll('.btn'), b => /sample/.test(b.textContent))[0].click());
  await p.is(() => IP.epg.updated > 0); await p.evaluate(() => IP.store.setting('hintSeen', true)); await p.k('down', 'ok'); await p.is(() => IP.player.status === 'playing'); await p.waitForTimeout(400); await p.shot('10-playing');
  await p.evaluate(() => IP.player.minimize()); await p.waitForTimeout(300); await p.shot('11-live');
  await p.evaluate(() => IP.shell.show('guide')); await p.waitForTimeout(300); await p.shot('12-guide');
  await p.evaluate(() => IP.shell.show('movies')); await p.waitForTimeout(400); await p.shot('13-movies');
  await p.evaluate(() => { IP.shell.show('series'); setTimeout(() => IP.screens.series.openItem(IP.lib.vod.series.items[0]), 100); }); await p.waitForTimeout(400); await p.shot('14-series');
  check('no script errors', errors.length === 0, errors);
  await b.close(); srv.close();
  console.log(fails ? fails + ' FAILED' : 'all passed'); process.exit(fails ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
