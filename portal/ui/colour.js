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
  // f = filled, s = stroked, k = knocked out, ks = a knocked-out line, t = a thin one.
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
    solid: { f: 'M12 2 20.800 7 12 12 3.200 7zM2.600 8.700 11 13.500v8.800L3.700 18a2.200 2.200 0 0 1-1.100-1.900zM21.400 8.700 13 13.500v8.800l7.300-4.300a2.200 2.200 0 0 0 1.100-1.900z' },
    letters: { s: 'M4.900 19.300 11.200 4.500h1.600l6.300 14.800M7.300 14.200h9.400M2.700 19.300h4.700M16.600 19.300h4.700' },
    program: { f: box(2, 3.8, 20, 16.4, 3), ks: 'M2 8.700h20M12 11.200v5.300M9.500 14.100l2.500 2.500 2.500-2.500' },
    book: { f: 'M11.300 6.100C9 4.400 5.900 4 3.500 4.300A1.400 1.400 0 0 0 2.200 5.700v11.900A1.400 1.400 0 0 0 3.700 19c2.600-.200 5.400.200 7.600 1.900zM12.700 6.100C15 4.400 18.100 4 20.500 4.300a1.400 1.400 0 0 1 1.300 1.400v11.900a1.400 1.400 0 0 1-1.500 1.400c-2.600-.200-5.400.200-7.600 1.900z' },
    brush: { f: 'M21.200 2.800c-5.200 1.700-9.600 5.700-11.700 9.500l2.200 2.200c3.900-2.100 7.900-6.500 9.500-11.700zM8.500 13.500c-2.600 0-3.800 1.900-4 3.900-.1 1.300-.9 2.200-2.500 2.700 3.900 2 8.900.8 8.900-3.600a3 3 0 0 0-2.400-3z' },
    folder: { f: 'M2.300 7.300a2.700 2.700 0 0 1 2.700-2.700h3.800c.7 0 1.400.3 1.900.8l1.600 1.600H19a2.700 2.700 0 0 1 2.700 2.700v7.400a2.700 2.700 0 0 1-2.700 2.700H5a2.700 2.700 0 0 1-2.700-2.700z' },
    several: { f: 'M9.800 5h5.200L21 11v8.400a2.400 2.400 0 0 1-2.400 2.400H9.800a2.400 2.400 0 0 1-2.400-2.400v-12A2.400 2.400 0 0 1 9.800 5z', s: 'M3.800 16.700V4.600a2.400 2.400 0 0 1 2.400-2.400h7' },
    other: { f: PAGE, ks: 'M13.200 2.200v4.600a1.900 1.900 0 0 0 1.900 1.900h4.500' },
  };
  const ENDS = {
    picture: 'png jpg jpeg jfif webp gif bmp tif tiff heic heif avif ico dng raw cr2 cr3 nef arw exr hdr tga dds',
    layers: 'psd psb kra krz clip csp xcf ora sai sai2 procreate afphoto mdp pdn ase aseprite',
    vector: 'svg ai eps cdr afdesign fig sketch dxf',
    music: 'mp3 wav flac ogg oga opus m4a aac wma aif aiff mid midi flp als',
    video: 'mp4 mov mkv webm avi m4v wmv 3gp mpg mpeg ts prproj aep drp',
    text: 'md markdown txt rtf log srt vtt org excalidraw',
    page: 'doc docx odt pages wpd',
    pdf: 'pdf',
    code: 'html htm css js mjs jsx tsx json xml yaml yml toml py rs java kt c h cpp hpp cs go rb php sh ps1 bat cmd lua sql gd shader glsl ini',
    table: 'xls xlsx ods csv tsv numbers',
    slides: 'ppt pptx odp key',
    packed: 'zip rar 7z tar gz tgz xz bz2 iso cab',
    solid: 'obj fbx stl blend ztl zpr zbr glb gltf 3mf dae ply usd usdz max ma mb c4d step stp',
    letters: 'ttf otf woff woff2',
    program: 'exe msi apk aab appx dmg jar deb',
    book: 'epub mobi azw azw3 cbz cbr djvu',
    brush: 'abr brush brushset kpp bundle sut zbp gbr myb tpl',
  };
  const kinds = new Map(Object.entries(ENDS).flatMap(([k, all]) => all.split(' ').map(e => [e, k])));
  // The kind of a file by its name's end. Several names, one a line, are one kind if they all are, otherwise "several".
  function kindOf(name, folder) {
    if (folder) return 'folder';
    const all = [...new Set(String(name || '').split('\n').map(t => t.trim()).filter(Boolean).map(t => kinds.get((/\.([a-z0-9]{1,10})$/i.exec(t) || ['', ''])[1].toLowerCase()) || 'other'))];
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
      + line(q.s, ink, 2.1) + area(q.f, ink) + area(q.k, dark) + area(q.over, ink) + line(q.ks, dark, 1.8) + line(q.t, dark, 1.35) + '</svg>';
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
