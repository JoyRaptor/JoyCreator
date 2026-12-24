// stamp_skip_check.js: L6-b on the GPU, headless (Edge + SwiftShader, as stamp_pass_check.js).
// A stamp's empty pixels are skipped (u_tightTip, jb_dab.vert jb_tightBox). The stroke buffer with the skip on must be byte for
// byte the one with it off, over the Unibrush shapes that use it and random tips: every profile, quads and circles, corners,
// thinness from round to razor, fade, anchor, grain, scale, far from the document's origin.
//   CONTROL: a box half as big must differ in a third of the cases that skip anything (a tiny tip is all edge), so the comparison can fail.
//   USE: thin tips must really skip most of their square, or the check proves nothing about the speed.
// Run: NODE_PATH=<bundled node_modules> node stamp_skip_check.js
const fs = require('fs'), path = require('path');
const root = path.join(__dirname, '..', 'shaders');
const src = name => fs.readFileSync(path.join(root, name), 'utf8').replace(/\r\n/g, '\n').replace(/^\s*#include\s+"([^"]+)"[^\n]*$/gm,
  (_, child) => src(path.posix.join(path.posix.dirname(name), child)));
const once = (s, a, b) => { if (s.split(a).length !== 2) throw Error('Expected one place: ' + a); return s.replace(a, b); };
(async () => {
  const vert = src('jb_dab.vert'), frag = src('jb_dab.frag');
  const small = once(vert, 'vec2 limit = axes * (reach + ', 'vec2 limit = 0.5 * axes * (reach + ');
  const count = once(frag, 'float d = jb_contactCoverage();', 'float d = 1.0;');
  const { chromium } = require('playwright-core');
  const browser = await chromium.launch({ executablePath: process.env.CHROME || 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
    args: ['--use-angle=swiftshader', '--enable-unsafe-swiftshader'] });
  try {
    const page = await browser.newPage();
    const out = await page.evaluate(({ vert, frag, small, count, CASES }) => {
      const gl = document.createElement('canvas').getContext('webgl2');
      if (!gl || !gl.getExtension('EXT_color_buffer_float')) throw Error('Float WebGL2 required');
      gl.getExtension('EXT_float_blend');
      const sh = (t, s) => { const x = gl.createShader(t); gl.shaderSource(x, s); gl.compileShader(x); if (!gl.getShaderParameter(x, gl.COMPILE_STATUS)) throw Error(gl.getShaderInfoLog(x)); return x; };
      const prog = (v, f) => { const p = gl.createProgram(); gl.attachShader(p, sh(gl.VERTEX_SHADER, v)); gl.attachShader(p, sh(gl.FRAGMENT_SHADER, f)); gl.linkProgram(p); if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw Error(gl.getProgramInfoLog(p)); return p; };
      const real = prog(vert, frag), tooSmall = prog(small, frag), counter = prog(vert, count);
      let seed = 7; const rnd = () => (seed = (seed * 1664525 + 1013904223) >>> 0) / 4294967296;
      const pick = a => a[Math.floor(rnd() * a.length)];
      const P = 64, px = new Uint8Array(P * P * 4);
      for (let i = 0; i < P * P; i++) { const h = rnd(); px[i * 4] = 118 + 20 * rnd(); px[i * 4 + 1] = 118 + 20 * rnd(); px[i * 4 + 2] = h * 255; px[i * 4 + 3] = h * h * 255; }
      for (let unit = 0; unit < 5; unit++) {
        gl.activeTexture(gl.TEXTURE0 + unit); gl.bindTexture(gl.TEXTURE_2D, gl.createTexture());
        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, P, P, 0, gl.RGBA, gl.UNSIGNED_BYTE, px);
        for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR], [gl.TEXTURE_WRAP_S, gl.REPEAT], [gl.TEXTURE_WRAP_T, gl.REPEAT]]) gl.texParameteri(gl.TEXTURE_2D, k, v);
      }
      const N = 256, FL = 39;
      gl.bindVertexArray(gl.createVertexArray());
      gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
      gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW);
      gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
      gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
      let off = 0;
      for (const [loc, n] of [[1, 4], [2, 2], [4, 2], [5, 4], [6, 4], [7, 1], [8, 2], [9, 4], [10, 4], [11, 4], [12, 4], [13, 4]]) {
        gl.enableVertexAttribArray(loc); gl.vertexAttribPointer(loc, n, gl.FLOAT, false, FL * 4, off); gl.vertexAttribDivisor(loc, 1); off += n * 4;
      }
      if (off !== FL * 4) throw Error('layout ' + off);
      function render(p, c, skip) {
        const t = gl.createTexture(); gl.activeTexture(gl.TEXTURE7); gl.bindTexture(gl.TEXTURE_2D, t); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA32F, N, N, 0, gl.RGBA, gl.FLOAT, null);
        const fb = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, fb); gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, t, 0);
        gl.viewport(0, 0, N, N); gl.clearColor(0, 0, 0, 0); gl.clear(gl.COLOR_BUFFER_BIT);
        gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, p === counter ? gl.ONE : gl.ONE_MINUS_SRC_ALPHA);
        gl.useProgram(p);
        const u = n => gl.getUniformLocation(p, n), f = (n, v) => gl.uniform1f(u(n), v), i = (n, v) => gl.uniform1i(u(n), v);
        i('u_tightTip', skip ? 1 : 0); gl.uniform2f(u('u_tileOrigin'), c.ox, c.oy); f('u_tileSize', N); f('u_scale', c.scale);
        f('u_aspect', 0); f('u_corner', c.corner); f('u_taper', c.taper); f('u_hardness', 0.8); f('u_minPx', c.minPx);
        i('u_tipProfile', c.profile); i('u_tipProfileB', c.profileB);
        for (const s of ['', 'B']) { const lut = new Float32Array(256); for (let k = 0; k < 256; k++) lut[k] = 1 - 0.7 * k / 255; gl.uniform4fv(u('u_tipProfileLut' + s), lut); }
        i('u_tipGrain', 0); i('u_paperSurface', 1); i('u_paperFluid', 2); i('u_sampleMasks', 3); i('u_dualMask', 4); i('u_dualMode', c.dual); f('u_dualInvPeriod', 0.3);
        f('u_tipGrainPitchPx', c.tipGrain ? 1.5 : 0); f('u_tipEdge', 0.2); f('u_tipTiltGradient', 0.5); f('u_tipRadial', 0.1);
        f('u_paperGrainPitchPx', c.paper ? 1 : 0); f('u_paperInfluence', 0.8); f('u_paperDirectional', 0.5); f('u_paperEdge', 0.2); f('u_paperTiltGradient', 0.6); f('u_paperRadial', 0.05);
        f('u_paperSize', P); f('u_paperTexelPx', 1.5); f('u_paperHexTexels', 16); f('u_paperSlopeRange', 0.1); f('u_paperHeightMean', 0.5);
        gl.uniform3f(u('u_stampBaseColor'), 0.2, 0.4, 0.6);
        gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(c.dabs.flat()), gl.STREAM_DRAW); gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, c.dabs.length);
        const got = new Float32Array(N * N * 4); gl.readPixels(0, 0, N, N, gl.RGBA, gl.FLOAT, got);
        gl.deleteFramebuffer(fb); gl.deleteTexture(t); return got;
      }
      const SQ = [-1, -1, 1, -1, 1, 1, -1, 1], RA = [-1, -1, 1, -.4, 1, 1, -1, .4];
      function make(o) {
        const c = { name: '', corner: 2, taper: 0, minPx: 1, profile: 1, profileB: 0, dual: 0, tipGrain: false, paper: false, scale: 1, ox: 0, oy: 0, radius: 60, aspect: .7, hardness: 1,
          quad: SQ, meta: [.1, 1, 0, 4], fade: 0, anchor: 0, n: 40, step: 3, live: 1, ...o };
        c.dabs = [];
        for (let k = 0; k < c.n; k++) {
          const x = c.ox + (40 + k * c.step + rnd()) / c.scale, y = c.oy + (128 + 50 * Math.sin(k * .11) + rnd()) / c.scale;
          const q = c.randomQuad ? c.quad.map(v => v * (.3 + .7 * rnd())) : c.quad;
          c.dabs.push([x, y, c.radius * (.5 + .5 * rnd()) / c.scale, c.turn === undefined ? rnd() * 6.3 : c.turn, .3 + .6 * rnd(), .5 + .5 * rnd(), .8, .6,
            c.aspect, c.hardness, .7, .8, c.anchor, rnd(), Math.cos(k), Math.sin(k), c.live, c.fade, 1.5, ...q, ...c.meta, 0, 0, 0, 0, 0, 0, 0, 0]);
        }
        return c;
      }
      const list = [
        make({ name: 'nib', aspect: .7 }), make({ name: 'flat', aspect: .8, hardness: .9, profile: 0, meta: [.15, 1, 0, 4] }),
        make({ name: 'ribbon', aspect: .9, hardness: .9, profile: 0, quad: RA, meta: [.15, .7, .5, 4], fade: .7 }),
        make({ name: 'chalk', aspect: .25, tipGrain: true, paper: true, meta: [.2, 1, 0, 4] }),
        make({ name: 'calligraphy', aspect: .85, meta: [0, 1, 0, 4] }), make({ name: 'circle', aspect: 0, meta: [1, 1, 0, 5] }),
        make({ name: 'razor', aspect: 1, radius: 40 }), make({ name: 'turned to the axes', aspect: .8, turn: 0 }),
        make({ name: 'far away', aspect: .8, ox: 65536, oy: -131072 }), make({ name: 'left alone: bell curve', profile: 4 }),
        make({ name: 'left alone: drawn curve', profile: 5 }), make({ name: 'left alone: taper', taper: .4 }),
        make({ name: 'left alone: dual', dual: 2 }), make({ name: 'left alone: razor square that overflows', meta: [0, 0, 0, 0], corner: 16, aspect: 1, scale: .5, profile: 2, hardness: .5, anchor: -.6, tipGrain: true }),
        make({ name: 'left alone: legacy', live: 0, meta: [0, 0, 0, 0] }),
      ];
      for (let k = 0; k < (+(CASES) || 400); k++) {
        const quadOn = rnd() < .7, tri = rnd() < .2;
        list.push(make({ name: 'random ' + k, aspect: pick([0, .1, .5, .8, .95, 1, -.3, -.7, -.9, -1]), hardness: pick([0, .5, .9, 1]), minPx: pick([.5, 1, 3]),
          profile: Math.floor(rnd() * 6), profileB: Math.floor(rnd() * 6), corner: pick([.6, 1, 2, 4, 16]), fade: pick([0, .6]), anchor: pick([0, 0, -.6, .5]),
          tipGrain: rnd() < .3, paper: rnd() < .3, scale: pick([.5, 1, 1, 2, 8]), radius: pick([2, 7, 20, 60]), taper: rnd() < .1 ? .5 : 0,
          ox: pick([0, 0, 255.5, -4096, 40000]), oy: pick([0, -256, 8192]), n: 24, step: 6, randomQuad: rnd() < .5, quad: tri ? [-1, -1, 1, -1, 0, 1, 0, 0] : pick([SQ, RA]),
          meta: quadOn ? [pick([0, .1, .5, 1]), pick([.4, .7, 1]), pick([0, 0, .5, 1]), tri ? 3 : 4] : [0, 0, 0, 0] }));
      }
      const res = { cases: list.length, wrong: [], control: 0, skipped: {}, used: 0 };
      const same = (a, b) => { const x = new Uint32Array(a.buffer), y = new Uint32Array(b.buffer); let n = 0; for (let i = 0; i < x.length; i++) if (x[i] !== y[i]) n++; return n; };
      const total = a => { let s = 0; for (let i = 3; i < a.length; i += 4) s += a[i]; return s; };
      for (const c of list) {
        const plain = render(real, c, false), n = same(plain, render(real, c, true));
        if (n) res.wrong.push(c.name + ': ' + n + ' ' + JSON.stringify({ ...c, dabs: undefined }));
        if (same(plain, render(tooSmall, c, true))) res.control++;
        const part = 1 - total(render(counter, c, true)) / total(render(counter, c, false));
        if (part > 0) res.used++;
        if (!c.name.startsWith('random')) res.skipped[c.name] = Math.round(part * 1000) / 10;
      }
      res.glError = gl.getError();
      return res;
    }, { vert, frag, small, count, CASES: process.env.CASES });
    console.log(JSON.stringify(out, null, 1));
    const fails = [];
    if (out.wrong.length) fails.push(out.wrong.length + ' cases differ');
    if (!(out.control > out.used / 3)) fails.push('CONTROL: a box too small went unseen (' + out.control + ')');
    for (const n of ['nib', 'flat', 'ribbon']) if (!(out.skipped[n] > 60)) fails.push(n + ' skips only ' + out.skipped[n] + ' %');
    for (const [n, v] of Object.entries(out.skipped)) if (n.startsWith('left alone') && v !== 0) fails.push(n + ' was skipped');
    if (out.glError) fails.push('glError ' + out.glError);
    if (fails.length) { console.error('FAILED: ' + fails.join('; ')); process.exitCode = 1; } else console.log('stamp_skip_check: all pass, the control fails as it must');
  } finally { await browser.close(); }
})().catch(error => { console.error(error.stack || error.message); process.exitCode = 1; });
