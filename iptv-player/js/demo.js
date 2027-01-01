/* Made-up channels, listings and films, so the app can be tried without a provider. */
(function () {
  'use strict';
  var U = IP.util, D = IP.demo = {};
  var LINE = {
    News: ['Meridian News', 'Harbour 24', 'World Desk', 'Business Hour', 'Parliament Live', 'Local Eye'],
    Sport: ['Touchline 1', 'Touchline 2', 'Ringside', 'Open Road Racing', 'Summit Sports', 'Court Central'],
    Films: ['Silver Reel', 'Midnight Cinema', 'Classic House', 'Matinee', 'Cinema Nord'],
    Documentary: ['Wild Atlas', 'Deep Time', 'Made by Hand', 'Orbit', 'True North'],
    Kids: ['Puddle', 'Kite Club', 'Little Explorers', 'Cartoon Attic'],
    Music: ['Vinyl', 'Night Jazz', 'Concert Hall', 'Front Row Live']
  };
  var SHOWS = {
    News: ['Morning Briefing', 'The Noon Report', 'World Desk Live', 'Money and Markets', 'The Long Interview', 'Weather Watch', 'Evening Headlines', 'Press Review'],
    Sport: ['Match Night', 'The Warm-Up', 'Classic Finals', 'Five-Set Thriller', 'Grid Walk', 'Post-Match', 'Winter Cup Highlights', 'Trackside'],
    Films: ['The Lighthouse Keeper', 'A Winter in Lisbon', 'Paper Boats', 'Last Train North', 'The Cartographer', 'Two Rooms', 'Night Ferry'],
    Documentary: ['Rivers of Ice', 'The Clockmakers', 'Forest Floor', 'Building the Bridge', 'Moons of Saturn', 'Salt Roads', 'The Glassblower'],
    Kids: ['Puddle and Friends', 'Captain Crumb', 'Counting Stars', 'The Tree Fort', 'Robot Recess', 'Bedtime Atlas'],
    Music: ['Live at the Mill', 'Blue Hour', 'Album of the Day', 'Strings After Dark', 'The Session']
  };
  var DESC = 'This is a sample listing. With your own provider connected, the real programme description downloaded from the guide appears here.';
  D.load = function () {
    var chans = [], cats = [], n = 0;
    Object.keys(LINE).forEach(function (c) {
      cats.push({ id: c, name: c });
      LINE[c].forEach(function (name) {
        n++;
        chans.push({ id: 'd' + n, num: n, name: name, cat: c, logo: '', epgId: 'demo.' + n, url: 'demo:' + name, archive: n % 3 === 1 ? 'demo' : '', archiveDays: n % 3 === 1 ? 2 : 0 });
      });
    });
    return { cats: cats, channels: chans };
  };
  D.epg = function (chans) {
    var data = {}, day = new Date(), end;
    day.setHours(0, 0, 0, 0);
    end = +day + 3 * U.DAY;
    chans.forEach(function (c) {
      var t = +day - 2 * U.DAY, a = [], i = c.num * 7, s = SHOWS[c.cat];
      while (t < end) {
        var len = (c.cat === 'Films' ? [90, 105, 120] : [30, 60, 30, 45, 90, 45])[i % (c.cat === 'Films' ? 3 : 6)] * U.MIN;
        a.push([t, t + len, s[i % s.length], DESC, c.cat]);
        t += len; i += 1 + (c.num % 3);
      }
      data[c.epgId] = a;
    });
    return data;
  };
  D.movies = function () {
    var t = ['The Lighthouse Keeper', 'A Winter in Lisbon', 'Paper Boats', 'Last Train North', 'The Cartographer', 'Two Rooms', 'Night Ferry', 'Copper Sky', 'The Understudy', 'Low Tide', 'Nine Bridges', 'The Orchard', 'Signal Lost', 'Harvest Moon', 'The Quiet Coast', 'Tin Roof'];
    return {
      cats: [{ id: 'dr', name: 'Drama' }, { id: 'th', name: 'Thriller' }],
      items: t.map(function (n, i) { return { id: 'm' + i, name: n, cat: i % 2 ? 'th' : 'dr', poster: '', url: 'demo:' + n, plot: 'A sample film. Your provider\u2019s posters, plots and ratings appear here.', year: String(2010 + i), rating: 6 + (i % 4) * 0.7, duration: 95 * U.MIN }; })
    };
  };
  D.series = function () {
    var t = ['Harbour Street', 'The Night Desk', 'Cold Water', 'Allotment', 'Signal Box', 'The Repair Shed'];
    return {
      cats: [{ id: 'se', name: 'Series' }],
      items: t.map(function (n, i) {
        var e = [];
        for (var s = 1; s <= 2; s++) for (var k = 1; k <= 6; k++) e.push({ id: 'e' + i + s + k, title: 'Chapter ' + k, season: s, num: k, url: 'demo:' + n + ' S' + s + ' E' + k, plot: '' });
        return { id: 's' + i, name: n, cat: 'se', poster: '', plot: 'A sample series with two seasons.', year: '2024', rating: 8, episodes: e };
      })
    };
  };
})();
