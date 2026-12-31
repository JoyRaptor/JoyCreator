/* The pen's page (PEN.md): the pen itself, and from each of its buttons a line to what it does. While the page is open the engine
   listens, so that pressing a button on the pen chooses it here. Only what this pen was seen to have is shown. */
(function (root) {
  'use strict';
  const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
  const KEYS = [['ctrl+z', 'Undo'], ['space', 'Hold Space'], ['ctrl', 'Hold Ctrl'], ['alt', 'Hold Alt'], ['shift', 'Hold Shift']];
  const BUTTONS = [['right', 'Right click'], ['middle', 'Middle click'], ['erase', 'Erase'], ...KEYS.map(([k, w]) => ['keys:' + k, w]), ['none', 'Nothing']];
  const ENDS = [['draw', 'Draw'], ['erase', 'Erase']];
  const NAMED = { ctrl: 'Ctrl', alt: 'Alt', shift: 'Shift', win: 'Win', space: 'Space' };
  // From the far end to the tip, the way they sit on a pen.
  const ORDER = ['eraser', 'fourth', 'third', 'second', 'side', 'tip'];
  const SPOKEN = { eraser: 'The far end', fourth: 'The fourth button', third: 'The third button', second: 'The second button', side: 'The button', tip: 'The tip' };

  // Android gives a machine's word for it.
  const named = n => /sec_e-?pen|s[ _-]?pen/i.test(n) ? 'S Pen' : /^[\w-]*[_:][\w:-]*$/.test(n || '') || !n ? 'Pen' : String(n);
  const parts = p => ORDER.filter(k => k === 'tip' || (k === 'eraser' ? p.seen && p.seen.eraser : ((p.seen && p.seen.buttons) || []).includes(k)));
  const keysSaid = k => (KEYS.find(x => x[0] === k) || [])[1] || k.split('+').map(x => NAMED[x] || (x.length === 1 ? x.toUpperCase() : x[0].toUpperCase() + x.slice(1))).join(' + ');
  // What a part does now, in words. Swapped: the tip clicks right, and its button gives the left one.
  function does(p, k) {
    if (p.swap && k === 'tip') return 'Right click';
    if (p.swap && k === 'side') return 'Left click';
    const v = p[k] || 'none';
    return v.startsWith('keys:') ? keysSaid(v.slice(5)) : ((k === 'tip' || k === 'eraser' ? ENDS : BUTTONS).find(x => x[0] === v) || [, 'Nothing'])[1];
  }
  // What can be chosen for it: [what is sent, words, is it so now].
  function choices(p, k) {
    if (k === 'tip') {
      const L = ENDS.map(([v, w]) => [{ tip: v, swap: false }, w, !p.swap && p.tip === v]);
      return parts(p).includes('side') ? [...L, [{ tip: 'draw', swap: true }, 'Right click, and the button clicks left', !!p.swap]] : L;
    }
    if (k === 'eraser') return ENDS.map(([v, w]) => [{ eraser: v }, w, p.eraser === v]);
    const own = String(p[k] || '').startsWith('keys:') && !BUTTONS.some(b => b[0] === p[k]) ? [[p[k], keysSaid(p[k].slice(5))]] : [], back = k === 'side' ? { swap: false } : {};
    return [...BUTTONS.slice(0, -1), ...own, BUTTONS[BUTTONS.length - 1]].map(([v, w]) => [{ [k]: v, ...back }, w, !(p.swap && k === 'side') && (p[k] || 'none') === v]);
  }
  // Keys typed by him: modifiers that are on, and one more key.
  const own = (mods, key) => { const k = String(key || '').trim().toLowerCase(); return [...['ctrl', 'alt', 'shift', 'win'].filter(m => mods.includes(m)), ...(k ? [k === ' ' ? 'space' : k] : [])].join('+'); };

  // Where each part is on the drawing, 110 wide and H tall, the tip down. On a phone on its side the pen is a short one.
  function places(L, H) {
    const mids = L.filter(k => k !== 'eraser' && k !== 'tip'), out = { eraser: 22, tip: H - 26 }, step = H < 400 ? 40 : 66;
    mids.forEach((k, i) => { out[k] = H - (H < 400 ? 96 : 130) - (mids.length - 1 - i) * step; });
    return out;
  }
  function drawing(p, lit, H) {
    const small = H < 400, half = small ? 16 : 25, hit = small ? 20 : 32, cone = H - (small ? 72 : 100), L = parts(p), at = places(L, H), on = k => lit === k, end = L.includes('eraser');
    const button = k => `<g class="pb${on(k) ? ' on' : ''}" data-act="penpart" data-id="${k}"><rect x="20" y="${at[k] - hit}" width="76" height="${hit * 2}" fill="transparent"/><rect class="b" x="58" y="${at[k] - half}" width="13" height="${half * 2}" rx="6.500"/></g>`;
    return `<svg class="pen" viewBox="0 0 110 ${H}" width="110" height="${H}" aria-hidden="true"><defs><linearGradient id="pnb" x1="0" x2="1"><stop offset="0" stop-color="#171327"/><stop offset=".3" stop-color="#4b4270"/><stop offset=".62" stop-color="#2a2345"/><stop offset="1" stop-color="#0d0a19"/></linearGradient><linearGradient id="pnl" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ff4f9a"/><stop offset="1" stop-color="#8a4dff"/></linearGradient><linearGradient id="pnt" x1="0" x2="1"><stop offset="0" stop-color="#2a2345"/><stop offset=".35" stop-color="#8d83b8"/><stop offset="1" stop-color="#1a1530"/></linearGradient></defs>`
      + (end ? `<g class="pb${on('eraser') ? ' on' : ''}" data-act="penpart" data-id="eraser"><rect x="20" y="0" width="76" height="50" fill="transparent"/><path class="b" d="M42 40V22a16 16 0 0 1 32 0v18z"/></g>` : '')
      + `<path d="M38 ${end ? 44 : 22}${end ? 'h40' : 'a20 20 0 0 1 40 0'}V${cone}L66 ${H - 46}H50L38 ${cone}z" fill="url(#pnb)"/><path d="M45 ${end ? 48 : 26}V${cone - 2}" stroke="#ffffff26" stroke-width="2" stroke-linecap="round"/><path d="M38 ${cone}h40" stroke="#0008" stroke-width="1.500"/>`
      + `<g class="pb${on('tip') ? ' on' : ''}" data-act="penpart" data-id="tip"><rect x="20" y="${H - 50}" width="76" height="50" fill="transparent"/><path class="b t" d="M50 ${H - 46}h16l-6 30a2.200 2.200 0 0 1-4 0z"/></g>`
      + L.filter(k => k !== 'eraser' && k !== 'tip').map(button).join('') + '</svg>';
  }
  const from = { eraser: 76, tip: 64 };
  const line = (y, k) => `<i class="pl" style="top:${y}px;left:${from[k] || 74}px"></i>`;

  // s: {pens, at, open, keys: null | {mods, key}, wrong}. low: the phone is on its side.
  function html(s, low) {
    const pens = s.pens || [], p = pens.find(x => x.id === s.at) || pens[0];
    if (!p) return '<p class="lead">Bring the pen near the screen.</p>';
    const H = low ? 262 : 430, L = parts(p), at = places(L, H), open = L.includes(s.open) ? s.open : '';
    const which = pens.length < 2 ? '' : `<div class="pn">${pens.map(x => `<button type="button" data-act="penuse" data-id="${esc(x.id)}" aria-pressed="${x === p}">${esc(named(x.name))}</button>`).join('')}</div>`;
    let side;
    if (!open) {
      side = L.map(k => line(at[k], k) + `<button type="button" class="pd" style="top:${at[k] - 24}px" data-act="penpart" data-id="${k}" aria-label="${SPOKEN[k]}: ${esc(does(p, k))}">${esc(does(p, k))}</button>`).join('');
    } else if (s.keys) {
      side = line(at[open], open) + `<div class="pc"><div class="pm">${['ctrl', 'alt', 'shift', 'win'].map(m => `<button type="button" data-act="penmod" data-id="${m}" aria-pressed="${s.keys.mods.includes(m)}">${NAMED[m]}</button>`).join('')}</div>`
        + `<input id="penkey" maxlength="9" autocapitalize="none" autocomplete="off" autocorrect="off" spellcheck="false" placeholder="and a key" aria-label="and a key" value="${esc(s.keys.key)}"><button type="button" class="hb main wide" data-act="penkeys">Use these</button></div>`;
    } else {
      side = line(at[open], open) + `<div class="pc ${open}" role="radiogroup" aria-label="${SPOKEN[open]}">${choices(p, open).map((c, i) => `<button type="button" role="radio" aria-checked="${c[2]}" data-act="penset" data-id="${i}">${esc(c[1])}</button>`).join('')}`
        + (open === 'tip' || open === 'eraser' ? '' : '<button type="button" class="more" data-act="penown">Other keys…</button>') + '</div>';
    }
    const some = L.some(k => k !== 'tip' && k !== 'eraser');
    return which + `<div class="penp${low ? ' low' : ''}">${drawing(p, open, H)}${side}</div>`
      + (s.wrong ? `<p class="note">${esc(s.wrong)}</p>` : `<p class="dim ph"${open ? ' style="visibility:hidden"' : ''}>${some ? 'Press a button on the pen to pick it here.' : 'Hold the pen just above the screen and press its button.'}</p>`)
      + '<button type="button" class="pg" data-act="penglass">Lines break or jump? Test the glass</button>';
  }

  root.PortalPen = { html, parts, does, choices, named, own, keysSaid };
  if (typeof module === 'object' && module.exports) module.exports = root.PortalPen;
})(typeof window === 'undefined' ? globalThis : window);
