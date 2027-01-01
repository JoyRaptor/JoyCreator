// Folders that are the same on his devices (portal/SPEC.md, "Shared folders"): the list, one folder, the question when many
// files went, two versions of one file, and what was kept from before. One file for the phone's page and the PC's; each
// says how it reaches the engine and what its devices look like. The engine decides about files, this only shows and asks.
// It brings its own style, because the PC's pages may load none. Pure parts are tested in portal/ui-test.
(function (root) {
  'use strict';
  const paint = root.PortalColour || (typeof require === 'function' ? require('./colour.js') : null);
  const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const num = n => String(n).replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  const files = n => num(n) + (n === 1 ? ' file' : ' files');
  const size = n => n < 1e3 ? n + ' B' : n < 1e6 ? Math.round(n / 1e3) + ' KB' : n < 1e9 ? (n / 1e6).toFixed(n < 1e7 ? 1 : 0) + ' MB' : (n / 1e9).toFixed(1) + ' GB';
  const base = p => String(p || '').split(/[\\/]/).filter(Boolean).pop() || String(p || '');
  const dir = p => String(p || '').split(/[\\/]/).slice(0, -1).join('/');
  const DAY = 864e5, day0 = t => new Date(t).setHours(0, 0, 0, 0);
  const two = n => String(n).padStart(2, '0');
  const clock = t => { const d = new Date(t); return d.getHours() + ':' + two(d.getMinutes()); };
  const dayName = (t, now) => { const n = Math.round((day0(now) - day0(t)) / DAY); return n <= 0 ? 'Today' : n === 1 ? 'Yesterday' : n < 7 ? new Date(t).toLocaleDateString('en-US', { weekday: 'long' }) : new Date(t).toLocaleDateString('en-US', { month: 'long', day: 'numeric' }); };
  const when = (t, now) => t > 0 ? dayName(t, now) + ' at ' + clock(t) : '';
  const nameOf = (id, devices) => { const d = (devices || []).find(x => x.id === id); return d ? d.name : ''; };

  // What needs him in a folder, the gravest first. Nothing else is ever called to his attention.
  function needs(f) {
    const n = f.now || {}, out = [];
    if ((f.vanished || []).length) out.push('vanished');
    if ((f.doubles || []).length) out.push('doubles');
    if ((f.stuck || []).some(q => q.why === 'zeros')) out.push('zeros');
    if ((f.stuck || []).some(q => q.why === 'capitals')) out.push('capitals');
    if (n.is === 'trouble') out.push('trouble');
    if (n.is === 'not_found') out.push('moved');
    if (f.asked) out.push('asked');
    return out;
  }

  // The one line under a folder's name: [words, how many wait for him].
  // `versions`: devices whose Joy Portal is of another version, so nothing goes to and fro until one of the two is updated.
  function old(id, versions, name) { const v = (versions || []).find(x => x.id === id); return v ? v.newer ? 'Update Joy Portal here' : `Update Joy Portal on ${name}` : ''; }
  // A program can ruin many files at once: then nothing went, and the same question asks about damage. Both can come together.
  const hurt = v => !v.damaged ? 'deleted' : v.damaged >= v.files ? 'damaged' : 'deleted or damaged';
  function say(f, devices, versions) {
    if (f.moves) return ['Being moved', 0];
    const need = needs(f), n = f.now || {}, zeros = (f.stuck || []).filter(q => q.why === 'zeros');
    const count = (f.vanished || []).length + (f.doubles || []).length + (f.stuck || []).filter(q => q.why === 'zeros' || q.why === 'capitals').length || need.length;
    if (need[0] === 'vanished') { const v = f.vanished[0], who = nameOf(v.id, devices); return [`${num(v.files)} ${hurt(v)}${who ? ' on ' + who : ' here'}`, count]; }
    if (need[0] === 'doubles') return [f.doubles.length === 1 ? 'One has two versions' : num(f.doubles.length) + ' have two versions', count];
    if (need[0] === 'zeros') return [zeros.length === 1 ? 'One file is damaged' : num(zeros.length) + ' files are damaged', count];
    if (need[0] === 'capitals') return ['Two have almost the same name', count];
    if (need[0] === 'trouble') return ['Something is wrong', count];
    if (need[0] === 'moved') return ['It is not where it was', count];
    if (need[0] === 'asked') return ['Shall it take part again?', count];
    const w = (f.with || []).find(x => x.here && x.lacks && x.lacks.files);
    const calm = { paused: 'Paused', drive_away: 'Its drive is not plugged in', looking: 'Looking through it', no_room: `Waiting for room, ${size(n.bytes || 0)}`, alone: 'Waiting for the others',
      coming: `${files(n.files || 0)} to come, ${size(n.bytes || 0)}`, giving: w ? `${w.name} still needs ${files(w.lacks.files)}, ${size(w.lacks.bytes || 0)}` : 'On its way' }[n.is];
    if (!calm || n.is === 'alone') { const o = (f.with || []).find(x => old(x.id, versions)); if (o) return [old(o.id, versions, o.name), 0]; }
    return [calm || (f.mode !== 'same' ? 'Safe copy, ' : f.receives ? 'Only receives, ' : '') + files(f.files || 0), 0];
  }

  // What is known of one device that keeps a folder: [words, all there, calm]. "Safe" only when the engine says so.
  function told(w, f, now, versions) {
    if ((f.vanished || []).some(v => v.id === w.id)) return [`${w.name} waits for your choice`, false];
    if (f.moves) return ['Being moved here', false];
    if (f.paused) return ['Paused here', false];
    if (f.now && f.now.is === 'not_found') return [`${w.name} keeps its files and waits`, false];
    const o = old(w.id, versions, w.name);
    if (o) return [`${o}. Until then nothing goes to and fro`, false];
    if (!w.here) return [`${w.name} is away. It catches up when it is back.`, false];
    if (w.joined === false) return [`${w.name} is asked. Nothing goes there until you say yes on it.`, false];
    if (w.resting) return [`Paused on ${w.name}`, false];
    if (w.short) return [`${w.name} waits for room, ${size(w.short)}. Nothing is lost, it goes on by itself.`, false];
    if (w.has_all) return [`Everything is safe on ${w.name}${w.left_out ? `, except ${files(w.left_out)} it leaves out` : ''}${f.mode === 'same' && w.receives ? '. It only receives' : ''}`, true];
    if (w.lacks && w.lacks.files) return [`${w.name} still needs ${files(w.lacks.files)}, ${size(w.lacks.bytes || 0)}`, false];
    return [`${w.name} has it, and is still checking`, false];
  }

  // What went, as he would find it in the folder: a group a folder, in the order the engine gives.
  function groups(list, name) {
    const out = new Map();
    for (const q of list) { const k = dir(q.path); if (!out.has(k)) out.set(k, { key: k, name: k ? k.split('/').join(' / ') : name, files: [] }); out.get(k).files.push(q); }
    return [...out.values()];
  }

  // What happened: one sitting of one device, in as few words as it takes.
  const KINDS = [['deleted', 'deleted', 'Deleted'], ['changed', 'changed', 'Changed'], ['renamed', 'renamed', 'New name'], ['made', 'new', 'New']];   // what he may miss comes first
  const total = e => KINDS.reduce((n, k) => n + (e[k[0]] || 0), 0);
  function did(e, list) {
    const n = total(e), one = n === 1 && (e.names || [])[0], K = KINDS.filter(k => e[k[0]]);
    if (e.undoes && (list || []).some(x => x.n === e.undoes && x.undoes)) return (n === 1 && one ? base(one.path) : files(n)) + ' undone';
    if (e.undoes) return n === 1 ? (one ? base(one.path) : 'One file') + ' put back' : files(n) + ' put back';
    if (one) return base(one.path) + { changed: ' changed', made: ' is new', renamed: ' has a new name', deleted: ' was deleted' }[K[0][0]];
    if (K.length === 1) return K[0][0] === 'made' ? num(n) + (n === 1 ? ' new file' : ' new files') : files(n) + ' ' + K[0][1];
    return K.map(k => num(e[k[0]]) + ' ' + k[1]).join(', ');
  }
  // Who wrote which of two versions: [words, device or 'me' or null] for the one under the old name and for the other. The engine gives
  // the name of the device the second one comes from, which can be this very one (`mine`, once it says so). With one other device in
  // the folder the first is from whoever is left; with more than one it is not known, and then nothing is claimed.
  function whose(d, f, s) {
    const others = (f.with || []).map(w => w.name), one = others.length === 1 ? others[0] : '', known = others.concat((s.devices || []).map(x => x.name));
    const mine = d.mine === undefined ? !!d.from && !!one && !known.includes(d.from) : d.mine, me = [`From this ${s.here || 'device'}`, 'me'], of = n => ['From ' + n, n];
    if (!d.from && !mine) return [['The first', null], ['The other', null]];
    return mine ? [one ? of(one) : ['The other one', null], me] : [one === d.from ? me : ['The other one', null], of(d.from)];
  }
  // Where and when. What another device did is known from the moment it arrived here, so it is "from" there. Not known is not said.
  function whence(e, devices, day) {
    const who = nameOf(e.device, devices), at = (day ? day.replace(/^(T|Y)(?=oday|esterday)/, c => c.toLowerCase()) + ' ' : '') + 'at ' + clock(e.to_ms);
    const t = (e.device === 'here' ? 'Here ' : who ? `From ${who} ` : '') + (e.growing ? 'just now' : at);
    return t[0].toUpperCase() + t.slice(1);
  }
  // What came of putting back. Nothing newer is ever overwritten, and what another device has comes from there: both are said.
  function wentBack(r, f, undo) {
    const now = (r.back || 0) - (r.coming || 0), out = [], away = (f && f.with || []).some(w => !w.here);
    if (!r.back && !r.since) return 'That cannot be put back now. Nothing was changed.';
    if (now > 0) out.push(undo ? 'That is undone.' : now === 1 ? 'One file is back.' : `${files(now)} are back.`);
    if (r.coming) out.push(`${files(r.coming)} still ${r.coming === 1 ? 'has' : 'have'} to come from another device${away ? '. That can wait until it is here again' : ''}.`);
    if (r.since) out.push(`${files(r.since)} ${r.since === 1 ? 'was' : 'were'} changed since, so ${r.since === 1 ? 'it stays as it is' : 'they stay as they are'}.`);
    return out.join(' ');
  }
  // The names under which the files of one press stand in the entry that put them back: a renamed one has its old name again.
  const pressed = l => l.map(x => x.what === 'renamed' && x.was || x.path);
  // The same names as they really stand there: if one was taken meanwhile, the file came back beside it as "name (2)". What counts
  // as the ending is the engine's rule: from the last dot on, unless that begins the name (.gitignore) or is over 20 bytes long.
  function standing(names, there) {
    const low = s => s.toLowerCase(), have = new Set(there.map(low)), mine = new Set(names.map(low));
    return names.map(n => {
      if (have.has(low(n))) return n;
      const l = low(n), dot = l.lastIndexOf('.'), cut = dot > l.lastIndexOf('/') + 1 && new TextEncoder().encode(l.slice(dot)).length <= 20 ? dot : l.length, a = l.slice(0, cut), b = l.slice(cut);
      return there.find(t => { const q = low(t); return !mine.has(q) && q.startsWith(a + ' (') && q.endsWith(')' + b) && /^\d+$/.test(q.slice(a.length + 2, q.length - 1 - b.length)); }) || n;
    });
  }
  // Why nothing can be put back in this folder at the moment, or nothing.
  const barred = f => f.paused ? 'This folder is paused. Let it go on first, then it can be put back.' : f.now && f.now.is === 'drive_away' ? 'Its drive is not plugged in. When it is, this can be put back.' : f.now && f.now.is === 'not_found' ? 'The folder is not where it was. Show me where it is now, then this can be put back.' : f.mode === 'keep' ? 'This is a safe copy. It can be put back on the device it comes from.' : f.receives ? 'This device only receives here. It can be put back on one of the others.' : '';
  // A file before and after: where each of the two is to be seen. null = it was not there; none = only another device has it.
  function sides(q) {
    const there = { path: q.path, n: q.new || 0 }, then = q.old ? { path: q.path, n: q.old } : { path: q.path, none: true };
    return q.what === 'made' ? [null, there] : q.what === 'deleted' ? [then, null] : q.what === 'renamed' ? [{ path: q.was || q.path, pic: q.path, n: q.new || 0 }, there] : [then, there];
  }
  const picOf = (s, f, v, big) => v && !v.none && s.pics ? s.pics[f.id + ':' + (v.n ? '#' + v.n : v.pic || v.path) + (big ? '@' : '')] : '';
  const attr = v => v && !v.none ? ` data-pic="${esc(v.pic || v.path)}"${v.n ? ` data-n="${+v.n}"` : ''}` : '';
  const colorOf = (s, id) => ((s.devices || []).find(d => d.id === id) || {}).color || s.me;

  // Where a folder that is taken goes. A place with its name, or an empty one, is it. Anywhere else it gets a folder of its
  // own there: what already lies in that place must not be sent to all devices.
  function goesTo(path, name, found) {
    const cut = /[\\/]+$/, at = String(path).replace(cut, ''), clean = String(name).replace(/[<>:"/\\|?*\u0000-\u001f]/g, ' ').trim() || 'Folder';
    if (!found || base(at).toLowerCase() === clean.toLowerCase()) return at;
    return at + (at.includes('\\') ? '\\' : '/') + clean;
  }

  // A place as a person would say it.
  const place_ = p => String(p).replace(/^\/storage\/emulated\/0\//, '').split(/[\\/]/).filter(Boolean).slice(0, -1).join(' / ') || 'This phone';

  const IC = {
    plus: '<path d="M12 4v16M4 12h16"/>', close: '<path d="M6 6l12 12M18 6 6 18"/>', back: '<path d="M14.500 5 7.500 12l7 7"/>', eye: '<path d="M2.500 12S6 5.500 12 5.500 21.500 12 21.500 12 18 18.500 12 18.500 2.500 12 2.500 12z"/><circle cx="12" cy="12" r="2.800"/>',
    wait: '<path d="M8.500 5.500v13M15.500 5.500v13"/>', play: '<path d="M8 5.500v13l10.500-6.500z"/>', pen: '<path d="M4.500 19.500l1-4L16.200 4.800l3 3L8.500 18.500zM14 7l3 3"/>', undo: '<path d="M8.500 5 4.500 9l4 4M5 9h9.500a5 5 0 0 1 0 10H9"/>',
    down: '<path d="M12 4v11M7.500 11l4.500 4.500 4.500-4.500M5 20h14"/>',
    shift: '<path d="M3 9V7.500a2 2 0 0 1 2-2h4l2 2.500h8a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2M2.500 13.500h10M9 10l3.500 3.500L9 17"/>', open: '<path d="M3 7.500a2 2 0 0 1 2-2h4l2 2.500h8a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>', less: '<path d="M4 6.500h16M4 12h10M4 17.500h6M17 14.500l4 4M21 14.500l-4 4"/>', tick: '<path d="M5 12.500l4.500 4.500L19.500 7"/>', flip: '<path d="M4 8.500h14l-3.500-3.500M20 15.500H6l3.500 3.500"/>'
  };
  const ic = n => `<svg class="fo-i" viewBox="0 0 24 24" aria-hidden="true">${IC[n]}</svg>`;
  const mid = color => { const s = paint.stops(color); return s[Math.floor(s.length / 2)]; };
  const btn = (act, words, kind, arg, off) => `<button type="button" class="fo-b ${kind || ''}" data-fo="${act}"${arg != null ? ` data-a="${esc(arg)}"` : ''}${off ? ' disabled' : ''}>${words}</button>`;
  const turn = (act, words, on, arg) => `<li><button type="button" role="switch" aria-checked="${!!on}" data-fo="${act}"${arg != null ? ` data-a="${esc(arg)}"` : ''}><span>${esc(words)}</span><b></b></button></li>`;
  const sign = (act, icon, words, arg) => `<button type="button" class="fo-s" data-fo="${act}"${arg != null ? ` data-a="${esc(arg)}"` : ''}>${ic(icon)}<span>${esc(words)}</span></button>`;
  // A small picture of a device: a screen as wide as a computer's or as tall as a phone's, in its colour.
  const mini = (d, walls) => `<span class="fo-m ${d.kind === 'phone' ? 'ph' : ''} ${d.away ? 'away' : ''}" style="--c:${esc(mid(d.color))}${walls && walls[d.id] ? `;background-image:url(${esc(walls[d.id])})` : ''}"></span>`;

  // The folder itself, in the colours of all that keep it; with a few of its own pictures as soon as there are some.
  function pile(f, s, side) {
    const pics = (f.pics || []).map(p => s.pics && s.pics[f.id + ':' + p]).filter(Boolean).slice(0, 3);
    if (pics.length) return `<span class="fo-p">${pics.map(p => `<i style="background-image:url(${esc(p)})"></i>`).join('')}</span>`;
    const all = [s.me].concat((f.with || []).map(w => ((s.devices || []).find(d => d.id === w.id) || {}).color)).filter(Boolean).map(mid);
    return `<span class="fo-p">${paint.fileIcon('folder', all.length ? { name: 'all', stops: all } : null, side || 46)}</span>`;
  }

  // The list. `lanes(f, k)` draws the wires of a row where the page has them.
  function rows(s, lanes) {
    const row = (f, k) => { const [words, n] = say(f, s.devices, s.versions); return `<li>${lanes ? lanes(f, k) : ''}<button type="button" class="fo-f ${n ? 'need' : ''}" data-fo="open" data-a="${esc(f.id)}" data-folder="${esc(f.id)}">${pile(f, s)}<span class="fo-t"><b>${esc(f.name)}</b><small>${f.landed && !n ? 'New here. ' : ''}${esc(words)}</small></span>${n ? `<em>${num(n)}</em>` : ''}</button></li>`; };
    // Why it did not land by itself.
    const WHY = { files_there: 'Files are in its place already', no_room: 'Not enough room here', not_allowed: 'Files are not allowed yet', many: 'Many at once: say yes', guest: 'From a friend’s device', big: 'Take it?', gives: 'Where does it belong here?' };
    const offer = o => { const d = (s.devices || []).find(x => x.id === o.from) || {}; return `<li><button type="button" class="fo-f ghost" style="--c:${esc(mid(d.color))}" data-fo="offer" data-a="${esc(o.id)}"><span class="fo-p">${paint.fileIcon('folder', d.color, 46)}</span><span class="fo-t"><b>${esc(o.name)}</b><small>${WHY[o.why] ? (o.why === 'big' ? size(o.bytes) + '. ' : '') + esc(WHY[o.why]) : `From ${esc(d.name || 'your device')}${o.files ? ', ' + files(o.files) : ''}`}</small></span></button></li>`; };
    const none = !s.folders.length && !s.offers.length;
    return `<ul class="fo-l${lanes ? ' clips' : ''}"${lanes ? ` style="--n:${lanes.n}"` : ''}>${s.folders.map(row).join('')}${s.offers.map(offer).join('')}<li><button type="button" class="fo-f add" data-fo="add" aria-label="Add a folder"><span class="fo-p">${ic('plus')}</span>${none ? '<span class="fo-t"><b>Keep a folder the same</b><small>Change it on one device, it changes on all of them.</small></span>' : '<span class="fo-t"><b>Add a folder</b></span>'}</button></li>${s.map && s.map.folders && s.map.folders.length ? `<li><button type="button" class="fo-f add" data-fo="map"><span class="fo-p"><svg class="fo-i" viewBox="0 0 24 24" aria-hidden="true"><path d="M5.500 6C12 6 12 18 18.500 18M5.500 6h13M5.500 18C9 18 10 15 11 13"/><circle cx="4" cy="6" r="1.500"/><circle cx="4" cy="18" r="1.500"/><circle cx="20" cy="6" r="1.500"/><circle cx="20" cy="18" r="1.500"/></svg></span><span class="fo-t"><b>What is where</b></span></button></li>` : ''}</ul>`;
  }

  // ---------- what opens on top
  const head = (words, back) => `<header${back ? ' class="bk"' : ''}><button type="button" class="fo-x" data-fo="${back ? 'back' : 'close'}" aria-label="${back ? 'Back' : 'Close'}">${ic(back ? 'back' : 'close')}</button><h2 tabindex="-1">${esc(words)}</h2></header>`;
  const own = s => (s.devices || []).filter(d => d.mine);
  const plus = s => Object.assign({ away: s.state !== 'online' }, s);

  // The two versions of one file next to each other, with all that is known to tell them apart: whose it is, when it was
  // changed and by how much it is newer, how big, how long, and for a text how many lines only this one has. What is the same in
  // both is not said: it does not help him choose. `lit`: the chosen one, none at -1.
  const span = t => { const n = t / 1e3, w = (k, q) => (k = Math.max(1, Math.round(k)), `${num(k)} ${q}${k === 1 ? '' : 's'}`); return n < 90 ? w(n, 'second') : n < 7200 ? w(n / 60, 'minute') : n < 129600 ? w(n / 3600, 'hour') : w(n / 86400, 'day'); };
  const fine = n => n >= 1e3 && n < 1e4 ? (n / 1e3).toFixed(1) + ' KB' : size(n);
  const long = (ms, exact) => { const q = Math.floor(ms / 1e3), h = Math.floor(q / 3600), m = Math.floor(q / 60) % 60; return (h ? h + ':' + two(m) : m) + ':' + two(q % 60) + (exact ? '.' + String(Math.floor(ms % 1e3)).padStart(3, '0') : ''); };
  // What a song, a film or a picture says of itself: [name, words]. `x`: the other one, so that two that round alike still show it.
  function facts(q, x) {
    const out = [];
    if (q.long_ms != null) out.push(['long', long(q.long_ms, x.long_ms != null && x.long_ms !== q.long_ms && long(x.long_ms) === long(q.long_ms)) + ' long']);
    if (q.wide && q.high) out.push(['wide', `${num(q.wide)} × ${num(q.high)}`]);
    if (q.fps) out.push(['fps', q.fps + ' pictures a second']);
    if (q.kbps) out.push(['kbps', num(q.kbps) + ' kbps']);
    if (q.hz) out.push(['hz', `${q.hz / 1e3} kHz${q.channels === 1 ? ', mono' : q.channels === 2 ? ', stereo' : q.channels ? `, ${q.channels} channels` : ''}`]);
    return out;
  }
  const apartOf = (d, f, s) => s.apart && s.apart[f.id + ':' + d.other + ':' + d.shown] || {};
  // The two texts to compare, where there are words in it: a note as it is, a document without its dress.
  // A project or look is told setting by setting instead.
  const textsOf = (d, f, s) => { const a = apartOf(d, f, s), T = a.texts || [d.main, d.other].map(q => s.texts && s.texts[f.id + ':' + q]); return !a.changes && T[0] != null && T[1] != null ? T : null; };
  // The color of the device each one comes from.
  const inks = (d, f, s) => whose(d, f, s).map(w => w[1] === 'me' ? s.me : (s.devices.find(x => x.name === w[1]) || {}).color);
  const tints = (d, f, s) => inks(d, f, s).map((c, i) => c ? mid(c) : i ? '#ffb98a' : '#dba6ff');
  // The device a version comes from, as it is drawn everywhere; a file's own sign where that is not known.
  const comesOn = (w, q, color, s) => { const x = w[1] === 'me' ? { id: 'me', kind: s.here === 'phone' ? 'phone' : 'computer', color: s.me } : w[1] && s.devices.find(x => x.name === w[1]); return x && x.color ? `<span class="fo-on">${mini(x, s.walls)}</span>` : paint.fileIcon(paint.kindOf(q), color, 34); };
  function versions(d, f, s, lit, act) {
    const [t, z] = [d.times_ms, d.sizes], T = textsOf(d, f, s), only = T ? merged(T[0], T[1]).only : null, a = apartOf(d, f, s).sides, ink = inks(d, f, s), tint = tints(d, f, s), W = whose(d, f, s);
    const P = [d.main, d.other].map(q => s.pics && s.pics[f.id + ':' + q + '@']), F_ = a ? [facts(a[0], a[1]), facts(a[1], a[0])] : [[], []], F = F_.map((L, i) => L.filter(([k, w]) => (F_[1 - i].find(x => x[0] === k) || [])[1] !== w)), at = [when(t[0], s.now), when(t[1], s.now)];
    return `<div class="fo-v" ${lit < 0 ? '' : 'role="radiogroup" aria-label="Which one"'}>${[d.main, d.other].map((q, i) => `<button type="button" ${lit < 0 ? '' : `role="radio" aria-checked="${lit === i}" `}data-fo="${act}" data-a="${i}" style="--k:${esc(tint[i])}">${lit === i ? `<i>${ic('tick')}</i>` : ''}`
      + `${P[0] && P[1] ? lit < 0 ? `<img src="${esc(P[i])}" alt="">` : '' : comesOn(W[i], q, ink[i], s)}<b>${esc(W[i][0])}</b><small>${esc(at[i])}</small>`
      + `${t[i] > t[1 - i] && t[1 - i] > 0 ? `<em>Newer by ${span(t[i] - t[1 - i])}</em>` : ''}${z[0] !== z[1] ? `<small class="df">${fine(z[i])}${z[i] > z[1 - i] ? `, ${fine(z[i] - z[1 - i])} bigger` : ''}</small>` : ''}`
      + F[i].map(([, w]) => `<small class="df">${esc(w)}</small>`).join('')
      + `${only && lit < 0 ? `<small class="fo-own">${only[i] ? `${num(only[i])} ${only[i] === 1 ? 'line' : 'lines'} only here` : 'Nothing only here'}</small>` : ''}</button>`).join('')}</div>`;
  }
  // A song or a film whose numbers differ needs no more words. Where they are all the same, that alone would look like no difference.
  const alikeSaid = (a, d, kind) => { const [x, y] = [facts(a.sides[0], a.sides[1]), facts(a.sides[1], a.sides[0])]; return d.sizes[0] === d.sizes[1] && x.join() === y.join() ? kind === 'video' ? 'Length and size are the same, but the film itself differs.' : 'Length and quality are the same, but the sound itself differs. Listen to both.' : ''; };
  // In one sentence, what the difference is. Nothing is claimed that was not looked at.
  function gist(d, f, s) {
    const a = apartOf(d, f, s), kind = paint.kindOf(d.main), T = textsOf(d, f, s), c = a.changes, n = a.inside, pc = x => x < .01 ? 'less than 1%' : x > .99 && x < 1 ? '99%' : Math.round(x * 100) + '%';
    if (d.same || a.same) return 'By now both are exactly the same.';
    if (a.core) return /^(music|song|piano)$/.test(kind) ? 'The sound itself is exactly the same. Only its labels differ, like title, artist or cover.' : kind === 'video' ? 'Picture and sound are exactly the same. Only what is written about the film differs.' : 'The picture itself is exactly the same. Only what is written about it differs, like its date or place.';
    if (T) { const m = merged(T[0], T[1]); return m.only[0] || m.only[1] ? m.same ? `${num(m.same)} ${m.same === 1 ? 'line is' : 'lines are'} the same in both.` : 'No line is the same in both.' : a.texts ? 'The words are the same in both. How it looks differs.' : 'The words are the same in both.'; }
    if (c) return c.all ? `${num(c.all)} ${c.all === 1 ? 'thing is' : 'things are'} different.` : c.saved ? 'Only the time it was saved differs. All else is the same.' : 'It says the same in both, only written differently.';
    if (n && n.all) return `${num(n.all)} of the ${num(n.all + n.same)} parts in it ${n.all === 1 ? 'differs' : 'differ'}.`;
    if (a.seen && /^(picture|layers|vector|sprites)$/.test(kind)) return a.seen.share ? `About ${pc(a.seen.share)} of the picture differs.` : 'To the eye they look the same.';
    if (a.alike) { const q = (a.alike.front + a.alike.back) / Math.max(1, a.alike.of); return q >= .01 ? `${pc(q)[0].toUpperCase() + pc(q).slice(1)} of it is the same. They part after ${fine(a.alike.front)}.` : /^(music|song|piano|video)$/.test(kind) ? alikeSaid(a, d, kind) : 'They differ from beginning to end.'; }
    return a.sides ? 'Both are too big to compare every bit of them.' : '';
  }
  // What was changed in a project or a look, or which parts of a packed file: each with what the one has and what the other has.
  const plain = w => { const t = String(w).replace(/^speedMultiplier$/, 'speed').replace(/^volumeLevel$/, 'volume').replace(/^rotationDegrees$/, 'turned').replace(/^audioMuted$/, 'sound off').replace(/Ms$/, '').replace(/([a-z\d])([A-Z])/g, '$1 $2').replace(/[_-]+/g, ' '); return /^[a-z]/.test(w) ? t.toLowerCase() : t; };
  // Where a change is, as he would say it: the thing by its name, then what about it. The lists it lies in are how a program sees it.
  function place(at) {
    const k = at.reduce((n, w, i) => /^\d+( \(.*\))?$/.test(w) ? i : n, -1);
    if (k < 0) return at.filter(w => w !== 'timeline').map(plain).join(', ');
    const named = /^\d+ \((.*)\)$/.exec(at[k]), kind = k ? plain(at[k - 1]).replace(/s$/, '') : 'part';
    return [named ? `${named[1]}${k === at.length - 1 ? ` (${kind})` : ''}` : `${kind} ${at[k]}`].concat(at.slice(k + 1).map(plain)).join(': ');
  }
  // A number as he knows it from the app: twice as fast, half as loud, so many seconds.
  function amount(key, v) {
    const n = Number(v);
    if (v == null || v === '' || !Number.isFinite(n)) return v;
    if (/speed/i.test(key)) return v + '×';
    if (/(volume|opacity|alpha)/i.test(key) && n >= 0 && n <= 4) return Math.round(n * 100) + '%';
    if (/Ms$/.test(key)) return Math.abs(n) < 6e4 ? n / 1e3 + ' s' : long(n);
    return /degrees|rotation|angle/i.test(key) ? v + '°' : v;
  }
  function rowsOf(d, f, s) {
    const a = apartOf(d, f, s), c = a.changes, n = a.inside, tint = tints(d, f, s), W = whose(d, f, s).map(w => w[0]), up = t => t[0] ? t[0].toUpperCase() + t.slice(1) : t;
    const row = (name, is) => `<li><b>${esc(up(name))}</b>${is ? `<div>${is.map((v, i) => `<span style="--k:${esc(tint[i])}">${v == null ? '<u>Not there</u>' : esc(v)}<i>${esc(W[i])}</i></span>`).join('')}</div>` : '<span>Stands in another order</span>'}</li>`;
    const L = c ? c.list.map(q => row(place(q.at), q.order ? null : q.is.map(v => amount(q.at[q.at.length - 1], v)))) : n && !a.texts ? n.list.map(q => row(base(q.name), q.is.map(z => z == null ? null : fine(z)))) : [], all = c ? c.all : n ? n.all : 0;
    return L.length ? `<ul class="fo-ch">${L.join('')}</ul>${all > L.length ? `<p class="fo-c">and ${num(all - L.length)} more</p>` : ''}` : '';
  }
  // "From this PC" as he says it: "the one from this PC".
  const theOne = w => /^From /.test(w) ? 'the one f' + w.slice(1) : w[0].toLowerCase() + w.slice(1);
  const HEARD = 40e6, hears = d => paint.kindOf(d.main) === 'music' && Math.max(...d.sizes) <= HEARD;

  // The question itself, so that a folder is opened and answered with two taps.
  const before = v => v.earlier ? `<p>${num(v.earlier)} more ${v.earlier === 1 ? 'was' : 'were'} damaged just before, and ${v.earlier === 1 ? 'is' : 'are'} everywhere already. You can undo that in Earlier.</p>` : '';
  function asks(f, s, o) {
    const v = (f.vanished || [])[0], d2 = f.doubles || [], bad = (f.stuck || []).filter(q => q.why === 'zeros'), cap = (f.stuck || []).filter(q => q.why === 'capitals');
    let out = '';
    if (v) {
      const who = nameOf(v.id, s.devices);
      out += `<div class="fo-q"><h3>${files(v.files)} ${v.files === 1 ? 'was' : 'were'} ${hurt(v)}${who ? ' on ' + esc(who) : ' here'}</h3><p>${esc(when(v.when_ms, s.now))}. ${v.damaged ? `It looks as if a program wrote something unreadable into ${v.damaged >= v.files ? 'them' : num(v.damaged) + ' of them'}. ` : ''}Nothing is gone until you choose.</p>${before(v)}`
        + `<div class="fo-3"><button type="button" class="fo-sq" data-fo="look" data-a="0">${ic('eye')}Let me look</button>${btn('keepall', v.damaged ? 'Bring the good ones back' : 'Keep them', 'fo-go', 0)}${btn('delall', v.damaged ? 'It was meant' : 'Delete them', '', 0, o.busy)}</div></div>`;
    }
    if (d2.length) out += `<div class="fo-q"><h3>${esc(base(d2[0].main))} has two versions</h3>${versions(d2[0], f, s, -1, 'two')}${gist(d2[0], f, s) ? `<p class="fo-c">${esc(gist(d2[0], f, s))}</p>` : ''}${btn('two', d2[0].same ? 'Keep one of them' : 'Compare them')}${d2.length > 1 ? `<p class="fo-c">${num(d2.length)} files have two versions. This is the first.</p>` : ''}</div>`;
    for (const q of bad.slice(0, 5)) out += `<div class="fo-q"><h3>${esc(base(q.path))} is damaged</h3><p>It suddenly holds nothing. The good one is safe.</p>${btn('repair', 'Get the good one back', 'fo-go', q.path)}</div>`;
    for (const q of cap.slice(0, 5)) out += `<div class="fo-q"><p><b>${esc(base(q.path))}</b> has the same name as another file but for its capitals. Give it another name.</p></div>`;
    if (f.now.is === 'not_found') out += `<div class="fo-q"><h3>The folder is not there any more</h3><p>It was moved, renamed or deleted in another app. Nothing is deleted on your other devices.</p>${btn('moved', 'Show me where it is now', 'fo-go')}</div>`;
    // Chosen on another device. Deletions count here again only by a tap on this one.
    if (f.asked && !f.moves) { const q = onlyHere(f, s.here); out += `<div class="fo-q"><h3>Shall it take part again?</h3><p>Until now this ${esc(s.here || 'device')} only received. If it takes part, what is deleted elsewhere is deleted here too.${f.extra ? ` ${esc(q.head)}. ${esc(q.says)}` : ''}</p>${btn('receive', f.extra ? q.yes : 'Yes, take part', 'fo-go', 'go')}${btn('careful', q.no)}</div>`; }
    if (f.now.is === 'trouble') out += '<div class="fo-q"><p>Something is wrong with this folder. It keeps trying by itself.</p></div>';
    return out;
  }

  // Quiet things that settle by themselves, said once and only when a folder is open.
  const gone = l => l.length === 1 ? `${base(l[0])} could not be brought back. No other device had it.` : `${files(l.length)} could not be brought back. No other device had them.`;
  function calm(f, here, asked) {
    const WHY = { busy: n => `${n} waits until a program lets go of it`, no_place: n => `${n} has arrived, but something is in its way`, working: n => `${n} is not kept. Its name looks like a program’s working file`, link: n => `${n} is not kept. It only points somewhere else` };
    const L = (f.stuck || []).filter(q => WHY[q.why]), out = L.slice(0, 3).map(q => WHY[q.why](esc(base(q.path))) + '.');
    if (L.length > 3) out.push(`${files(L.length - 3)} more wait.`);
    if (f.now && f.now.is === 'no_room') out.unshift(`Some files wait for room: ${size(f.now.bytes || 0)} on this ${esc(here || 'device')}. Nothing is lost, notes still come, and it goes on by itself.`);
    if ((f.lost || []).length) out.push(esc(gone(f.lost)));
    if (f.receives && f.extra && !asked) out.push(`${files(f.extra)} ${f.extra === 1 ? 'is' : 'are'} only here.`);
    if (f.apart) out.push(`${files(f.apart)} you leave out ${f.apart === 1 ? 'is' : 'are'} only here.`);
    return out.map(t => `<p class="fo-c">${t}</p>`).join('');
  }

  // Taking part again sends what is only here to all devices. The folder's own sheet and the map ask it in the same words.
  const onlyHere = (f, here) => ({ head: `${files(f.extra)} ${f.extra === 1 ? 'is' : 'are'} only here`, says: `${f.extra === 1 ? 'It goes' : 'They go'} to all your devices if this ${here || 'device'} takes part again.`, yes: 'Send them', no: 'Leave it as it is' });

  const SHEETS = {
    folder(o, s) {
      const f = s.folders.find(q => q.id === o.id);
      if (!f) return '';
      const all = f.with || [], kept = all.filter(w => w.joined !== false), asked = all.filter(w => w.joined === false), others = own(s).filter(d => !all.some(w => w.id === d.id)), mv = f.moving || [];
      const rowOf = w => {
        const d = plus((s.devices || []).find(x => x.id === w.id) || { id: w.id, name: w.name, state: w.here ? 'online' : 'offline' }), [words, ok] = told(w, f, s.now, s.versions), on = o.dev === w.id;
        return `<li><button type="button" class="fo-d" data-fo="dev" data-a="${esc(w.id)}" aria-expanded="${on}">${mini(d, s.walls)}<span>${esc(words)}</span>${ok ? `<i>${ic('tick')}</i>` : ''}</button>${on ? `<div class="fo-u">${btn('unshare', `Stop keeping it on ${esc(w.name)}`, '', w.id)}</div>` : ''}</li>`;
      };
      return head(f.name) + `<div class="fo-body"><p class="fo-n">${files(f.files || 0)}, ${size(f.bytes || 0)}${f.mode === 'keep' ? '. A safe copy: it stays here if it is deleted there.' : f.mode === 'give' ? '. The others keep a safe copy.' : f.receives ? `. This ${esc(s.here || 'device')} only receives: what is deleted elsewhere stays here.` : ''}</p>${asks(f, s, o)}`
        + (mv.length ? `<ul class="fo-mv">${mv.slice(0, 3).map(m => `<li><span>${esc(base(m.path))}</span><i style="--p:${m.size ? Math.min(1, m.done / m.size) : 0}"></i></li>`).join('')}</ul>` : '')
        + `${kept.length ? `<h3 class="fo-w">The whole folder is kept on</h3><ul class="fo-ds">${kept.map(rowOf).join('')}</ul>` : ''}${asked.length ? `<h3 class="fo-w">Waiting for a yes</h3><ul class="fo-ds">${asked.map(rowOf).join('')}</ul>` : ''}${others.length ? `<h3 class="fo-w">${all.length ? 'Add the whole folder to another device' : 'Keep the whole folder on another device'}</h3>` : ''}<ul class="fo-ds">${others.map(d => `<li><button type="button" class="fo-d not" data-fo="share" data-a="${esc(d.id)}">${mini(plus(d), s.walls)}<span>Add it to ${esc(d.name)}</span><i>${ic('plus')}</i></button></li>`).join('')}</ul>${calm(f, s.here, o.only && o.let)}`
        // Only now has the service let go of it: before that Windows moves no folder a program has open.
        + (f.moves ? '<p class="fo-c">It is being moved to its new place. Until that is done nothing is sent or received.</p>' : f.now && f.now.is === 'paused' ? `<p class="fo-c">Nothing is sent or received. You can move or rename the folder now. Then tap Go on.</p>` : '')
        + (o.name != null ? `<form class="fo-nm" data-fo-form="rename"><input name="name" value="${esc(o.name)}" aria-label="Name" maxlength="80" autocomplete="off">${btn('rename', 'Rename', 'fo-go')}</form>` : '')
        + (o.leave ? `<ul class="fo-lv">${(s.ready || []).map((r, i) => { const on = r.what.every(w => (f.leave_out || []).includes(w)); return `<li><button type="button" role="switch" aria-checked="${on}" data-fo="leaveone" data-a="${i}"><span>${esc(r.name)}</span><b></b></button></li>`; }).join('')}</ul><p class="fo-c">Only on this ${s.here}. What lies here already stays.</p>` : '')
        + (o.only && f.mode === 'same' ? o.let ? (q => `<div class="fo-q"><h3>${esc(q.head)}</h3><p>${esc(q.says)}</p>${btn('receive', q.yes, 'fo-go', 'go')}${btn('only', q.no)}</div>`)(onlyHere(f, s.here))
          : `<ul class="fo-lv">${turn('receive', 'Only receive, never delete here', f.receives)}</ul><p class="fo-c">Only on this ${esc(s.here || 'device')}. New and changed files come. What is deleted elsewhere stays, and what you do here stays here.</p>` : '')
        + `<div class="fo-ss">${s.canOpen ? sign('show', 'open', 'Open') : ''}${sign('earlier', 'undo', 'Earlier')}${f.moves ? '' : sign('pause', f.paused ? 'play' : 'wait', f.paused ? 'Go on' : 'Pause')}${f.moves || !f.path || f.now && /^(not_found|drive_away)$/.test(f.now.is) ? '' : sign('shift', 'shift', 'Move')}${sign('nameit', 'pen', 'Rename')}${(s.ready || []).length ? sign('leave', 'less', 'Leave out') : ''}${f.mode === 'same' ? sign('only', 'down', 'Only receive') : ''}${sign('forget', 'close', o.sure ? 'Tap again' : 'Stop')}</div>${o.sure ? '<p class="fo-c">It is no longer kept the same. All files stay where they are.</p>' : ''}</div>`;
    },
    add(o, s) {
      const list = own(s), many = Object.keys(o.on).filter(k => o.on[k]).length;
      if (o.error) return head('Not this one') + `<div class="fo-body"><p class="fo-n">${esc(o.error)}</p>${btn('add', 'Choose another', 'fo-go')}</div>`;
      return head(o.name) + `<div class="fo-body"><p class="fo-n">${o.found ? `${files(o.found.files)}, ${size(o.found.bytes)}` : 'Looking through it…'}</p>`
        + (list.length ? `<h3 class="fo-w">On which devices?</h3><div class="fo-pick">${list.map(d => `<button type="button" data-fo="with" data-a="${esc(d.id)}" aria-pressed="${!!o.on[d.id]}">${mini(plus(d), s.walls)}<span>${esc(d.name)}</span></button>`).join('')}</div>`
          + `<div class="fo-seg" role="radiogroup" aria-label="How">${[['same', 'The same'], ['give', 'Safe copy']].map(([k, w]) => `<button type="button" role="radio" aria-checked="${o.mode === k}" data-fo="mode" data-a="${k}">${w}</button>`).join('')}</div>`
          + `<p class="fo-n">${o.mode === 'same' ? 'Change it anywhere, it changes everywhere.' : 'What you delete here stays safe there.'}</p>`
          + ((o.found || {}).fits || []).map(i => (s.ready || [])[i] ? `<ul class="fo-lv fit"><li><button type="button" role="switch" aria-checked="${!(o.all || {})[i]}" data-fo="fit" data-a="${+i}"><span>Leave out ${esc(s.ready[i].name[0].toLowerCase() + s.ready[i].name.slice(1))}</span><b></b></button></li></ul>` : '').join('')
          + `<button type="button" class="fo-b fo-go" data-fo="addgo"${o.found && many && !o.busy ? '' : ' disabled'}>${o.busy ? 'Starting…' : o.mode === 'same' ? 'Keep it the same' : 'Keep a safe copy'}</button>`
          : '<p class="fo-n">It needs another device of your own. Add one first.</p>') + '</div>';
    },
    map: () => head('What is where') + '<div class="fo-map"></div>',
    offer(o, s) {
      const q = s.offers.find(x => x.id === o.id);
      if (!q) return '';
      const from = nameOf(q.from, s.devices) || 'your device', a = o.about;
      // It holds the safe copy, and this one is where that comes from: after a new start of this device, for example.
      if (q.why === 'gives' && !o.to) return head(`Where is ${q.name}?`) + `<div class="fo-body"><p class="fo-n">${esc(from)} has a safe copy of it. Choose the folder here that it belongs to.</p>${o.error ? `<div class="fo-q"><p>${esc(o.error)}</p></div>` : ''}${btn('offerto', 'Choose the folder', 'fo-go')}${btn('close', 'Not now')}</div>`;
      return head(q.why === 'gives' ? `Is this ${q.name}?` : `Take ${q.name} too?`) + `<div class="fo-body"><p class="fo-n">${q.files ? `${files(q.files)}, ${size(q.bytes)}, from` : 'From'} ${esc(from)}. ${q.why === 'gives' ? 'It has the safe copy.' : q.mode === 'same' ? o.receive ? 'New and changed files come. What is deleted elsewhere stays here, and what you do here stays here.' : 'After that it is the same on both.' : 'This is a safe copy: it stays here if it is deleted there.'}</p>`
        + (q.mode === 'same' && q.why !== 'gives' ? `<div class="fo-seg" role="radiogroup" aria-label="How">${[['', 'The same'], ['1', 'Only receive']].map(([k, w]) => `<button type="button" role="radio" aria-checked="${!!o.receive === !!k}" data-fo="how" data-a="${k}">${w}</button>`).join('')}</div>` : '')
        + (q.receives ? `<p class="fo-c">Nothing comes from ${esc(from)} itself, it only receives. It comes as soon as another device of this folder is connected.</p>` : '')
        + (q.why === 'files_there' && o.to === q.path ? '<p class="fo-n">Files are in its place already. They stay, and the two become one.</p>' : q.why === 'no_room' ? '<p class="fo-n">There is not enough room where it would go. Another place may have more.</p>' : q.why === 'not_allowed' ? '<p class="fo-n">Joy Portal may not write where it would go. Choose another place.</p>' : '')
        + (o.error ? `<div class="fo-q"><p>${esc(o.error)}</p></div>` : '')
        + (o.to ? `<div class="fo-to">${paint.fileIcon('folder', s.me, 28)}<span><b>${esc(base(o.to))}</b><small>${esc(place_(o.to))}</small></span>${btn('offerto', 'Change', 'small')}</div><p class="fo-n">${!a ? 'Looking what is there already…' : a.here ? `You already have ${a.here >= a.files ? 'all of them' : `${num(a.here)} of ${num(a.files)}`}. ${a.bytes ? size(a.bytes) + ' to come.' : ''}` : a.bytes ? `${size(a.bytes)} to come.` : ''}${a && a.room && a.bytes > a.room ? ` But there is room for only ${size(a.room)}.` : ''}</p>`
          + (!(s.ready || []).length ? '' : o.less ? `<ul class="fo-lv">${s.ready.map((r, i) => turn('lessone', r.name, (o.out || {})[i], i)).join('')}</ul><p class="fo-c">What is switched on here is left out on this ${esc(s.here || 'device')}.</p>` : `<div class="fo-ss">${sign('less', 'less', 'Leave something out')}</div>`)
          + `<button type="button" class="fo-b fo-go" data-fo="take"${o.busy || !a ? ' disabled' : ''}>${o.busy ? 'Taking it…' : q.why === 'gives' ? 'Yes, this one' : 'Take it'}</button>`
          : btn('offerto', 'Choose where it goes', 'fo-go')) + (q.why === 'big' ? btn('offerno', 'Not on this one') : btn('close', 'Not now')) + '</div>';
    },
    look(o, s) {
      const f = s.folders.find(q => q.id === o.id), v = f && (f.vanished || []).find(q => q.id === o.from);
      if (!v) return '';
      const who = nameOf(v.id, s.devices), n = Object.keys(o.keep).length, total = o.list ? Math.max(o.list.length, v.files || 0) : 0;
      const G = o.list ? groups(o.list, f.name) : [], cell = q => { const p = s.pics && q.here && s.pics[f.id + ':' + q.here]; return `<button type="button" class="fo-o ${p ? 'pic' : ''}" data-fo="one" data-pic="${esc(q.here || '')}" data-a="${esc(q.path)}" aria-pressed="${!!o.keep[q.path]}" aria-label="${esc(base(q.path))}">${p ? `<img src="${esc(p)}" alt="">` : `${paint.fileIcon(paint.kindOf(q.path), (s.devices.find(d => d.id === v.id) || {}).color || s.me, 34)}`}<small>${esc(base(q.path))}</small><i>${ic('tick')}</i></button>`; };
      return head(`${v.damaged ? v.damaged >= v.files ? 'Damaged' : 'Deleted or damaged' : 'Deleted'}${who ? ' on ' + who : ''}`, 1) + `<div class="fo-body"><p class="fo-n">${esc(when(v.when_ms, s.now))}. Tap the ones you want ${v.damaged ? 'back as they were' : 'to keep'}.</p>${before(v)}${!o.list ? '<p class="fo-c">Looking…</p>' : G.map((g, i) => {
        const all = g.files.every(q => o.keep[q.path]), most = o.wide === g.key ? 600 : 24;
        return `<section><button type="button" class="fo-g" data-fo="group" data-a="${i}" aria-pressed="${all}"><b>${esc(g.name)}</b><small>${num(g.files.length)}</small><i>${ic('tick')}</i></button><div class="fo-os">${g.files.slice(0, most).map(cell).join('')}</div>${g.files.length > most && most < 600 ? btn('wide', `Show all ${num(g.files.length)}`, 'small', g.key) : g.files.length > most ? `<p class="fo-c">and ${num(g.files.length - most)} more</p>` : ''}</section>`;
      }).join('')}</div><div class="fo-foot">${n && n < total ? btn('keepsome', v.damaged ? `Bring ${num(n)} back, leave ${num(total - n)}` : `Keep ${num(n)}, delete ${num(total - n)}`, 'fo-go') : btn('keepall', v.damaged ? 'Bring the good ones back' : 'Keep them all', 'fo-go', o.at) + (n ? '' : btn('delall', v.damaged ? 'It was meant' : 'Delete them', '', o.at, o.busy))}</div>`;
    },
    // `i`: the one that is looked at. `pick`: the one he has chosen; until then nothing can be kept, because the newer one is not
    // always the better one.
    two(o, s) {
      const f = s.folders.find(q => q.id === o.id), d = f && (f.doubles || []).find(q => q.other === o.other) || f && (f.doubles || [])[0];
      if (!d) return '';
      const L = [d.main, d.other], pics = L.map(q => s.pics && s.pics[f.id + ':' + q + '@']), both = pics[0] && pics[1], i = o.i || 0, p = o.pick;
      const T = textsOf(d, f, s), M = T && !both ? merged(T[i], T[1 - i]) : null, names = whose(d, f, s).map(w => w[0]), tint = tints(d, f, s), a = apartOf(d, f, s), g = gist(d, f, s), w = both && a.seen && a.seen.share > 0 && a.seen.share < .6 ? a.seen.where : null, one = d.same || a.same;
      const now = k => `<b style="color:${esc(tint[k])}">${esc(names[k])}</b>`;
      return head(base(d.main), 1) + `<div class="fo-body fo-two">${both ? `<button type="button" class="fo-pic" data-fo="flip" aria-label="Flip between the two">${pics.map((q, k) => `<img src="${esc(q)}" alt="${esc(names[k])}" class="${i === k ? 'on' : ''}">`).join('')}</button><div class="fo-now"><span><span${i ? ' hidden' : ''}>${now(0)}</span><span${i ? '' : ' hidden'}>${now(1)}</span><small>Tap the picture for the other</small></span>${sign('blink', 'flip', o.blink ? 'Stand still' : 'Flicker')}</div>` : ''}`
        + versions(d, f, s, p == null ? 2 : p, 'side')
        + (hears(d) ? `<div class="fo-hear">${[0, 1].map(k => `<button type="button" data-fo="hear" data-a="${k}" aria-pressed="${o.play === k}" style="--k:${esc(tint[k])}">${ic(o.play === k ? 'wait' : 'play')}${o.play === k ? 'Pause' : o.wait === k ? 'One moment…' : 'Listen'}</button>`).join('')}</div>` : '')
        + (g ? `<p class="fo-c">${esc(g)}${w ? ` It is ${spot(w)}.` : ''}</p>` : '') + (one ? '' : rowsOf(d, f, s))
        + `${M && (M.only[0] || M.only[1]) ? `<div class="fo-df">${texts(M.lines.slice(0, 400), [tint[i], tint[1 - i]], [names[i], names[1 - i]])}${M.lines.length > 400 ? '<p>And more below this.</p>' : ''}</div>` : ''}${(f.doubles || []).length > 1 ? `<p class="fo-c">${num(f.doubles.length)} files have two versions. This is one of them.</p>` : ''}</div>`
        + `<div class="fo-foot">${one ? btn('keep', 'Keep one', 'fo-go', 'main') : `<p class="fo-tell">${p == null ? 'Tap the one to keep, or keep both.' : 'It goes to every device. The other stays under “Earlier”, if you want it back.'}</p>${btn('keep', p == null ? 'Choose one' : `Keep ${esc(theOne(names[p]))}`, 'fo-go', p ? 'other' : 'main').replace('>', p == null || o.blink ? ' disabled>' : '>')}${btn('keep', 'Keep both', '', 'both')}`}</div>`;
    },
    earlier(o, s) {
      const f = s.folders.find(q => q.id === o.id);
      if (!f) return '';
      let last = '';
      return head('Earlier in ' + f.name, 1) + `<div class="fo-body">${!o.list ? '<p class="fo-c">Looking…</p>' : !o.list.length ? '<p class="fo-n">Nothing is kept here yet. What another device replaces or deletes, you can bring back from here.</p>' : `<p class="fo-n">All of these can come back.${o.up ? '' : ' What you delete here in another app is kept on your other devices, in their list.'}</p><ul class="fo-h">${o.list.map(q => {
        const d = dayName(q.when_ms, s.now), h = d === last ? '' : `<li class="fo-day">${d}</li>`, who = nameOf(q.by, s.devices);
        last = d;
        const p = s.pics && s.pics[f.id + ':#' + q.n];
        return h + `<li data-pic="${esc(q.path)}" data-n="${+q.n}"><span>${p ? `<img src="${esc(p)}" alt="">` : paint.fileIcon(paint.kindOf(q.path), (s.devices.find(x => x.id === q.by) || {}).color || s.me, 26)}</span><div><b>${esc(base(q.path))}</b><small>${q.why === 'deleted' ? 'Deleted' : 'Changed'}${who ? ' on ' + esc(who) : ' here'} at ${clock(q.when_ms)}, <span class="fo-1">${size(q.size)}</span></small></div>${o.back && o.back[q.n] ? '<em>Back</em>' : btn('bring', 'Bring back', 'small', q.n)}</li>`;
      }).join('')}</ul>${o.more ? btn('older', 'Show older', '') : ''}`}</div>`;
    }
  };

  // Everything that happened in a folder, one row a sitting, newest on top. A row opens what it was.
  SHEETS.diary = (o, s) => {
    const f = s.folders.find(q => q.id === o.id);
    if (!f) return '';
    let last = '';
    const row = e => {
      const d = dayName(e.to_ms, s.now), h = d === last ? '' : `<li class="fo-day">${d}</li>`, n = total(e), back = Math.min(e.undone || 0, n);
      last = d;
      const pics = (e.names || []).filter(q => q.what !== 'deleted').slice(0, 12).map(q => s.pics && s.pics[f.id + ':' + q.path]).filter(Boolean).slice(0, 3);
      return h + `<li><button type="button" class="fo-f" data-fo="did" data-a="${+e.n}"><span class="fo-p">${pics.length ? pics.map(p => `<i style="background-image:url(${esc(p)})"></i>`).join('') : paint.fileIcon(paint.kindOf(((e.names || [])[0] || {}).path || ''), colorOf(s, e.device), 34)}</span><span class="fo-t"><b>${esc(did(e, o.list))}</b><small>${esc(whence(e, s.devices))}${back ? `, <span class="fo-ok">${back < n ? num(back) + ' ' : ''}${e.undoes ? 'undone' : 'put back'}</span>` : ''}</small></span></button></li>`;
    };
    return head('Earlier in ' + f.name, 1) + `<div class="fo-body">${!o.list ? '<p class="fo-c">Looking…</p>' : (o.list.length ? `<ul class="fo-e">${o.list.map(row).join('')}</ul>` : '<p class="fo-n">Nothing has happened here yet. From now on you find it here for half a year, and can put it back.</p>') + (o.more ? btn('elder', 'Show older', '') : `<div class="fo-ss">${sign('kept', 'undo', 'Single files kept from before')}</div>`)}</div>`;
  };

  const seg = side => `<div class="fo-seg" role="radiogroup" aria-label="Before or after">${['Before', 'After'].map((w, i) => `<button type="button" role="radio" aria-checked="${side === i}" data-fo="when" data-a="${i}">${w}</button>`).join('')}</div>`;

  // One of them, with all its files: how it was before, and after. "Before" is what putting back brings.
  SHEETS.did = (o, s) => {
    const f = s.folders.find(q => q.id === o.id), e = o.e;
    if (!f) return '';
    const bar = barred(f), G = KINDS.map(k => ({ k, files: (o.list || []).filter(q => q.what === k[0]) })).filter(g => g.files.length), can = l => l.filter(q => q.back).length;
    const some = G.filter(g => o.pick[g.k[0]] && can(g.files)), n = can((some.length ? some : G).flatMap(g => g.files)), all = total(e), since = e.since || 0;
    const cell = q => {
      const V = sides(q), v = V[o.side], w = v || V[1 - o.side], p = picOf(s, f, w), name = base(w.path), there = !!v;
      return `<button type="button" class="fo-o ${p ? 'pic' : ''} ${there ? '' : 'none'}" data-fo="this" data-a="${esc(q.path)}"${attr(w)} aria-label="${esc(name)}${there ? '' : o.side ? ', deleted' : ', not there yet'}">${p ? `<img src="${esc(p)}" alt="">` : paint.fileIcon(paint.kindOf(w.path), colorOf(s, e.device), 34)}<small>${esc(name)}</small>${v && V[1 - o.side] ? `<span class="fo-pre"${attr(V[1 - o.side])}></span>` : ''}</button>`;
    };
    return head(did(e, (o.up || {}).list), 1) + `<div class="fo-body"><p class="fo-n">${esc(whence(e, s.devices, dayName(e.to_ms, s.now)))}.${since > 0 && !bar && o.list ? ` ${files(since)} ${since === 1 ? 'was' : 'were'} changed since and ${since === 1 ? 'stays as it is' : 'stay as they are'}.` : ''}</p>${!o.list ? '<p class="fo-c">Looking…</p>' : seg(o.side) + G.map(g => {
      const wide = o.wide === g.k[0] ? 600 : 24, tick = G.length > 1 && can(g.files) && !bar, name = `<b>${g.k[2]}</b><small>${num(g.files.length)}</small>`;
      return `<section>${tick ? `<button type="button" class="fo-g" data-fo="kind" data-a="${g.k[0]}" aria-pressed="${!!o.pick[g.k[0]]}">${name}<i>${ic('tick')}</i></button>` : `<div class="fo-g">${name}</div>`}<div class="fo-os">${g.files.slice(0, wide).map(cell).join('')}</div>${g.files.length > wide && wide < 600 ? btn('wide', `Show all ${num(g.files.length)}`, 'small', g.k[0]) : g.files.length > wide ? `<p class="fo-c">and ${num(g.files.length - wide)} more</p>` : ''}</section>`;
    }).join('')}${bar ? `<p class="fo-c">${bar}</p>` : ''}</div>${o.list && n && !bar ? `<div class="fo-foot"><button type="button" class="fo-b fo-go" data-fo="putback"${o.busy ? ' disabled' : ''}>${o.busy ? 'Putting it back…' : e.undoes ? n === all ? 'Undo that' : `Undo ${files(n)}` : n === all ? 'Put it all back' : some.length === 1 ? `Put the ${num(n)} ${some[0].k[1]} back` : `Put ${files(n)} back`}</button></div>` : ''}`;
  };

  // One file of it, as large as it goes: its picture before and after in the same place, or the lines that are different.
  SHEETS.then = (o, s) => {
    const f = s.folders.find(q => q.id === o.id), e = o.e, q = o.q;
    if (!f || !q) return '';
    const V = sides(q), P = V.map(v => picOf(s, f, v, 1)), T = V.map(v => v && !v.none && s.texts ? s.texts[f.id + ':' + (v.n ? '#' + v.n : v.pic || v.path)] : null), v = V[o.side], bar = barred(f), i = o.side;
    const lines = q.what === 'changed' && T[0] != null && T[1] != null ? differs(T[i], T[1 - i]) : T[i] != null ? String(T[i]).split(/\r?\n/).map(t => ({ t })) : null;
    const none = !v ? i ? 'It was deleted.' : 'It was not there yet.' : v.none ? 'This version is not on this device. If another one still has it, it comes from there when you put it back.' : '';
    const body = P[0] || P[1] ? `<button type="button" class="fo-pic" data-fo="when" data-a="${1 - i}" aria-label="Flip between before and after">${P.map((p, k) => p ? `<img src="${esc(p)}" alt="${k ? 'After' : 'Before'}" class="${k === i ? 'on' : ''}">` : '').join('')}${P[i] ? '' : `<span>${none || 'No picture of it'}</span>`}</button>`
      : lines ? `<div class="fo-df">${lines.length ? lines.slice(0, 400).map(l => l ? `<p${l.own ? ` class="fo-own${i ? '' : ' was'}"` : ''}>${esc(l.t.slice(0, 2000)) || '&nbsp;'}</p>` : '<hr>').join('') : `<p>${i ? 'Nothing was added, only taken away.' : 'Nothing was taken away, only added.'}</p>`}</div>`
        : `<div class="fo-one ${v ? '' : 'none'}">${paint.fileIcon(paint.kindOf(q.path), colorOf(s, e.device), 64)}<p>${none || (q.what === 'renamed' ? esc(base(v.path)) : size(q.size || 0))}</p></div>`;
    return head(base(v ? v.path : q.path), 1) + `<div class="fo-body fo-two"><p class="fo-n">${esc(whence(e, s.devices, dayName(e.to_ms, s.now)))}.${q.what === 'renamed' && i ? ` It was called ${esc(base(q.was || ''))}.` : ''}</p>${seg(i)}${body}${bar ? `<p class="fo-c">${bar}</p>` : !q.back ? `<p class="fo-c">${e.undone >= total(e) ? 'It is put back.' : e.undone ? 'It was put back, or changed since.' : 'It was changed since, so it stays as it is.'}</p>` : ''}</div>${q.back && !bar ? `<div class="fo-foot"><button type="button" class="fo-b fo-go" data-fo="putback"${o.busy ? ' disabled' : ''}>${o.busy ? 'Putting it back…' : e.undoes ? 'Undo that' : 'Put it back'}</button></div>` : ''}`;
  };

  // Two versions of a text: the lines of the first that the other does not have, each with a line around it. null = skipped.
  function differs(mine, other) {
    const a = String(mine).split(/\r?\n/), left = new Map();
    for (const l of String(other).split(/\r?\n/)) left.set(l, (left.get(l) || 0) + 1);
    const own = a.map(l => { const n = left.get(l) || 0; if (n) left.set(l, n - 1); return !n; }), out = [];
    a.forEach((t, i) => {
      if (own[i] || own[i - 1] || own[i + 1]) out.push({ t, own: own[i] });
      else if (out[out.length - 1] !== null) out.push(null);
    });
    return out.length === 1 && out[0] === null ? [] : out;
  }

  // Two texts as one: what both have once, and at each place first what only the other one has, then what only this one has. What is
  // different in a line that was only changed is marked in it. A line with nothing new near it is skipped (null).
  // `only`: how many lines only this one has, and only the other.
  function merged(mine, other) {
    const cut = t => { const l = String(t).split(/\r?\n/); if (l[l.length - 1] === '') l.pop(); return l; }, a = cut(mine), b = cut(other);
    let top = 0, end = 0;
    while (top < a.length && top < b.length && a[top] === b[top]) top++;
    while (end < a.length - top && end < b.length - top && a[a.length - 1 - end] === b[b.length - 1 - end]) end++;
    const A = a.slice(top, a.length - end), B = b.slice(top, b.length - end), n = A.length, m = B.length, all = a.slice(0, top).map(t => ({ t }));
    // The longest run of lines they share. Two long texts with hardly anything in common are not worth the time: one after the other.
    if (n * m <= 4e6) {
      const w = m + 1, L = new Uint32Array((n + 1) * w);
      for (let i = n - 1; i >= 0; i--) for (let j = m - 1; j >= 0; j--) L[i * w + j] = A[i] === B[j] ? L[(i + 1) * w + j + 1] + 1 : Math.max(L[(i + 1) * w + j], L[i * w + j + 1]);
      for (let i = 0, j = 0; i < n || j < m;) {
        if (i < n && j < m && A[i] === B[j]) { all.push({ t: A[i++] }); j++; }
        else if (j < m && (i === n || L[i * w + j + 1] >= L[(i + 1) * w + j])) all.push({ t: B[j++], is: 'was' });
        else all.push({ t: A[i++], is: 'own' });
      }
    } else all.push(...B.map(t => ({ t, is: 'was' })), ...A.map(t => ({ t, is: 'own' })));
    all.push(...a.slice(a.length - end).map(t => ({ t })));
    for (let i = 0; i < all.length; i++) {
      if (!all[i].is) continue;
      let k = i;
      while (k < all.length && all[k].is) k++;
      const run = all.slice(i, k), W = run.filter(l => l.is === 'was'), O = run.filter(l => l.is === 'own');
      if (W.length === O.length && W.length < 4) all.splice(i, k - i, ...W.flatMap((l, q) => (apart(l, O[q]), [l, O[q]])));   // the old and the new of one line right under each other
      else if (W.length === O.length) W.forEach((l, q) => apart(l, O[q]));
      i = k;
    }
    const lines = [];
    all.forEach((l, i) => {
      if (l.is || all[i - 1] && all[i - 1].is || all[i + 1] && all[i + 1].is) lines.push(l);
      else if (lines[lines.length - 1] !== null) lines.push(null);
    });
    const count = k => all.filter(l => l.is === k).length;
    return { lines, only: [count('own'), count('was')], same: all.filter(l => !l.is).length };
  }
  // Where two lines part and meet again, in whole words. Marked only when they share something.
  function apart(x, y) {
    const cut = l => l.t.match(/\s+|\S+/g) || [], a = cut(x), b = cut(y);
    let top = 0, end = 0;
    while (top < a.length && top < b.length && a[top] === b[top]) top++;
    while (end < a.length - top && end < b.length - top && a[a.length - 1 - end] === b[b.length - 1 - end]) end++;
    if (!a.slice(0, top).concat(a.slice(a.length - end)).some(w => w.trim())) return;
    for (const [l, w] of [[x, a], [y, b]]) l.mark = [w.slice(0, top).join('').length, w.slice(0, w.length - end).join('').length];
  }
  // What is in the file is white. Whose it is stands below it in the color of that device, so that no one takes it for a part of the text.
  function texts(L, tint, names) {
    return L.map((l, i) => {
      if (!l) return '<hr>';
      const t = l.t.slice(0, 2000), m = l.mark && l.mark[1] > l.mark[0] ? l.mark : null, k = l.is === 'was' ? 1 : 0, n = L[i + 1];
      const last = l.is && (!n || n.is !== l.is);
      return `<p${l.is ? ` class="fo-own" style="--k:${esc(tint[k])}"` : ''}>${m ? `${esc(t.slice(0, m[0]))}<mark>${esc(t.slice(...m))}</mark>${esc(t.slice(m[1]))}` : esc(t) || '&nbsp;'}${last ? `<small>${esc(names[k])}</small>` : ''}</p>`;
    }).join('');
  }
  // Where in the picture it differs, in words.
  function spot(w) {
    if (w[2] - w[0] > .7 && w[3] - w[1] > .7) return 'spread over the whole picture';
    const x = (w[0] + w[2]) / 2, y = (w[1] + w[3]) / 2, a = y < .36 ? 'at the top' : y > .64 ? 'at the bottom' : '', b = x < .36 ? 'left' : x > .64 ? 'right' : '';
    return a && b ? `${a} ${b}` : a || (b ? `on the ${b}` : 'in the middle');
  }

  const api = { place, amount, gist, facts, merged, whose, pressed, standing, did, whence, wentBack, sides, differs, needs, say, told, groups, goesTo, rows, SHEETS, size, files, when, base };
  root.PortalFolders = api;
  if (typeof module === 'object' && module.exports) module.exports = api;
  if (typeof document === 'undefined') return;

  const CSS = `.fo-l,.fo ul{list-style:none;margin:0;padding:0}.fo-i{width:22px;height:22px;flex:none;fill:none;stroke:currentColor;stroke-width:1.900;stroke-linecap:round;stroke-linejoin:round}
.fo:has(.fo-map){width:min(920px,calc(100vw - 8px));max-width:none}.fo-map{height:min(76vh,720px);margin:0 4px}.fo-l button,.fo button{border:0;background:none;color:inherit;font:inherit;text-align:left;cursor:pointer;padding:0;min-width:0}
.fo-f{position:relative;display:flex;align-items:center;gap:16px;width:100%;min-height:72px;padding:6px 4px!important;border-radius:16px}.fo-t{flex:1;min-width:0}.fo-t b,.fo-t small{display:block;overflow-wrap:anywhere}.fo-t b{font-size:16px;font-weight:700;line-height:1.2}.fo-t small{margin-top:3px;font-size:13px;color:#b5b0ca}.need .fo-t small{color:#ffd166}
.fo-f em{flex:none;min-width:24px;height:24px;padding:0 7px;border-radius:12px;background:#ffd166;color:#14111f;font:800 13px/24px Archivo,system-ui,sans-serif;text-align:center}
.fo-p{position:relative;flex:none;width:62px;height:54px;display:grid;place-items:center}.fo-p i{position:absolute;inset:8px 11px;border-radius:7px;background:center/cover;box-shadow:0 0 0 1px #07060d}.fo-p i:nth-child(1):not(:last-child){rotate:-13deg;translate:-7px 1px}.fo-p i:nth-child(2):not(:last-child){rotate:12deg;translate:7px 1px}.fo-p i:only-child{inset:5px 7px}.ghost .fo-p{opacity:.55}.ghost{box-shadow:inset 0 0 0 1.300px color-mix(in srgb,var(--c) 45%,#0000)}
.add{color:#c3bfda}.add .fo-p{width:54px;height:44px;margin:0 4px;border:1.500px dotted #cfcbe480;border-radius:10px}.add .fo-i{stroke-width:1.100;width:26px;height:26px}.add .fo-t b{font-weight:600}
.fo{position:fixed;inset:0;margin:auto;width:min(480px,calc(100vw - 24px));height:max-content;max-height:min(760px,calc(100dvh - 32px));padding:0;border:0;border-radius:24px;background:#0f0b1c;color:#f2f0fb;font:500 15px/1.35 Archivo,system-ui,sans-serif;font-stretch:112%;overflow:hidden;color-scheme:dark}.fo[open]{display:flex;flex-direction:column}.fo::backdrop{background:#030208b8}
.fo.fo-big{height:min(860px,calc(100dvh - 32px));max-height:none;width:min(760px,calc(100vw - 24px))}@media(max-width:600px){.fo.fo-big{width:100vw;max-width:none;height:100dvh;border-radius:0}}
.fo header{flex:none;display:flex;align-items:center;gap:4px;padding:14px 14px 4px 22px}.fo header h2{flex:1;order:-1;margin:0!important;font:800 21px/1.2 Archivo,system-ui,sans-serif!important;font-stretch:112%!important;color:#fff!important;outline:0;overflow-wrap:anywhere}.fo header.bk{padding:14px 22px 4px 8px}.fo header.bk h2{order:0}.fo-x{width:44px;height:44px;display:grid!important;place-items:center;color:#c3bfda!important;flex:none}
.fo-body{flex:1;min-height:0;overflow-y:auto;padding:2px 22px 18px;scrollbar-width:thin;scrollbar-color:#4a4660 #0000}.fo p{margin:0}.fo-n{color:#c3bfda;font-size:14.500px;margin:0 0 14px!important}.fo-df{margin:14px 0 4px;padding:12px 0;border-radius:14px;background:#07060d;font:450 14.500px/1.5 Archivo,system-ui,sans-serif;font-stretch:100%}.fo-df p{display:block;padding:1px 14px;color:#a8a3c0;white-space:pre-wrap;overflow-wrap:anywhere}.fo-df p.fo-own{color:#fff;box-shadow:inset 3px 0 #cc7bff;background:#cc27ff1f}.fo-df hr{height:0;margin:8px 14px;border:0;border-top:1.300px dotted #cfcbe455}.fo-1{white-space:nowrap}.fo-h li>span img{display:block;width:44px;height:44px;border-radius:10px;object-fit:cover}.fo-c{color:#a8a3c0;font-size:13px;margin:8px 0!important}
.fo-b{position:relative;display:block;width:100%;min-height:50px;padding:10px 16px!important;margin-top:10px;border-radius:16px;box-shadow:inset 0 0 0 1.300px #c8c4e647;font-weight:700!important;text-align:center!important;overflow-wrap:anywhere}.fo-b.fo-go{background:linear-gradient(120deg in oklch,#cc27ff,#5c43fd)!important;box-shadow:none;color:#fff}.fo-b:disabled{opacity:.4}.fo-b.small{width:auto;min-height:44px;margin:0;padding:6px 14px!important;font-size:13.500px;flex:none}.fo-b.line{text-align:left!important;margin:0;font-weight:500!important;box-shadow:inset 0 0 0 1.300px #ffd16680}
.fo-q{margin:0 0 16px}.fo-q h3{margin:0 0 4px!important;font:750 17px/1.25 Archivo,system-ui,sans-serif!important;color:#ffd166!important}.fo-q p{color:#d8d4ea;font-size:14.500px}.fo-3{display:grid;grid-template-columns:104px 1fr;gap:10px;margin-top:12px}.fo-3 .fo-b{margin:0}.fo-sq{grid-row:span 2;display:grid!important;place-content:center;justify-items:center;gap:8px;border-radius:16px;box-shadow:inset 0 0 0 1.300px #c8c4e647;font-size:13.500px!important;font-weight:650!important;text-align:center!important}.fo-sq .fo-i{width:30px;height:30px}
.fo-ds{margin:0 -8px!important}.fo-d{display:flex;align-items:center;gap:14px;width:100%;min-height:52px;padding:6px 8px!important;border-radius:14px}.fo-d>span:nth-child(2){flex:1;min-width:0;overflow-wrap:anywhere}.fo-d>i{display:grid;color:#7dffd6}.fo-d.not{color:#a8a3c0}.fo-d.not .fo-m{opacity:.4}.fo-d.not>i{color:inherit}.fo-d.not .fo-i{stroke-width:1.300}.fo-u{padding:0 8px 10px 66px}.fo-u .fo-b{margin:0;min-height:44px;font-size:14px}
.fo-m{flex:none;display:block;justify-self:center;width:44px;height:28px;border-radius:5px;background:#1b1730 center/cover;background-image:linear-gradient(165deg,color-mix(in srgb,var(--c) 70%,#1b1730),#1b1730 90%);box-shadow:0 0 0 1.400px var(--c)}.fo-m.ph{width:19px;height:32px;margin:0 12.500px}.fo-m.away{opacity:.45}
.fo-ss{display:flex;flex-wrap:wrap;gap:2px;margin:14px -10px 0}.fo-s{flex:1 1 58px;display:grid!important;justify-items:center;gap:6px;min-height:62px;align-content:center;border-radius:14px;color:#c3bfda!important;font-size:12.500px!important;text-align:center!important}
.fo-mv{margin:0 0 12px!important}.fo-mv li{padding:4px 0;font-size:13.500px;color:#c3bfda;overflow-wrap:anywhere}.fo-mv i{display:block;height:3px;margin-top:5px;border-radius:2px;background:linear-gradient(90deg in oklch,#ff4fa3,#b14dff) 0/calc(var(--p)*100%) 100% no-repeat,#ffffff24}
.fo-nm{display:flex;gap:10px;margin-top:14px}.fo-nm input,.fo input{flex:1;min-width:0;height:50px;padding:0 14px;border:0;border-radius:14px;background:#ffffff14;color:#fff;font:600 16px Archivo,system-ui,sans-serif;user-select:text;-webkit-user-select:text}.fo-nm .fo-b{width:auto;margin:0}
.fo-lv{margin-top:12px!important}.fo-lv button{display:flex;align-items:center;gap:12px;width:100%;min-height:48px}.fo-lv span{flex:1}.fo-lv b{flex:none;position:relative;width:42px;height:24px;border-radius:12px;background:#3a3749}.fo-lv b::after{content:"";position:absolute;left:3px;top:3px;width:18px;height:18px;border-radius:50%;background:#c3bfda;transition:left .16s}.fo-lv [aria-checked=true] b{background:#f2f0fb}.fo-lv [aria-checked=true] b::after{left:21px;background:#14111f}
.fo-pick{display:flex;flex-wrap:wrap;gap:6px;margin:0 -6px 16px}.fo-pick button{display:grid;justify-items:center;align-content:end;gap:8px;flex:1 1 84px;max-width:130px;min-height:78px;padding:10px 6px!important;border-radius:14px;text-align:center;font-size:13px;color:#a8a3c0}.fo-pick .fo-m{opacity:.5}.fo-pick [aria-pressed=true]{color:#fff;box-shadow:inset 0 0 0 1.500px #f2f0fb}.fo-pick [aria-pressed=true] .fo-m{opacity:1}.fo-pick span{overflow-wrap:anywhere;max-width:100%}
.fo-w{margin:0 0 8px!important;font:700 15px/1.3 Archivo,system-ui,sans-serif!important}.fo-seg{display:flex;padding:4px;margin-bottom:12px;border-radius:16px;background:#ffffff12}.fo-seg button{flex:1;min-height:44px;border-radius:12px;text-align:center;color:#c3bfda;font-weight:650}.fo-seg [aria-checked=true]{background:#f2f0fb;color:#14111f}
.fo-to{display:flex;align-items:center;gap:12px;margin:0 0 12px}.fo-to>span{flex:1;min-width:0}.fo-to b,.fo-to small{display:block;overflow-wrap:anywhere}.fo-to small{color:#a8a3c0;font-size:12px}
.fo-foot{flex:none;padding:6px 22px calc(16px + env(safe-area-inset-bottom));display:flex;gap:10px}.fo-foot .fo-b{flex:1}.fo-foot{flex-wrap:wrap}.fo-foot .fo-tell~.fo-go{flex:1.7}.fo-foot .fo-c{flex:1 1 100%;margin:0!important}.fo-foot .fo-tell{flex:1 1 100%;color:#f2f0fb;font-size:14.500px;line-height:1.35}.fo-v button{position:relative}.fo-v i{position:absolute;right:6px;top:6px;display:grid;place-items:center;width:20px;height:20px;border-radius:50%;background:#f2f0fb;color:#0f0b1c}.fo-v i .fo-i{width:13px;height:13px;stroke-width:3}.fo-now{display:flex;align-items:center;gap:10px;margin:-4px 0 10px}.fo-now>span{flex:1}.fo-now small{display:block;color:#a8a3c0;font-size:12.500px}.fo-now .fo-s{flex:none;min-width:84px;min-height:52px}.fo-hear{display:flex;gap:10px;margin-top:10px}.fo-hear button{flex:1;display:flex!important;align-items:center;justify-content:center;gap:9px;min-height:48px;border-radius:16px;font-weight:700;box-shadow:inset 0 0 0 1.300px var(--k);color:#f2f0fb}.fo-hear [aria-pressed=true]{background:color-mix(in srgb,var(--k) 26%,#0f0b1c)}.fo-hear .fo-i{color:var(--k)}.fo-ds+.fo-w{margin-top:16px!important}
.fo-g{display:flex;align-items:center;gap:10px;width:100%;min-height:50px}.fo-g b{flex:1;overflow-wrap:anywhere}.fo-g small{color:#a8a3c0}.fo-g i,.fo-o i{display:grid;place-items:center;width:26px;height:26px;border-radius:50%;box-shadow:inset 0 0 0 1.500px #c8c4e680;color:#0000}.fo-g i .fo-i,.fo-o i .fo-i{width:16px;height:16px;stroke-width:2.800}[aria-pressed=true]>i{background:#f2f0fb;color:#14111f!important}
.fo-os{display:grid;grid-template-columns:repeat(auto-fill,minmax(94px,1fr));gap:8px;margin-bottom:10px}.fo-o{position:relative;display:grid!important;align-content:center;justify-items:center;gap:8px;min-height:96px;padding:12px 6px 8px!important;border-radius:12px;box-shadow:inset 0 0 0 1px #c8c4e633}.fo-o small{max-width:100%;font-size:11.500px;line-height:1.25;color:#c3bfda;text-align:center;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden;overflow-wrap:anywhere}.fo-o>i{position:absolute;right:6px;top:6px;background:#07060d99}.fo-o[aria-pressed=true]{box-shadow:inset 0 0 0 2px #f2f0fb}.fo-o.pic{padding:0!important;overflow:hidden}.fo-o.pic img{width:100%;height:100%;min-height:96px;object-fit:cover}.fo-o.pic small{display:none}.fo-o.pic[aria-pressed=true] img{opacity:.75}
.fo-v{display:flex;gap:10px}.fo-v button{flex:1;display:grid!important;justify-items:center;align-content:start;gap:4px;min-height:128px;padding:14px 8px!important;border-radius:18px;text-align:center!important;box-shadow:inset 0 0 0 1.300px #c8c4e647}.fo-v .fi{margin-bottom:6px}.fo-v b{overflow-wrap:anywhere}.fo-v small{color:#a8a3c0;font-size:12.500px}.fo-v [aria-checked=true]{box-shadow:inset 0 0 0 2.500px #f2f0fb}.fo-pic~.fo-v button{min-height:78px;padding:12px 8px!important}.fo-v em{font-style:normal;font-size:12.500px;font-weight:700;color:#ffd166}.fo-v b{color:var(--k,inherit)}.fo-v small.df{color:#f2f0fb;font-weight:650}.fo-v small.fo-own{color:var(--k);font-weight:650}.fo-v img{width:100%;height:84px;object-fit:contain;margin-bottom:6px}.fo-q .fo-v{margin-top:10px}.fo-df p.fo-own{box-shadow:inset 3px 0 var(--k,#cc7bff);background:color-mix(in srgb,var(--k,#cc27ff) 9%,#07060d)}.fo-df mark{display:inline;padding:0;font:inherit;color:inherit;border-radius:3px;background:color-mix(in srgb,var(--k,#cc27ff) 42%,#0000)}.fo-df small{display:block;padding:1px 0 7px;color:var(--k);font-size:12px;font-weight:700}.fo-ch{margin:12px 0 0!important}.fo-ch li{display:grid;gap:3px;padding:10px 14px;margin-top:6px;border-radius:12px;background:#07060d;overflow-wrap:anywhere}.fo-ch b{font-size:13.500px;font-weight:650;color:#a8a3c0}.fo-ch li>div{display:grid;grid-template-columns:1fr 1fr;gap:10px}.fo-ch i{display:block;font-style:normal;font-weight:700;font-size:12px;color:var(--k)}.fo-ch li>div span{color:#f2f0fb;font-weight:650}.fo-ch u{color:#a8a3c0;font-weight:500}.fo-on{display:grid;place-items:center;height:38px;margin-bottom:4px}.fo-on .fo-m{margin:0}.fo-ch u{text-decoration:none;color:#a8a3c0}
.fo-pic{position:relative;display:block;width:100%;height:min(38dvh,400px,60vw);margin-bottom:12px;border-radius:14px;overflow:hidden;background:#07060d}.fo-pic img{position:absolute;inset:0;width:100%;height:100%;object-fit:contain;opacity:0}.fo-pic .on{opacity:1}
.fo-h li{display:flex;align-items:center;gap:12px;min-height:58px}.fo-h div{flex:1;min-width:0}.fo-h b,.fo-h small{display:block;overflow-wrap:anywhere}.fo-h small{color:#a8a3c0;font-size:12.500px}.fo-h em{font-style:normal;color:#7dffd6;font-size:13.500px;padding:0 14px}.fo-h .fo-day{min-height:36px;align-items:end;color:#a8a3c0;font-size:13px}
.fo-e .fo-f{min-height:64px}.fo-e .fo-day{display:flex;align-items:end;min-height:36px;padding-bottom:4px;color:#a8a3c0;font-size:13px}.fo-ok{color:#7dffd6}
.fo-o.none{box-shadow:none;border:1.500px dotted #cfcbe466!important}.fo-o.none>:not(.fo-pre){opacity:.28}.fo-pre{position:absolute;inset:0;pointer-events:none}.fo-pic>span{position:absolute;inset:0;display:grid;place-items:center;padding:24px;color:#a8a3c0;text-align:center}.fo-df p.was{box-shadow:inset 3px 0 #ff9d5c;background:#ff9d5c1c}.fo-one{display:grid;justify-items:center;gap:16px;padding:34px 12px;color:#c3bfda;text-align:center;overflow-wrap:anywhere}.fo-one.none .fi{opacity:.28}.fo-lv.fit{margin:0 0 6px!important}
.fo-say{position:fixed;left:50%;bottom:calc(22px + env(safe-area-inset-bottom));translate:-50%;z-index:70;display:flex;align-items:center;gap:14px;width:max-content;max-width:calc(100vw - 28px);min-height:48px;padding:8px 18px;border-radius:24px;background:#26213a;color:#fff;font:550 14px/1.3 Archivo,system-ui,sans-serif;font-stretch:112%;box-shadow:0 6px 30px #000c}.fo-say[hidden]{display:none}.fo-say button{flex:none;min-height:40px;border:0;background:none;color:#ffd166;font:inherit;font-weight:750;cursor:pointer;padding:0 4px}
.fo :focus-visible:not(h2),.fo-l :focus-visible{outline:3px solid #7ab8ff;outline-offset:2px}@media(hover:hover){.fo-f:hover,.fo-d:hover,.fo-s:hover{background:#ffffff0d!important}}`;

  // o: { cmd, on(name, fn), here: 'phone'|'PC', pick: the command that chooses a place, canOpen, look(): {devices, me, walls}, redraw }
  api.start = o => {
    const style = document.createElement('style');
    style.textContent = CSS;
    document.head.append(style);
    const box = document.createElement('dialog'), toast = document.createElement('div');
    box.className = 'fo';
    toast.className = 'fo-say';
    toast.setAttribute('role', 'status');
    toast.hidden = true;
    document.body.append(box, toast);
    const data = { known: false, folders: [], offers: [], versions: [], ready: [], pics: {}, texts: {}, apart: {}, map: null };
    const early = new Map(), waits = new Map(), asked = new Set();
    let top = null, chart = null, noPics = false, sayT = 0, undo = null;

    const words = e => e && e.message || 'Joy Portal could not do that.';
    const settle = (w, a) => a.ok ? w.yes(a.data) : w.no(new Error(a.error));
    // Some answers come later, under a number; one may even be here before its number is.
    const cmd = (name, args) => o.cmd(name, args || {}).then(r => !r || r.ask == null ? r : new Promise((yes, no) => {
      if (early.has(r.ask)) { settle({ yes, no }, early.get(r.ask)); early.delete(r.ask); } else waits.set(r.ask, { yes, no });
    }));
    o.on('folder_answer', a => { const w = waits.get(a.ask); if (w) { waits.delete(a.ask); settle(w, a); } else { early.set(a.ask, a); if (early.size > 20) early.delete(early.keys().next().value); } });

    const say_ = f => api.say(f, [])[1];
    const seen = () => Object.assign({ now: Date.now(), here: o.here, canOpen: o.canOpen }, data, o.look());
    const folder = () => top && data.folders.find(f => f.id === top.id);
    function say(t, back, word) {
      clearTimeout(sayT);
      undo = back || null;
      toast.dataset.of = t;
      toast.innerHTML = `<span>${esc(t)}</span>${back ? '<button type="button" data-fo="undo">' + (word || 'Undo') + '</button>' : ''}`;
      (box.open ? box : document.body).append(toast);      // a dialog covers everything that is not in it
      toast.hidden = false;
      sayT = setTimeout(() => { toast.hidden = true; undo = null; }, Math.max(back ? 9000 : 5000, t.length * 90));   // a long sentence stays long enough to be read
    }
    const oops = e => say(words(e));

    let was = '';
    // Two songs are told apart by ear: the second goes on where the first was, so that he hears the same place in both.
    const songs = new Map();
    let sounding = null;
    function song(id, path, whole, mark) {
      const k = id + ':' + path + ':' + mark;
      if (!songs.has(k)) {
        const parts = [], next = from => cmd('folder_sound', { id, path, from }).then(r => {
          parts.push(Uint8Array.from(atob(r.data), c => c.charCodeAt(0)));
          const to = from + parts[parts.length - 1].length;
          return to < whole && to > from ? next(to) : new Audio(URL.createObjectURL(new Blob(parts)));
        });
        if (songs.size > 3) for (const [q, a] of songs) { songs.delete(q); a.then(x => { x.pause(); URL.revokeObjectURL(x.src); }, () => {}); }
        songs.set(k, next(0));
        songs.get(k).catch(() => songs.delete(k));
      }
      return songs.get(k);
    }
    function hush() { if (sounding) sounding.pause(); sounding = null; }
    function listen(q, i) {
      const f = folder(), d = f && ((f.doubles || []).find(x => x.other === q.other) || (f.doubles || [])[0]);
      if (!d) return;
      const at = sounding ? sounding.currentTime : q.at || 0, stop = q.play === i;
      hush();
      q.at = at;
      q.play = q.wait = null;
      if (stop) { paintTop(); return; }
      q.wait = i;
      paintTop();
      song(f.id, i ? d.other : d.main, d.sizes[i], d.shown).then(a => {
        if (top !== q || q.wait !== i) return;
        a.currentTime = a.duration && at >= a.duration ? 0 : at;
        a.onended = () => { if (sounding === a) { sounding = null; q.at = 0; q.play = null; if (top === q) paintTop(); } };
        return a.play().then(() => { if (top !== q || q.wait !== i) { a.pause(); return; } sounding = a; q.wait = null; q.play = i; paintTop(); });
      }).catch(() => { if (top === q) { q.wait = null; paintTop(); say('This one cannot be played here'); } });
    }
    function paintTop() {
      if (sounding && (!top || top.k !== 'two')) hush();
      if (!top) { if (box.open) box.close(); was = ''; return; }
      if (top.k !== 'map' && chart) { chart.close(); chart = null; }
      if (top.k === 'map' && chart) { chart.update(root.PortalMap.from(data.map, seen())); return; }
      const html = SHEETS[top.k](top, seen());
      if (!html) { shut(); return; }
      if (html === was && box.open) return;
      const same = box.dataset.k === top.k, body = box.querySelector('.fo-body'), y = same && body ? body.scrollTop : 0, a = document.activeElement;
      const had = same && box.contains(a) ? a.dataset.fo ? `[data-fo="${a.dataset.fo}"]${a.dataset.a != null ? `[data-a="${CSS_(a.dataset.a)}"]` : ''}` : a.name ? `[name="${a.name}"]` : '' : '', typed = a && a.name && box.contains(a) ? [a.value, a.selectionStart] : null;
      was = html;
      box.dataset.k = top.k;
      box.classList.toggle('fo-big', /^(look|earlier|diary|did)$/.test(top.k) || /^(two|then)$/.test(top.k) && html.includes('fo-pic'));
      const held = toast.parentNode === box ? toast : null;
      box.innerHTML = html;
      if (held) box.append(held);
      if (!box.open) box.showModal();
      if (!toast.hidden && toast.parentNode !== box) box.append(toast);
      if (y || !same && top.y) box.querySelector('.fo-body').scrollTop = y || top.y;
      const back = had && box.querySelector(had);
      if (back) { back.focus(); if (typed) { back.value = typed[0]; back.setSelectionRange(typed[1], typed[1]); } } else if (!same) (box.querySelector('input') || box.querySelector('h2')).focus();
      if (top.k === 'map') chart = root.PortalMap.open(box.querySelector('.fo-map'), root.PortalMap.from(data.map, seen()), wish);
    }
    // A line drawn or taken off: shown at once, and set right by the engine's next answer.
    function wish(what, q) {
      if (what === 'go') { ACT[data.offers.some(x => x.id === q.folder) ? 'offer' : 'open'](q.folder); return; }
      const want = what === 'off' ? 'off' : q.mode === 'copy' ? 'receive' : 'on', kept = want === 'on' && q.device === 'here' && data.folders.find(x => x.id === q.folder);
      if (kept && kept.receives && kept.extra && !q.yes) { chart.update({ sure: { ...onlyHere(kept, o.here), go: () => wish(what, { ...q, yes: true }) } }); return; }
      const f = data.map.folders.find(x => x.id === q.folder), old = f && f.on;
      if (f) f.on = [...old.filter(x => x.device !== q.device), { how: '', now: '', files: 0, bytes: 0, behind: 0, ...old.find(x => x.device === q.device), device: q.device, want, ...(what === 'mode' ? { how: want === 'on' ? 'same' : 'receives' } : {}) }];
      paintTop();
      cmd('folder_set', { id: q.folder, device: q.device, want }).then(load, e => { if (f) f.on = old; if (chart) chart.update({ ...root.PortalMap.from(data.map, seen()), wrong: words(e) }); });
    }
    const CSS_ = v => root.CSS && root.CSS.escape ? root.CSS.escape(v) : String(v).replace(/["\\]/g, '\\$&');
    const open = q => { const b = box.querySelector('.fo-body'); if (top && b) top.y = b.scrollTop; top = q; paintTop(); pictures(); };
    function shut() { top = null; if (chart) { chart.close(); chart = null; } if (box.open) box.close(); was = ''; if (toast.parentNode === box) document.body.append(toast); }
    // Back from a look or a comparison is the folder it belongs to.
    const back = () => top && top.up ? open(top.up) : top && /^(look|two|earlier|diary)$/.test(top.k) ? open({ k: 'folder', id: top.id }) : shut();
    box.addEventListener('cancel', e => { e.preventDefault(); back(); });
    box.addEventListener('click', e => { if (e.target === box) shut(); });

    // Small pictures, asked once each. An engine that has none says so the first time, and icons stay.
    let running = 0, noPile = false, shown_ = false, seeT = 0;
    const pilesOf = {};
    const line = [];
    function pic(id, path, side, n) {
      const k = id + ':' + (n != null ? '#' + n : path) + (side > 400 ? '@' : '');
      if (noPics || !path || asked.has(k) || !/^(picture|layers|vector|video|sprites)$/.test(paint.kindOf(path))) return;
      asked.add(k);
      line.push([k, n != null ? { id, n, side } : { id, path, side }]);
      pump();
    }
    function pump() {
      while (running < 2 && line.length && !noPics) {
        const [k, args] = line.shift();
        running++;
        cmd('folder_picture', args).then(r => { if (r && r.jpeg) { data.pics[k] = 'data:image/jpeg;base64,' + r.jpeg; redraw(); } }, e => { if (/cannot do that|^no folder_picture/.test(words(e))) noPics = true; }).then(() => { running--; pump(); });
      }
    }
    // A text is asked for when its two versions are looked at. What is no text says so, and the names and times remain.
    function text(id, path, n) {
      const k = id + ':' + (n ? '#' + n : path);
      if (asked.has('t' + k) || /^(picture|layers|vector|video|music|song|piano)$/.test(paint.kindOf(path))) return;
      asked.add('t' + k);
      cmd('folder_text', n ? { id, n } : { id, path }).then(r => { if (r && typeof r.text === 'string' && !r.cut) { data.texts[k] = r.text; redraw(); } }, () => {});
    }
    // Two versions of one file. When one of them has changed since, all that was read of them is read anew: he must not choose by
    // what is no longer there.
    const shownAs = new Map();
    function apart_(id, d) {
      const k = id + ':' + d.other, was = shownAs.get(k);
      if (was && was !== d.shown) for (const p of [d.main, d.other]) for (const q of [id + ':' + p, id + ':' + p + '@']) { asked.delete(q); asked.delete('t' + q); delete data.pics[q]; delete data.texts[q]; }
      shownAs.set(k, d.shown);
      for (const p of [d.main, d.other]) { pic(id, p, 1400); text(id, p); }
      const a = k + ':' + d.shown;
      if (asked.has('a' + a)) return;
      asked.add('a' + a);
      cmd('folder_apart', { id, path: d.main, other: d.other }).then(r => { if (r && r.sides) { data.apart[a] = r; redraw(); } }, () => {});
    }
    // The newest pictures of a folder lie on its icon. It walks the disk, so it is asked once,
    // when folders are first shown, and at most every ten minutes after that if the folder has changed.
    function piles() {
      if (!shown_) return;
      for (const f of data.folders) {
        const p = pilesOf[f.id] = pilesOf[f.id] || { was: '', at: -1e9, paths: [] }, now = f.files + ' ' + f.bytes;
        f.pics = p.paths;
        if (noPile || p.was === now || performance.now() - p.at < 6e5) continue;
        p.was = now;
        p.at = performance.now();
        cmd('folder_pile', { id: f.id }).then(r => { p.paths = r && r.paths || []; const g = data.folders.find(x => x.id === f.id); if (g) g.pics = p.paths; pictures(); redraw(); }, e => { if (/cannot do that|^no folder_pile/.test(words(e))) noPile = true; });
      }
    }
    // What waited is asked anew, so that what he looks at now always comes first.
    function pictures() {
      for (const [k] of line.splice(0)) asked.delete(k);
      if (top && folder()) looked(folder());
      for (const f of data.folders) for (const p of (f.pics || []).slice(0, 3)) pic(f.id, p, 160);
    }
    function looked(f) {
      // In a long list only what can be seen, and a little below it.
      if (top.k === 'diary') {
        for (const e of box.querySelectorAll('[data-fo=did]')) {
          const r = e.getBoundingClientRect(), x = (top.list || []).find(q => q.n === +e.dataset.a);
          if (x && r.bottom > 0 && r.top < root.innerHeight + 200) (x.names || []).filter(q => q.what !== 'deleted' && /^(picture|layers|vector|video|sprites)$/.test(paint.kindOf(q.path))).slice(0, 3).forEach(q => pic(f.id, q.path, 120));
        }
      }
      if (top.k === 'then') for (const v of sides(top.q)) if (v && !v.none) { pic(f.id, v.pic || v.path, 1400, v.n || undefined); text(f.id, v.pic || v.path, v.n); }
      if (/^(look|earlier|did)$/.test(top.k)) {
        for (const e of box.querySelectorAll('[data-pic]')) {
          const r = e.getBoundingClientRect();
          if (r.bottom > 0 && r.top < root.innerHeight + 200) pic(f.id, e.dataset.pic, top.k === 'earlier' ? 120 : 240, e.dataset.n ? +e.dataset.n : undefined);
        }
      }
      if (top.k === 'two' || top.k === 'folder') { const d = (f.doubles || []).find(q => q.other === top.other) || (f.doubles || [])[0]; if (d) apart_(f.id, d); }
    }

    box.addEventListener('scroll', () => { clearTimeout(seeT); seeT = setTimeout(pictures, 120); }, true);

    let drawT = 0;
    const redraw = () => { if (!drawT) drawT = setTimeout(() => { drawT = 0; o.redraw(); if (top) paintTop(); }, 40); };
    let asking = null, again = false;
    // Many changes in a row are one question: the next is asked when the last is answered.
    function load() {
      if (asking) { again = true; return asking; }
      asking = o.cmd('folders', {}).then(r => {
        if (!r || !Array.isArray(r.folders)) return;
        const first = !data.known;
        // What nobody has any more is said once, when it turns out. After that it stands in the folder.
        for (const f of r.folders) { const b = data.folders.find(x => x.id === f.id), n = (f.lost || []).slice(((b || f).lost || []).length); if (n.length) say(gone(n)); }
        Object.assign(data, { known: true, folders: r.folders, offers: r.offers || [], versions: r.versions || [] });
        if (first) o.cmd('folder_ready', {}).then(l => { data.ready = Array.isArray(l) ? l : []; redraw(); }, () => {});
        changedLook();
        if (top && top.k === 'diary' && top.list) diary();
        askMap();
        offerUndo();
        piles();
        pictures();
        redraw();
        arrived();
      }, () => {}).then(() => { asking = null; if (again) { again = false; return load(); } });
      return asking;
    }
    // Of all his folders, also those this device does not hold. An engine that does not know the command has no map, and it is not asked again.
    let noMap = false;
    function askMap() { if (!noMap && root.PortalMap) cmd('folder_map').then(r => { data.map = r && Array.isArray(r.folders) ? r : null; if (chart && data.map) paintTop(); redraw(); }, () => { noMap = true; }); }
    // A folder of his own that came by itself, and one that was taken off from another device: said, never asked.
    // The engine keeps it until he has touched the note or opened the folder, so it is there also when this page was closed meanwhile.
    const K = root.PortalKnow;
    let landT = 0, landed = '';
    const seenAt = new Map();                                       // an answer that was on its way already still says it
    const isNew = f => !!f.landed && seenAt.get(f.id) !== f.landed.at_ms;
    const seenOne = f => { if (f.landed) seenAt.set(f.id, f.landed.at_ms); f.landed = null; cmd('folder_seen', { id: f.id }).catch(() => {}); };
    function arrived() {
      if (!K || !K.shown) return;
      clearTimeout(landT);
      landT = setTimeout(() => {                                  // several at once are one note
        const L = data.folders.filter(isNew), n = L.length, one = L[0], up = K.shown();
        if (up && up !== landed) return;                             // another note is up: this one comes after it
        if (!n) { if (up) K.away(); landed = ''; return; }
        const says = n > 1 ? `${n > 3 ? `${n} folders` : K.list(L.map(x => x.name))} are now here too` : `${one.name} is now here too`;
        if (up === says) return;
        landed = says;
        K.put(says, colorOf(one.landed.from), n > 1 ? [['OK', () => {}]] : [['Move it', () => ACT.move(one.id)], ['Not on this one', () => off(one.id, one.name)]], true, () => L.forEach(seenOne));
      }, 600);
    }
    o.on('folder_landed', load);
    if (root.addEventListener) root.addEventListener('kn-note', arrived);
    o.on('folder_set_by', m => { load(); const f = m.device === 'here' && m.want === 'off' && data.folders.find(x => x.id === m.id); if (f && K) K.put(`${f.name} is no longer kept here. Its files stay`, colorOf(m.by), [], true); });
    o.on('folder_map', askMap);
    const colorOf = id => (o.look().devices.find(d => d.id === id) || {}).color || null;
    // Undo: as it was, so one that only received does so again and has nothing to ask.
    const off = (id, name, back = (data.folders.find(x => x.id === id) || {}).receives ? 'receive' : 'on') => cmd('folder_set', { id, device: 'here', want: 'off' }).then(r => { say(`${name} is not kept here.${r && r.path ? ` What has arrived stays in ${r.path}.` : ''}`, () => cmd('folder_set', { id, device: 'here', want: back }).then(load, oops)); return load(); }, oops);
    o.on('folder', load);
    o.on('folder_offer', load);
    o.on('folder_version', load);

    async function goneOf(id, v, on) {
      const all = [];
      for (let after; all.length < 50000;) {
        const r = await cmd('folder_gone', Object.assign({ id, from: v.id, what: v.what }, after ? { after } : {}));
        if (!on()) return null;
        if (!r.files.length) break;
        all.push(...r.files);
        after = r.files[r.files.length - 1].path;
      }
      return all;
    }
    // All names of what went, a part at a time; what he marked stays marked if the list changed meanwhile.
    async function fetchGone() {
      const q = top, f = folder(), v = f && (f.vanished || []).find(x => x.id === q.from);
      if (!v) return;
      q.what = v.what;
      let all;
      try {
        all = await goneOf(f.id, v, () => top === q && q.what === v.what);
        if (!all) return;
      } catch (e) { if (top === q && q.what === v.what) { oops(e); load(); } return; }
      q.list = all;
      const there = new Set(all.map(x => x.path));
      for (const p of Object.keys(q.keep)) if (!there.has(p)) delete q.keep[p];
      paintTop();
      pictures();
    }
    function changedLook() {
      if (!top || top.k !== 'look') return;
      const f = folder(), v = f && (f.vanished || []).find(x => x.id === top.from);
      if (!v) { back(); say('That is settled already'); } else if (v.what !== top.what) fetchGone();
    }
    const at = a => { const f = folder(); return f && (f.vanished || [])[+a || 0]; };
    // The answer names the list he saw. If that is no longer the list, the engine refuses, and the new one is shown.
    // A yes begins at once and cannot be stopped, so nothing asks again behind the button: Undo brings back what this answer let go.
    async function answer(more, t) {
      const q = top, f = folder(), v = q.k === 'look' ? (f.vanished || []).find(x => x.id === q.from) : at(0), goes = more.delete || more.keep;
      if (!v || q.busy) return;
      q.busy = true;
      paintTop();
      try {
        let went = goes ? (q.k === 'look' && q.list || await goneOf(f.id, v, () => top === q)) : [];
        if (!went) return;
        if (more.keep) { const keep = new Set(more.keep); went = went.filter(x => !keep.has(x.path)); }
        await cmd('folder_answer', Object.assign({ id: f.id, from: v.id, what: q.what || v.what }, more));
        if (top === q) shut();
        say(t, went.length ? () => unlet(f.id, went.map(x => x.path)) : null);
        load();
      } catch (e) { q.busy = false; if (top === q) paintTop(); oops(e); load(); }
    }
    // They stand in the list of what happened, as what that device did: in one entry, or in a few if it went on for long.
    async function unlet(id, names) {
      const left = new Set(names);
      let back = 0, since = 0, coming = 0;
      try {
        const r = await cmd('folder_diary', { id });
        for (const e of r.entries || []) {
          if (!left.size) break;
          if (!e.back || e.undoes || !(e.deleted || e.changed)) continue;
          const mine = (await filesOf(id, e)).filter(x => x.back && x.what !== 'made' && left.has(x.path)).map(x => x.path);
          if (!mine.length) continue;
          const z = await putBack(id, e, mine);
          back += z.back || 0; since += z.since || 0; coming += z.coming || 0;
          mine.forEach(p => left.delete(p));
        }
        say(wentBack({ back, since, coming }, folderOf(id)));
      } catch (e) { oops(e); }
      load();
    }
    const place = () => cmd(o.pick).then(r => {
      if (r && r.path) return r.path;
      const why = r && { not_allowed: 'Android has not allowed Joy Portal to use your files yet.', elsewhere: `That is not a folder on this ${o.here}. Choose one that is.`, card: 'Android does not let apps keep a folder on that card.' }[r.why];
      if (why) say(why);
      return '';
    }, e => { oops(e); return ''; });
    const history = older => { const q = top, last = older && q.list[q.list.length - 1]; cmd('folder_history', Object.assign({ id: q.id }, last ? { after: last.n } : {})).then(r => { if (top !== q) return; q.list = (last ? q.list : []).concat(r.files); q.more = r.files.length >= 200; paintTop(); }, e => { oops(e); if (top === q && !q.list) back(); }); };

    // What happened. The newest part is asked again when something changes; what he has scrolled to stays.
    let noDiary = false;
    function diary(older, of) {
      const q = of || top, last = older && q.list[q.list.length - 1];
      return cmd('folder_diary', Object.assign({ id: q.id }, last ? { before: last.n } : {})).then(r => {
        const L = r.entries || [], low = L.length ? L[L.length - 1].n : 0;
        q.list = last ? q.list.concat(L) : L.concat((q.list || []).filter(e => e.n < low));
        if (older || q.more == null) q.more = L.length >= 50;
        if (top === q) { paintTop(); pictures(); }
      }, e => {
        if (/cannot do that|^no folder_diary/.test(words(e))) { noDiary = true; if (top === q) kept(); return; }
        if (top === q && !older) { oops(e); if (!q.list) back(); }
      });
    }
    // Opened from the list of what happened (`up`), nothing has to be looked for elsewhere: that list has the deleted ones too.
    const kept = up => { open({ k: 'earlier', id: top.id, list: null, back: {}, up }); history(); };
    // Every file of one entry, page by page.
    async function filesOf(id, e) {
      const all = [];
      for (let after; all.length < 50000;) {
        const r = await cmd('folder_happened', Object.assign({ id, n: e.n }, after ? { after } : {}));
        if (!r.files.length) break;
        all.push(...r.files);
        after = r.files[r.files.length - 1].path;
        if (all.length >= total(e)) break;
      }
      return all;
    }
    async function whole(q) {
      let all;
      try { all = await filesOf(q.id, q.e); } catch (e) { if (top === q) { oops(e); back(); } return; }
      q.list = all;
      if (top !== q) return;
      // One file needs no list around it.
      if (all.length === 1) open({ k: 'then', id: q.id, e: q.e, q: all[0], side: q.side, up: q.up }); else { paintTop(); pictures(); }
    }
    // Undo is offered once the files are really in place, which is when their own entry is there, and only while the sentence about
    // them is still to be read. Two presses may share an entry, so Undo names the files of its own press.
    let fresh = null;
    function offerUndo() {
      const p = fresh;
      if (!p || p.busy) return;
      if (toast.hidden || toast.dataset.of !== p.t) { fresh = null; return; }
      p.busy = true;
      cmd('folder_diary', { id: p.id }).then(r => {
        p.busy = false;
        const own = (r.entries || []).find(x => x.undoes === p.n && x.device === 'here' && x.back);
        if (!own || fresh !== p || toast.hidden || toast.dataset.of !== p.t) return;
        fresh = null;
        say(p.t, () => filesOf(p.id, own).then(l => putBack(p.id, own, standing(p.only, l.map(x => x.path)))).then(z => { say(wentBack(z, folderOf(p.id), true)); return load(); }, oops));
      }, () => { p.busy = false; });
    }
    const folderOf = id => data.folders.find(f => f.id === id);
    const putBack = (id, e, only) => cmd('folder_put_back', Object.assign({ id, n: e.n }, only ? { only } : {}));

    const ACT = {
      close: shut, back,
      undo() { const u = undo; toast.hidden = true; undo = null; if (u) u(); },
      open(id) { const f = data.folders.find(x => x.id === id); if (f && f.landed) { seenOne(f); arrived(); redraw(); } open({ k: 'folder', id }); },
      dev(id) { top.dev = top.dev === id ? '' : id; paintTop(); },
      share(id) { const f = folder(), who = nameOf(id, o.look().devices); cmd('folder_share', { id: f.id, with: id }).then(() => { say(data.map ? `The whole folder goes to ${who}` : `The whole folder is offered to ${who}. Say yes on it.`, () => cmd('folder_unshare', { id: f.id, with: id }).then(load, oops)); return load(); }, oops); },
      unshare(id) { const f = folder(), who = nameOf(id, o.look().devices) || 'that device'; top.dev = ''; cmd('folder_unshare', { id: f.id, with: id }).then(() => { say(`The files on ${who} stay there. Your other devices may still share it.`, () => cmd('folder_share', { id: f.id, with: id }).then(load, oops)); return load(); }, oops); },
      pause() { const f = folder(); cmd('folder_pause', { id: f.id, on: !f.paused }).then(load, oops); },
      show() { cmd('folder_show', { id: top.id }).catch(oops); },
      nameit() { top.name = top.name == null ? folder().name : null; paintTop(); },
      rename() { const v = (box.querySelector('[name=name]') || {}).value, id = top.id; if (!v || !v.trim()) return; cmd('folder_rename', { id, name: v.trim() }).then(() => { if (top && top.id === id) top.name = null; return load(); }, oops); },
      leave() { top.leave = !top.leave; paintTop(); },
      leaveone(i) { const f = folder(), r = data.ready[+i], have = f.leave_out || [], on = r.what.every(w => have.includes(w)); cmd('folder_leave_out', { id: f.id, what: on ? have.filter(w => !r.what.includes(w)) : have.concat(r.what.filter(w => !have.includes(w))) }).then(load, oops); },
      forget() { if (!top.sure) { top.sure = true; paintTop(); return; } cmd('folder_forget', { id: top.id }).then(() => { shut(); say('Stopped. All files stay where they are.'); return load(); }, oops); },
      repair(path) { cmd('folder_repair', { id: top.id, path }).then(() => { say('Getting the good one back'); return load(); }, oops); },
      look(i) { const v = at(i); if (!v) return; open({ k: 'look', id: top.id, from: v.id, at: +i, keep: {}, list: null }); fetchGone(); },
      one(p) { if (top.keep[p]) delete top.keep[p]; else top.keep[p] = 1; paintTop(); },
      group(i) { const g = groups(top.list, folder().name)[+i], all = g.files.every(q => top.keep[q.path]); for (const q of g.files) if (all) delete top.keep[q.path]; else top.keep[q.path] = 1; paintTop(); },
      wide(k) { top.wide = k; paintTop(); },
      keepall() { answer({ delete: false }, 'They come back'); },
      delall() { const v = top.k === 'look' ? (folder().vanished || []).find(x => x.id === top.from) : at(0); answer({ delete: true }, v && v.damaged ? 'They stay as they are now' : 'Deleted. They can still be found in Earlier.'); },
      keepsome() { const keep = Object.keys(top.keep), n = top.list.length - keep.length; const v = (folder().vanished || []).find(x => x.id === top.from); answer({ keep }, v && v.damaged ? `${files(keep.length)} ${keep.length === 1 ? 'comes' : 'come'} back. The other ${num(n)} stay as they are now.` : `Kept ${num(keep.length)}. The other ${num(n)} can still be found in Earlier.`); },
      moved() { const f = folder(); place().then(path => path && cmd('folder_moved', { id: f.id, path }).then(() => { say(`Found. ${f.name} goes on from there.`); return load(); }, oops)); },
      only() { top.only = top.let ? true : !top.only; top.let = false; paintTop(); },
      // Taking part again sends what is only here to all devices, so that is said first. Nothing is deleted either way.
      receive(go) {
        const q = top, f = folder(), on = !f.receives;
        if (q.busy) return;
        if (!on && f.extra && go !== 'go') { q.let = true; paintTop(); return; }
        q.busy = true;
        cmd('folder_receive', { id: f.id, on }).then(() => { q.busy = q.let = false; say(on ? `This ${o.here} only receives now` : 'It takes part like the others again'); return load(); }, e => { q.busy = false; oops(e); });
      },
      careful() { cmd('folder_set', { id: top.id, device: 'here', want: 'receive' }).then(() => { say(`This ${o.here} only receives, as before`); return load(); }, oops); },
      shift() { ACT.move(top.id); },
      how(k) { top.receive = !!k; paintTop(); },
      less() { top.less = true; paintTop(); },
      lessone(i) { top.out = top.out || {}; top.out[i] = !top.out[i]; paintTop(); },
      two(i) { open({ k: 'two', id: top.id, i: i ? +i : 0, blink: false }); },
      flip() { top.i = 1 - top.i; top.blink = false; paintTop(); },
      hear(i) { listen(top, +i); },
      side(i) { top.i = top.pick = +i; top.blink = false; paintTop(); },
      // About twice a second, both in the very same place; the name below goes with it. What is kept is chosen standing still.
      blink() {
        const q = top;
        q.blink = !q.blink;
        paintTop();
        if (!q.blink) return;
        const t = setInterval(() => {
          if (top !== q || !q.blink) { clearInterval(t); return; }
          q.i = 1 - q.i;
          box.querySelectorAll('.fo-pic img').forEach((e, i) => e.classList.toggle('on', i === q.i));
          box.querySelectorAll('.fo-now>span>span').forEach((e, i) => { e.hidden = i !== q.i; });
        }, 520);
      },
      keep(which) {
        const f = folder(), d = (f.doubles || []).find(q => q.other === top.other) || (f.doubles || [])[0], q = top;
        if (!d || q.busy) return;
        q.busy = true;
        cmd('folder_keep', { id: f.id, other: d.other, shown: d.shown, which }).then(r => load().then(() => {
          const n = (data.folders.find(x => x.id === f.id) || {}).doubles || [];
          if (top === q) { if (n.length) open({ k: 'two', id: f.id, i: 0 }); else shut(); }
          say(which === 'both' ? 'Kept both' : 'Kept that one', r && r.undo != null ? () => cmd('folder_undo', { undo: r.undo }).then(load, oops) : null);
        }), e => { q.busy = false; oops(e); load(); });
      },
      earlier() { if (noDiary) { kept(); return; } open({ k: 'diary', id: top.id, list: null }); diary(); },
      elder() { diary(true); },
      kept() { kept(top); },
      did(n) { const e = top.list.find(x => x.n === +n); if (!e) return; const q = { k: 'did', id: top.id, e, list: null, pick: {}, side: 1, up: top }; open(q); whole(q); },
      this(p) { const q = top.list.find(x => x.path === p); if (q) open({ k: 'then', id: top.id, e: top.e, q, side: top.side, up: top }); },
      when(i) { top.side = +i; paintTop(); pictures(); },
      kind(k) { if (top.pick[k]) delete top.pick[k]; else top.pick[k] = 1; paintTop(); },
      putback() {
        const q = top, f = folder(), e = q.e, kinds = q.k === 'did' ? Object.keys(q.pick) : [], only = q.k === 'then' ? [q.q.path] : kinds.length ? q.list.filter(x => x.back && q.pick[x.what]).map(x => x.path) : null;
        if (q.busy) return;
        q.busy = true;
        paintTop();
        const names = pressed(q.k === 'then' ? [q.q] : q.list.filter(x => x.back && (!kinds.length || q.pick[x.what])));
        putBack(q.id, e, only).then(async r => {
          let list = q.up;
          while (list.k !== 'diary') list = list.up;
          if (top === q) open(list);
          const t = wentBack(r, f, !!e.undoes);
          // Very rarely the engine finds nothing although the old version is kept: so the way there is beside it.
          if (r.back || r.since) say(t); else say(t + ' It may be among the older versions.', () => { open({ k: 'earlier', id: q.id, list: null, back: {}, up: list }); history(); }, 'Show them');
          if (r.back) fresh = { id: q.id, n: e.n, only: names, t };
          await diary(false, list);
          offerUndo();
          return load();
        }, x => { q.busy = false; if (top === q) paintTop(); oops(x); load(); });
      },
      older() { history(true); },
      bring(n) { cmd('folder_bring_back', { id: top.id, n: +n }).then(() => { if (top && top.back) { top.back[n] = 1; paintTop(); } return load(); }, oops); },
      add() {
        place().then(path => {
          if (!path) return;
          const list = own(o.look()), q = { k: 'add', path, name: base(path), mode: 'same', on: list.length === 1 ? { [list[0].id]: 1 } : {}, found: null };
          open(q);
          return cmd('folder_look_at', { path }).then(r => { q.found = r; }, e => { q.error = words(e); }).then(() => { if (top === q) paintTop(); });
        });
      },
      fit(i) { top.all = top.all || {}; top.all[i] = !top.all[i]; paintTop(); },
      with(id) { if (top.on[id]) delete top.on[id]; else top.on[id] = 1; paintTop(); },
      mode(m) { top.mode = m; paintTop(); },
      addgo() { const q = top; q.busy = true; paintTop(); cmd('folder_add', { path: q.path, name: q.name, mode: q.mode, with: Object.keys(q.on) }).then(r => {
        // What only makes work is left out before the other device has said yes, so none of it ever travels.
        const out = (q.found.fits || []).filter(i => data.ready[i] && !(q.all || {})[i]).flatMap(i => data.ready[i].what);
        return out.length && r && r.id ? cmd('folder_leave_out', { id: r.id, what: out }).catch(oops) : null;
      }).then(() => { if (top === q) shut(); say(`${q.name} is on its way${data.map ? '' : '. Say yes on the other device.'}`); return load(); }, e => { q.busy = false; q.error = words(e); if (top === q) paintTop(); }); },
      map() { if (data.map) open({ k: 'map' }); },
      move(id) {
        place().then(path => path && cmd('folder_move', { id, path }).then(r => { say(r && r.old ? `Moved. The old folder is still in ${r.old}` : 'Moved'); return load(); })).catch(oops);
      },
      offer(id) {
        const of = data.offers.find(x => x.id === id), q = { k: 'offer', id };
        if (of && of.path && !/^(no_room|not_allowed|gives)$/.test(of.why)) q.to = of.path;            // the place it would have taken, looked into at once
        open(q);
        if (q.to) cmd('folder_compare', { id, path: q.to }).then(a => { q.about = a; }, e => { q.error = words(e); q.to = ''; }).then(() => { if (top === q) paintTop(); });
      },
      offerno() { const of = data.offers.find(x => x.id === top.id); shut(); if (of) off(of.id, of.name); },
      offerto() {
        const q = top, of = data.offers.find(x => x.id === q.id);
        place().then(async path => {
          if (!path || top !== q) return;
          Object.assign(q, { error: '', about: null });
          try { q.to = goesTo(path, of.name, (await cmd('folder_look_at', { path })).files); } catch (e) { q.to = ''; q.error = words(e); }
          if (top === q) paintTop();
          if (!q.to) return;
          const to = q.to;
          try { const a = await cmd('folder_compare', { id: q.id, path: to }); if (q.to === to) q.about = a; } catch (e) { q.error = words(e); q.to = ''; }
          if (top === q) paintTop();
        });
      },
      take() { const q = top, n = (data.offers.find(x => x.id === q.id) || {}).name; q.busy = true; paintTop(); cmd('folder_accept', { id: q.id, path: q.to, receive: !!q.receive, leave_out: Object.keys(q.out || {}).filter(i => q.out[i] && data.ready[i]).flatMap(i => data.ready[i].what) }).then(() => { if (top === q) shut(); say(`${n} is on its way`); return load(); }, e => { q.busy = false; q.error = words(e); if (top === q) paintTop(); }); }
    };
    document.addEventListener('click', e => { const b = e.target.closest && e.target.closest('[data-fo]'); if (!b || b.disabled) return; e.preventDefault(); if (ACT[b.dataset.fo]) ACT[b.dataset.fo](b.dataset.a); });
    box.addEventListener('submit', e => { e.preventDefault(); ACT.rename(); });

    return {
      data, load, say,
      known: () => data.known,
      // What waits for his tap: questions in his folders, and folders that ask before they come.
      count: () => data.folders.reduce((n, f) => n + say_(f), data.offers.length),
      html: lanes => { if (!shown_) { shown_ = true; setTimeout(() => { piles(); pictures(); }, 0); } return rows(seen(), lanes); },
      // Android's back: true when something here closed.
      back() { if (!top) return false; back(); return true; }
    };
  };
})(typeof window === 'undefined' ? globalThis : window);
