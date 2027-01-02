/* VisLab engine, web host (WebGL2).
 *
 * The SAME shader files and the SAME scene JSON run in the Android host
 * (app/src/main/java/com/fadcam/vislab). Keep this file and that one structurally in step:
 * same pass order, same fixed 60 Hz simulation tick, same parameter packing.
 *
 * Frame order:
 *   1. sound -> Audio uniform block + spectrum / wave / history textures
 *   2. living layers (particles, slime, reaction-diffusion) step on a fixed 1/60 s tick
 *   3. ECHO: last frame warped + faded becomes this frame's canvas (if the scene has echo)
 *   4. layers draw in order, every one with ONE, ONE_MINUS_SRC_ALPHA (premultiplied)
 *   5. bloom (dual filter, half resolution down)
 *   6. FINISH: lens, glitch, film, colour, framing, background -> the screen
 */
(function (global) {
  'use strict';

  const PRECISION = 'precision highp float;\nprecision highp int;\nprecision highp sampler2D;\n';
  const TICK = 1 / 60;
  const NB = 128, NW = 512, NH = 64;
  const LAND_ROWS = 1024, LAND_LEVELS = 8, LAND_STEP = 0.5;   // the song's last eight and a half minutes, as Land.java keeps them

  function srgbToLinear(c) { return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4); }
  function hexToLinear(hex) {
    let h = String(hex || '#000000').replace('#', '');
    if (h.length === 3) h = h.split('').map((x) => x + x).join('');
    const n = parseInt(h.slice(0, 6), 16) || 0;
    return [srgbToLinear(((n >> 16) & 255) / 255), srgbToLinear(((n >> 8) & 255) / 255), srgbToLinear((n & 255) / 255)];
  }
  function clamp(v, a, b) { return v < a ? a : v > b ? b : v; }
  const SLOT_AXIS = { x: 0, y: 1, z: 2, w: 3 };

  /** Resolve a knob to its number this frame: base + sum(signal * amount * range). */
  function evalKnob(def, raw, signals, react) {
    let base, mod = null;
    if (raw === undefined || raw === null) base = def.def;
    else if (typeof raw === 'object') { base = raw.v !== undefined ? raw.v : def.def; mod = raw.mod || null; }
    else base = raw;
    base = Number(base);
    if (mod && signals) {
      const range = (def.max !== undefined && def.min !== undefined) ? (def.max - def.min) : 1;
      for (const k in mod) {
        const s = signals[k];
        if (s !== undefined) base += s * mod[k] * range * (react === undefined ? 1 : react);
      }
      if (def.min !== undefined) base = clamp(base, def.min - (def.max - def.min), def.max + (def.max - def.min));
    }
    return base;
  }

  /**
   * The land the song has made: loudness and bands, averaged over each half second of the last 512 s, newest first,
   * and under that the same again seven times, each smoother than the one above. Every copy looks only backwards from
   * its moment, so what has been made never changes. Parts that roll past (Snow mountains) read it with land() in
   * common.glsl. Before the song began it holds a quiet, made-up past, so a look never starts flat.
   * Same as vislab/audio/Land.java.
   */
  class Land {
    constructor() {
      this.rows = new Float32Array(LAND_ROWS * LAND_LEVELS * 4);
      this.sum = [0, 0, 0, 0]; this.held = 0;
      for (let k = 0; k < LAND_ROWS; k++) Land.before(k, this.rows, k * 4);
      this._smooth();
    }

    /** Each level from the one above it, with steps twice as long: a quarter, a half, a quarter, going back in time. */
    _smooth() {
      const a = this.rows, line = LAND_ROWS * 4, last = LAND_ROWS - 1;
      for (let l = 1; l < LAND_LEVELS; l++) {
        const from = (l - 1) * line, to = l * line, s = 1 << (l - 1);
        for (let k = 0; k < LAND_ROWS; k++) {
          const b = Math.min(k + s, last) * 4, c = Math.min(k + 2 * s, last) * 4;
          for (let i = 0; i < 4; i++) a[to + k * 4 + i] = 0.25 * a[from + k * 4 + i] + 0.5 * a[from + b + i] + 0.25 * a[from + c + i];
        }
      }
      this.fresh = true;       // the picture of it has to be sent again
    }

    /** What row `k` rows before the song's start held: slow hills of sound, always the same. */
    static before(k, out, o) {
      const w = (a, b) => 0.5 + 0.5 * Math.sin(k * a + b);
      out[o] = 0.24 + 0.3 * w(0.37, 1.0) * w(0.11, 4.0);
      out[o + 1] = 0.22 + 0.3 * w(0.29, 2.6) * w(0.13, 0.7);
      out[o + 2] = 0.2 + 0.26 * w(0.43, 5.1) * w(0.17, 2.2);
      out[o + 3] = 0.22 + 0.42 * w(0.19, 0.4) * w(0.071, 1.9);
    }

    hear(f, dt) {
      let left = Math.max(0, Math.min(2, dt));
      const v = [f.bass, f.mid, f.high, f.level];
      while (left > 0) {
        const d = Math.min(left, LAND_STEP - this.held);
        for (let i = 0; i < 4; i++) this.sum[i] += v[i] * d;
        this.held += d; left -= d;
        if (this.held >= LAND_STEP - 1e-6) {
          this.rows.copyWithin(4, 0, (LAND_ROWS - 1) * 4);
          for (let i = 0; i < 4; i++) this.rows[i] = this.sum[i] / this.held;
          this.sum = [0, 0, 0, 0]; this.held = 0;
          this._smooth();
        }
      }
    }
  }

  class VisEngine {
    constructor(gl, assets) {
      this.gl = gl;
      this.assets = assets;              // { shaders: {file: src}, types: {...} }
      this.types = assets.types.types;
      this.programs = new Map();
      this.layerState = new Map();       // runtime state per layer object
      this.travel = new WeakMap();        // speeds with a music link: distance so far, per knob holder
      this.time = 0;
      this.frame = 0;
      this.scene = null;
      this.renderScale = 1;
      this.w = 0; this.h = 0;
      this.stats = { ms: 0 };
      this.errors = [];
      this.land = new Land();
      this.score = new global.VisScore.Score();
      this.heardMap = new global.VisScore.SongMap();   // what has been heard so far
      this.song = null; this.songNow = null; this.ahead = 0; this.loop = 0; this.shift = 0; this.changing = false;
      this._initGl();
    }

    // ------------------------------------------------------------------ GL setup
    _initGl() {
      const gl = this.gl;
      this.extFloat = gl.getExtension('EXT_color_buffer_float');
      this.extHalf = this.extFloat ? null : gl.getExtension('EXT_color_buffer_half_float');
      gl.getExtension('OES_texture_float_linear');
      this.hdrFormat = (this.extFloat || this.extHalf) ? { internal: gl.RGBA16F, type: gl.HALF_FLOAT } : { internal: gl.RGBA8, type: gl.UNSIGNED_BYTE };
      this.stateFormat = this.extFloat ? { internal: gl.RGBA32F, type: gl.FLOAT } : this.hdrFormat;
      this.vao = gl.createVertexArray();
      this.ubo = gl.createBuffer();
      this.uboData = new Float32Array(32);
      gl.bindBuffer(gl.UNIFORM_BUFFER, this.ubo);
      gl.bufferData(gl.UNIFORM_BUFFER, this.uboData.byteLength, gl.DYNAMIC_DRAW);
      gl.bindBufferBase(gl.UNIFORM_BUFFER, 0, this.ubo);
      this.texSpec = this._dataTex(NB, 1, gl.RGBA16F, gl.RGBA);
      this.texWave = this._dataTex(NW, 1, gl.RGBA16F, gl.RGBA);
      this.texHist = this._dataTex(NB, NH, gl.R16F, gl.RED);
      this.texLand = this._dataTex(LAND_ROWS, LAND_LEVELS, gl.RGBA16F, gl.RGBA);
      this.texScore = this._dataTex(global.VisScore.Score.COLS, global.VisScore.Score.ROWS, gl.RGBA32F, gl.RGBA);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
      this.specData = new Float32Array(NB * 4);
      this.waveData = new Float32Array(NW * 4);
      this.paramBuf = new Float32Array(48);
      this.palBuf = new Float32Array(15);
    }

    _dataTex(w, h, internal, format) {
      const gl = this.gl;
      const t = gl.createTexture();
      gl.bindTexture(gl.TEXTURE_2D, t);
      gl.texImage2D(gl.TEXTURE_2D, 0, internal, w, h, 0, format, gl.FLOAT, null);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
      t._w = w; t._h = h; t._internal = internal; t._format = format;
      return t;
    }

    _shaderSrc(name) {
      const s = this.assets.shaders[name];
      if (s === undefined) throw new Error('missing shader ' + name);
      return s;
    }

    _compile(type, name, defines) {
      const gl = this.gl;
      const src = '#version 300 es\n' + PRECISION + (defines || '') + this._shaderSrc('common.glsl') + '\n#line 1\n' + this._shaderSrc(name);
      const sh = gl.createShader(type);
      gl.shaderSource(sh, src);
      gl.compileShader(sh);
      if (!gl.getShaderParameter(sh, gl.COMPILE_STATUS)) {
        const log = gl.getShaderInfoLog(sh);
        gl.deleteShader(sh);
        throw new Error(name + ': ' + log);
      }
      return sh;
    }

    /** `defines`: lines put ahead of the fragment shader to build a smaller variant of it. */
    program(vert, frag, defines) {
      const key = vert + '|' + frag + (defines ? '|' + defines : '');
      let p = this.programs.get(key);
      if (p) { if (p.error) throw p.error; return p; }
      try { return this._link(key, vert, frag, defines); } catch (e) { this.programs.set(key, { error: e }); throw e; }
    }

    _link(key, vert, frag, defines) {
      let p;
      const gl = this.gl;
      const prog = gl.createProgram();
      gl.attachShader(prog, this._compile(gl.VERTEX_SHADER, vert));
      gl.attachShader(prog, this._compile(gl.FRAGMENT_SHADER, frag, defines));
      gl.linkProgram(prog);
      if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) throw new Error(key + ' link: ' + gl.getProgramInfoLog(prog));
      const block = gl.getUniformBlockIndex(prog, 'Audio');
      if (block !== gl.INVALID_INDEX && block !== 0xffffffff) gl.uniformBlockBinding(prog, block, 0);
      p = { prog, loc: new Map(), name: key };
      this.programs.set(key, p);
      return p;
    }

    _u(p, name) {
      let l = p.loc.get(name);
      if (l === undefined) { l = this.gl.getUniformLocation(p.prog, name); p.loc.set(name, l); }
      return l;
    }

    /** Bind a program and the standard per-draw uniforms every shader may read. */
    _use(p, opts) {
      const gl = this.gl;
      gl.useProgram(p.prog);
      let unit = 0;
      const bindTex = (name, tex) => {
        const l = this._u(p, name);
        if (l === null) return;
        gl.activeTexture(gl.TEXTURE0 + unit);
        gl.bindTexture(gl.TEXTURE_2D, tex);
        gl.uniform1i(l, unit);
        unit++;
      };
      bindTex('uSpec', this.texSpec);
      bindTex('uWave', this.texWave);
      bindTex('uHist', this.texHist);
      bindTex('uLand', this.texLand);
      bindTex('uScore', this.texScore);
      if (opts.tex) for (const k in opts.tex) bindTex(k, opts.tex[k]);
      let l;
      if ((l = this._u(p, 'uLandNow')) !== null) gl.uniform2f(l, this.land.held, 1);
      if ((l = this._u(p, 'uScoreNow')) !== null) {
        const s = this.score, now = s.now, S = global.VisScore.Score;
        gl.uniform4f(l, now - s.slot * S.SLOT, now - Math.floor(now / S.HALF + 1e-6) * S.HALF, 1 - this.ahead * this.ahead * (3 - 2 * this.ahead), now + this.shift);
      }
      if ((l = this._u(p, 'uP')) !== null) gl.uniform4fv(l, opts.params || this.paramBuf);
      if ((l = this._u(p, 'uPal[0]')) !== null) gl.uniform3fv(l, opts.pal || this.palBuf);
      if ((l = this._u(p, 'uPx')) !== null) gl.uniform1f(l, opts.px);
      if ((l = this._u(p, 'uLookPx')) !== null) gl.uniform1f(l, opts.px * this.lookScale);   // what uPx would be at 720 lines
      // Where a layer sits (moved / sized / turned); everything else as drawn.
      if ((l = this._u(p, 'uView')) !== null) gl.uniform4fv(l, opts.view || [0, 0, 0, 0]);
      if ((l = this._u(p, 'uSeed')) !== null) gl.uniform1f(l, opts.seed || 0);
      if ((l = this._u(p, 'uAdd')) !== null) gl.uniform1f(l, opts.add === undefined ? 1 : opts.add);
      if ((l = this._u(p, 'uOpacity')) !== null) gl.uniform1f(l, opts.opacity === undefined ? 1 : opts.opacity);
      if (opts.uniforms) {
        for (const k in opts.uniforms) {
          const v = opts.uniforms[k];
          const ul = this._u(p, k);
          if (ul === null) continue;
          if (typeof v === 'number') gl.uniform1f(ul, v);
          else if (v.length === 2) gl.uniform2fv(ul, v);
          else if (v.length === 3) gl.uniform3fv(ul, v);
          else gl.uniform4fv(ul, v);
        }
      }
    }

    // ------------------------------------------------------------------ targets
    _target(w, h, fmt, attachments, filter) {
      const gl = this.gl;
      const fb = gl.createFramebuffer();
      gl.bindFramebuffer(gl.FRAMEBUFFER, fb);
      const texs = [];
      for (let i = 0; i < (attachments || 1); i++) {
        const t = gl.createTexture();
        gl.bindTexture(gl.TEXTURE_2D, t);
        gl.texImage2D(gl.TEXTURE_2D, 0, fmt.internal, w, h, 0, gl.RGBA, fmt.type, null);
        const f = filter === false ? gl.NEAREST : gl.LINEAR;
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, f);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, f);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
        gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0 + i, gl.TEXTURE_2D, t, 0);
        texs.push(t);
      }
      if (texs.length > 1) gl.drawBuffers(texs.map((_, i) => gl.COLOR_ATTACHMENT0 + i));
      const st = gl.checkFramebufferStatus(gl.FRAMEBUFFER);
      if (st !== gl.FRAMEBUFFER_COMPLETE) throw new Error('framebuffer incomplete ' + st + ' ' + w + 'x' + h);
      gl.bindFramebuffer(gl.FRAMEBUFFER, null);
      return { fb, tex: texs[0], texs, w, h };
    }

    _free(t) {
      if (!t) return;
      const gl = this.gl;
      gl.deleteFramebuffer(t.fb);
      for (const x of t.texs) gl.deleteTexture(x);
    }

    _bindTarget(t) {
      const gl = this.gl;
      if (t) { gl.bindFramebuffer(gl.FRAMEBUFFER, t.fb); gl.viewport(0, 0, t.w, t.h); }
      else { gl.bindFramebuffer(gl.FRAMEBUFFER, null); gl.viewport(0, 0, this.outW, this.outH); }
    }

    _clear(t) {
      const gl = this.gl;
      this._bindTarget(t);
      gl.disable(gl.BLEND);
      gl.clearColor(0, 0, 0, 0);
      gl.clear(gl.COLOR_BUFFER_BIT);
    }

    _ensureTargets(w, h) {
      if (w === this.w && h === this.h && this.main) return;
      this.w = w; this.h = h;
      for (const k of ['main', 'echoA', 'echoB', 'half']) { this._free(this[k]); this[k] = null; }
      (this.bloom || []).forEach((t) => this._free(t));
      this.main = this._target(w, h, this.hdrFormat);
      this.half = this._target(Math.max(1, w >> 1), Math.max(1, h >> 1), this.hdrFormat);
      this.bloom = [];
      let bw = Math.max(1, w >> 1), bh = Math.max(1, h >> 1);
      for (let i = 0; i < 8; i++) {
        this.bloom.push(this._target(bw, bh, this.hdrFormat));
        bw = Math.max(1, bw >> 1); bh = Math.max(1, bh >> 1);
      }
      this.echoA = null; this.echoB = null;
      // Living layers sized to the frame rebuild on the next step.
      for (const st of this.layerState.values()) { if (st.resize) st.resize(); }
    }

    // ------------------------------------------------------------------ scene
    setScene(scene) {
      this.scene = scene;
      for (const st of this.layerState.values()) if (st.free) st.free();
      this.layerState = new Map();
      this.echoFresh = true;
    }

    /** Throw away all memory (particles, trails, echo) so the next frame starts clean. */
    reset() {
      for (const st of this.layerState.values()) if (st.free) st.free();
      this.layerState = new Map();
      this.echoFresh = true;
    }

    _palette(layer) {
      // The brand lock wins over everything; then a layer's own colours; then the look's.
      const stops = (this.brandPalette) || (layer && layer.palette) || (this.scene && this.scene.palette) || ['#000000', '#333333', '#777777', '#bbbbbb', '#ffffff'];
      const out = new Float32Array(15);
      for (let i = 0; i < 5; i++) {
        const c = hexToLinear(stops[Math.min(i, stops.length - 1)]);
        out[i * 3] = c[0]; out[i * 3 + 1] = c[1]; out[i * 3 + 2] = c[2];
      }
      return out;
    }

    /** Pack a knob set into uP[12]; returns {params, values} where values holds host knobs too. */
    _pack(defList, raw, signals, react) {
      const params = new Float32Array(48);
      const values = {};
      for (const d of defList) {
        const r = raw ? raw[d.id] : undefined;
        const v = evalKnob(d, r, signals, react);
        values[d.id] = v;
        if (d.slot) {
          const idx = parseInt(d.slot, 10) * 4 + SLOT_AXIS[d.slot[d.slot.length - 1]];
          params[idx] = d.rate && signals && r && typeof r === 'object' && r.mod ? this._travelled(raw, d, r, v) : v;
        }
      }
      return { params, values };
    }

    // A speed with a music link ("rate" in types.json): the shader works out TIME x speed, which
    // jumps by the whole elapsed time whenever the speed changes (the Spiral Banner spun whole
    // turns on each kick). Keep the distance travelled and hand the shader distance / TIME, so its
    // TIME x speed comes out as that distance: the beat speeds it up, smoothly. Same as KnobSet.
    _travelled(holder, d, r, v) {
      const t = this.time;
      let m = this.travel.get(holder);
      if (!m) { m = {}; this.travel.set(holder, m); }
      let k = m[d.id];
      if (!k || t < k.at) k = m[d.id] = { dist: Number(r.v !== undefined ? r.v : d.def) * t, at: t };   // as if always at its own speed
      else { k.dist += v * (t - k.at); k.at = t; }
      return t > 1e-3 ? k.dist / t : v;
    }

    // ------------------------------------------------------------------ sound
    _uploadAudio(f, dt, punch) {
      const gl = this.gl;
      const u = this.uboData;
      u.set([f.bass, f.low, f.mid, f.high], 0);
      u.set([f.air, f.level, f.voice, f.bright], 4);
      u.set([f.kick, f.snare, f.hat, f.beat], 8);
      u.set([this.time, dt, f.beatPhase, f.barPhase], 12);
      u.set([f.bassAcc, f.levelAcc, f.energy, punch], 16);
      const m = Math.min(this.w, this.h);
      u.set([this.w, this.h, this.w / m, this.h / m], 20);
      const sh = f.shocks || [];
      for (let i = 0; i < 8; i++) u[24 + i] = sh[i] !== undefined ? sh[i] : 99;
      gl.bindBuffer(gl.UNIFORM_BUFFER, this.ubo);
      gl.bufferSubData(gl.UNIFORM_BUFFER, 0, u);
    }

    _uploadTextures(f) {
      const gl = this.gl;
      const s = this.specData, w = this.waveData;
      for (let i = 0; i < NB; i++) { s[i * 4] = f.spec[i]; s[i * 4 + 1] = f.peak[i]; s[i * 4 + 2] = f.raw[i]; s[i * 4 + 3] = 0; }
      for (let i = 0; i < NW; i++) { w[i * 4] = f.waveL[i]; w[i * 4 + 1] = f.waveR[i]; w[i * 4 + 2] = 0; w[i * 4 + 3] = 0; }
      gl.bindTexture(gl.TEXTURE_2D, this.texSpec);
      gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, NB, 1, gl.RGBA, gl.FLOAT, s);
      gl.bindTexture(gl.TEXTURE_2D, this.texWave);
      gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, NW, 1, gl.RGBA, gl.FLOAT, w);
      gl.bindTexture(gl.TEXTURE_2D, this.texHist);
      gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, NB, NH, gl.RED, gl.FLOAT, f.hist);
      if (this.land.fresh) {
        gl.bindTexture(gl.TEXTURE_2D, this.texLand);
        gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, LAND_ROWS, LAND_LEVELS, gl.RGBA, gl.FLOAT, this.land.rows);
        this.land.fresh = false;
      }
      if (this.score.fresh) {
        const S = global.VisScore.Score;
        gl.bindTexture(gl.TEXTURE_2D, this.texScore);
        gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, S.COLS, S.ROWS, gl.RGBA, gl.FLOAT, this.score.rows);
        this.score.fresh = false;
      }
    }

    /** A host that hears more often than it draws feeds the land itself; otherwise render() does. */
    hearLand(f, dt) {
      this.landFed = true;
      this.land.hear(f, dt);
      this.heardMap.hear(f, dt);
    }

    /**
     * A recorded song whose map is known to its end, and a function that says where it is (seconds); null = only what is
     * heard. `slowly`: the look is already running, so the view turns to face what is coming instead of leaping there.
     * `loop`: the song goes round, one turn is so many seconds.
     */
    setSong(map, now, slowly, loop) {
      const was = (this.song ? this.songNow() : this.heardMap.time) + this.shift;
      this.song = map; this.songNow = now; this.loop = loop || 0;
      this.changing = !!(map && slowly);
      if (!this.changing) this.ahead = map ? 1 : 0;
      this.shift = slowly ? was - (map ? now() : this.heardMap.time) : 0;      // the ground under the car stays where it is
    }

    /** The map of the song, where the song is now, and the passage's signals. */
    _stand(f, dt) {
      const to = this.song ? 1 : 0;
      this.ahead += clamp(to - this.ahead, -dt / 5, dt / 5);
      const map = this.song || this.heardMap, t = this.song ? this.songNow() : map.time, S = global.VisScore.Score;
      if (this.ahead >= 1) this.changing = false;
      this.score.stand(map, t, this.song ? this.loop : 0, this.changing ? this.heardMap : null, this.ahead);
      f.lift = this.score.half(S.PART, 0); f.mood = this.score.half(S.MOOD, 0);
    }

    static signalsOf(f, time) {
      return {
        bass: f.bass, low: f.low, mid: f.mid, high: f.high, air: f.air, level: f.level, voice: f.voice,
        bright: f.bright, kick: f.kick, snare: f.snare, hat: f.hat, beat: f.beat,
        beatSine: 0.5 + 0.5 * Math.sin(f.beatPhase * Math.PI * 2), bar: f.barPhase, energy: f.energy,
        slow: 0.5 + 0.5 * Math.sin(time * 0.31), wave: 0.5 + 0.5 * Math.sin(time * 1.57),
        lift: f.lift || 0, mood: f.mood || 0
      };
    }

    // ------------------------------------------------------------------ frame
    /**
     * Render one frame.
     * @param f    features from the sound analyser for this moment
     * @param dt   seconds since the last frame (0 is fine when paused)
     * @param outW/outH  size of the screen buffer to finish into
     */
    render(f, dt, outW, outH) {
      const gl = this.gl;
      const t0 = performance.now();
      if (!this.scene) return;
      this.outW = outW; this.outH = outH;
      const w = Math.max(16, Math.round(outW * this.renderScale));
      const h = Math.max(16, Math.round(outH * this.renderScale));
      this._ensureTargets(w, h);
      dt = clamp(dt, 0, 0.25);
      this.time += dt;
      this.lastF = f;     // for layers that keep time themselves (sprites)
      this.lastDt = dt;
      this.frame++;
      if (!this.landFed) { this.land.hear(f, dt); this.heardMap.hear(f, dt); }
      this._stand(f, dt);
      const signals = VisEngine.signalsOf(f, this.time);
      this._uploadTextures(f);
      gl.bindVertexArray(this.vao);
      gl.disable(gl.DEPTH_TEST);
      gl.blendEquation(gl.FUNC_ADD);

      const scene = this.scene;
      const layers = (scene.layers || []).filter((l) => l.on !== false && this.types[l.type]);

      // 2. living layers, fixed tick
      this.simAcc = (this.simAcc || 0) + dt;
      let ticks = Math.floor(this.simAcc / TICK);
      this.simAcc -= ticks * TICK;
      ticks = Math.min(ticks, 6);
      for (let k = 0; k < ticks; k++) {
        this._uploadAudio(f, TICK, k === 0 ? f.punch : 0);
        for (const layer of layers) this._step(layer, signals, k === 0 ? f.punch : 0);
      }

      this._uploadAudio(f, dt, f.punch);
      const pxScene = 2 / Math.min(w, h);
      this.lookScale = Math.min(w, h) / 720;

      // 3 + 4. echo and layers
      const echoOn = scene.echo && scene.echo.on !== false;
      let canvasT;
      if (echoOn) {
        if (!this.echoA || this.echoA.w !== w || this.echoA.h !== h) {
          this._free(this.echoA); this._free(this.echoB);
          this.echoA = this._target(w, h, this.hdrFormat);
          this.echoB = this._target(w, h, this.hdrFormat);
          this.echoFresh = true;
        }
        if (this.echoFresh) { this._clear(this.echoA); this._clear(this.echoB); this.echoFresh = false; }
        const prev = this.echoA, cur = this.echoB;
        this._clear(cur);
        const e = this._pack(this.assets.types.echo.params, scene.echo.p, signals);
        this._bindTarget(cur);
        gl.disable(gl.BLEND);
        this._use(this.program('fullscreen.vert', 'echo.frag'), { params: e.params, px: pxScene, tex: { uPrev: prev.tex }, pal: this._palette(null) });
        gl.drawArrays(gl.TRIANGLES, 0, 3);
        gl.enable(gl.BLEND);
        gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
        for (const layer of layers) if (layer.echo !== false) this._draw(layer, cur, signals, pxScene);
        this.echoA = cur; this.echoB = prev;
        const above = layers.filter((l) => l.echo === false);
        if (above.length) {
          this._clear(this.main);
          this._blit(cur.tex, this.main, 1);
          for (const layer of above) this._draw(layer, this.main, signals, pxScene);
          canvasT = this.main;
        } else {
          canvasT = cur;
        }
      } else {
        this._clear(this.main);
        for (const layer of layers) this._draw(layer, this.main, signals, pxScene);
        canvasT = this.main;
      }

      // 5. bloom
      const post = this._pack(this.assets.types.post.params, scene.post && scene.post.p, signals);
      const bloomOn = post.values.bloom > 0.001;
      if (bloomOn) this._bloom(canvasT, post.values);

      // 6. finish
      this._bindTarget(null);
      gl.disable(gl.BLEND);
      const P = post.params;
      // The upsample chain SUMS every level, so a wide bloom carries ~levels x the light.
      // Average it here: the Bloom knob means the same strength at any size.
      if (bloomOn) P[1] = post.values.bloom * 1.6 / this._bloomLevels;
      const bg = scene.background ? hexToLinear(scene.background) : null;
      const transparent = this.transparent || !bg;
      P[28] = bg ? bg[0] : 0; P[29] = bg ? bg[1] : 0; P[30] = bg ? bg[2] : 0; P[31] = transparent ? 0 : 1;
      // See-through output handed to a compositor we do not control (a browser page, an
      // Android window) must be "screen" alpha: light with zero coverage gets clamped to black
      // there. Additive (0) is only for our own GL compositing over video (Studio export).
      P[32] = this.alphaMode !== undefined ? this.alphaMode : (transparent ? 1 : 0);
      if (this.forceFrame !== undefined && this.forceFrame !== null) P[24] = this.forceFrame;
      this._use(this.program('fullscreen.vert', 'composite.frag'), {
        params: P, px: pxScene, pal: this._palette(null),
        tex: { uScene: canvasT.tex, uBloom: bloomOn ? this.bloom[0].tex : this.blackTex() }
      });
      gl.drawArrays(gl.TRIANGLES, 0, 3);
      this.stats.ms = performance.now() - t0;
    }

    blackTex() {
      if (this._black) return this._black;
      const gl = this.gl;
      const t = gl.createTexture();
      gl.bindTexture(gl.TEXTURE_2D, t);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, 1, 1, 0, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array([0, 0, 0, 0]));
      this._black = t;
      return t;
    }

    _blit(tex, target, opacity) {
      const gl = this.gl;
      this._bindTarget(target);
      gl.enable(gl.BLEND);
      gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
      this._use(this.program('fullscreen.vert', 'copy.frag'), { tex: { uSrc: tex }, opacity, px: 0 });
      gl.drawArrays(gl.TRIANGLES, 0, 3);
    }

    _bloom(src, v) {
      const gl = this.gl;
      const wide = 3 + Math.round(clamp(v.bloomRadius, 0, 1) * 3);
      this._bloomLevels = wide;
      // Shared out by the picture's size, as Bloom.weights in the app: the glow is as wide at any size.
      const share = new Array(this.bloom.length).fill(0), shift = Math.log2(Math.min(src.w, src.h) / 720);
      let levels = 2;
      for (let i = 0; i < wide; i++) {
        const at = clamp(i + shift, 0, share.length - 1), k = Math.floor(at);
        let over = at - k;
        if (over < 0.001 || k + 1 >= share.length) over = 0;
        share[k] += 1 - over;
        if (over > 0) share[k + 1] += over;
        levels = Math.max(levels, over > 0 ? k + 2 : k + 1);
      }
      gl.disable(gl.BLEND);
      let from = src;
      for (let i = 0; i < levels; i++) {
        const dst = this.bloom[i];
        this._bindTarget(dst);
        this._use(this.program('fullscreen.vert', 'bloom_down.frag'), {
          tex: { uSrc: from.tex }, px: 0,
          uniforms: { uHalf: [0.5 / from.w, 0.5 / from.h], uBloomCfg: [v.bloomThreshold, 0.4, i === 0 ? 1 : 0, 0] }
        });
        gl.drawArrays(gl.TRIANGLES, 0, 3);
        from = dst;
      }
      gl.enable(gl.BLEND);
      gl.blendFunc(gl.ONE, gl.CONSTANT_ALPHA);
      for (let i = levels - 1; i > 0; i--) {
        gl.blendColor(0, 0, 0, share[i - 1]);
        const s = this.bloom[i], d = this.bloom[i - 1];
        this._bindTarget(d);
        this._use(this.program('fullscreen.vert', 'bloom_up.frag'), {
          tex: { uSrc: s.tex }, px: 0, uniforms: { uHalf: [0.5 / s.w, 0.5 / s.h], uWeight: i === levels - 1 ? share[i] : 1.0 }
        });
        gl.drawArrays(gl.TRIANGLES, 0, 3);
      }
      gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
    }

    // ------------------------------------------------------------------ layers
    _state(layer) {
      let st = this.layerState.get(layer);
      if (!st) { st = { seed: layer.seed !== undefined ? layer.seed : Math.floor(this.layerState.size * 7.31 + 1) }; this.layerState.set(layer, st); }
      return st;
    }

    _instances(type, values) {
      let n = 1;
      for (const x of type.instances || [1]) n *= (typeof x === 'number') ? x : Math.max(1, Math.floor(values[x] || 1));
      return n;
    }

    // One broken layer (a bad pack shader, a driver quirk) must never take the picture down:
    // it is reported once, then skipped, and every other layer keeps playing.
    _draw(layer, target, signals, pxScene) { this._guard(layer, () => this._drawLayer(layer, target, signals, pxScene)); }
    _step(layer, signals, punch) { this._guard(layer, () => this._stepLayer(layer, signals, punch)); }
    _guard(layer, fn) {
      const st = this._state(layer);
      if (st.broken) return;
      try { fn(); } catch (e) {
        st.broken = e;
        this.errors.push((layer.name || layer.type) + ': ' + (e && e.message ? e.message : e));
        if (this.onError) this.onError(layer, e);
        const gl = this.gl;
        gl.enable(gl.BLEND);
        gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
      }
    }

    /**
     * A type's "maps": small pictures its own shader works from (a height map, the curtains' footprint), drawn afresh
     * each frame with the layer's knobs, in order; each can read the ones before it (uMap0, uMap1 ...). No memory, so
     * the same moment is the same picture.
     */
    _maps(type, st, common) {
      const gl = this.gl;
      if (!type.maps) return null;
      if (!st.maps) {
        st.maps = type.maps.map((m) => {
          const t = this._target(m.w, m.h, this.hdrFormat);
          if (m.mips) {
            gl.bindTexture(gl.TEXTURE_2D, t.tex);
            gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
          }
          return t;
        });
        st.free = () => { for (const t of st.maps) this._free(t); st.maps = null; };
      }
      const tex = {};
      gl.disable(gl.BLEND);
      type.maps.forEach((m, i) => {
        this._bindTarget(st.maps[i]);
        this._use(this.program('map.vert', m.frag), Object.assign({}, common, { tex: Object.assign({}, tex) }));
        gl.drawArrays(gl.TRIANGLES, 0, 3);
        if (m.mips) {
          gl.activeTexture(gl.TEXTURE0);
          gl.bindTexture(gl.TEXTURE_2D, st.maps[i].tex);
          gl.generateMipmap(gl.TEXTURE_2D);
        }
        tex['uMap' + i] = st.maps[i].tex;
      });
      return tex;
    }

    _drawLayer(layer, target, signals, pxScene) {
      const gl = this.gl;
      const type = this.types[layer.type];
      const st = this._state(layer);
      // The controls every layer has (types.json "layer"): opacity, reactivity, softness, place.
      const lc = this._common(layer, signals);
      const opacity = lc.opacity !== undefined ? lc.opacity : evalKnob({ def: 1, min: 0, max: 1 }, layer.opacity, signals);
      if (opacity <= 0.001) return;
      const react = this._react(lc);
      const { params, values } = this._pack(type.params, layer.p, signals, react);
      const soft = clamp(lc.soft || 0, 0, 1), size = Math.max(0.05, lc.size !== undefined ? lc.size : 1);
      const px0 = lc.x || 0, py0 = lc.y || 0, turn = (lc.turn || 0) + this._spun(st, lc.spin || 0) * 360;
      const add = layer.add === undefined ? 1 : layer.add;
      const pal = this._palette(layer);
      const res = layer.res !== undefined ? layer.res : (type.res || 1);
      const draw = type.draw;
      const fullscreenLike = draw === 'fullscreen' || draw === 'image' || draw === 'sprite' || draw === 'slime' || draw === 'rd' || draw === 'words';
      let dst = target;
      let px = pxScene;
      // Moved / sized / turned needs nothing here: the layer is MADE in that space (view below,
      // common.glsl placeIn / placeOut), not drawn and then moved like a card. Only softness needs
      // the layer on its own first, at half size (cheaper; the softening hides it).
      if (soft > 0.001 || (fullscreenLike && res < 0.99)) {
        dst = this.half;
        px = pxScene * 2;
        this._clear(dst);
      }
      this._bindTarget(dst);
      gl.enable(gl.BLEND);
      gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
      const common = { params, pal, px: px / size, seed: st.seed, add, opacity: dst === target ? opacity : 1,
        view: [px0, py0, Math.log2(size), turn * Math.PI / 180] };
      if (draw === 'fullscreen') {
        const maps = this._maps(type, st, common);
        if (maps) {
          common.tex = maps;
          this._bindTarget(dst);
          gl.enable(gl.BLEND);
        }
        this._use(this.program('fullscreen.vert', type.frag), common);
        gl.drawArrays(gl.TRIANGLES, 0, 3);
      } else if (draw === 'image') {
        // A video layer plays at its Video speed (0 holds the frame), as Videos.java does.
        const vid = layer.image && layer.image.videoWidth !== undefined ? layer.image : null;
        if (vid && values.speed !== undefined) {
          if (values.speed < 0.01) { if (!vid.paused) vid.pause(); }
          else {
            vid.playbackRate = clamp(values.speed, 0.0625, 4);
            if (vid.paused) vid.play().catch(() => {});
          }
        }
        const img = this._imageTex(layer, st);
        common.tex = { uImage: img.tex };
        common.uniforms = { uImageAspect: img.aspect };
        this._use(this.program('fullscreen.vert', type.frag), common);
        gl.drawArrays(gl.TRIANGLES, 0, 3);
      } else if (draw === 'sprite') {
        // A sprite sheet playing frame by frame; the frame is chosen here as SpriteClock.java does.
        // The pilot has only the built-in sheet (the Joy record bouncing).
        const sh = this._spriteSheet();
        const n = sh.order.length;
        const ck = st.sprite || (st.sprite = { travelled: 0, beats: 0, kicks: 0, lastPhase: -1, lastKick: NaN });
        const f = this.lastF || {};
        const ph = f.beatPhase || 0;
        const kick = f.shocks && f.shocks[0] !== undefined ? f.shocks[0] : 99;
        if (ck.lastPhase >= 0 && ph < ck.lastPhase - 0.5) ck.beats++;
        ck.lastPhase = ph;
        if (!Number.isNaN(ck.lastKick) && kick < ck.lastKick - 1e-4) ck.kicks++;
        ck.lastKick = kick;
        ck.travelled += (this.lastDt || 0) * sh.fps * (values.speed !== undefined ? values.speed : 1);
        const mode = Math.round(values.play || 0), bounce = (values.bounce || 0) > 0.5;
        const wrap = (i) => {
          if (n <= 1) return 0;
          if (!bounce) return ((i % n) + n) % n;
          const p = 2 * n - 2, k = ((i % p) + p) % p;
          return k < n ? k : p - k;
        };
        let at;
        if (mode === 3) at = Math.round(clamp(f.level || 0, 0, 1) * (n - 1));
        else if (mode === 4) at = Math.round(clamp(values.frame || 0, 0, 1) * (n - 1));
        else at = wrap(mode === 1 ? ck.beats : mode === 2 ? ck.kicks : Math.floor(ck.travelled));
        const slot = sh.order[at], step = sh.cell + 2 * sh.gutter;
        const col = slot % sh.cols, row = Math.floor(slot / sh.cols);
        common.tex = { uSheet: sh.tex };
        common.uniforms = { uCell: [(col * step + sh.gutter) / sh.w, (row * step + sh.gutter) / sh.h, sh.cell / sh.w, sh.cell / sh.h], uCellAspect: 1 };
        this._use(this.program('fullscreen.vert', type.frag), common);
        gl.drawArrays(gl.TRIANGLES, 0, 3);
      } else if (draw === 'words') {
        // Timed words (a transcript, the demo lyrics, typed words) from this.words, at this.wordsTime
        // (the song's own clock when there is one, so words land when they are sung).
        // The layer's own words (typed, kept in the look as "text") win over the song's.
        const text = typeof layer.text === 'string' ? layer.text.trim() : '';
        // One feed per typed text: one shared feed swapped between two texts rebuilt the glyph atlas
        // every frame (audit 10-18 V2). Same as VisRenderer.typedFeed.
        if (!this.typedFeeds) this.typedFeeds = new Map();
        // Word pace (W1-P041): seconds a typed word stays, snapped to 0.05 s (TypedPace.beat on the phone).
        const pace = Math.round(Math.max(0.2, Math.min(3, (layer.p && layer.p.pace != null) ? +layer.p.pace : 0.6)) * 20) / 20;
        const tkey = text + '\u0001' + Math.round(pace * 20);
        let tf = text ? this.typedFeeds.get(tkey) : null;
        if (text && !tf && global.WordFeed) { tf = new global.WordFeed(); tf.setTyped(text, 0, pace); this.typedFeeds.set(tkey, tf); }
        const feed = text ? tf : this.words;
        if (!feed) return;
        const now = text ? this.time : (this.wordsTime != null ? this.wordsTime : this.time);   // the feed takes off its own offset
        // Words a path, a behaviour and a letter style (see words.frag). Keep each word in view as
        // long as its behaviour needs: smoke and sparkle linger after the word, a burst's rocket
        // climbs before it.
        const path = Math.round(values.path || 0), beh = Math.round(values.behaviour || 0);
        let back = 4, lead = values.lead || 3;
        if (beh === 3) back = Math.max(back, 3.2 / Math.max(values.smoke || 1, 0.2));
        if (beh === 4 || beh === 5) back = Math.max(back, 3);
        if (path === 1) back = Math.max(back, 14);   // the spiral fills with the lines already sung
        if (beh === 4) lead = Math.max(lead, 0.8);
        if (beh === 5) lead = Math.max(lead, 1.3);
        // A ribbon carrying the words away shows the ones already sung, far off: keep those.
        if (path === 0 && values.travel > 0.5) { back = Math.max(lead, back); lead = 1.5; }
        back += values.back || 0;   // Look behind: keep the sung words longer
        const u = feed.uniforms(now, lead, back);
        const letterIn = Math.round(values.letterIn || 0);   // Letters arrive (W1-P040): Studio's letter animations
        common.tex = { uWords: feed.texture(gl) };
        if (letterIn > 0) common.tex.uLetterEdges = feed.edgeTexture(gl);
        common.uniforms = u;
        const defs = '#define WPATH ' + path + '\n#define BEHAVIOUR ' + beh + '\n#define LETTER_STYLE ' + Math.round(values.letters || 0)
          + '\n#define LETTER_IN ' + letterIn + '\n';
        this._use(this.program('fullscreen.vert', type.frag, defs), common);
        gl.drawArrays(gl.TRIANGLES, 0, 3);
      } else if (draw === 'instanced') {
        const n = this._instances(type, values);
        this._use(this.program(type.vert, type.frag), common);
        gl.drawArraysInstanced(gl.TRIANGLES, 0, type.verts || 6, n);
      } else if (draw === 'particles') {
        if (!st.ps) return;
        common.tex = { uState0: st.ps.cur.texs[0], uState1: st.ps.cur.texs[1] };
        this._use(this.program(type.vert, type.frag), common);
        gl.drawArraysInstanced(gl.TRIANGLES, 0, 6, st.ps.n);
      } else if (draw === 'slime') {
        if (!st.sl) return;
        common.tex = { uTrail: st.sl.trailA.tex };
        this._use(this.program('fullscreen.vert', type.frag), common);
        gl.drawArrays(gl.TRIANGLES, 0, 3);
      } else if (draw === 'rd') {
        if (!st.rd) return;
        common.tex = { uState: st.rd.a.tex };
        this._use(this.program('fullscreen.vert', type.frag), common);
        gl.drawArrays(gl.TRIANGLES, 0, 3);
      }
      if (soft > 0.001) {
        this._bindTarget(target);
        gl.enable(gl.BLEND);
        gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
        this._use(this.program('fullscreen.vert', 'soften.frag'), { tex: { uSrc: dst.tex }, opacity, px: 0, uniforms: { uSoft: soft } });
        gl.drawArrays(gl.TRIANGLES, 0, 3);
      } else if (dst !== target) this._blit(dst.tex, target, opacity);
    }

    // The built-in sprite sheet, as Sprites.java draws it: the Joy record bouncing, 8 frames in a
    // 4 x 2 grid with a clear gutter round each frame.
    _spriteSheet() {
      if (this.spriteSheet) return this.spriteSheet;
      const gl = this.gl, cell = 256, gutter = 4, cols = 4, rows = 2, step = cell + 2 * gutter;
      const c = document.createElement('canvas');
      c.width = cols * step; c.height = rows * step;
      const g = c.getContext('2d');
      for (let i = 0; i < 8; i++) {
        const lift = Math.abs(Math.sin(i / 8 * Math.PI));
        const sx = 1.1 - 0.16 * lift, sy = 0.88 + 0.18 * lift, r = 86;
        const ox = (i % cols) * step + gutter + cell / 2, oy = Math.floor(i / cols) * step + gutter + cell / 2 + 34 - 60 * lift;
        g.save();
        g.translate(ox, oy + r * (1 - sy));
        g.scale(sx, sy);
        const grd = g.createLinearGradient(-r, -r, r, r);
        grd.addColorStop(0, '#faa03d'); grd.addColorStop(1, '#fc6818');
        g.fillStyle = grd; g.beginPath(); g.arc(0, 0, r, 0, Math.PI * 2); g.fill();
        g.fillStyle = '#0b0b0e'; g.beginPath(); g.arc(0, 0, r * 0.83, 0, Math.PI * 2); g.fill();
        g.strokeStyle = 'rgba(250,160,61,0.35)'; g.lineWidth = 2;
        for (let q = r * 0.5; q < r * 0.82; q += 6) { g.beginPath(); g.arc(0, 0, q, 0, Math.PI * 2); g.stroke(); }
        g.strokeStyle = 'rgba(255,255,255,0.78)'; g.lineWidth = 5; g.lineCap = 'round';
        const a0 = (i * 45 - 20) * Math.PI / 180;
        g.beginPath(); g.arc(0, 0, r * 0.7, a0, a0 + 40 * Math.PI / 180); g.stroke();
        g.fillStyle = '#faa03d'; g.font = '800 52px system-ui, sans-serif'; g.textAlign = 'center'; g.textBaseline = 'middle';
        g.fillText('JOY', 0, 2);
        g.restore();
      }
      const t = gl.createTexture();
      gl.bindTexture(gl.TEXTURE_2D, t);
      gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, c);
      gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
      gl.generateMipmap(gl.TEXTURE_2D);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
      this.spriteSheet = { tex: t, w: c.width, h: c.height, cell, gutter, cols, fps: 8, order: [0, 1, 2, 3, 4, 5, 6, 7] };
      return this.spriteSheet;
    }

    _imageTex(layer, st) {
      const src = layer.image || this.defaultImage;
      const gl = this.gl;
      if (st.img && st.imgSrc === src) {
        // A video: its newest frame into the same texture, every draw.
        if (src.videoWidth > 0 && src.readyState >= 2) {
          gl.bindTexture(gl.TEXTURE_2D, st.img.tex);
          gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
          gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, src);
          gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
          gl.generateMipmap(gl.TEXTURE_2D);
          st.img.aspect = src.videoWidth / src.videoHeight;
        }
        return st.img;
      }
      if (st.img) gl.deleteTexture(st.img.tex);
      const t = gl.createTexture();
      gl.bindTexture(gl.TEXTURE_2D, t);
      gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
      let aspect = 1;
      if (src && (src.width || src.videoWidth)) {
        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, src);
        aspect = (src.width || src.videoWidth) / (src.height || src.videoHeight);
      } else {
        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, 1, 1, 0, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array([0, 0, 0, 0]));
      }
      gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
      gl.generateMipmap(gl.TEXTURE_2D);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
      st.img = { tex: t, aspect };
      st.imgSrc = src;
      st.free = () => { gl.deleteTexture(t); };
      return st.img;
    }

    // ------------------------------------------------------------------ living layers
    // The controls every layer has (types.json "layer"): opacity, reactivity, softness, place.
    // Place Spin (turns per second): the turns travelled so far, so a music link or a new speed
    // speeds it up or slows it down smoothly, never jumping the angle. Same as CompiledScene.
    _spun(st, speed) {
      const t = this.time;
      if (st.spun === undefined || t < st.spunAt) st.spun = speed * t;   // as if it had always turned so
      else st.spun += speed * (t - st.spunAt);
      st.spunAt = t;
      return st.spun % 1;
    }

    _common(layer, signals) {
      return this._pack(this.assets.types.layer ? this.assets.types.layer.params : [], layer, signals).values;
    }

    // Reactivity scales every music link of the layer: 0 calm, 1 as set, 2 wild.
    _react(lc) {
      return Math.max(0, lc.react !== undefined ? lc.react : 1);
    }

    _stepLayer(layer, signals, punch) {
      const type = this.types[layer.type];
      if (type.draw === 'particles') this._stepParticles(layer, type, signals, punch);
      else if (type.draw === 'slime') this._stepSlime(layer, type, signals);
      else if (type.draw === 'rd') this._stepRd(layer, type, signals, punch);
    }

    _stepParticles(layer, type, signals, punch) {
      const gl = this.gl;
      const st = this._state(layer);
      const { params, values } = this._pack(type.params, layer.p, signals, this._react(this._common(layer, signals)));
      const want = clamp(Math.round(values.count), 256, 131072);
      if (!st.ps || st.ps.n !== want) {
        if (st.ps) { this._free(st.ps.cur); this._free(st.ps.next); }
        const W = 256, H = Math.ceil(want / W);
        const a = this._target(W, H, this.stateFormat, 2, false);
        const b = this._target(W, H, this.stateFormat, 2, false);
        // Everyone starts dead (life 2); emission brings them in.
        for (const t of [a, b]) {
          gl.bindFramebuffer(gl.FRAMEBUFFER, t.fb);
          gl.clearBufferfv(gl.COLOR, 0, [0, 0, 0, 2]);
          gl.clearBufferfv(gl.COLOR, 1, [0, 0, 0, 0]);
        }
        st.ps = { n: want, cur: a, next: b, cursor: 0, serial: 0, acc: 0 };
        st.free = () => { this._free(a); this._free(b); };
      }
      const ps = st.ps;
      const life = Math.max(0.05, values.life);
      ps.acc += values.rate * ps.n / life * TICK;
      let count = Math.floor(ps.acc);
      ps.acc -= count;
      if (punch > 0) count += Math.floor(values.burst * ps.n * punch);
      count = Math.min(count, ps.n);
      this._bindTarget(ps.next);
      gl.disable(gl.BLEND);
      this._use(this.program('fullscreen.vert', type.sim), {
        params, px: 0, seed: st.seed, pal: this.palBuf,
        tex: { uState0: ps.cur.texs[0], uState1: ps.cur.texs[1] },
        uniforms: { uEmit: [ps.cursor, count, ps.n, ps.serial % 1048576] }
      });
      gl.drawArrays(gl.TRIANGLES, 0, 3);
      ps.cursor = (ps.cursor + count) % ps.n;
      ps.serial += count;
      const t = ps.cur; ps.cur = ps.next; ps.next = t;
    }

    _stepSlime(layer, type, signals) {
      const gl = this.gl;
      const st = this._state(layer);
      const { params, values } = this._pack(type.params, layer.p, signals, this._react(this._common(layer, signals)));
      const count = clamp(Math.round(values.count), 1000, 300000);
      const detail = clamp(values.detail || 0.5, 0.2, 1);
      const tw = Math.max(32, Math.round(this.w * detail)), th = Math.max(32, Math.round(this.h * detail));
      let init = false;
      if (!st.sl || st.sl.count !== count) {
        if (st.sl) { this._free(st.sl.a); this._free(st.sl.b); }
        const W = 512, H = Math.ceil(count / W);
        st.sl = Object.assign(st.sl || {}, { count, a: this._target(W, H, this.stateFormat, 1, false), b: this._target(W, H, this.stateFormat, 1, false) });
        init = true;
      }
      const sl = st.sl;
      if (!sl.trailA || sl.trailA.w !== tw || sl.trailA.h !== th) {
        this._free(sl.trailA); this._free(sl.trailB);
        sl.trailA = this._target(tw, th, this.hdrFormat);
        sl.trailB = this._target(tw, th, this.hdrFormat);
        this._clear(sl.trailA); this._clear(sl.trailB);
      }
      st.free = () => { this._free(sl.a); this._free(sl.b); this._free(sl.trailA); this._free(sl.trailB); };
      sl.tick = (sl.tick || 0) + 1;
      // a) agents
      this._bindTarget(sl.b);
      gl.disable(gl.BLEND);
      this._use(this.program('fullscreen.vert', type.step), {
        params, px: 0, seed: st.seed, tex: { uState: sl.a.tex, uTrail: sl.trailA.tex },
        uniforms: { uSim: [count, init ? 1 : 0, sl.tick % 9973, 0] }
      });
      gl.drawArrays(gl.TRIANGLES, 0, 3);
      let t = sl.a; sl.a = sl.b; sl.b = t;
      // b) deposit
      this._bindTarget(sl.trailA);
      gl.enable(gl.BLEND);
      gl.blendFunc(gl.ONE, gl.ONE);
      this._use(this.program(type.depositVert, type.depositFrag), { params, px: 0, seed: st.seed, tex: { uState: sl.a.tex } });
      gl.drawArrays(gl.POINTS, 0, count);
      gl.disable(gl.BLEND);
      // c) diffuse + decay
      this._bindTarget(sl.trailB);
      this._use(this.program('fullscreen.vert', type.diffuse), { params, px: 0, tex: { uTrail: sl.trailA.tex } });
      gl.drawArrays(gl.TRIANGLES, 0, 3);
      t = sl.trailA; sl.trailA = sl.trailB; sl.trailB = t;
    }

    _stepRd(layer, type, signals, punch) {
      const gl = this.gl;
      const st = this._state(layer);
      const { params, values } = this._pack(type.params, layer.p, signals, this._react(this._common(layer, signals)));
      const detail = clamp(values.detail || 0.4, 0.2, 1);
      const rw = Math.max(32, Math.round(this.w * detail)), rh = Math.max(32, Math.round(this.h * detail));
      let init = false;
      if (!st.rd || st.rd.a.w !== rw || st.rd.a.h !== rh) {
        if (st.rd) { this._free(st.rd.a); this._free(st.rd.b); }
        st.rd = { a: this._target(rw, rh, this.stateFormat), b: this._target(rw, rh, this.stateFormat), kicks: 0 };
        init = true;
        st.free = () => { this._free(st.rd.a); this._free(st.rd.b); };
      }
      const rd = st.rd;
      if (punch > 0) rd.kicks++;
      const iters = clamp(Math.round(values.iterations), 1, 24);
      gl.disable(gl.BLEND);
      const prog = this.program('fullscreen.vert', type.step);
      for (let i = 0; i < (init ? 1 : iters); i++) {
        this._bindTarget(rd.b);
        this._use(prog, { params, px: 0, seed: st.seed, tex: { uState: rd.a.tex }, uniforms: { uSim: [0, init ? 1 : 0, rd.kicks, 0] } });
        gl.drawArrays(gl.TRIANGLES, 0, 3);
        const t = rd.a; rd.a = rd.b; rd.b = t;
      }
    }
  }

  global.VisEngine = VisEngine;
  global.VisEngine.hexToLinear = hexToLinear;
  global.VisEngine.evalKnob = evalKnob;
  global.VisEngine.Land = Land;
})(typeof window !== 'undefined' ? window : globalThis);
