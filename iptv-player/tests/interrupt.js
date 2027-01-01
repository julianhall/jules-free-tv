/* node tests/interrupt.js   Stand-in videos, twitching clocks and failed reconnects. Needs playwright and a Chrome install. */
const { chromium } = require('playwright'), prov = require('./provider'), fs = require('fs'), path = require('path');
const shots = process.argv[2], PORT = 8125, KEY = { left: 37, up: 38, right: 39, down: 40, ok: 13, back: 10009, chup: 427, chdown: 428, guide: 458, playpause: 10252, prev: 10190 };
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


  await p.evaluate(port => { IP.store.saveSource({ id: 'x', type: 'xtream', name: 'x', url: 'http://localhost:' + port, user: 'jules', pass: 'p@ss/1' }); IP.store.setting('stall', 2); IP.openSource(IP.store.source()); }, PORT);
  await p.is(() => IP.lib.channels.length === 3000);
  const play = async (q, n) => { await q.evaluate(n => { fakeTV.opened = []; IP.player.restarts = 0; IP.player.live(IP.lib.channels[n], IP.lib.channels, 'All'); }, n); await q.is(() => IP.player.status === 'playing'); };
  // each case gets its own page, so they run side by side
  const q = []; for (let i = 0; i < 5; i++) { const c = await open(true); await c.evaluate(port => { IP.store.saveSource({ id: 'x', type: 'xtream', name: 'x', url: 'http://localhost:' + port, user: 'jules', pass: 'p@ss/1' }); IP.store.setting('stall', 2); IP.openSource(IP.store.source()); }, PORT); await c.is(() => IP.lib.channels.length === 3000); q.push(c); }
  await Promise.all([
    (async c => { await play(c, 1); await c.waitForTimeout(9500);
      await c.evaluate(() => { fakeTV.down = fakeTV.slate = true; });
      check('stand-in video in another format is replaced', await c.is(() => IP.player.restarts === 1, 4000), await c.evaluate(() => IP.player.log));
      check('tries again while the channel is still down', await c.is(() => IP.player.restarts === 2, 16000), await c.evaluate(() => IP.player.log));
      await c.evaluate(() => { fakeTV.down = false; });
      check('and the channel comes back by itself', await c.is(() => IP.player.restarts === 2 && IP.player.status === 'playing' && !fakeTV.slate, 26000), await c.evaluate(() => IP.player.log));
      await c.waitForTimeout(5000); check('then it is left alone', await c.evaluate(() => IP.player.restarts) === 2); })(q[0]),
    (async c => { await play(c, 2); await c.waitForTimeout(3500); await c.evaluate(() => fakeTV.jump(-3000));
      check('clock jump opens a fresh connection', await c.is(() => IP.player.restarts === 1 && IP.player.status === 'playing', 5000), await c.evaluate(() => IP.player.log));
      await c.evaluate(() => { IP.store.setting('reload', false); }); await c.waitForTimeout(3500); await c.evaluate(() => fakeTV.jump(60000)); await c.waitForTimeout(2500);
      check('setting turns it off', await c.evaluate(() => IP.player.restarts) === 1); })(q[1]),
    (async c => { await c.evaluate(() => IP.store.setting('stall', 8)); await play(c, 3); await c.waitForTimeout(5500); await c.evaluate(() => { fakeTV.fire('onbufferingstart'); fakeTV.frozen = true; }); await c.waitForTimeout(2600); await c.evaluate(() => { fakeTV.frozen = false; fakeTV.fire('onbufferingcomplete'); });
      check('picture that returns after long buffering is reloaded once', await c.is(() => IP.player.restarts === 1 && IP.player.status === 'playing', 5000), await c.evaluate(() => IP.player.log));
      await c.waitForTimeout(1500); await c.evaluate(() => fakeTV.fire('onbufferingstart')); await c.waitForTimeout(500); await c.evaluate(() => fakeTV.fire('onbufferingcomplete')); await c.waitForTimeout(12000);
      check('a short pause is not', await c.evaluate(() => IP.player.restarts) === 1, await c.evaluate(() => IP.player.log)); })(q[2]),
    (async c => { await play(c, 4); await c.waitForTimeout(3000); await c.evaluate(() => { fakeTV.fire('onbufferingstart'); fakeTV.frozen = true; window.tw = setInterval(() => fakeTV.jump(20), 400); });
      check('endless buffering with a twitching clock is replayed', await c.is(() => IP.player.restarts === 1, 6000), await c.evaluate(() => IP.player.log)); await c.evaluate(() => clearInterval(tw)); })(q[3]),
    (async c => { await play(c, 5); await c.waitForTimeout(3000); await c.evaluate(() => { fakeTV.dead = true; fakeTV.fire('onerror', 'PLAYER_ERROR_CONNECTION_FAILED'); });
      await c.is(() => IP.player.restarts === 2, 16000); await c.evaluate(() => { fakeTV.dead = false; });
      check('a failed reconnect keeps trying the format that worked', await c.is(() => IP.player.status === 'playing', 16000) && await c.evaluate(() => fakeTV.opened.length === 3 && fakeTV.opened.every(u => /\.ts$/.test(u))), await c.evaluate(() => fakeTV.opened)); })(q[4])
  ]);
  check('no script errors', errors.length === 0, errors);
  await b.close(); srv.close();
  console.log(fails ? fails + ' FAILED' : 'all passed'); process.exit(fails ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
