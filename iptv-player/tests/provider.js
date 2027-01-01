/* A stand-in Xtream / M3U provider for the tests. Serves the app too, on the same port. */
const http = require('http'), fs = require('fs'), path = require('path'), zlib = require('zlib');
const ROOT = path.join(__dirname, '..');
const N = +process.env.CHANNELS || 3000, CATS = 12;
const p2 = n => String(n).padStart(2, '0');
const stamp = ms => { const d = new Date(ms + 3600000); return `${d.getUTCFullYear()}${p2(d.getUTCMonth() + 1)}${p2(d.getUTCDate())}${p2(d.getUTCHours())}${p2(d.getUTCMinutes())}00 +0100`; };
const log = [];
function xmltv() {
  const base = Math.floor(Date.now() / 1800000) * 1800000 - 6 * 3600000;
  let s = '<?xml version="1.0" encoding="UTF-8"?>\n<tv>\n';
  for (let i = 1; i <= N; i++) s += `<channel id="Chan${i}.tv"><display-name>Channel ${i}</display-name></channel>\n`;
  for (let i = 1; i <= N; i++) for (let k = 0; k < 60; k++) s += `<programme start="${stamp(base + k * 3600000)}" stop="${stamp(base + (k + 1) * 3600000)}" channel="Chan${i}.tv">\n<title lang="en">Show ${i}-${k} &amp; Friends</title><desc>Caf\u00e9 description ${k}</desc><category>Drama</category></programme>\n`;
  return zlib.gzipSync(s);
}
let guide;
module.exports = { log, start: port => new Promise(ok => {
  const srv = http.createServer((q, r) => {
    const u = new URL(q.url, 'http://x'), a = u.searchParams.get('action'), g = k => u.searchParams.get(k);
    const json = o => { r.setHeader('content-type', 'application/json'); r.end(JSON.stringify(o)); };
    if (u.pathname === '/player_api.php') {
      log.push('api ' + (a || 'login'));
      if (g('username') !== 'jules' || g('password') !== 'p@ss/1') return json({ user_info: { auth: 0 } });
      const now = new Date(Date.now() + 3600000);
      if (!a) return json({ user_info: { auth: 1, status: 'Active', exp_date: '1830000000', max_connections: '2' }, server_info: { timestamp_now: Math.floor(Date.now() / 1000), time_now: now.toISOString().slice(0, 19).replace('T', ' ') } });
      if (a === 'get_live_categories') return json([...Array(CATS)].map((_, i) => ({ category_id: String(i + 1), category_name: 'Group ' + (i + 1) })));
      if (a === 'get_live_streams') return json([...Array(N)].map((_, i) => ({ num: i + 1, name: 'Channel ' + (i + 1), stream_id: 1000 + i + 1, stream_icon: '', epg_channel_id: i % 50 === 49 ? null : `Chan${i + 1}.tv`, category_id: String(i % CATS + 1), tv_archive: i % 2 ? 0 : 1, tv_archive_duration: 3 })));
      if (a === 'get_vod_categories') return json([{ category_id: '1', category_name: 'Drama' }]);
      if (a === 'get_vod_streams') return json([...Array(40)].map((_, i) => ({ stream_id: i + 1, name: 'Film ' + (i + 1), category_id: '1', container_extension: 'mkv', rating: '7.2' })));
      if (a === 'get_vod_info') return json({ info: { plot: 'A plot.', genre: 'Drama', duration_secs: 5400 } });
      if (a === 'get_series_categories') return json([{ category_id: '9', category_name: 'Crime' }]);
      if (a === 'get_series') return json([{ series_id: 5, name: 'The Case', category_id: '9', plot: 'Who did it?' }]);
      if (a === 'get_series_info') return json({ episodes: { 1: [{ id: '71', title: 'One', episode_num: 1, season: 1, container_extension: 'mp4' }, { id: '72', title: 'Two', episode_num: 2, season: 1, container_extension: 'mp4' }] } });
      if (a === 'get_short_epg') return json({ epg_listings: [] });
      return json([]);
    }
    if (u.pathname === '/xmltv.php') { log.push('xmltv'); r.end(guide || (guide = xmltv())); return; }
    if (u.pathname === '/list.m3u') return r.end(`#EXTM3U url-tvg="http://localhost:${port}/xmltv.php"\r\n#EXTINF:-1 tvg-id="" group-title="News, World",UK: Channel 7 HD\r\n#EXTVLCOPT:http-user-agent=Foo\r\nhttp://h/live/7.ts\r\n#EXTINF:-1 tvg-id="chan8.tv" catchup="default" catchup-days="3" catchup-source="http://h/8?s=\${start}&d={duration}",Eight, the channel\r\nhttp://h/8.m3u8|User-Agent=Bar%2F1\r\n#EXTINF:-1 group-title="Films",A Film\r\nhttp://h/movie/u/p/1.mkv\r\n#EXTINF:-1 group-title="Shows",Big Show S02E03 Title\r\nhttp://h/series/u/p/2.mkv`);
    const f = path.normalize(path.join(ROOT, u.pathname === '/' ? 'index.html' : u.pathname));
    if (!f.startsWith(ROOT) || !fs.existsSync(f)) { r.statusCode = 404; return r.end(); }
    r.setHeader('content-type', { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.woff2': 'font/woff2', '.png': 'image/png' }[path.extname(f)] || 'application/octet-stream');
    fs.createReadStream(f).pipe(r);
  }).listen(port, () => ok(srv));
}) };
if (require.main === module) module.exports.start(+process.argv[2] || 8099).then(() => console.log('http://localhost:' + (process.argv[2] || 8099) + '  login: jules / p@ss/1'));
