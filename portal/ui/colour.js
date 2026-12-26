// Gradients that act like light: blended in OKLCH the short way round, so the middle is never muddy or gray.
// Each device's own colour is {name, stops}; with none, one plain light colour.
(function (root) {
  'use strict';
  const PLAIN = '#f2f0fb';
  const lin = v => { v /= 255; return v <= .04045 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4); };
  const gam = v => { v = v <= .0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1 / 2.4) - .055; return Math.round(Math.min(1, Math.max(0, v)) * 255); };

  function parse(q) {
    q = String(q).trim();
    let m = /^#([0-9a-f]{3,8})$/i.exec(q);
    if (m) {
      let h = m[1];
      if (h.length < 6) h = h.split('').map(x => x + x).join('');
      return [0, 2, 4].map(i => parseInt(h.substr(i, 2), 16)).concat(h.length > 7 ? parseInt(h.substr(6, 2), 16) / 255 : 1);
    }
    m = /^rgba?\(([^)]+)\)$/i.exec(q);
    if (!m) return null;
    const p = m[1].split(/[\s,\/]+/).filter(Boolean).map(Number);
    return [p[0], p[1], p[2], p.length > 3 ? p[3] : 1];
  }

  function toLch(rgb) {
    const r = lin(rgb[0]), g = lin(rgb[1]), b = lin(rgb[2]);
    const l = Math.cbrt(.4122214708 * r + .5363325363 * g + .0514459929 * b), m = Math.cbrt(.2119034982 * r + .6806995451 * g + .1073969566 * b),
      s = Math.cbrt(.0883024619 * r + .2817188376 * g + .6299787005 * b);
    const L = .2104542553 * l + .793617785 * m - .0040720468 * s, A = 1.9779984951 * l - 2.428592205 * m + .4505937099 * s,
      B = .0259040371 * l + .7827717662 * m - .808675766 * s;
    return [L, Math.hypot(A, B), (Math.atan2(B, A) * 180 / Math.PI + 360) % 360];
  }

  function fromLch(L, C, H) {
    const a = C * Math.cos(H * Math.PI / 180), b = C * Math.sin(H * Math.PI / 180);
    const l = Math.pow(L + .3963377774 * a + .2158037573 * b, 3), m = Math.pow(L - .1055613458 * a - .0638541728 * b, 3),
      s = Math.pow(L - .0894841775 * a - 1.291485548 * b, 3);
    return [gam(4.0767416621 * l - 3.3077115913 * m + .2309699292 * s), gam(-1.2684380046 * l + 2.6097574011 * m - .3413193965 * s),
      gam(-.0041960863 * l - .7034186147 * m + 1.707614701 * s)];
  }

  // The colour a share t of the way from one to the other. Black, white and gray have no hue of their own.
  function mix(one, two, t) {
    const a = parse(one), b = parse(two);
    if (!a || !b) return t < .5 ? one : two;
    const x = toLch(a), y = toLch(b);
    if (x[1] < .02) x[2] = y[2];
    if (y[1] < .02) y[2] = x[2];
    let turn = y[2] - x[2];
    if (turn > 180) turn -= 360;
    if (turn < -180) turn += 360;
    const c = fromLch(x[0] + (y[0] - x[0]) * t, x[1] + (y[1] - x[1]) * t, x[2] + turn * t);
    const alpha = a[3] + (b[3] - a[3]) * t;
    return alpha >= 1 ? '#' + c.map(v => v.toString(16).padStart(2, '0')).join('') : `rgba(${c.join(',')},${+alpha.toFixed(3)})`;
  }

  // The stops with their in-between colours. Nearly opposite ends pass through a vivid hue, as the short way round does.
  function ramp(stops, steps) {
    const out = [stops[0]];
    for (let i = 1; i < stops.length; i++) for (let k = 1; k <= (steps || 6); k++) out.push(mix(stops[i - 1], stops[i], k / (steps || 6)));
    return out;
  }

  const stops = color => {
    const s = color && color.stops ? color.stops.filter(q => parse(q)) : [];
    return s.length ? s : [PLAIN];
  };
  const main = color => { const s = stops(color); return s[Math.floor((s.length - 1) / 2)]; };

  // For words: a plain colour, then a plain gradient for an older web view, then the OKLCH one.
  function words(color) {
    const s = stops(color);
    if (s.length < 2) return `color:${s[0]}`;
    return `color:${main(color)};background-image:linear-gradient(90deg,${ramp(s, 4).join(',')});background-image:linear-gradient(90deg in oklch,${s.join(',')});-webkit-background-clip:text;background-clip:text;-webkit-text-fill-color:transparent`;
  }
  // For an edge or a dot: a filled gradient.
  function fill(color) {
    const s = stops(color);
    if (s.length < 2) return `background:${s[0]}`;
    return `background:${main(color)};background:linear-gradient(135deg,${ramp(s, 4).join(',')});background:linear-gradient(135deg in oklch,${s.join(',')})`;
  }

  // Every canvas gradient in the look gets the same blend: the colours between two stops are filled in.
  const proto = root.CanvasRenderingContext2D && root.CanvasRenderingContext2D.prototype;
  if (proto) for (const name of ['createLinearGradient', 'createRadialGradient', 'createConicGradient']) {
    const make = proto[name];
    if (!make) continue;
    proto[name] = function (...args) {
      const g = make.apply(this, args), add = g.addColorStop.bind(g);
      let last = null;
      g.addColorStop = (at, q) => {
        if (last && at > last[0] && parse(q) && parse(last[1])) {
          for (let k = 1; k < 6; k++) add(last[0] + (at - last[0]) * k / 6, mix(last[1], q, k / 6));
        }
        add(at, q);
        last = [at, q];
      };
      return g;
    };
  }

  const api = { parse, toLch, mix, ramp, stops, main, words, fill, PLAIN };
  root.PortalColour = api;
  if (typeof module === 'object' && module.exports) module.exports = api;
})(typeof window === 'undefined' ? globalThis : window);
