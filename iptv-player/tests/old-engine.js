/* node tests/old-engine.js <path to an old Chromium> [screenshot folder]: runs the app on the web engine of an older TV. The 2021 models use Chromium 76. */
const { spawn } = require('child_process'), fs = require('fs'), path = require('path'), prov = require('./provider');
const sleep = ms => new Promise(r => setTimeout(r, ms));
(async () => {
  const srv = await prov.start(8124), out = process.argv[3];
  const c = spawn(process.argv[2], ['--headless', '--no-sandbox', '--disable-gpu', '--remote-debugging-port=9333', '--window-size=1920,1080', '--user-data-dir=' + fs.mkdtempSync('/tmp/old-'), 'about:blank'], { stdio: 'ignore' });
  let t; for (let i = 0; i < 40 && !t; i++) { await sleep(250); t = await fetch('http://127.0.0.1:9333/json').then(r => r.json()).then(l => l.find(x => x.type === 'page')).catch(() => null); }
  const ws = new WebSocket(t.webSocketDebuggerUrl); await new Promise(r => { ws.onopen = r; });
  let id = 0; const wait = {}, errors = [];
  ws.onmessage = m => { const d = JSON.parse(m.data); if (d.id) wait[d.id](d.result || d); else if (d.method === 'Runtime.exceptionThrown') errors.push(d.params.exceptionDetails.exception.description); };
  const send = (method, params) => new Promise(r => { wait[++id] = r; ws.send(JSON.stringify({ id, method, params })); });
  const ev = async e => { const r = await send('Runtime.evaluate', { expression: e, returnByValue: true }); return r.result.value; };
  const until = async (n, e, s = 20) => { for (let i = 0; i < s * 5; i++) { if (await ev(e)) { console.log('ok    ' + n); return; } await sleep(200); } console.log('FAIL  ' + n); process.exitCode = 1; };
  const key = async k => { await ev(`document.dispatchEvent(Object.defineProperty(new KeyboardEvent('keydown',{bubbles:true}),'keyCode',{value:${k}}))`); await sleep(60); };
  const shot = async n => { if (out) fs.writeFileSync(path.join(out, n + '.png'), Buffer.from((await send('Page.captureScreenshot', {})).data, 'base64')); };
  await send('Runtime.enable'); await send('Page.enable');
  await send('Page.addScriptToEvaluateOnNewDocument', { source: fs.readFileSync(path.join(__dirname, 'fake-avplay.js'), 'utf8') });
  await send('Page.navigate', { url: 'http://localhost:8124/' }); await until('starts', `!!window.IP && IP.shell.name==='setup'`);
  console.log('      ' + await ev('navigator.userAgent'));
  await ev(`(function(){var f=document.querySelectorAll('.field');f[0].value='localhost:8124';f[1].value='jules';f[2].value='p@ss/1';[].filter.call(document.querySelectorAll('.btn'),function(b){return b.textContent==='Connect'})[0].click()})()`);
  await until('login and channels', `IP.lib.channels.length===3000 && IP.shell.name==='live'`);
  await until('guide download', `IP.epg.updated>0 && !!IP.epg.at(IP.lib.channels[0],Date.now())`, 40); await sleep(300); await shot('old-live');
  await key(13); await until('plays', `IP.player.status==='playing'`); await ev(`IP.store.setting('stall',2)`); await sleep(1500);
  await ev('fakeTV.frozen=true'); await until('frozen stream replayed', 'IP.player.restarts===1', 6); await ev('fakeTV.frozen=false'); await until('plays again', `IP.player.status==='playing'`);
  await key(458); await sleep(200); await key(39); await shot('old-guide');
  await ev(`IP.shell.show('movies')`); await until('movies', `document.querySelectorAll('.movies .grid .cell:not(.none)').length===10`); await shot('old-movies');
  console.log(errors.length ? 'FAIL  script errors ' + errors.join('\n') : 'ok    no script errors'); if (errors.length) process.exitCode = 1;
  c.kill(); srv.close(); ws.close(); setTimeout(() => process.exit(), 200);
})();
