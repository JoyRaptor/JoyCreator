// The bridge between the page and the app (portal/SPEC.md). portal.cmd(name, args) gives a promise,
// portal.on(name, fn) hears events. The app may answer through window.__portalReply(json) and
// window.__portalEvent(json). Transports: window.ipc (Windows), window.__portalNative (Android),
// otherwise a small pretend for a plain browser.
(function () {
  'use strict';
  if (window.portal) return;
  var next = 0, waiting = {}, heard = {};
  function read(m) { return typeof m === 'string' ? JSON.parse(m) : m; }

  window.__portalReply = function (json) {
    var m = read(json), w = waiting[m.id];
    if (!w) return;
    delete waiting[m.id];
    if (m.ok) { w.yes(m.data); return; }
    var e = new Error(m.error || 'Joy Portal could not do that.');
    if (m.pad) e.pad = m.pad;                  // a pad that was changed elsewhere comes back with the refusal
    w.no(e);
  };
  window.__portalEvent = function (json) {
    var m = read(json);
    (heard[m.name] || []).slice().forEach(function (fn) {
      try { fn(m.data); } catch (e) { console.error(e); }
    });
  };

  var native_ = window.__portalNative;
  // On the phone the mixer lies under the first page: nothing of it shows before that page is chosen (home.js) and drawn (app.js).
  if (!native_ && document.body) document.body.classList.remove('early');
  if (native_) {
    native_.onmessage = function (e) {
      var m = read(e.data);
      if (m.id !== undefined) window.__portalReply(m); else window.__portalEvent(m);
    };
    native_.postMessage(JSON.stringify({ id: 0, cmd: 'hello' }));
  }

  function pretend(m) {
    var data = {
      devices: [{ id: 'web-desk', name: 'Pretend computer', kind: 'computer', state: 'online', path: 'direct', mine: true }],
      pair_open: { ticket: 'pretend-ticket', qr: 'pretend-ticket' },
      send_files: { job: 1 }, fetch: { job: 1 },
      receive_folder: { path: 'Downloads' },
      media: { title: '', artist: '', playing: false, volume: 40 },
      clips: [], just_now: [], browse: { path: m.args.path || '', items: [] }
    }[m.cmd];
    setTimeout(function () { window.__portalReply({ id: m.id, ok: true, data: data || {} }); }, 0);
  }

  function send(m) {
    if (window.ipc && window.ipc.postMessage) window.ipc.postMessage(JSON.stringify(m));
    else if (native_) native_.postMessage(JSON.stringify(m));
    else pretend(m);
  }

  window.portal = {
    cmd: function (name, args) {
      return new Promise(function (yes, no) {
        var id = ++next;
        waiting[id] = { yes: yes, no: no };
        try { send({ id: id, cmd: name, args: args || {} }); } catch (e) { delete waiting[id]; no(e); }
      });
    },
    on: function (name, fn) { (heard[name] = heard[name] || []).push(fn); }
  };
})();
