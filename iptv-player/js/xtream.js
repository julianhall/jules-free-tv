/* Xtream Codes API client. */
(function () {
  'use strict';
  var U = IP.util, X = IP.xtream = {};
  X.base = function (u) {
    u = String(u || '').trim();
    if (!/^https?:\/\//i.test(u)) u = 'http://' + u;
    return u.replace(/\/(player_api|get|xmltv)\.php.*$/i, '').replace(/\/+$/, '');
  };
  function cred(s) { return 'username=' + encodeURIComponent(s.user) + '&password=' + encodeURIComponent(s.pass); }
  function path(s) { return encodeURIComponent(s.user) + '/' + encodeURIComponent(s.pass) + '/'; }
  function api(s, action, timeout) {
    return IP.net.json(s.url + '/player_api.php?' + cred(s) + (action ? '&action=' + action : ''), timeout);
  }
  function list(v) {
    if (Array.isArray(v)) return v;
    return v && typeof v === 'object' ? Object.keys(v).map(function (k) { return v[k]; }) : [];
  }
  function cats(v) { return list(v).map(function (c) { return { id: String(c.category_id), name: c.category_name || 'Other' }; }); }

  X.login = function (s) {
    return api(s, '').then(function (r) {
      var i = r && r.user_info, v = (r && r.server_info) || {};
      if (!i || String(i.auth) === '0') throw new Error('The username or password was not accepted.');
      if (i.status && !/^(active|trial)$/i.test(i.status)) throw new Error('The provider says this account is ' + String(i.status).toLowerCase() + '.');
      var off = null, t = /(\d+)-(\d+)-(\d+) (\d+):(\d+):(\d+)/.exec(v.time_now || '');
      if (t && v.timestamp_now) {
        /* Round to 15 minutes: the two clocks are sampled at slightly different moments. */
        off = Math.round((Date.UTC(+t[1], t[2] - 1, +t[3], +t[4], +t[5], +t[6]) - v.timestamp_now * 1000) / 900000) * 900000;
      }
      return { expires: +i.exp_date * 1000 || 0, max: +i.max_connections || 0, tz: off === null ? -new Date().getTimezoneOffset() * 60000 : off };
    });
  };
  X.live = function (s) {
    return Promise.all([api(s, 'get_live_categories'), api(s, 'get_live_streams', 90000)]).then(function (r) {
      return {
        cats: cats(r[0]),
        channels: list(r[1]).map(function (c, i) {
          return {
            id: String(c.stream_id), name: c.name || 'Unnamed', num: +c.num || i + 1, cat: String(c.category_id || ''),
            logo: c.stream_icon || '', epgId: String(c.epg_channel_id || '').toLowerCase(),
            archive: +c.tv_archive ? 'xtream' : '', archiveDays: +c.tv_archive_duration || 0
          };
        })
      };
    });
  };
  X.movies = function (s) {
    return Promise.all([api(s, 'get_vod_categories'), api(s, 'get_vod_streams', 90000)]).then(function (r) {
      return {
        cats: cats(r[0]),
        items: list(r[1]).map(function (m) {
          return { id: String(m.stream_id), name: m.name || 'Untitled', cat: String(m.category_id || ''), poster: m.stream_icon || '', ext: m.container_extension || 'mp4', rating: +m.rating || 0 };
        })
      };
    });
  };
  X.series = function (s) {
    return Promise.all([api(s, 'get_series_categories'), api(s, 'get_series', 90000)]).then(function (r) {
      return {
        cats: cats(r[0]),
        items: list(r[1]).map(function (m) {
          return { id: String(m.series_id), name: m.name || 'Untitled', cat: String(m.category_id || ''), poster: m.cover || '', rating: +m.rating || 0, plot: m.plot || '', year: String(m.releaseDate || m.release_date || '').slice(0, 4), genre: m.genre || '' };
        })
      };
    });
  };
  X.movieInfo = function (s, id) {
    return api(s, 'get_vod_info&vod_id=' + encodeURIComponent(id)).then(function (r) {
      var i = (r && r.info) || {};
      return { plot: i.plot || i.description || '', genre: i.genre || '', cast: i.cast || i.actors || '', director: i.director || '', year: String(i.releasedate || i.release_date || '').slice(0, 4), duration: (+i.duration_secs || 0) * 1000 };
    });
  };
  X.episodes = function (s, id) {
    return api(s, 'get_series_info&series_id=' + encodeURIComponent(id)).then(function (r) {
      var out = [];
      list(r && r.episodes).forEach(function (season) {
        list(season).forEach(function (e) {
          out.push({ id: String(e.id), title: e.title || 'Episode ' + e.episode_num, season: +e.season || 1, num: +e.episode_num || 0, ext: e.container_extension || 'mp4', plot: (e.info && e.info.plot) || '' });
        });
      });
      return out;
    });
  };
  X.shortEpg = function (s, id) {
    return api(s, 'get_short_epg&limit=12&stream_id=' + encodeURIComponent(id)).then(function (r) {
      return list(r && r.epg_listings).map(function (e) {
        return [e.start_timestamp * 1000, e.stop_timestamp * 1000, U.b64(e.title), U.b64(e.description), ''];
      }).filter(function (p) { return p[0] > 0 && p[1] > p[0]; });
    });
  };
  X.liveUrls = function (s, id) {
    var b = s.url + '/live/' + path(s) + id, f = IP.store.settings().format;
    return f === 'hls' ? [b + '.m3u8', b + '.ts'] : [b + '.ts', b + '.m3u8'];
  };
  X.movieUrl = function (s, id, ext) { return s.url + '/movie/' + path(s) + id + '.' + ext; };
  X.episodeUrl = function (s, id, ext) { return s.url + '/series/' + path(s) + id + '.' + ext; };
  X.epgUrl = function (s) { return s.url + '/xmltv.php?' + cred(s); };
  /* Catch-up start times are written in the provider's own time zone. */
  X.archiveUrl = function (s, id, start, stop, tz) {
    var d = new Date(start + tz), p = U.pad;
    return s.url + '/timeshift/' + path(s) + Math.ceil((stop - start) / 60000) + '/' + d.getUTCFullYear() + '-' + p(d.getUTCMonth() + 1) + '-' + p(d.getUTCDate()) + ':' + p(d.getUTCHours()) + '-' + p(d.getUTCMinutes()) + '/' + id + '.ts';
  };
})();
