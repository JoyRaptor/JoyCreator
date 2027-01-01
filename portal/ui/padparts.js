// The pieces a pad is made of: a ring, half circles, a ball, bars, hold keys, scrub keys and the rest. How each is drawn with the kit
// of the theme (kit.js, screens2.js), where things with one middle stand inside one another, which finger touches which, and what the
// jobs of a scrub key are in each program. No engine and no page in it; its sums are tested in portal/ui-test. padroom.js uses it.
(function (root) {
'use strict';
const clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v)), mix = (a, b, t) => a + (b - a) * t, TAU = Math.PI * 2, FAINT_ = 'rgba(196,192,220,.86)';

// ---------- signs the kit has not. One that it has stays the kit's.
const NEW = {};
(IC => {
IC.step='<rect class="s" x="3" y="5" width="11.500" height="14" rx="2"/><path d="M17.200 7.800v8.400l4.600-4.200z"/>';
IC.ab='<path class="s" d="M4 10.500V9a3 3 0 0 1 3-3h11M15.300 3.300 18 6l-2.700 2.700M20 13.500V15a3 3 0 0 1-3 3H6M8.700 20.700 6 18l2.700-2.700"/><circle cx="12" cy="12" r="1.900"/>';
IC.again='<path class="s" d="M4 10.500V9a3 3 0 0 1 3-3h11M15.300 3.300 18 6l-2.700 2.700M20 13.500V15a3 3 0 0 1-3 3H6M8.700 20.700 6 18l2.700-2.700"/>';
IC.pipette='<path d="M20.600 3.400a2.900 2.900 0 0 0-4.100 0l-2.300 2.300-.9-.9a1.200 1.200 0 0 0-1.700 1.700l5.900 5.900a1.200 1.200 0 0 0 1.700-1.700l-.9-.9 2.300-2.300a2.900 2.900 0 0 0 0-4.100z"/><path class="s" d="m12.300 8.700-7.400 7.400c-.6.600-.9 1.400-.9 2.200v1.700h1.700c.8 0 1.600-.3 2.200-.9l7.400-7.400"/>';
IC.handles='<path class="s" d="M6.500 6.500h11v11h-11z"/><rect x="3.600" y="3.600" width="5.400" height="5.400" rx="1.200"/><rect x="15" y="3.600" width="5.400" height="5.400" rx="1.200"/><rect x="3.600" y="15" width="5.400" height="5.400" rx="1.200"/><rect x="15" y="15" width="5.400" height="5.400" rx="1.200"/>';
IC.trimin='<path class="s" d="M8.500 4.500H5v15h3.500M20 12h-8.500M15 8.300 11.300 12l3.700 3.700"/>';IC.trimout='<path class="s" d="M15.500 4.500H19v15h-3.500M4 12h8.500M9 8.300l3.700 3.700L9 15.700"/>';
IC.layerplus='<path d="M10 6.500 18 11l-8 4.500L2 11z"/><path class="s" d="m2.500 15.300 7.500 4.200 7.500-4.200M19 2.500v6M16 5.500h6"/>';
IC.key='<path d="M12 3.600 20.400 12 12 20.400 3.600 12z"/>';
Object.assign(IC,{
 mask:'<path d="M3.500 6A1.500 1.500 0 0 1 5 4.500h14A1.500 1.500 0 0 1 20.500 6v12a1.500 1.500 0 0 1-1.500 1.500H5A1.500 1.500 0 0 1 3.500 18zM12 7.500a4.500 4.500 0 1 0 0 9 4.500 4.500 0 0 0 0-9z" fill-rule="evenodd"/>',
 lock2:'<rect x="4.500" y="10.500" width="15" height="10" rx="2"/><path class="s" d="M8 10.500V8a4 4 0 0 1 8 0v2.500"/>',
 flip:'<path d="M10 5v14H3z"/><path class="s" d="M14 5v14h7z"/>',
 poly:'<path class="s" d="M5 18 7.500 6l9 2.500L19.500 16z"/><circle cx="5" cy="18" r="1.800"/><circle cx="7.500" cy="6" r="1.800"/><circle cx="16.500" cy="8.500" r="1.800"/><circle cx="19.500" cy="16" r="1.800"/>',
 round:'<ellipse class="s" stroke-dasharray="3.200 2.800" cx="12" cy="12" rx="8.200" ry="7"/>',
 bucket:'<path d="M10.500 3.500 4 10a1.600 1.600 0 0 0 0 2.300l5.700 5.700a1.600 1.600 0 0 0 2.300 0l6.500-6.500z"/><path d="M19.500 14.500s-2 2.700-2 4.100a2 2 0 0 0 4 0c0-1.400-2-4.100-2-4.100z"/>',
 heal:'<path d="M7.200 3.900 20.100 16.800a2.300 2.300 0 0 1-3.300 3.300L3.900 7.200a2.300 2.300 0 0 1 3.300-3.300z"/><path d="M16.800 3.900 3.900 16.800a2.300 2.300 0 0 0 3.300 3.300L20.100 7.200a2.300 2.300 0 0 0-3.300-3.300z" opacity=".55"/>',
 dodge:'<circle cx="10" cy="9" r="5.500"/><path class="s" d="M13.800 13 19.500 20"/>',burn:'<path d="M12 3c.5 3.500 5.500 5.500 5.500 10.500a5.500 5.500 0 0 1-11 0c0-2 1-3.500 2.200-4.500.3 1.500 1 2.200 1.800 2.500C10 8.500 10.500 5.500 12 3z"/>',
 left:'<path class="s" d="M4 6h16M4 10.500h10M4 15h16M4 19.500h10"/>',center:'<path class="s" d="M4 6h16M7 10.500h10M4 15h16M7 19.500h10"/>',right:'<path class="s" d="M4 6h16M10 10.500h10M4 15h16M10 19.500h10"/>',
 bold:'<path d="M6.500 4h6.300a4.300 4.300 0 0 1 3 7.300A4.600 4.600 0 0 1 13.500 20h-7zM10 7v3.300h2.300a1.600 1.600 0 0 0 0-3.300zM10 13.200V17h2.900a1.900 1.900 0 0 0 0-3.800z" fill-rule="evenodd"/>',italic:'<path class="s" stroke-width="2.200" d="M10 4.500h7M7 19.500h7M14.300 4.500 9.700 19.500"/>',under:'<path class="s" stroke-width="2.200" d="M7 4v7a5 5 0 0 0 10 0V4"/><path class="s" d="M5.500 20h13"/>',caps:'<path d="M2.500 18 7 6h2.200l4.500 12h-2.600l-.9-2.600H6l-.9 2.600zM6.700 13.200h2.800L8.100 9z" fill-rule="evenodd"/><path d="M14 18l3-8h1.800l3 8h-2l-.6-1.700h-2.700l-.6 1.700z"/>',
 kern:'<path class="s" d="M4 5v14M20 5v14M7.500 12h9M10 9.300 7.300 12l2.700 2.700M14 9.300l2.700 2.700-2.700 2.700"/>',lead:'<path class="s" d="M4 4.500h16M4 19.500h16M12 8v8M9.300 10.500 12 7.800l2.700 2.700M9.300 13.500l2.700 2.700 2.700-2.700"/>',lineup:'<path class="s" d="M4 19.500h16M12 15.500V5M8.700 8.300 12 5l3.300 3.300"/>',
 one:'<path class="s" d="M4 5h16v14H4z"/><path d="M7.500 9h2v6h-2zM14.500 9h2v6h-2zM11.200 10h1.600v1.600h-1.600zM11.200 12.600h1.600v1.600h-1.600z"/>',fit:'<path class="s" d="M4 5h16v14H4z"/><rect x="7" y="8" width="10" height="8" rx="1"/>',
 rulers:'<path d="M3.500 4h17v5h-11v11h-6z" opacity=".5"/><path class="s" d="M3.500 4h17v5h-11v11h-6zM12 4v2.500M16 4v2.500M3.500 12.500H6M3.500 16.500H6"/>',guides:'<path class="s" d="M8 3v18M16.500 3v18M3 9h18"/>',grid:'<path class="s" d="M4 4h16v16H4zM9.300 4v16M14.700 4v16M4 9.300h16M4 14.700h16"/>',
 save:'<path d="M4 5.500A1.500 1.500 0 0 1 5.500 4H16l4 4v10.500a1.500 1.500 0 0 1-1.500 1.500h-13A1.500 1.500 0 0 1 4 18.500zM8 4v4.500h7V4zM7.500 13v7h9v-7z" fill-rule="evenodd"/>',docs:'<path class="s" d="M4 8.500h11v11H4zM8.500 8V4.500h11v11H16"/>',snap:'<path d="M5 4h4.500v8a2.500 2.500 0 0 0 5 0V4H19v8a7 7 0 0 1-14 0z"/>',
 check:'<path class="s" d="m4.500 12.800 4.800 4.800L19.800 6.800"/>',
 marquee:'<path class="s" stroke-dasharray="3.200 2.800" d="M4.500 5.500h15v13h-15z"/>',
 lasso:'<path class="s" d="M12 4.500c4.700 0 8.200 2.300 8.200 5.200s-3.500 5.200-8.200 5.200c-1.300 0-2.500-.2-3.600-.5M5.800 13.100c-1.300-.9-2-2.100-2-3.400 0-2.900 3.500-5.200 8.200-5.200"/><circle class="s" cx="7" cy="14.500" r="1.900"/><path class="s" d="M6.600 16.400c.2 1.400-.3 2.600-1.600 3.300"/>',
 wand:'<path class="s" d="M4.500 19.500 13.800 10.200"/><path d="m16.800 2.800 1.100 3.300 3.300 1.100-3.300 1.100-1.100 3.300-1.100-3.300-3.300-1.100 3.300-1.100zM8.500 4.200l.7 1.900 1.900.7-1.900.7-.7 1.900-.7-1.900-1.900-.7 1.900-.7zM18.800 14l.7 1.900 1.900.7-1.900.7-.7 1.900-.7-1.900-1.900-.7 1.900-.7z"/>',
 all:'<path class="s" stroke-dasharray="3.200 2.800" d="M4.500 5.500h15v13h-15z"/><rect x="7.500" y="8.500" width="9" height="7" rx="1"/>',
 inverse:'<path d="M3.500 5.500a1.500 1.500 0 0 1 1.500-1.500h14a1.500 1.500 0 0 1 1.500 1.500v13a1.500 1.500 0 0 1-1.500 1.500H5a1.500 1.500 0 0 1-1.500-1.500zM12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z" fill-rule="evenodd"/>',
 lift:'<path class="s" stroke-dasharray="3 2.600" d="M4 10.500h10v9H4z"/><path d="M10 4h9a1.500 1.500 0 0 1 1.500 1.500v7A1.500 1.500 0 0 1 19 14h-2.500v-4.500A1.500 1.500 0 0 0 15 8H8.500V5.500A1.500 1.500 0 0 1 10 4z"/>',
 stamp:'<path d="M12 3a3.600 3.600 0 0 0-2.600 6.100c.8.900 1 2.200.7 3.900H6a2 2 0 0 0-2 2v2.500h16V15a2 2 0 0 0-2-2h-4.100c-.3-1.700-.1-3 .7-3.900A3.600 3.600 0 0 0 12 3z"/><path class="s" d="M5 20.500h14"/>',
 colors:'<rect x="4" y="4" width="10" height="10" rx="2"/><path class="s" d="M16.500 9.500H18a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2h-6.500a2 2 0 0 1-2-2v-1.500"/>',
 copies:'<rect x="4" y="4" width="11.500" height="11.500" rx="2"/><path class="s" d="M18.500 8.500V17a1.500 1.500 0 0 1-1.500 1.500H8.500"/>',
 clip2:'<path class="s" d="M4 18.500h16M9.500 13.500H20M6 7v6.500M3.800 11.300 6 13.500l2.200-2.200"/><path d="M9.500 5H20v4.500H9.500z"/>',
 merge:'<path class="s" d="M12 4v9M8.300 9.500 12 13.200l3.700-3.700"/><path d="M4 16.500h16V20H4z"/>',
 levels:'<path d="M3.500 17 8 9.500l3 3.500 3.500-8L20.500 17z"/><path class="s" d="M4 20.500h16"/>',
 curves:'<path class="s" d="M4 20C10.500 20 9 12 12 12s1.500-8 8-8"/><circle cx="12" cy="12" r="2"/><path class="s" stroke-width="1" d="M3.500 3.500v17h17"/>',
 hue:'<path class="s" d="M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17z"/><path d="M12 6.500a5.500 5.500 0 0 1 5.500 5.500H12zM12 17.500A5.500 5.500 0 0 1 6.500 12H12z"/>',
 balance:'<path class="s" d="M12 4v16M7.500 20h9M4.500 7.500h15"/><path d="M2.200 14 5.200 8l3 6a3 3 0 0 1-6 0zM15.800 14l3-6 3 6a3 3 0 0 1-6 0z"/>',
 bw:'<path class="s" d="M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17z"/><path d="M12 3.500a8.500 8.500 0 0 1 0 17z"/>',
 invert:'<path class="s" d="M4.500 4.500h15v15h-15z"/><path d="M19.500 4.500v15h-15z"/>',
 liquify:'<path class="s" d="M3.500 8c3-4 5.500 3.500 8.500 0s5.500 3.500 8.500 0M3.500 16c3-4 5.500 3.500 8.500 0s5.500 3.500 8.500 0"/>',
 panels:'<path class="s" d="M4 5h16v14H4z"/><path d="M4 5h4v14H4zM16.500 5H20v14h-3.500z"/>'});
IC.speaker='<path d="M4 9.200h3.400L12.500 5v14l-5.100-4.200H4z"/><path class="s" d="M15.800 9a4.200 4.200 0 0 1 0 6M18.300 6.500a7.800 7.800 0 0 1 0 11"/>';
IC.deselect='<path class="s" stroke-dasharray="3 3" d="M5 5h14v14H5z"/><path class="s" d="M9 9l6 6M15 9l-6 6"/>';
IC.stop='<rect x="6" y="6" width="12" height="12" rx="2"/>';
})(NEW);
NEW.camera = '<path class="s" d="M4.500 7.500h3l1.600-2.500h5.800l1.600 2.500h3A1.500 1.500 0 0 1 21 9v8.500a1.500 1.500 0 0 1-1.500 1.500h-15A1.500 1.500 0 0 1 3 17.500V9a1.500 1.500 0 0 1 1.500-1.500z"/><circle cx="12" cy="13" r="3.300"/>';
if (typeof IC !== "undefined") for (const k in NEW) if (!IC[k]) IC[k] = NEW[k];
if (typeof SH !== "undefined") SH.round = SH.round || ((x, y, w, h) => { const P = new Path2D(); P.arc(x + w / 2, y + h / 2, Math.min(w, h) / 2, 0, TAU); return P; });
// Shapes that say what a key is for, on the pads of players. They are not in the theme's list: a part asks for one by name.
// `prev` and `next` are two wings round the play key, hollow on its side; an eight-sided stop; a ticket for a shelf of films or songs; a
// speech bubble for what is said; `frame`, four corners, for the whole screen; `field` for finding something.
const OWN_SHAPES = { round: 1, prev: 1, next: 1, octo: 1, ticket: 1, bubble: 1, frame: 1, field: 1 };
const wing = (x, y, w, h, left) => {
  const d = Math.min(h * .23, w * .3), R = (h * h / 4 + d * d) / (2 * d), A = Math.asin(Math.min(1, h / 2 / R)), k = Math.min(h * .3, w * .34), L = [[0, 0, 5], ...Array.from({ length: 9 }, (_, i) => { const a = A - A * 2 * i / 8; return [d - R + Math.cos(a) * R, h / 2 - Math.sin(a) * R, 0]; }).slice(1, -1), [0, h, 5], [w - k, h, 7], [w, h / 2, 7], [w - k, 0, 7]];
  return poly(L.map(([u, v, r]) => [left ? x + w - u : x + u, y + v, r]));
};
if (typeof SH !== "undefined") Object.assign(SH, {
  prev: (x, y, w, h) => wing(x, y, w, h, 1), next: (x, y, w, h) => wing(x, y, w, h, 0),
  octo: (x, y, w, h) => { const k = Math.min(w, h) * .27; return poly([[x + k, y, 3], [x + w - k, y, 3], [x + w, y + k, 3], [x + w, y + h - k, 3], [x + w - k, y + h, 3], [x + k, y + h, 3], [x, y + h - k, 3], [x, y + k, 3]]); },
  ticket: (x, y, w, h) => { const P = new Path2D(), r = Math.min(10, h * .16), q = Math.min(7, h * .1), m = y + h / 2; P.moveTo(x + r, y); P.arcTo(x + w, y, x + w, m, r); P.lineTo(x + w, m - q); P.arc(x + w, m, q, -TAU / 4, TAU / 4, true); P.arcTo(x + w, y + h, x, y + h, r); P.arcTo(x, y + h, x, m, r); P.lineTo(x, m + q); P.arc(x, m, q, TAU / 4, -TAU / 4, true); P.arcTo(x, y, x + w, y, r); P.closePath(); return P; },
  bubble: (x, y, w, h) => { const P = new Path2D(), t = Math.min(8, h * .11), b = y + h - t, r = Math.min(18, (h - t) * .34, w * .34), u = x + r + 2; P.moveTo(x + r, y); P.arcTo(x + w, y, x + w, b, r); P.arcTo(x + w, b, x, b, r); P.lineTo(u + t * 1.5, b); P.lineTo(u, y + h); P.lineTo(u, b); P.arcTo(x, b, x, y, r); P.arcTo(x, y, x + w, y, r); P.closePath(); return P; },
  frame: (x, y, w, h) => SH.soft(x, y, w, h), field: (x, y, w, h) => SH.pill(x, y, w, h)
});

// ---------- where things stand
// Hollow things are touched on their band only, so whatever stands inside them keeps working.
const HOL = /^(loop|half)$/, CIRC = /^(ball|giz|stick|cross|dial|loop|half)$/, isC = o => !!o.look && o.look.shape === 'corner', isRound = o => CIRC.test(o.t) || !!o.look && o.look.shape === 'round';
// measures of a ring (r0 outside, r1 inside) and of a curved slider; `in` is the room left inside each
const loopG=(R,o)=>{const tk=made(o).tk;let r1=(o.look||{}).style==='dial'?R*.7:o.thin?R-11:R*.8;if(tk)r1=Math.max(R*.12,R-(R-r1)*tk);return{r0:R,r1,in:r1-Math.min(6,R/14)}};
const halfG=(R,o)=>{const e=Math.min(1,R/80),A=num(o.len)?clamp(o.len,.26,6.03):o.side==='o'?5:o.short?1.36:1.9,th=o.side==='o'?Math.max(9,R*.124):17*e,rr=R-(o.side==='o'?th*.56:9*e);return{A,th,rr,in:rr-th/2-6.5*e}};
// A half circle may have a length and a turn of its own, in radians. Anything else there counts as none.
const num=v=>typeof v==='number'&&Number.isFinite(v),KINDS=/^(globe|xyz|cube|gyro|stars|dots)$/;
// How he made a part: notches, thickness, taper, clicks (in degrees), the kind of its ball. Whatever makes no sense counts as none.
const made=o=>{const m={},in_=(v,a,b)=>num(v)?clamp(v,a,b):null,l=o.t==='loop';if(num(o.n)&&o.n>=0){const n=Math.min(Math.round(o.n),l?120:100);m.n=l?Math.max(4,n):n<2?0:n}m.tk=num(o.tk)&&o.tk>0?clamp(o.tk,.15,l?3.5:3):null;m.tp=in_(o.tp,-1,1);m.sn=num(o.sn)&&o.sn>0?clamp(o.sn,1,90):0;m.kind=o.t==='giz'?o.kind==='turn'?'xyz':'':o.t==='ball'?KINDS.test(o.kind)?o.kind:'globe':'';return m};
// What is turned under a finger: a ball, and a 3D handle that turns like one.
const turns=o=>!!made(o).kind,clicksOf=o=>/^(loop|ball|dial|giz)$/.test(o.t)&&made(o).kind!=='dots'?made(o).sn*Math.PI/180:0;
const midOf=o=>MID[o.side]+(num(o.turn)?o.turn:0);
const MID={l:Math.PI,r:0,t:-Math.PI/2,b:Math.PI/2,o:-Math.PI/2};
const halfM=(cx,cy,rr,A,o)=>(t,n)=>{const m=midOf(o),a=/[lto]/.test(o.side)?m-A/2+t*A:m+A/2-t*A;return[cx+Math.cos(a)*(rr+n),cy+Math.sin(a)*(rr+n)]};
const angOff=(a,b)=>{const d=a-b;return Math.abs(Math.atan2(Math.sin(d),Math.cos(d)))};
// Places for parts [{o, q}] on a pad at (X, Y) of w by h: `o` is the part, `q` where it lies, as fractions. Things with one middle
// stand inside one another by themselves: each gets the room the one around it leaves. Four corner buttons make room for themselves.
// Nothing is written on a part; each answer has `at` [x, y, w, h] and, for a corner, the circle it hugs.
function nest(L, X, Y, w, h) {
  const Z = L.map(({ o, q, i }) => { const a = q.w * w, b = q.h * h; return { o, i, w: a, h: b, cx: X + (q.x + q.w / 2) * w, cy: Y + (q.y + q.h / 2) * h, R: Math.min(a, b) / 2 }; });
  const big = Z.filter(z => isRound(z.o)).sort((a, b) => b.R - a.R), near = (z, q) => Math.hypot(z.cx - q.cx, z.cy - q.cy) < Math.max(6, q.R * .14);
  for (const z of Z) if (isC(z.o)) {
    const away = q => Math.hypot(z.cx - q.cx, z.cy - q.cy) / q.R;
    z.hold = big.filter(q => Math.abs(z.cx - q.cx) < q.w / 2 + 1 && Math.abs(z.cy - q.cy) < q.h / 2 + 1 || away(q) < 1.6).sort((a, b) => Math.abs(b.R - a.R) > 2 ? b.R - a.R : away(a) - away(b))[0];
    if (z.hold) z.hold.four = 1;
  }
  for (const q of big) if (q.four) { q.box = [Math.max(q.w, 2 * q.R * .9 + 36), Math.max(q.h, 2 * q.R * .9 + 36)]; for (const z of big) if (z !== q && near(z, q) && z.R > q.R - 1) z.sm = 1; q.sm = 1; }
  for (const z of big) if (z.sm) { z.R *= .9; z.w *= .9; z.h *= .9; }
  const H = Z.filter(z => HOL.test(z.o.t)).sort((a, b) => Math.abs(b.R - a.R) > 1.5 ? b.R - a.R : (a.o.t === 'half' ? 0 : 1) - (b.o.t === 'half' ? 0 : 1)), done = [];
  for (const z of H) if (z.o.t === 'half' && z.o.side !== 'o' && H.some(q => q !== z && q.o.t === 'half' && near(z, q) && Math.abs(q.R - z.R) < 2 && /[lr]/.test(q.o.side) !== /[lr]/.test(z.o.side) && q.o.side !== 'o')) z.short = 1;
  for (const z of H) {
    for (const q of done) {
      if (!near(z, q)) continue;
      const both = z.o.t === 'half' && q.o.t === 'half' && z.o.side !== q.o.side && z.o.side !== 'o' && q.o.side !== 'o' && Math.abs(z.R - q.R) < 2;
      z.cx = q.cx; z.cy = q.cy; z.on = q;
      if (both) { z.R = q.R; continue; }
      z.R = Math.min(z.R, q.in);
    }
    z.in = (z.o.t === 'loop' ? loopG(z.R, z.o) : halfG(z.R, { ...z.o, short: z.short })).in;
    done.push(z);
  }
  for (const z of Z) {
    if (isC(z.o) || HOL.test(z.o.t)) continue;
    let q = null;
    for (const k of done) if (near(z, k) && (!q || k.in < q.in) && z.R <= k.R * 1.6 + 1) q = k;
    if (!q) continue;
    z.cx = q.cx; z.cy = q.cy; z.on = q;
    if (isRound(z.o)) z.R = Math.min(z.R, q.in); else { const n = 2.7, k = Math.min(1, q.in / ((z.w / 2) ** n + (z.h / 2) ** n) ** (1 / n)); z.w *= k; z.h *= k; z.R *= k; }
  }
  for (const z of Z) if (z.on) z.on.full = 1;
  for (const z of Z) {
    z.nest = z.on ? 1 : z.sm && z.o.t === 'ball' ? 2 : 0;
    const rd = isRound(z.o) && (z.on || z.sm || HOL.test(z.o.t));
    z.at = rd ? [z.cx - z.R, z.cy - z.R, 2 * z.R, 2 * z.R] : [z.cx - z.w / 2, z.cy - z.h / 2, z.w, z.h];
    if (isC(z.o) && z.hold) {
      const k = z.hold, bw = k.box[0] / 2, bh = k.box[1] / 2, l = z.cx < k.cx, t = z.cy < k.cy, R = k.R + 4, e = Math.max(44, Math.min(80, R * .38));
      let H_ = [k.R, k.R];
      for (let j = 24; j > -30; j--) { const a = Math.min(k.R + j, bw + 4), b = Math.min(k.R + j, bh + 4), far = (p, q) => q - Math.sqrt(Math.max(0, R * R - p * p)); if (Math.max(far(e - a, b), far(e - b, a)) < e - 13) { H_ = [a, b]; break; } }
      // The other five shapes keep to the outer corner of the round thing's box; each says itself how large it is there.
      const kind = z.o.look.corner || 'hug', q = (l ? 0 : 1) + (t ? 0 : 2), O = { x: k.cx, y: k.cy, R, in: -999 };
      if (kind !== 'hug') H_ = [Math.min(k.R + 12, bw + 6), Math.min(k.R + 12, bh + 6)];
      const X_ = clamp(k.cx + (l ? -1 : 1) * H_[0], X, X + w), Y_ = clamp(k.cy + (t ? -1 : 1) * H_[1], Y, Y + h), s = kind === 'same' ? 46 : typeof corner === 'function' ? corner(kind, q, X_, Y_, O).s : e;
      z.corner = { q, X: X_, Y: Y_, O, kind };
      z.at = [l ? z.corner.X : z.corner.X - s, t ? z.corner.Y : z.corner.Y - s, s, s];
    }
  }
  return Z;
}
// Where every part stands by itself: the place and size that are written on it, and nothing moves it. `fit` says what nest() found out
// when that was written down (bake): "i" it stands in a round thing, "k" a ball between corner keys, "s" a short arc, "c1,62,62,44" a corner key, which way it is cut
// and the circle it is cut to. A corner key from before that turns to the round thing under it, as it always did.
function stand(L, X, Y, w, h) {
  const Z = L.map(({ o, q, i }) => { const a = q.w * w, b = q.h * h; return { o, i, w: a, h: b, cx: X + (q.x + q.w / 2) * w, cy: Y + (q.y + q.h / 2) * h, R: Math.min(a, b) / 2, fit: q.fit || '' }; });
  for (const z of Z) {
    const [k, a, b, R] = z.fit[0] === 'c' ? z.fit.slice(1).split(',').map(Number) : [];
    z.nest = z.fit === 'i' ? 1 : z.fit === 'k' ? 2 : 0; if (z.fit === 's') z.short = 1;
    z.at = z.nest && isRound(z.o) || HOL.test(z.o.t) ? [z.cx - z.R, z.cy - z.R, 2 * z.R, 2 * z.R] : [z.cx - z.w / 2, z.cy - z.h / 2, z.w, z.h];
    z.full = HOL.test(z.o.t) && Z.some(q => q !== z && !HOL.test(q.o.t) && !isC(q.o) && Math.hypot(q.cx - z.cx, q.cy - z.cy) < z.R * .3) ? 1 : 0;
    if (!isC(z.o)) continue;
    const kind = z.o.look.corner || 'hug';
    if (z.fit[0] === 'c' && [k, a, b, R].every(Number.isFinite)) {
      const s = 2 * z.R, l = !(k % 2), t = k < 2, O = { x: l ? a : -a, y: t ? b : -b, R, in: -999 };
      z.at = [z.cx - z.R, z.cy - z.R, s, s];
      z.corner = { q: k, X: l ? z.at[0] : z.at[0] + s, Y: t ? z.at[1] : z.at[1] + s, O, kind, k: s / sizeOf(kind, k, O) };
    } else {
      const q = Z.filter(q => q !== z && /^(giz|ball|dial|stick|ring|loop|half)$/.test(q.o.t) && Math.abs(z.cx - q.cx) < q.w / 2 && Math.abs(z.cy - q.cy) < q.h / 2).sort((a, b) => b.R - a.R)[0];
      if (!q) continue;
      const l = z.cx < q.cx, t = z.cy < q.cy, low = q.o.t === 'dial' || q.o.t === 'stick' || q.o.t === 'ring' || q.o.t === 'ball' && q.o.l ? 10 : 0, X_ = l ? z.at[0] : z.at[0] + z.w, Y_ = t ? z.at[1] : z.at[1] + z.h;
      z.corner = { q: (l ? 0 : 1) + (t ? 0 : 2), X: X_, Y: Y_, O: { x: q.cx - X_, y: q.cy - low - Y_, R: q.o.t === 'ball' ? ballR(q.w, q.h, q.o.l) + 4 : q.R - low + 1, in: clamp((q.R - 134) * .3, -9, 3) }, kind, k: 1 };
      // One that hugs may stand further in than its own box begins.
      const K = cutOf(kind, z.corner.q, z.corner.O), O = z.corner.O;
      z.at = [X_ + K.X - (l ? 0 : K.s), Y_ + K.Y - (t ? 0 : K.s), K.s, K.s];
      Object.assign(z.corner, { X: X_ + K.X, Y: Y_ + K.Y, O: { ...O, x: O.x - K.X, y: O.y - K.Y, in: -999 } });
    }
  }
  return Z;
}
// The circle a corner key beside a ball has always been cut to.
const ballR = (w, h, l) => l ? Math.min(w - 4, h - 22) * .48 : (Math.min(w, h) - 8) * .48;
// How large a corner key is that is cut to the circle O, seen from its own corner.
const cutOf = (kind, q, O) => kind !== 'same' && typeof corner === 'function' ? corner(kind, q, 0, 0, O) : { X: 0, Y: 0, s: kind === 'same' ? 46 : Math.max(44, Math.min(80, O.R * .38)) }, sizeOf = (kind, q, O) => cutOf(kind, q, O).s;
// The place and size of every part as nest() shows them, written down once: from then on each stands by itself. `boxes`: how large the
// pad is, upright and wide, so that nothing moves where he uses it.
function bake(d, boxes, styled = o => o) {
  const parts = d.parts.map(p => ({ ...p })), r4 = v => Math.round(v * 1e5) / 1e5;
  for (const [way, not] of [['tall', 'wide'], ['wide', 'tall']]) {
    const [W, H] = boxes[way], done = new Set(), key = way === 'wide' ? 'fitw' : 'fit';
    for (const t of d.tabs ? d.tabs.map((_, i) => i) : [null]) {
      const L = d.parts.map((o, i) => ({ o: styled(o), i, q: way === 'wide' ? o.wide : o })).filter(({ o, q }) => q && o.only !== not && (t == null || o.tab == null || o.tab === t));
      for (const z of nest(L, 0, 0, W, H)) {
        if (done.has(z.i)) continue;
        done.add(z.i);
        const w = Math.min(1, z.at[2] / W), h = Math.min(1, z.at[3] / H), to = { x: r4(clamp(z.at[0] / W, 0, 1 - w)), y: r4(clamp(z.at[1] / H, 0, 1 - h)), w: r4(w), h: r4(h) }, p = parts[z.i], c = z.corner;
        if (way === 'wide') p.wide = to; else Object.assign(p, to);
        const f = c ? 'c' + [c.q, Math.abs(c.O.x - c.X), Math.abs(c.O.y - c.Y), c.O.R].map(v => +v.toFixed(1)) : z.short ? 's' : z.nest ? z.nest > 1 ? 'k' : 'i' : '';
        if (f) p[key] = f; else delete p[key];
      }
    }
  }
  return { ...d, parts };
}
// A place in the wide layout for a part that was added to the upright one: the first free one, else where it stands upright.
function room(d, p, w = .11) {
  const h = .3, L = d.parts.filter(o => o !== p && o.wide && (o.tab == null || p.tab == null || o.tab === p.tab)).map(o => o.wide);
  for (let y = 0; y <= .7; y += .05) for (let x = 0; x <= 1 - w; x += .02) if (L.every(q => x + w <= q.x || q.x + q.w <= x || y + h <= q.y || q.y + q.h <= y)) return { x: +x.toFixed(3), y: +y.toFixed(3), w, h };
  return w > .11 ? room(d, p) : { x: p.x, y: p.y, w: p.w, h: p.h };
}
// What of a corner key is really there: its square without the circle, seen from its own corner. The rest belongs to what lies under it.
function edgeOf(z) {
  const c = z.corner, k = c.k || 1, s = sizeOf(c.kind, c.q, c.k ? c.O : { x: c.O.x - c.X, y: c.O.y - c.Y, R: c.O.R, in: c.O.in }) * k, O = c.k ? [c.O.x * k, c.O.y * k] : [c.O.x - c.X, c.O.y - c.Y], R = c.O.R * k, sx = c.q % 2 ? -1 : 1, sy = c.q > 1 ? -1 : 1, P = [[0, 0]];
  for (let i = 0; i <= 16; i++) {
    const a = i / 16 * Math.PI / 2, u = Math.cos(a) * sx, v = Math.sin(a) * sy, far = s / Math.max(Math.cos(a), Math.sin(a)), b = u * O[0] + v * O[1], q = b * b - O[0] ** 2 - O[1] ** 2 + R * R, hit = q > 0 ? b - Math.sqrt(q) : far;
    const r = c.kind === 'same' ? far : Math.max(8, Math.min(far, hit)); P.push([u * r, v * r]);
  }
  return P.map(([x, y]) => [c.X - z.at[0] + x, c.Y - z.at[1] + y]);
}
// How large a ball is drawn: one by itself leaves room for its name.
const roundR = (nest, w, h) => nest ? Math.min(w, h) / 2 : Math.min(w - 4, h - 24) * .48;
// Turning or sliding in clicks of `step`: what is left over waits in q[k] for the next move. Whole clicks, or none yet.
const notch = (q, k, step, d, half) => { if (!step) return d; q[k] = (q[k] || 0) + d; const n = half ? Math.round(q[k] / step) : Math.trunc(q[k] / step + 1e-9 * Math.sign(q[k])); q[k] -= n * step; return n * step; };
// The letter of an xyz ball under a finger at (x, y), of the tips it was drawn with: the nearest one within reach. null: none, it turns.
const pick = (tips, x, y, R) => { const near = Math.min(20, R * .42), L = (tips || []).map(z => [Math.hypot(x - z[1], y - z[2]), z]).filter(z => z[0] < near).sort((a, b) => a[0] - b[0]); return L.length ? { ax: L[0][1][0], dir: [L[0][1][3], L[0][1][4]] } : null; };
// Where a finger touches a round thing, as a line round its middle: [radius, width, from, to], in its own box. null: all of it.
function bandOf(z) {
  const R = Math.min(z.at[2], z.at[3]) / 2, o = z.o;
  if (turns(o)) { const r = roundR(z.nest, z.at[2], z.at[3]); return [r / 2, r, 0, TAU]; }
  if (o.t === 'loop') { const r1 = loopG(R, o).in; return [(R + 5 + r1) / 2, R + 5 - r1, 0, TAU]; }
  if (o.t === 'half') { const g = halfG(R, { ...o, short: z.short }), wide = Math.max(0, g.th * ((made(o).tk || 1) - 1) / 2), a = Math.max(0, g.in - 2 - wide), b = R + 9 + Math.max(0, wide - 9); return [(b + a) / 2, b - a, midOf(o) - g.A / 2 - .14, midOf(o) + g.A / 2 + .14]; }
  return null;
}

// ---------- how they are drawn
// the mark of everything that can be scrubbed: a few ticks that run along with the finger
const scrubMark=(c,x,y,w,off,g,k)=>{const n=7,st=w/n;for(let i=-1;i<=n;i++){const u=((i+((off/st)%1+1)%1)*st)/w;if(u<0||u>1)continue;const e=Math.sin(u*Math.PI);c.lineWidth=1.4;c.strokeStyle=k>.05?g(.35+.65*e):W1(.15+.4*e);c.beginPath();c.moveTo(x-w/2+u*w,y-1.5-2*e);c.lineTo(x-w/2+u*w,y+1.5+2*e);c.stroke()}};
function softWord(c,t,x,y,s,v){const m=c.getTransform();c.save();c.font=`expanded 800 ${s}px Archivo`;c.textAlign='center';c.textBaseline='middle';const sharp=clamp(1-v*5);if(sharp>0){c.save();c.globalAlpha*=sharp;c.fillStyle='#fff';c.fillText(t,x,y);c.restore()}if(v>.01){c.globalAlpha*=clamp(v*8);c.shadowColor='#fff';c.shadowBlur=(1+v*s*.62)*m.a;c.shadowOffsetX=4000*m.a;c.fillStyle='#fff';c.fillText(t,x-4000,y);c.fillText(t,x-4000,y)}c.restore()}
// brush tips, each as the stroke it makes
const rnd=n=>{const v=Math.sin(n*127.1+31.7)*43758.5453;return v-Math.floor(v)};
function tip(c,i,x,y,w,h,ink){const N=46,at=t=>[x+w*(.12+.76*t),y+h/2+Math.sin(t*TAU*.85+.5)*h*-.2],R=h*.15;c.save();c.fillStyle=ink;for(let k=0;k<=N;k++){const t=k/N,[a,b]=at(t),e=Math.sin(Math.PI*t);let r=0;
 if(i===0)r=R*(.55+.45*e);if(i===2)r=.7+R*1.05*t*(1-t*t*t)*1.5;
 if(i===1){const g=c.createRadialGradient(a,b,0,a,b,R*1.9);g.addColorStop(0,'rgba(255,255,255,.2)');g.addColorStop(1,'rgba(255,255,255,0)');c.save();if(ink!=='#fff')c.globalAlpha*=1;c.fillStyle=g;c.beginPath();c.arc(a,b,R*1.9,0,TAU);c.fill();c.restore();continue}
 if(i===3){for(let j=0;j<9;j++){const u=(rnd(k*9+j)-.5)*2;c.globalAlpha=.25+.6*rnd(k*31+j);c.fillRect(a+(rnd(k*7+j*3)-.5)*4,b+u*R*1.15*(.5+.5*e),1.5,1.5)}c.globalAlpha=1;continue}
 if(i===4){if(k%2)continue;const u=(rnd(k)-.5)*2;c.globalAlpha=.4+.6*rnd(k+5);c.beginPath();c.arc(a,b+u*R*1.8,.7+rnd(k*3)*R*.55,0,TAU);c.fill();continue}
 c.beginPath();c.arc(a,b,r,0,TAU);c.fill()}c.restore()}
// a word one scrubs through, its neighbours fading at both sides
// Which mode a layer has only the program knows: until he chose one here it says what it is for.
function ribbon(c,o,x,y,w,h,C,k){const L=o.unset?['Mode']:o.list,cy=y+h*.4,at=o.v,W0=[];c.font='expanded 800 19px Archivo';for(const t of L)W0.push(c.measureText(t).width+26);const pos=i=>{let s=0;for(let j=0;j<i;j++)s+=(W0[j]+W0[j+1])/2;return s},f0=Math.floor(at),off=mix(pos(f0),pos(Math.min(L.length-1,f0+1)),at-f0);
 L.forEach((t,i)=>{const X=x+w/2+pos(i)-off,d=Math.abs(X-(x+w/2))/(w/2);if(d>1.05)return;const n=clamp(1-Math.abs(i-at));c.save();c.globalAlpha*=clamp(1.02-d)*mix(.55,1,n);c.fillStyle='#fff';c.font=`expanded 800 ${mix(14,19,n)}px Archivo`;c.textAlign='center';c.textBaseline='middle';c.fillText(t,X,cy);c.restore()});
 const g=gr(c,x+w/2-26,y,x+w/2+26,y,C),P=SH.pill(x+w/2-24,cy+15,48,3);if(k)halo(c,P,g,k);c.fillStyle=g(1);c.fill(P)}
// the pile of layers: it runs along under the finger, the one in the middle is the one he is on
function pile(c,o,x,y,w,h,C,k){const cx=x+w/2,cy=y+(h-18)/2,st=clamp(h/8.5,13,30),W2=Math.min(w*.44,h*.62),H2=W2*.36,n=Math.ceil(h/st/2)+1;c.save();c.beginPath();c.rect(x,y,w,h-20);c.clip();
 for(let i=-n;i<=n;i++){const j=Math.round(o.v)+i,d=j-o.v,Y=cy-d*-st,e=clamp(1-Math.abs(d)),far=clamp(1-Math.abs(d)*st/(h/2-H2*.6)),q=mix(.86,1,e),P=new Path2D();if(far<=0)continue;const a=W2*q,b=H2*q,lift=e*st*.12;P.moveTo(cx,Y-b-lift);P.lineTo(cx+a,Y-lift);P.lineTo(cx,Y+b-lift);P.lineTo(cx-a,Y-lift);P.closePath();const g=gr(c,cx-a,Y-b,cx+a,Y+b,C);c.save();c.globalAlpha*=mix(.25,1,far);c.lineJoin='round';c.fillStyle='rgba(8,6,16,.86)';c.fill(P);if(e>.02){halo(c,P,g,e*(.6+.4*k));c.fillStyle=g(.42*e);c.fill(P)}c.lineWidth=mix(1.1,1.9,e);c.strokeStyle=e>.5?g(1):W1(.34);c.stroke(P);c.restore()}c.restore()}
const GEO=(()=>{const g=(1+Math.sqrt(5))/2,V=[],E=[],un=v=>{const l=Math.hypot(...v);return v.map(n=>n/l)},far=(a,b)=>Math.hypot(a[0]-b[0],a[1]-b[1],a[2]-b[2]),M=[];for(const a of[-1,1])for(const b of[-g,g])V.push(un([0,a,b]),un([a,b,0]),un([b,0,a]));for(let i=0;i<12;i++)for(let j=i+1;j<12;j++)if(far(V[i],V[j])<1.1){const m=un(V[i].map((n,k)=>n+V[j][k]));M.push(m);E.push([V[i],m],[m,V[j]])}for(let i=0;i<M.length;i++)for(let j=i+1;j<M.length;j++)if(far(M[i],M[j])<.65)E.push([M[i],M[j]]);return{V,E}})();
let roll = [1, 0, 0, 0, 1, 0, 0, 0, 1];
// first about the upright of the screen, then about its width
const turned = v => [0, 3, 6].map(i => roll[i] * v[0] + roll[i + 1] * v[1] + roll[i + 2] * v[2]);
const rolled = (x, y) => { const a = Math.cos(x), s = Math.sin(x), p = Math.cos(y), q = Math.sin(y), R = roll, A = [0, 1, 2].map(i => a * R[i] + s * R[6 + i]), C = [0, 1, 2].map(i => -s * R[i] + a * R[6 + i]), D = [3, 4, 5].map(i => R[i]); roll = [...A, ...[0, 1, 2].map(i => p * D[i] + q * C[i]), ...[0, 1, 2].map(i => -q * D[i] + p * C[i])]; };
const spun = t => { const a = Math.cos(t), s = Math.sin(t), R = roll; roll = [...[0, 1, 2].map(i => a * R[i] - s * R[3 + i]), ...[0, 1, 2].map(i => s * R[i] + a * R[3 + i]), R[6], R[7], R[8]]; };
rolled(.35, .5);
function globe(c,x,y,R,C,ring_=1,own=0){const G_=own&&gr(c,x-R,y-R,x+R,y+R,own);const at=v=>[0,3,6].map(i=>roll[i]*v[0]+roll[i+1]*v[1]+roll[i+2]*v[2]);c.save();if(ring_){c.lineWidth=1;c.strokeStyle='#ffffff66';c.beginPath();c.arc(x,y,R,0,TAU);c.stroke()}const L=[new Path2D(),new Path2D(),new Path2D()];for(const[a,b]of GEO.E){const u=at(a),v=at(b),z=(u[2]+v[2])/2;if(z>-.05){const P=L[z>.62?2:z>.3?1:0];P.moveTo(x+u[0]*R*.97,y+u[1]*R*.97);P.lineTo(x+v[0]*R*.97,y+v[1]*R*.97)}}c.lineCap='round';c.lineWidth=Math.max(.8,R*.014);L.forEach((P,i)=>{c.strokeStyle=G_?G_([.34,.62,1][i]):`rgba(255,255,255,${[.28,.55,.9][i]})`;c.stroke(P)});for(const v of GEO.V.map(at))if(v[2]>.05){c.globalAlpha=.25+v[2]*.75;c.fillStyle=C[0];c.beginPath();c.arc(x+v[0]*R*.97,y+v[1]*R*.97,Math.max(1.4,R*.02*(1+v[2]*1.5)),0,TAU);c.fill()}c.restore()}
const KEY = /^(btn|mod|scr|shift|mb)$/;
// The keys of a player. Play is a lens: dark in the middle, light gathering in rings toward its rim. Its wings are lit from below.
// Where the theme fills its keys, or lets them glow, these do too.
function play(c, ic, C, x, y, w, h, k = 0, fin = '') {
  const X = x + w / 2, Y = y + h / 2, R = Math.min(w, h) / 2 - 3, g = gr(c, X - R, Y - R, X + R, Y + R, C), P = new Path2D(), full = fin === 'full'; P.arc(X, Y, R, 0, TAU);
  c.save(); under(c, P); halo(c, P, g, .75 + .25 * k);
  if (full) { c.fillStyle = g(.9 + .1 * k); c.fill(P); } else {
    c.fillStyle = 'rgba(6,4,14,.6)'; c.fill(P);
    for (let i = 0; i < 5; i++) { const a = R * (1 - i * .15), b = R * (.85 - i * .15); c.beginPath(); c.arc(X, Y, a, 0, TAU); c.arc(X, Y, Math.max(0, b), 0, TAU, true); c.fillStyle = g((.4 - i * .072) + .3 * k); c.fill(); }
  }
  c.lineWidth = Math.max(1.8, R * .045); c.strokeStyle = g(1); c.stroke(P);
  const s = c.createLinearGradient(X, Y - R, X, Y - R * .35); s.addColorStop(0, `rgba(255,255,255,${.5 + .3 * k})`); s.addColorStop(1, 'rgba(255,255,255,0)'); c.lineWidth = 1.3; c.strokeStyle = s; c.beginPath(); c.arc(X, Y, R - Math.max(3.5, R * .08), -2.7, -.44); c.stroke(); c.restore();
  icon(c, ic, X + R * .02, Y, R * .92, full ? '#0b0714' : '#fff');
}
function flank(c, ic, left, C, x, y, w, h, k = 0, fin = '') {
  const P = SH[left ? 'prev' : 'next'](x + 2, y + 2, w - 4, h - 4), g = gr(c, x, y, x + w, y + h, C), full = fin === 'full', d = Math.min(h * .23, w * .3);
  c.save(); c.lineJoin = 'round'; under(c, P);
  if (full) { c.fillStyle = g(.86 + .14 * k); c.fill(P); } else {
    const b = c.createLinearGradient(0, y, 0, y + h), r = c.createLinearGradient(0, y + h * .2, 0, y + h * .8); b.addColorStop(0, 'rgba(255,255,255,.03)'); b.addColorStop(1, 'rgba(255,255,255,.1)'); c.fillStyle = b; c.fill(P);
    if (k) { halo(c, P, g, k); c.fillStyle = g(.34 * k); c.fill(P); }
    c.lineWidth = 1.2; c.strokeStyle = W1(.3 * (.2 + LV.edge)); c.stroke(P);
    // the light from below: his colors, gone by the upper third
    const [A, B] = left ? [C[0], C[1]] : [C[1], C[2] || C[1]]; r.addColorStop(0, col(A, k)); r.addColorStop(.55, col(A, .9)); r.addColorStop(1, col(B, 1)); c.lineWidth = 2.3; c.strokeStyle = r; c.stroke(P);
  }
  c.restore(); icon(c, ic, x + w / 2 + (left ? -1 : 1) * d * .3, y + h / 2, Math.min(w * .46, h * .44, 40), full ? '#0b0714' : '#fff');
}
// Draws one part into the box (x, y, w, h). `o` is the part with where it stands (v, a, dx, dy, m, nest, full, short, held); `E`:
// {C: the pad's colors, own: its own colors or null, shape, fin, style, name, ic, hot, on, sub, subic, many, open, labels, none}.
// The word on a key keeps clear of its sides: in its own size, a little smaller, then narrower letters, then its short form (`short`, only
// where the pad lies small; '' there: the sign alone). '' when nothing of it fits.
function word(c, t, short, most, big) {
  const fits = (t, z, thin) => { c.font = (thin ? 'condensed ' : '') + bold(SMALL.archivo(z)); return c.measureText(t).width <= most; };
  for (const [s, thin, least] of [[t, 0, short ? 12 : 11], [short, 0, 11], [t, 1, 10.5], [short, 1, 10], [t, 1, 10]]) if (s) for (let z = big; z >= least; z -= .5) if (fits(s, z, thin)) return { t: s, z, thin };
  return null;
}
const say = (c, W_, x, y, ink) => { c.font = (W_.thin ? 'condensed ' : '') + bold(SMALL.archivo(W_.z)); c.fillStyle = ink; c.textAlign = 'center'; c.textBaseline = 'middle'; c.fillText(W_.t, x, y); };
// A dial whose value nobody knows: its two circles, and a mark on top.
const plain = (c, x, y, r) => { const E = .2 + LV.edge; c.save(); c.lineWidth = 1.4; c.strokeStyle = W1(.42 * E); for (const q of [r, r * .7]) { c.beginPath(); c.arc(x, y, q, 0, TAU); c.stroke(); } middle(c, (t, n) => [x, y - r * .85 + n], r * .12); c.restore(); };
function part(c, E, o, x, y, w, h) {
  const k = E.hot || 0, C = E.C, P_ = E.own, fin = E.fin, was = PAL, lit = E.on || 0, m_ = made(o), bar_ = (M, len, th, v = o.v) => barO(c, m_, style, M, len, th, v, k);
  c.save(); PAL = C;
  if (E.dim) c.globalAlpha *= .42;
  const ink = (x0 = 3) => P_ && !k ? gr(c, 3, 2, 21, 22, P_)(1) : '#fff', name = E.labels === false ? '' : E.name;
  const more_ = () => { if (!E.many) return; const e = h > 100 ? 15 : h < 72 ? 7.5 : 9.5, X = x + w - e - (E.shape === 'hex' ? h * .24 : E.shape === 'slant' ? 7 : 0), Y = y + h - e; c.fillStyle = 'rgba(255,255,255,.62)'; c.beginPath(); const z = h > 100 ? 6.5 : 5; c.moveTo(X, Y - z); c.lineTo(X, Y); c.lineTo(X - z, Y); c.closePath(); c.fill(); };
  const lab = (cx, cy, t = name) => t && T(c, t, cx, cy, w < 50 ? 11.5 : 12.5, k ? '#fff' : FAINT_, 'center', k ? 1 : 0, w + 44);
  const O = o.look || {}, style = E.style;
  if (E.corner && KEY.test(o.t)) { const q = E.corner, k_ = q.k || 0; if (k_) { c.save(); c.translate(q.X, q.Y); c.scale(k_, k_); } cornerBtn(c, q.kind, /^(prev|next|back10|on10)$/.test(E.ic) && /^(double|outline)$/.test(fin) ? 'edge' : fin, q.q, k_ ? 0 : q.X, k_ ? 0 : q.Y, q.O, { ic: E.ic, ...(E.ic ? {} : { t: name }), s: 22, hot: k, on: lit }); if (k_) c.restore(); }
  else if (o.t === 'btn' || o.t === 'shift' || o.t === 'mb') {
    const t = name, ic = E.ic, i = 3, X = x + i, Y = y + i, w_ = w - 2 * i, h_ = h - 2 * i, sh = E.shape;
    if (ic && (sh === 'prev' || sh === 'next')) { flank(c, ic, sh === 'prev', C, x, y, w, h, k, fin); more_(); PAL = was; c.restore(); return; }
    if (ic === 'playpause' && sh === 'round') { play(c, ic, C, x, y, w, h, k, fin); more_(); PAL = was; c.restore(); return; }
    if (sh === 'frame' && fin !== 'full') {
      const P = SH.soft(X, Y, w_, h_), g = gr(c, X, Y, X + w_, Y + h_, P_ || C), a = Math.min(w_, h_) * .3; c.save(); under(c, P); c.fillStyle = k ? g(.3 * k) : 'rgba(255,255,255,.04)'; c.fill(P);
      c.beginPath(); for (const [u, v] of [[X - 4, Y - 4], [X + w_ - a, Y - 4], [X - 4, Y + h_ - a], [X + w_ - a, Y + h_ - a]]) c.rect(u, v, a + 4, a + 4); c.clip(); if (k) halo(c, P, g, k); c.lineWidth = 2.2; c.strokeStyle = g(1); c.stroke(P); c.restore();
    } else btn(c, sh, fin, X, Y, w_, h_, { hot: k, on: lit, p: C });
    if (sh === 'field' && fin !== 'full') { c.save(); c.lineWidth = 1.7; c.strokeStyle = gr(c, X, Y, X + w_, Y + h_, P_ || C)(.95); c.stroke(SH.pill(X, Y, w_, h_)); c.restore(); }
    const dark = fin === 'full' || fin === 'flat' && Math.max(k, lit) > .5, s = clamp(Math.min(w_ * .36, h_ * .36), 18, 44), big = h_ > 96 ? 15 : 13, ik = dark ? '#0b0714' : ink(), txt = dark ? '#0b0714' : '#fff';
    c.font = bold(SMALL.archivo(13.5));
    const tw = t ? c.measureText(t).width : 0, two = t && !E.short && t.split(' ').length === 2, room_ = w_ - (sh === 'hex' ? 12 + h_ * .12 : sh === 'pill' && h_ > w_ * .7 && h_ < w_ * 1.3 ? 20 : 12.5), W_ = ic && t && E.short !== '' && h_ >= 46 && word(c, t, E.short, room_, h_ < 54 ? 11.5 : big);
    c.font = bold(SMALL.archivo(13.5));
    if (sh === 'round' && ic) icon(c, ic, x + w / 2, y + h / 2, Math.min(w_, h_) * .44, dark ? txt : ik);
    else if (ic && t && tw + s + 26 < w_ && (h_ < 50 || w_ / h_ > 2)) { const z = x + w / 2 - (s + 8 + tw) / 2; icon(c, ic, z + s / 2, y + h / 2, s, ik); T(c, t, z + s + 8, y + h / 2 + .5, 13.5, txt, 'left', 1); }
    else if (W_ && !(two && W_.thin && h_ >= 54)) { const z = (s + W_.z + 7) / 2, up = h < 72 ? 1.5 : 0; icon(c, ic, x + w / 2, y + h / 2 - z + s / 2 - up, s, ik); say(c, W_, x + w / 2, y + h / 2 + z - W_.z / 2 + 1 - up, txt); }
    else if (ic && two && h_ >= 54 && Math.max(...t.split(' ').map(k => c.measureText(k).width)) * .82 + 6 < w_) { const [a, b] = t.split(' '); icon(c, ic, x + w / 2, y + h / 2 - 13, Math.min(s, 20), ik); T(c, a, x + w / 2, y + h / 2 + 7, 11, txt, 'center', 1); T(c, b, x + w / 2, y + h / 2 + 19, 11, txt, 'center', 1); }
    else if (ic) icon(c, ic, x + w / 2, y + h / 2, s, ik);
    else if (t) {
      // Words alone: on as many lines as they need.
      const L = [''], max = w_ - (w_ < 60 ? 6 : 14);
      for (const q of t.split(' ')) { const n = L[L.length - 1]; if (n && c.measureText(n + ' ' + q).width > max) L.push(q); else L[L.length - 1] = n ? n + ' ' + q : q; }
      const n = Math.min(L.length, Math.max(1, Math.floor(h_ / 16)));
      L.slice(0, n).forEach((q, i) => T(c, q, x + w / 2, y + h / 2 + .5 + (i - (n - 1) / 2) * 16, w_ < 48 ? 11.5 : 13.5, txt, 'center', 1, w_ - 2));
    }
    more_();
  }
  if (o.t === 'hbar') { const low = h >= 42 && name, th = Math.min(22, h * .5), cy = y + (low ? h / 2 - 8 : h / 2); bar_((t, n) => [x + 6 + t * (w - 12), cy + n], w - 12, style === 'dots' ? Math.min(34, h * .62) : th); if (low) lab(x + w / 2, cy + th / 2 + 14); }
  if (o.t === 'bar') { const t = name && h > 84, L = h - (t ? 26 : 8); bar_((t, n) => [x + w / 2 + n, y + 4 + L - t * L], L, Math.min(style === 'dots' ? 34 : 24, w * .62)); if (t) lab(x + w / 2, y + h - 7); }
  if (o.t === 'dial') { const t = name, R = Math.min(w / 2, (h - (t ? 20 : 0)) / 2) - 3, X = x + w / 2, Y = y + (h - (t ? 20 : 0)) / 2; if (o.v == null) plain(c, X, Y, R); else dial(c, style, X, Y, R, o.v, o.a || 0, k, ''); if (t) lab(x + w / 2, y + (h - 20) / 2 + R + 15); }
  if (o.t === 'stick' || o.t === 'cross') { const t = name && h > 90, R = Math.min(w / 2, (h - (t ? 18 : 0)) / 2) - 4; stick(c, style, x + w / 2, y + (h - (t ? 18 : 0)) / 2, R, o.dx || 0, o.dy || 0, k); if (o.rush) { const X_ = x + w / 2, Y_ = y + (h - (t ? 18 : 0)) / 2, m = Math.hypot(o.dx || 0, o.dy || 0); [[0, -1], [1, 0], [0, 1], [-1, 0]].forEach(([u, v]) => { const on_ = m > .3 && u * (o.dx || 0) + v * (o.dy || 0) > m * .72, z = Math.max(4, R * .06); c.save(); c.translate(X_ + u * R * .76, Y_ + v * R * .76); c.rotate(Math.atan2(v, u)); c.beginPath(); c.moveTo(-z / 2, -z); c.lineTo(z / 2, 0); c.lineTo(-z / 2, z); c.lineWidth = on_ ? 3 : 2; c.lineCap = c.lineJoin = 'round'; c.strokeStyle = on_ ? '#fff' : W1(.55); c.stroke(); c.restore(); }); } if (o.rush && o.s && o.s.length) { const r_ = R * .56; T(c, o.s[0] === 'enter' ? 'OK' : 'Tap', x + w / 2 + (o.dx || 0) * r_, y + (h - (t ? 18 : 0)) / 2 + (o.dy || 0) * r_, Math.max(13, R * .2), '#fff', 'center', 1); } if (t) lab(x + w / 2, y + h - 7); }
  if (o.t === 'vol') {
    const L = h - 34, H_ = Math.min(13, w * .3), M = (t, n) => [x + w / 2 + n, y + 3 + L - t * L], g = gr(c, x, y + L, x, y, C), v = Math.max(.05, o.v || 0), off = o.off ? .22 : 1;
    c.save(); c.globalAlpha *= off;
    if (style && style !== 'own' || m_.n != null || m_.tk || m_.tp != null) bar_(M, L, Math.min(26, w * .62)); else {
      c.lineJoin = 'round'; const t = band(M, L, 0, 1, 3.5, H_); c.fillStyle = 'rgba(255,255,255,.035)'; c.fill(t); c.lineWidth = 1.1; c.strokeStyle = W1(.26 * (.2 + LV.edge)); c.stroke(t);
      if (o.v == null) middle(c, M, 9); else { const f = band(M, L, 0, v, 3.5, mix(3.5, H_, v)); if (k) halo(c, f, g, k); inner(c, f, g, .78 + .22 * k); }
    }
    c.restore(); icon(c, o.off ? 'mute' : 'speaker', x + w / 2, y + h - 12, 21, o.off ? FAINT_ : '#fff');
  }
  if (o.t === 'word') { c.font = 'expanded 800 46px Archivo'; const s = Math.min(h * .6, (w - 8) / 2.7, 46, 46 * (w - 8) / Math.max(1, c.measureText(name || '').width)); softWord(c, name || '', x + w / 2, y + h * .42, s, o.v); scrubMark(c, x + w / 2, y + h - 7, Math.min(64, w * .6), o.a || 0, gr(c, x, y, x + w, y, C), k); }
  if (o.t === 'mod') {
    const i = 3, X = x + w / 2, Y = y + h / 2, l = name || '', sub = E.sub, ic = E.subic, row = w / h > 1.9, cz = l.length > 4 && w < 64 ? 12.5 : 14, ik = ink();
    btn(c, E.shape, fin, x + i, y + i, w - 2 * i, h - 2 * i, { hot: k, on: lit, p: C });
    if (h <= 50 && w < 76 && (ic || sub)) { if (ic) { icon(c, ic, X - 12, Y, 18, ik); T(c, l, X + 1, Y + .5, 14, '#fff', 'left', 1); } else { T(c, l, X, Y - 6.5, cz, '#fff', 'center', 1); T(c, sub, X, Y + 8, 10, k ? '#fff' : FAINT_, 'center', E.both ? 1 : 0, w - 8); } }
    else if (ic && row) { icon(c, ic, X - 22, Y, 22, ik); T(c, l, X - 4, Y + .5, 16, '#fff', 'left', 1); } else if (ic && h > 50) { icon(c, ic, X, Y - 11, Math.min(24, h * .32), ik); T(c, l, X, Y + 13, 15, '#fff', 'center', 1); }
    else if (sub && h > 50) { T(c, l, X, Y - 8, w < 60 ? cz - 1 : 16, '#fff', 'center', 1); T(c, sub, X, Y + 9, w < 60 ? 10.5 : 12, k ? '#fff' : FAINT_, 'center', E.both ? 1 : 0, w - 4); } else T(c, l, X, Y + .5, w < 60 ? 14 : 16, '#fff', 'center', 1);
  }
  if (o.t === 'scr') {
    // Sign, word and notches stand inside the key's inner edge; where all three do not fit, the word goes.
    const t = name || '', w_ = w - 6, h_ = h - 6, S0 = clamp(Math.min(w_ * .36, h_ * .36), 18, 44), low = y + h - 9; btn(c, E.shape, fin, x + 3, y + 3, w_, h_, { hot: k, on: lit, p: C });
    const W_ = t && E.short !== '' && word(c, t, E.short, w_ - (E.shape === 'hex' ? 12 + h_ * .12 : 12.5), h_ > 96 ? 15 : h < 72 ? 11.5 : 13), wide_ = h >= 80, gap = wide_ ? 7 : 5, under = wide_ ? 9 : 8, s = W_ ? Math.min(S0, h - 18 - gap - under - W_.z) : 0, ik = lit ? '#fff' : ink(), g = gr(c, x, y, x + w, y + h, C), n = Math.min(36, w * .44);
    if (s >= 15) { const top = Math.min(y + h / 2 - (s + gap + W_.z) / 2, low - under - W_.z - gap - s), yw = top + s + gap + W_.z / 2; icon(c, E.ic || 'keys', x + w / 2, top + s / 2, s, ik); say(c, W_, x + w / 2, yw, '#fff'); scrubMark(c, x + w / 2, yw + W_.z / 2 + under - 3, n, o.m || 0, g, Math.max(k, lit)); }
    else { icon(c, E.ic || 'keys', x + w / 2, y + h / 2 - (h >= 62 ? 6 : 4), clamp(Math.min(w, h) * .4, 17, 26), ik); scrubMark(c, x + w / 2, y + h - (h >= 62 ? 18 : 14), n, o.m || 0, g, Math.max(k, lit)); }
  }
  if (o.t === 'ribbon') { if (E.many) { const X = x + w / 2 + 42, Y = y + h * .4 + 19; c.fillStyle = 'rgba(255,255,255,.62)'; c.beginPath(); c.moveTo(X, Y - 6); c.lineTo(X, Y); c.lineTo(X - 6, Y); c.closePath(); c.fill(); } ribbon(c, o, x, y, w, h, C, k); }
  if (o.t === 'pile') { pile(c, o, x, y, w, h, C, k); lab(x + w / 2, y + h - 8); }
  if (o.t === 'tips') { const n = 5, cw = w / n; for (let i = 0; i < n; i++) { const X = x + i * cw, R = SH.soft(X + 3, y + 3, cw - 6, h - 6); if (i === o.pick) { const g = gr(c, X, y, X + cw, y + h, C); halo(c, R, g, .9); c.fillStyle = g(.2); c.fill(R); c.lineWidth = 1.8; c.strokeStyle = g(1); c.stroke(R); } c.save(); c.globalAlpha *= i === o.pick ? 1 : .72; c.translate(X + cw / 2, y + h / 2); c.scale(.8, .8); tip(c, i, 4 - cw / 2, 4 - h / 2, cw - 8, h - 8, '#fff'); c.restore(); } }
  if (o.t === 'loop') { const R = Math.min(w, h) / 2, g = loopG(R - (o.nest ? 0 : 2), o); if (style === 'dial') dial(c, 'outline', x + w / 2, y + h / 2, g.r0, o.v, o.a || 0, k, ''); else ringO(c, m_, style, x + w / 2, y + h / 2, g.r0, g.r1, o.a || 0, .5 + .5 * k); if (o.mid && !o.full && R > 40 && name) T(c, name, x + w / 2, y + h / 2, 14, FAINT_, 'center', 1); }
  if (o.t === 'half') { const R = Math.min(w, h) / 2, cx = x + w / 2, cy = y + h / 2, g = halfG(R, o); bar_(halfM(cx, cy, g.rr, g.A, o), g.rr * g.A, style === 'line' ? g.th * .7 : g.th); if (E.say) T(c, E.say, cx, cy + R - (R > 110 ? 13 : 8), R > 110 ? 15 : 12, '#fff', 'center', 1); }
  if (m_.kind) { const low = o.nest ? 0 : 20, R = roundR(o.nest, w, h), X = x + w / 2, Y = y + (h - low) / 2; if (m_.kind === 'globe') globe(c, X, Y, R, C, o.nest === 1 ? 0 : 1, P_); else BALLS[m_.kind](c, X, Y, R - (o.nest ? 1 : 0), C, P_, turned, o); if (low && name) lab(x + w / 2, y + h - 8); }
  PAL = was; c.restore();
}

// ---------- the jobs of what is slid: a drag of the computer's mouse with a button and keys held, or steps to the right and to the left
const mouse = (button, keys, first) => ({ button, ...(keys ? { keys } : {}), ...(first ? { left: [first] } : {}) }), steps = (up, down, more) => ({ up: [up], down: [down], ...more }), UNDO = { 'Undo steps': steps('ctrl+shift+z', 'ctrl+z') }, SIZE = { Size: steps(']', '[') };
const JOBS = {
  zbrush: { 'Turn view': mouse('right'), Move: mouse('right', 'alt'), Scale: mouse('right', 'ctrl'), Zoom: mouse('right', 'ctrl'), ...SIZE, ...UNDO },
  blender: { 'Turn view': mouse('middle'), 'Turn model': { plug: 'v' }, Move: mouse('middle', 'shift'), Zoom: mouse('middle', 'ctrl'), Scale: mouse('middle', 'ctrl'), ...SIZE, Time: steps('right', 'left'), ...UNDO },
  photoshop: { 'Turn view': mouse('left', '', 'r'), Move: mouse('left', 'space'), Zoom: steps('ctrl+=', 'ctrl+-'), ...SIZE, ...UNDO },
  krita: { 'Turn view': mouse('left', 'shift+space'), Move: mouse('left', 'space'), Zoom: mouse('left', 'ctrl+space'), ...SIZE, ...UNDO },
  vlc: { Time: steps('shift+right', 'shift+left', { sec: 3 }), Speed: steps(']', '[') },
  youtube: { Time: steps('right', 'left', { sec: 5 }), Speed: steps('shift+.', 'shift+,') },
  'media center': { Time: steps('ctrl+right', 'ctrl+left') },
  afterfx: { Time: steps('pagedown', 'pageup'), Zoom: steps('.', ','), Move: mouse('left', 'space'), ...UNDO }
}, ANY = { Zoom: steps('ctrl+=', 'ctrl+-'), Time: steps('right', 'left'), ...UNDO };
// What a tap on a scrub key offers while he changes the pad: its name, its sign, the word on the key.
const SCRUBS = [['Turn view', 'turn', 'Rotate'], ['Turn model', 'cube', 'Rotate'], ['Move', 'move', 'Move'], ['Scale', 'scale', 'Scale'], ['Zoom', 'find', 'Zoom'], ['Size', 'brush', 'Size'], ['Time', 'clock', 'Time'], ['Any shortcut', 'keys', 'Any']];
const jobIn = (book, job) => (JOBS[book] || {})[job] || ANY[job] || null;
// Gives a part its job, stored with the part itself. False when nothing is known for it in that program: then he chooses the keys.
function setJob(p, book, job) {
  const row = SCRUBS.find(r => r[0] === job), own = !p.l || SCRUBS.some(r => r[2] === p.l || r[0] === p.l), j = jobIn(book, job);
  for (const k of ['button', 'keys', 'left', 'up', 'down', 'plug', 'sec']) delete p[k];
  p.job = job;
  if (p.t === 'scr' && row) { if (own) p.l = row[2]; p.ic = row[1]; }
  if (j) Object.assign(p, JSON.parse(JSON.stringify(j)));
  return !!j;
}

// ---------- old into new, once
// The 3D handle used to carry its outer ring and two corner buttons inside. They are parts of their own now: the handle keeps its
// place in the list, the new ones come behind it, and nothing else of the pad changes. Null when there is nothing to take apart.
function apart(d, ring_) {
  const old = d.parts.filter(p => p.t === 'giz' && !p.bare);
  if (!old.length) return null;
  const more = [], parts = d.parts.map(p => {
    if (!old.includes(p)) return p;
    const at = { x: p.x, y: p.y, w: p.w, h: p.h, s: [], ...(p.tab != null ? { tab: p.tab } : {}), ...(p.wide ? { wide: p.wide } : {}), ...(p.only ? { only: p.only } : {}) }, tint = p.look && p.look.color ? { color: p.look.color } : {};
    if (ring_) more.push({ ...at, t: 'loop', l: 'Rotate', plug: 'v', ...(p.look && p.look.color ? { look: tint } : {}) });
    const cut = (q, right) => ({ ...q, x: right ? q.x + q.w - .12 : q.x, w: .12, h: .12 });
    ['snap', 'axes'].forEach((does, i) => more.push({ ...at, ...cut(at, i), ...(at.wide ? { wide: cut(at.wide, i) } : {}), t: 'btn', does, l: i ? 'Axes' : 'Snap', ic: i ? 'axes' : 'magnet', look: { shape: 'corner', ...tint } }));
    return { ...p, bare: 1 };
  });
  return { ...d, parts: parts.concat(more), stale: 1 };
}

const api = { NEW, HOL, isC, isRound, nest, stand, bake, room, edgeOf, bandOf, halfG, halfM, loopG, MID, part, KEY, SCRUBS, JOBS, jobIn, setJob, apart, rolled, spun, turned, made, turns, clicksOf, notch, pick, roundR, OWN_SHAPES, play, flank };
if (typeof module === 'object' && module.exports) module.exports = api; else root.PadParts = api;
})(typeof window === 'undefined' ? globalThis : window);
