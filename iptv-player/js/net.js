/* Downloads. Large files are streamed and unpacked in small steps so the interface stays responsive. */
(function () {
  'use strict';
  var N = IP.net = {}, STEP = 65536;

  function explain(status) {
    if (status === 401 || status === 403) return 'The provider refused the login (' + status + ').';
    if (status === 404) return 'Nothing was found at that address (404).';
    return 'The server answered with error ' + status + '.';
  }
  N.json = function (url, timeout) {
    return new Promise(function (ok, bad) {
      var x = new XMLHttpRequest();
      x.open('GET', url);
      x.timeout = timeout || 30000;
      x.onload = function () {
        if (x.status && (x.status < 200 || x.status > 299)) return bad(new Error(explain(x.status)));
        try { ok(JSON.parse(x.responseText)); } catch (e) { bad(new Error('The server did not send the expected data. Check the address.')); }
      };
      x.onerror = function () { bad(new Error('Could not reach the server. Check the address and your network.')); };
      x.ontimeout = function () { bad(new Error('The server took too long to answer.')); };
      x.send();
    });
  };

  function pause() { return new Promise(function (ok) { setTimeout(ok, 0); }); }

  /* Calls onText(string) with decoded text, unpacking gzip when the data is gzipped. */
  N.stream = function (url, onText, onBytes) {
    var dec = null, gz = null, started = false, total = 0, last = Date.now();

    function text(bytes, final) {
      if (!dec) {
        var head = '', enc = 'utf-8';
        for (var i = 0; i < Math.min(200, bytes.length); i++) head += String.fromCharCode(bytes[i]);
        var m = /encoding=["']([\w-]+)["']/i.exec(head);
        if (m) enc = m[1];
        try { dec = new TextDecoder(enc); } catch (e) { dec = new TextDecoder('utf-8'); }
      }
      var s = dec.decode(bytes, { stream: !final });
      if (s) onText(s);
    }
    function feed(bytes) {
      var pos = 0;
      if (!started && bytes.length) {
        started = true;
        if (bytes[0] === 0x1f && bytes[1] === 0x8b) gz = new fflate.Gunzip(function (d, f) { text(d, f); });
      }
      function step() {
        while (pos < bytes.length) {
          var part = bytes.subarray(pos, pos + STEP);
          pos += STEP;
          if (gz) gz.push(part, false); else text(part, false);
          if (Date.now() - last > 14) { return pause().then(function () { last = Date.now(); return step(); }); }
        }
        return Promise.resolve();
      }
      total += bytes.length;
      if (onBytes) onBytes(total);
      return step();
    }
    function viaFetch() {
      var ctl = typeof AbortController === 'function' ? new AbortController() : null, timer;
      function arm() { clearTimeout(timer); timer = setTimeout(function () { if (ctl) ctl.abort(); }, 60000); }
      arm();
      return fetch(url, ctl ? { signal: ctl.signal } : {}).then(function (r) {
        if (!r.ok) throw new Error(explain(r.status));
        var rd = r.body.getReader();
        function next() {
          arm();
          return rd.read().then(function (c) {
            if (!c.done) return feed(c.value).then(next);
          });
        }
        return next();
      }).then(function () { clearTimeout(timer); }, function (e) {
        clearTimeout(timer);
        if (e.name === 'AbortError') throw new Error('The download stalled.');
        throw e.name === 'TypeError' ? new Error('Could not reach the server. Check the address and your network.') : e;
      });
    }
    function viaXhr() {
      return new Promise(function (ok, bad) {
        var x = new XMLHttpRequest();
        x.open('GET', url);
        x.responseType = 'arraybuffer';
        x.timeout = 180000;
        x.onload = function () {
          if (x.status && (x.status < 200 || x.status > 299)) return bad(new Error(explain(x.status)));
          feed(new Uint8Array(x.response)).then(ok, bad);
        };
        x.onerror = function () { bad(new Error('Could not reach the server. Check the address and your network.')); };
        x.ontimeout = function () { bad(new Error('The download took too long.')); };
        x.send();
      });
    }
    var can = typeof fetch === 'function' && typeof ReadableStream === 'function' && /^https?:/.test(url);
    return (can ? viaFetch() : viaXhr()).then(function () { return total; });
  };
})();
