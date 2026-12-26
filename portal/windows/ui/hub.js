// Controls on the PC: the controllers plugged in here, and the pads that go to the phone. The editor is the phone's own
// (portal/ui/padroom.js); this file adds what only a PC has: a controller whose own presses put its parts on the canvas,
// and a real keyboard to teach with. A controller's set is a pad for no program, and a map from its buttons to the pad's
// parts, which the engine keeps and runs (CONTRACT.md, "Controllers on the computer").
(function () {
  'use strict';
  const room = window.PadRoom, B = window.PadBook, portal = window.portal;
  if (!room) return;
  const S = room.S, X = t => String(t).replace(/[&<>"']/g, m => `&#${m.charCodeAt(0)};`);
  let found = [], maps = {}, chord = null;

  const PIC = '<path d="M30 14h40c14 0 21 9 24 24 2.500 13 1 22-7 22-9 0-12-13-20-13H33c-8 0-11 13-20 13-8 0-9.500-9-7-22 3-15 10-24 24-24Z"/><circle cx="28" cy="29" r="6"/><circle cx="60" cy="38" r="5"/><path d="M40 34v9M35.500 38.500h9M72 23v.1M66.500 28.500v.1M77.500 28.500v.1M72 34v.1"/>';
  const PICTURE = `<svg class="ctl" viewBox="0 0 100 66" aria-hidden="true">${PIC}</svg>`;
  const kindOf = name => /playstation|dualshock|dualsense|wireless controller/i.test(name) ? 'playstation' : /switch|joy-con|nintendo/i.test(name) ? 'switch' : 'xbox';
  const live = k => found.find(c => c.key === k);
  const padOf = k => (Object.values(maps[k] || {})[0] || {}).pad;
  const setOf = k => room.list().find(d => d.id && d.id === padOf(k));
  const away = () => Object.keys(maps).filter(k => !live(k) && setOf(k)).map(key => ({ key, away: 1 }));

  room.hub = {
    // A pad as it comes from the engine: is it a controller's set, and which part is which button?
    mine(d) {
      const k = Object.keys(maps).find(k => padOf(k) === d.id);
      if (!k) return;
      d.controller = { id: k, kind: kindOf((live(k) || d).name) };
      d.parts.forEach(p => { delete p.code; });
      for (const [code, to] of Object.entries(maps[k])) if (d.parts[to.part]) d.parts[to.part].code = code;
    },
    async saved(d, r) {
      if (!d.controller) return;
      const key = d.controller.id, map = Object.fromEntries(d.parts.map((p, part) => [p.code, { pad: r.id, part }]).filter(e => e[0]));
      await portal.cmd('controller_map', { key, map });
      maps[key] = map;
      room.hub.mine(r);
      // He taught these himself on this very PC; what types, deletes or sends is still asked for, all at once.
      const all = r.parts.map((p, i) => p.ask && !p.allowed ? i : -1).filter(i => i >= 0);
      if (all.length) { S.ask = { l: r.name, all, say: all.map(i => `${B.hardName(d.controller.kind, r.parts[i].code)}: ${(r.parts[i].say || []).join(', ')}`) }; S.askOf = r; }
    },
    home() {
      const L = found.concat(away()), pads = room.list().filter(d => !d.controller && !d.programs.includes(B.HARDWARE));
      return `<div class="hubs"><h2>Controllers</h2><div class="ctls">${L.map(c => `<button type="button" class="${c.away ? 'away' : ''}" data-act="ctl:${X(c.key)}">${PICTURE}<b>${X((setOf(c.key) || c).name)}</b>${c.away ? '<small>Not connected</small>' : setOf(c.key) ? '' : '<small>Set it up</small>'}</button>`).join('')}${L.length ? '' : `<div class="gone">${PICTURE}<b>Plug in a controller</b></div>`}</div>
        <h2>Pads on your phone</h2><div class="grid">${pads.map(d => `<button type="button" data-act="pad:${X(d.id || 'ready:' + d.ready)}">${room.sign(d)}${X(d.name)}</button>`).join('')}${room.apps().length ? `<button type="button" data-act="add">${room.cross}Add</button>` : ''}</div></div>`;
    },
    act: {
      ctl(...k) {
        const key = k.join(':'), c = live(key), d = setOf(key);
        S.rain = 0;
        room.begin(d || { name: c.name.slice(0, 40), programs: [B.HARDWARE], sites: [], title: [], tabs: null, look: {}, parts: [], controller: { id: key, kind: kindOf(c.name) } });
      },
      pad(...id) { const d = room.list().find(e => (e.id || 'ready:' + e.ready) === id.join(':')); if (d) room.begin(d); },
      rain(v) { S.rain = +v; if (S.rain) { S.sel = -1; S.rec = null; } },
      bin() {
        const d = S.pad;
        S.mode = 'use';
        if (d.controller && d.id) { portal.cmd('controller_map', { key: d.controller.id, map: {} }).catch(e => { S.toast = { t: e.message }; room.draw(); }); delete maps[d.controller.id]; }
        room.remove(room.list().find(e => d.id ? e.id === d.id : e.ready === d.ready) || d);
      }
    },
    line: d => !live(d.controller.id) ? 'Not connected. You can still change it.' : d.parts.length ? 'Press the next one. Drag to move, click to teach.' : 'Press a button on it.',
    choice: () => `<div class="sets how"><button type="button" data-act="rain:0" aria-pressed="${!S.rain}">One at a time</button><button type="button" data-act="rain:1" aria-pressed="${!!S.rain}">All at once</button></div>`,
    // After every drawing: the canvas gets the window's room while he works on it; and are keys to be heard?
    drawn() {
      window.parent.hubMaking?.(S.mode !== 'use');
      const want = S.mode === 'edit' && S.rec;
      if (!want && chord) { chord(); chord = null; }
      if (want && !chord && document.hasFocus()) chord = window.parent.takeChord(window, () => {}, k => { chord = null; if (k) room.pressed(B.pageKeys(k)); else if (document.hasFocus()) { S.rec = null; room.draw(); } });
    }
  };
  addEventListener('focus', () => { if (S.rec) room.draw(); });

  let tilted = 0;
  portal.on('controller', c => {
    if (c.on != null) {
      found = found.filter(e => e.key !== c.key).concat(c.on ? { key: c.key, name: c.name } : []);
      if (room.shown() && !(S.mode === 'edit' && S.sel >= 0)) room.draw();
      return;
    }
    if (S.mode !== 'edit' || !S.pad.controller || S.pad.controller.id !== c.key) return;
    if (c.button) { room.press({ code: c.button, down: c.down }); return; }
    // The engine reads the sticks but does not map them yet. Said once, not kept silent.
    if (c.axes && !tilted && c.axes.slice(0, 4).some(a => Math.abs(a) > .7)) { tilted = 1; S.hint = 'Sticks can\u2019t be taught yet, only pressed.'; room.draw(); setTimeout(() => { S.hint = ''; if (S.mode === 'edit') room.draw(); }, 5000); }
  });
  window.hubLeave = () => { S.sel = -1; room.hide(); room.hub.drawn(); window.parent.hubMaking?.(false); };

  // The colors chosen in this window are the theme here.
  const color = window.parent.hubColor && window.parent.hubColor();
  if (color) { G.s.color = color; calc(); }
  portal.cmd('controllers').then(r => { found = r.controllers || []; maps = r.maps || {}; }).catch(() => { /* none to be had */ }).then(() => room.show({ id: '', name: 'this PC' }, null));
})();
