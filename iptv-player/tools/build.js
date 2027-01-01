/* node tools/build.js: writes dist/JulesFreeTV.wgt (for the TV) and dist/preview.html (to try in a browser). Needs the zip command. */
const fs = require('fs'), path = require('path'), { execFileSync } = require('child_process');
const root = path.join(__dirname, '..'), dist = path.join(root, 'dist'), rd = f => fs.readFileSync(path.join(root, f), 'utf8');
fs.mkdirSync(dist, { recursive: true });
const wgt = path.join(dist, 'JulesFreeTV.wgt');
fs.rmSync(wgt, { force: true });
execFileSync('zip', ['-q', '-X', '-r', wgt, 'config.xml', 'index.html', 'icon.png', 'css', 'js', 'vendor'], { cwd: root });

const b64 = f => fs.readFileSync(path.join(root, f)).toString('base64');
const css = rd('css/app.css').replace(/url\(\.\.\/(vendor[^)]+)\)/g, (m, f) => `url(data:font/woff2;base64,${b64(f)})`).replace(/^html, body \{.*$/m, '');
const scripts = [...rd('index.html').matchAll(/<script src="((?:js|vendor)[^"]+)"/g)].map(m => m[1]);
const js = f => (f === 'js/main.js' ? `IP.store.set('sources', [{ id: 'demo', type: 'demo', name: 'Sample channels' }]); IP.store.set('current', 'demo');\n` : '') + rd(f).replace(/<\/script/gi, '<\\/script');
fs.writeFileSync(path.join(dist, 'preview.html'), rd('tools/preview.html')
  .replace('/*APP_CSS*/', () => css)
  .replace('<!--APP_SCRIPTS-->', () => scripts.map(f => `<script>/* ${f} */\n${js(f)}\n</script>`).join('\n')));
console.log(fs.readdirSync(dist).map(f => f + ' ' + Math.round(fs.statSync(path.join(dist, f)).size / 1024) + ' KB').join('\n'));
