// Gradients that act like light: blended in OKLCH the short way round, so the middle is never muddy or gray.
// Each device's own colour is {name, stops}; with none, one plain light colour. Below them the shapes of files.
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

  // What a file is, and where it came from: the shape says what, the colour says from which device. 24 by 24.
  // f = filled, s = stroked (s3 thick, s1 a hair), k = knocked out, ks = a knocked-out line, t and kt = thin ones.
  const PAGE = 'M6.600 2.200h6.900L19.600 8.300v10.900a2.600 2.600 0 0 1-2.600 2.600H6.600A2.600 2.600 0 0 1 4 19.200V4.800a2.600 2.600 0 0 1 2.600-2.600z';
  const box = (x, y, w, h, r) => `M${x + r} ${y}h${w - 2 * r}a${r} ${r} 0 0 1 ${r} ${r}v${h - 2 * r}a${r} ${r} 0 0 1-${r} ${r}h-${w - 2 * r}a${r} ${r} 0 0 1-${r}-${r}v-${h - 2 * r}a${r} ${r} 0 0 1 ${r}-${r}z`;
  const disc = (x, y, r) => `M${x - r} ${y}a${r} ${r} 0 1 0 ${2 * r} 0a${r} ${r} 0 1 0-${2 * r} 0z`;
  const SHAPES = {
    picture: { f: box(2.2, 3.8, 19.6, 16.4, 3.2), k: disc(7.8, 8.9, 1.9) + 'M4.700 17.700 9.700 12.500l3 2.900 3.700-4.700 2.900 3.500v3.500z' },
    layers: { f: 'M12 2.400 21.600 7.500 12 12.600 2.400 7.500z', s: 'M3.200 12.100 12 16.800l8.800-4.700M3.200 16.500 12 21.200l8.800-4.700' },
    vector: { s: 'M4.500 18C5 10.500 8.500 6 12 6s7 4.500 7.500 12M5 6h14', f: box(9.8, 3.8, 4.4, 4.4, .9) + box(2.3, 16.7, 4.4, 4.4, .9) + box(17.3, 16.7, 4.4, 4.4, .9) + disc(4, 6, 1.9) + disc(20, 6, 1.9) },
    music: { f: disc(7, 17.6, 3.5) + disc(17.2, 15.4, 3.5), s: 'M9.600 17.600V6.600l10.200-2.400v11.200' },
    video: { f: box(1.8, 4.2, 20.4, 15.6, 3), k: 'M9.700 8.300v7.400l6.200-3.700z', ks: 'M5 8.100v.010M5 12v.010M5 15.900v.010M19 8.100v.010M19 12v.010M19 15.900v.010' },
    text: { s: 'M3.800 5.200h16.400M3.800 9.800h16.400M3.800 14.400h16.400M3.800 19h8.600' },
    page: { f: PAGE, ks: 'M8 12.500h7.500M8 16.500h5' },
    pdf: { f: PAGE, k: box(.8, 9.9, 22.4, 9.8, 2.6), over: box(1.8, 10.9, 20.4, 7.8, 2), t: 'M5.300 17.100v-4.500h1.700a1.350 1.350 0 0 1 0 2.700H5.300M10.500 12.600v4.500h.9a2.250 2.250 0 0 0 0-4.500zM18.600 12.600h-2.700v4.500M15.900 14.900h2.200' },
    code: { s: 'M7.800 6.200 2.500 12l5.300 5.800M16.200 6.200 21.500 12l-5.300 5.800M13.700 4.300l-3.400 15.400' },
    table: { f: box(2.2, 3.4, 19.6, 17.2, 3), ks: 'M2.200 9h19.600M2.200 14.800h19.600M9 9v11.600' },
    slides: { f: box(1.9, 3, 20.2, 13.4, 2.4), s: 'M12 16.400v3.800M7.800 20.700h8.400', ks: 'M7.300 12.800v-2.200M12 12.800V6.800M16.700 12.800V9' },
    packed: { f: box(3.8, 2.2, 16.4, 19.6, 3.2), t: 'M12 2.600v.010M10.400 4.600h3.200M10.400 7.100h3.200M10.400 9.600h3.200', k: box(9.9, 11.9, 4.2, 6, 1.5) },
    letters: { s: 'M4.900 19.300 11.200 4.500h1.600l6.300 14.800M7.300 14.200h9.400M2.700 19.300h4.700M16.600 19.300h4.700' },
    program: { f: box(2, 3.8, 20, 16.4, 3), ks: 'M2 8.700h20M12 11.200v5.300M9.500 14.100l2.500 2.500 2.500-2.500' },
    book: { f: 'M11.300 6.100C9 4.400 5.900 4 3.500 4.300A1.400 1.400 0 0 0 2.200 5.700v11.900A1.400 1.400 0 0 0 3.700 19c2.600-.200 5.400.200 7.600 1.900zM12.700 6.100C15 4.400 18.100 4 20.500 4.300a1.400 1.400 0 0 1 1.300 1.400v11.900a1.400 1.400 0 0 1-1.500 1.400c-2.600-.200-5.400.200-7.600 1.900z' },
    brush: { f: 'M21.200 2.800c-5.200 1.700-9.600 5.700-11.700 9.500l2.200 2.200c3.900-2.100 7.900-6.500 9.500-11.700zM8.500 13.500c-2.600 0-3.800 1.900-4 3.900-.1 1.300-.9 2.200-2.500 2.700 3.900 2 8.900.8 8.900-3.600a3 3 0 0 0-2.400-3z' },
    folder: { f: 'M2.300 7.300a2.700 2.700 0 0 1 2.700-2.700h3.800c.7 0 1.400.3 1.900.8l1.600 1.600H19a2.700 2.700 0 0 1 2.700 2.700v7.400a2.700 2.700 0 0 1-2.700 2.700H5a2.700 2.700 0 0 1-2.700-2.700z' },
    several: { f: 'M9.800 5h5.200L21 11v8.400a2.400 2.400 0 0 1-2.400 2.400H9.800a2.400 2.400 0 0 1-2.400-2.400v-12A2.400 2.400 0 0 1 9.800 5z', s: 'M3.800 16.700V4.600a2.400 2.400 0 0 1 2.400-2.400h7' },
    print: { f: 'M8.600 1.600h6.800v3.300l-2.300 2.900h-2.200L8.600 4.900z', s3: 'M9.900 11.300h4.200M8 14.700h8M6.300 18.100h11.400', s: 'M2.200 21.600h19.600' },
    model: { f: 'M12 1.500 21.100 6.750v10.500L12 22.500l-9.100-5.250V6.750z', kt: 'M12 17.300 6.500 8.100h11zM6.500 8.100 2.900 6.750M6.500 8.100 12 1.500l5.500 6.600 3.600-1.350M6.500 8.100 2.900 17.250 12 17.300v5.200M17.500 8.100l3.600 9.150L12 17.300' },
    sculpt: { f: 'M13.98 2.3C12.85 2.3 12.13 3.38 12.18 4.32C12.22 5.4 13.03 5.94 14.24 5.89C15.1 5.85 15.55 5.8 15.95 5.62C16.36 5.44 16.27 4.9 16.04 4.32C15.73 3.29 15.01 2.3 13.98 2.3zM3.42 11.28C3.96 10.38 4.68 9.39 5.4 8.59C6.93 6.88 8.72 6.3 10.52 6.3C12.31 6.3 14.11 7.06 15.91 7.73C16.58 7.33 17.16 6.66 18.47 6.66C19.41 6.66 19.95 7.24 19.95 7.91C19.86 8.99 18.51 10.74 16.36 10.74C15.55 10.74 15.01 10.52 14.38 10.2L12 12.94C14.11 13.08 16.58 13.93 18.82 15.5C20.84 17.03 22.19 19.54 23 21.25C23.09 21.61 22.73 21.74 22.37 21.61C20.84 20.8 19.72 19.9 19.18 19.18C18.87 18.73 19.27 18.28 19.18 17.66C18.96 17.12 18.38 16.67 17.48 16.31C15.46 15.5 12.76 15.28 10.29 15.32C9.98 15.41 9.84 15.59 9.62 15.86C8.05 17.74 5.58 19.77 3.78 20.3C2.89 20.66 2.08 20.71 1.54 20.66C1 20.62 0.91 20.08 1.09 19.54C1.99 17.52 4.68 15.72 6.7 14.51C8.05 13.79 9.26 13.39 10.38 13.12C11.33 12 12.31 10.79 13.44 9.71C12.31 8.99 11.06 7.96 9.71 7.73C8.5 7.55 6.93 8.54 6.61 9.44C6.39 9.93 6.75 10.2 6.39 10.56C5.58 11.1 4.46 11.55 3.78 11.64C3.38 11.68 3.29 11.55 3.42 11.28zM17.16 8.18C18.6 8.36 19.32 8.05 19.18 7.73C18.6 7.55 17.7 7.78 17.16 8.18zM8.41 15.54C6.03 16.04 3.33 17.52 2.57 18.87C2.35 19.36 2.53 19.59 2.98 19.54C4.68 19.36 6.93 17.39 8.41 15.54z', s1: 'M13.98 2.3C12.85 2.3 12.13 3.38 12.18 4.32C12.22 5.4 13.03 5.94 14.24 5.89C15.1 5.85 15.55 5.8 15.95 5.62C16.36 5.44 16.27 4.9 16.04 4.32C15.73 3.29 15.01 2.3 13.98 2.3zM3.42 11.28C3.96 10.38 4.68 9.39 5.4 8.59C6.93 6.88 8.72 6.3 10.52 6.3C12.31 6.3 14.11 7.06 15.91 7.73C16.58 7.33 17.16 6.66 18.47 6.66C19.41 6.66 19.95 7.24 19.95 7.91C19.86 8.99 18.51 10.74 16.36 10.74C15.55 10.74 15.01 10.52 14.38 10.2L12 12.94C14.11 13.08 16.58 13.93 18.82 15.5C20.84 17.03 22.19 19.54 23 21.25C23.09 21.61 22.73 21.74 22.37 21.61C20.84 20.8 19.72 19.9 19.18 19.18C18.87 18.73 19.27 18.28 19.18 17.66C18.96 17.12 18.38 16.67 17.48 16.31C15.46 15.5 12.76 15.28 10.29 15.32C9.98 15.41 9.84 15.59 9.62 15.86C8.05 17.74 5.58 19.77 3.78 20.3C2.89 20.66 2.08 20.71 1.54 20.66C1 20.62 0.91 20.08 1.09 19.54C1.99 17.52 4.68 15.72 6.7 14.51C8.05 13.79 9.26 13.39 10.38 13.12C11.33 12 12.31 10.79 13.44 9.71C12.31 8.99 11.06 7.96 9.71 7.73C8.5 7.55 6.93 8.54 6.61 9.44C6.39 9.93 6.75 10.2 6.39 10.56C5.58 11.1 4.46 11.55 3.78 11.64C3.38 11.68 3.29 11.55 3.42 11.28z' },
    monkey: { f: 'M12 5.200 9.900 2.700C9.100 1.800 8.100 1.700 7.200 2.300 5.900 3.200 5.200 4.900 5.200 6.900 3.300 5.500.200 6.400.200 9.700c0 3.900 4 5.600 6.800 2.900.7.600 1.500 1 2.300 1.200L8.300 18.900c-.3 2.200 1.100 3.700 3.700 3.700s4-1.500 3.700-3.700l-1-5.100c.8-.2 1.600-.6 2.300-1.200 2.800 2.700 6.800 1 6.800-2.900 0-3.300-3.100-4.200-5-2.800 0-2-.7-3.700-2-4.600-.9-.6-1.900-.5-2.700.4z', k: disc(8.700, 7.900, 2.350) + disc(15.300, 7.900, 2.350) + 'M5 8.900c-1.400-1.200-3.200-.8-3.200 1 0 1.900 2 2.700 3.600 1.300zM19 8.900c1.400-1.200 3.200-.8 3.200 1 0 1.900-2 2.700-3.600 1.300z' + disc(11.300, 13.100, .6) + disc(12.700, 13.100, .6), kt: 'M10.800 18.700c.7.700 1.700.7 2.400 0', over: disc(7.550, 7.500, 1.200) + disc(16.450, 7.500, 1.200) },
    game: { f: 'M7.200 5.600h9.600c3 0 4.500 2.600 5.100 6.300.6 4-.2 7.100-2.500 7.100-1.900 0-2.700-1.500-3.900-3.300h-7C7.300 17.500 6.500 19 4.600 19c-2.300 0-3.100-3.100-2.500-7.100.6-3.700 2.100-6.300 5.100-6.300z', ks: 'M8.200 8.700v4M6.200 10.700h4', k: disc(15.200, 12.200, 1.200) + disc(17.700, 9.500, 1.200) },
    sprites: { f: box(2, 2, 20, 20, 3), kt: 'M12 2v20M2 12h20', k: disc(7, 8.700, 2) + disc(17, 5.700, 2) + disc(7, 15.900, 2) + disc(17, 18.500, 2) },
    avatar: { f: disc(12, 12, 6.500), k: disc(9.700, 11, 1.150) + disc(14.300, 11, 1.150), kt: 'M9.300 14c1.600 1.700 3.800 1.700 5.400 0', s: 'M2.200 7V4.700a2.500 2.500 0 0 1 2.500-2.500H7M17 2.200h2.300a2.500 2.500 0 0 1 2.500 2.500V7M21.800 17v2.300a2.500 2.500 0 0 1-2.500 2.500H17M7 21.800H4.700a2.500 2.500 0 0 1-2.500-2.500V17' },
    cut: { f: 'M4.1,9.6L19.9,9.6Q22,9.6 22,11.7L22,19.4Q22,21.5 19.9,21.5L4.1,21.5Q2,21.5 2,19.4L2,11.7Q2,9.6 4.1,9.6ZM17.38,2.54L20.31,2Q21.1,1.86 21.25,2.64L21.52,4.12Q21.6,4.52 21.43,4.75Q21.27,4.98 20.88,5.05L16.64,5.84ZM10.1,12L10.1,16.8L14.4,14.4ZM2.22,5.36L5.38,4.77L4.64,8.06L2.79,8.4Q2.39,8.48 2.16,8.31Q1.92,8.15 1.85,7.76L1.58,6.29Q1.44,5.5 2.22,5.36ZM12.46,3.46L15.21,2.95L14.48,6.24L11.72,6.75ZM7.54,4.37L10.3,3.86L9.56,7.15L6.81,7.66ZM17.9,18.2Q17.5,18.2 17.5,18.6L17.5,19.45Q17.5,19.85 17.9,19.85L19.3,19.85Q19.7,19.85 19.7,19.45L19.7,18.6Q19.7,18.2 19.3,18.2ZM13.5,18.2Q13.1,18.2 13.1,18.6L13.1,19.45Q13.1,19.85 13.5,19.85L14.9,19.85Q15.3,19.85 15.3,19.45L15.3,18.6Q15.3,18.2 14.9,18.2ZM9.1,18.2Q8.7,18.2 8.7,18.6L8.7,19.45Q8.7,19.85 9.1,19.85L10.5,19.85Q10.9,19.85 10.9,19.45L10.9,18.6Q10.9,18.2 10.5,18.2ZM4.7,18.2Q4.3,18.2 4.3,18.6L4.3,19.45Q4.3,19.85 4.7,19.85L6.1,19.85Q6.5,19.85 6.5,19.45L6.5,18.6Q6.5,18.2 6.1,18.2Z' },
    subs: { f: box(1.8, 3.6, 20.4, 16.8, 3), ks: 'M5.800 12.200h4.400M13.800 12.200h4.400M5.800 16.200h7.400M16.800 16.200h1.400' },
    visual: { s3: 'M3 10.200v3.600M7.500 6.200v11.600M12 2.600v18.800M16.500 7.200v9.600M21 10.200v3.600' },
    song: { s: 'M5 2.500v19M12 2.500v19M19 2.500v19', f: box(2.200, 13, 5.600, 4.200, 1.500) + box(9.200, 5.200, 5.600, 4.200, 1.500) + box(16.200, 10, 5.600, 4.200, 1.500) },
    piano: { f: box(1.900, 4, 20.200, 16, 2.600), kt: 'M8.650 12v8M15.350 12v8', k: 'M6.800 4h3.700v8.200a.8.8 0 0 1-.8.8H7.600a.8.8 0 0 1-.8-.8zM13.500 4h3.700v8.200a.8.8 0 0 1-.8.8h-2.100a.8.8 0 0 1-.8-.8z' },
    look: { s: disc(12, 8.300, 5.600) + disc(7.900, 15.300, 5.600) + disc(16.100, 15.300, 5.600) },
    palette: { f: 'M12 2.300c-5.700 0-9.900 4.200-9.900 9.700s4.300 9.700 9.700 9.700c1.700 0 2.500-1 2.500-2.200 0-1.700-1.300-2.100-1.300-3.500 0-1.200 1-2 2.300-2h2.300c2.600 0 4.300-1.600 4.300-4.100C21.900 5.700 17.700 2.300 12 2.300z', k: disc(6.600, 12.400, 1.600) + disc(8.500, 7.600, 1.600) + disc(13.400, 6, 1.600) + disc(17.500, 9, 1.600) },
    title: { f: 'M2 6.500h13.500v4.300h-1.900c-.1-1.200-.7-1.700-1.900-1.700h-1v9.300c0 .9.400 1.200 1.700 1.300v1.800H5.100v-1.800c1.300-.1 1.700-.4 1.700-1.300V9.100h-1c-1.200 0-1.800.5-1.900 1.700H2zM19.200 1.500c.4 2.400 1.100 3.100 3.300 3.500-2.200.4-2.900 1.100-3.300 3.500-.4-2.400-1.100-3.100-3.300-3.500 2.200-.4 2.900-1.100 3.300-3.500zM18.600 13c.3 1.700.8 2.200 2.400 2.500-1.600.3-2.100.8-2.400 2.500-.3-1.700-.8-2.200-2.400-2.500 1.600-.3 2.100-.8 2.400-2.500z' },
    board: { f: box(1.800, 2.600, 9, 7, 2) + box(13.200, 14.400, 9, 7, 2), s: 'M10.800 6.100h3.900a3 3 0 0 1 3 3v5.300M6.300 9.600v5.300a3 3 0 0 0 3 3h3.900' },
    data: { f: 'M3.300 5.600C3.300 3.500 7.200 1.900 12 1.900s8.700 1.600 8.700 3.700v12.800c0 2.100-3.900 3.700-8.700 3.700s-8.700-1.600-8.700-3.700z', ks: 'M3.300 6c0 2.100 3.900 3.700 8.700 3.700s8.700-1.600 8.700-3.700M3.300 12.400c0 2.100 3.900 3.700 8.700 3.700s8.700-1.600 8.700-3.700' },
    disc: { f: disc(12, 12, 10.200), k: disc(12, 12, 2.500), kt: 'M12 5a7 7 0 0 1 7 7M12 19a7 7 0 0 1-7-7' },
    plugin: { f: 'M4.200 8h4.300a3 3 0 1 1 5.800 0h3.200A1.600 1.600 0 0 1 19.100 9.600v3.200a2.700 2.700 0 1 1 0 5.200v2.400A1.600 1.600 0 0 1 17.500 22H4.200a1.600 1.600 0 0 1-1.600-1.600v-3.200a2.500 2.500 0 1 0 0-4.600v-3A1.600 1.600 0 0 1 4.200 8z' },
    mail: { f: box(1.800, 4, 20.400, 16, 3), ks: 'M2.500 7.200 12 13.600l9.500-6.400' },
    person: { f: box(1.800, 3.800, 20.400, 16.400, 3), k: disc(8.200, 9.800, 2.300) + 'M4.300 16.700c.2-2.400 1.700-3.700 3.900-3.700s3.700 1.300 3.900 3.700z', kt: 'M14.800 9.500h4M14.800 13.500h4' },
    day: { f: box(2.200, 4, 19.600, 17.800, 3), s: 'M7.300 2.200v4M16.700 2.200v4', ks: 'M2.200 9.900h19.600', k: box(13.400, 13.300, 4.600, 4.600, 1) },
    torrent: { f: 'M2.600 2.800h5.900v8.700a3.500 3.500 0 0 0 7 0V2.800h5.900v8.700a9.400 9.400 0 0 1-18.800 0z', kt: 'M2.600 7.400h5.900M15.500 7.400h5.900' },
    link: { s: 'M10 14.200a4.600 4.600 0 0 0 6.500 0l3.500-3.500a4.600 4.600 0 0 0-6.500-6.500l-1.400 1.400M14 9.800a4.600 4.600 0 0 0-6.500 0L4 13.300a4.600 4.600 0 0 0 6.500 6.500l1.400-1.400' },
    key: { f: 'M7.600 10.800a5.600 5.600 0 1 0 4.900 8.300 5.600 5.600 0 0 0 .1-5.200l2-2 1.800 1.800 2.100-2.100-1.800-1.800 1.300-1.300 1.800 1.800 2.200-2.200-3.900-3.900-7.700 7.700a5.600 5.600 0 0 0-2.800-1.100z', k: disc(7, 17, 1.800) },
    half: { s: 'M12 2.800v11.400M7.300 9.700l4.700 4.700 4.700-4.700M3.600 20.500h2.600M10.700 20.500h2.600M17.800 20.500h2.600' },
    other: { f: PAGE, ks: 'M13.200 2.200v4.600a1.900 1.900 0 0 0 1.900 1.900h4.500' },
  };
  // The same table as in kinds.json; a test holds them together.
  const ENDS = {
    print: 'stl 3mf gcode amf step stp f3d scad',
    model: 'obj fbx glb gltf dae ply usd usdz max ma mb c4d vrm',
    sculpt: 'ztl zpr zbr',
    monkey: 'blend',
    game: 'unitypackage uproject uasset umap godot tscn',
    cut: 'joyproject prproj aep drp fcpbundle kdenlive veg',
    layers: 'psd psb kra krz clip csp xcf ora sai sai2 procreate afphoto mdp pdn joybrush',
    sprites: 'sprite.json sprite.png aseprite ase',
    avatar: 'character.json avatar.json scene.json',
    title: 'text.json textlook.json',
    visual: 'vis.json vispart.json waveform.json',
    look: 'cube 3dl grade.json caption.json fx.json xmp',
    palette: 'palette.json aco gpl',
    brush: 'abr brush brushset kpp bundle sut zbp gbr myb tpl brush.json paper.json',
    plugin: 'joypack vst3 mod.json plugin.json',
    picture: 'png jpg jpeg jfif webp gif bmp tif tiff heic heif avif ico dng raw cr2 cr3 nef arw exr hdr tga dds',
    vector: 'svg ai eps cdr afdesign fig sketch dxf',
    video: 'mp4 mov mkv webm avi m4v wmv 3gp mpg mpeg ts',
    subs: 'srt vtt ass ssa',
    music: 'mp3 wav flac ogg oga opus m4a aac wma aif aiff',
    song: 'flp als logicx rpp ptx cpr',
    piano: 'mid midi',
    text: 'md markdown txt rtf log org',
    page: 'doc docx odt pages wpd',
    pdf: 'pdf',
    book: 'epub mobi azw azw3 cbz cbr djvu',
    letters: 'ttf otf woff woff2',
    board: 'excalidraw excalidraw.md canvas',
    table: 'xls xlsx ods csv tsv numbers',
    slides: 'ppt pptx odp key',
    mail: 'eml msg mbox',
    person: 'vcf',
    day: 'ics',
    torrent: 'torrent',
    link: 'url webloc lnk desktop',
    key: 'pem kdbx p12 pfx asc gpg',
    data: 'db sqlite sqlite3 mdb accdb',
    disc: 'iso img vhd vhdx vmdk bak',
    packed: 'zip rar 7z tar gz tgz xz bz2 cab',
    program: 'exe msi apk aab appx dmg jar deb',
    code: 'html htm css js mjs jsx tsx json xml yaml yml toml py rs java kt c h cpp hpp cs go rb php sh ps1 bat cmd lua sql gd shader glsl ini',
    half: 'part crdownload partial download',
  };
  const kinds = new Map(Object.entries(ENDS).flatMap(([k, all]) => all.split(' ').map(e => [e, k])));
  // An ending may have two parts (`hop.sprite.json`): that one goes first.
  const ending = t => { const m = /\.(?:([a-z0-9]{1,10})\.)?([a-z0-9]{1,14})$/i.exec(t); return m ? kinds.get(`${m[1]}.${m[2]}`.toLowerCase()) || kinds.get(m[2].toLowerCase()) : ''; };
  // The kind of a file by its name's end. Several names, one a line, are one kind if they all are, otherwise "several".
  function kindOf(name, folder) {
    if (folder) return 'folder';
    const all = [...new Set(String(name || '').split('\n').map(t => t.trim()).filter(Boolean).map(t => ending(t) || 'other'))];
    return all.length > 1 ? 'several' : all[0] || 'other';
  }
  // A clip of files (`preview`: names, one a line; `folders`: which are folders; `cut`: there are more). `few`: what is shown.
  function clipFiles(c, most) {
    const all = String(c.preview || '').split('\n').map((name, i) => ({ name, dir: !!(c.folders || [])[i] })), n = all.length, dirs = all.filter(f => f.dir).length;
    const few = n > most || c.cut ? all.slice(0, Math.max(1, most - 1)) : all, rest = n - few.length;
    const of = (q, one) => q + ' ' + one + (q === 1 ? '' : 's'), words = [n - dirs ? of(n - dirs, 'file') : '', dirs ? of(dirs, 'folder') : ''].filter(Boolean).join(', ');
    return { all, few, more: c.cut ? 'and many more' : rest ? `and ${rest} more` : '', words: c.cut ? `More than ${n} files` : words };
  }
  // A whole picture of it, in the device's own gradient. It needs no style from the page, so that every page has the same.
  function fileIcon(kind, color, side) {
    const q = SHAPES[kind] || SHAPES.other, all = ramp(stops(color), 4), id = 'fi' + all.join('').replace(/[^0-9a-z]/gi, '').slice(0, 90), ink = all.length > 1 ? `url(#${id})` : all[0], dark = '#0b0a12';
    const line = (d, c, w) => d ? `<path d="${d}" style="fill:none;stroke:${c};stroke-width:${w};stroke-linecap:round;stroke-linejoin:round"/>` : '', area = (d, c) => d ? `<path d="${d}" style="fill:${c};stroke:none"/>` : '';
    return `<svg xmlns="http://www.w3.org/2000/svg" class="fi" viewBox="0 0 24 24" width="${side || 26}" height="${side || 26}" aria-hidden="true">`
      + (all.length > 1 ? `<defs><linearGradient id="${id}" gradientUnits="userSpaceOnUse" x1="2" y1="3" x2="22" y2="21">${all.map((c, i) => `<stop offset="${(i / (all.length - 1)).toFixed(3)}" stop-color="${c}"/>`).join('')}</linearGradient></defs>` : '')
      + line(q.s, ink, 2.1) + line(q.s3, ink, 2.7) + area(q.f, ink) + line(q.s1, ink, .55) + area(q.k, dark) + area(q.over, ink) + line(q.ks, dark, 1.8) + line(q.kt, dark, 1.25) + line(q.t, dark, 1.35) + '</svg>';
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

  const api = { parse, toLch, mix, ramp, stops, main, words, fill, PLAIN, kindOf, clipFiles, fileIcon, KINDS: Object.keys(SHAPES) };
  root.PortalColour = api;
  if (typeof module === 'object' && module.exports) module.exports = api;
})(typeof window === 'undefined' ? globalThis : window);
