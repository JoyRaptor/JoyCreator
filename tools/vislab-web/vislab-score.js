/* VisLab: the map of a song, for looks made of it (web host).
 *
 * Same as vislab/audio/SongMap.java and vislab/audio/Score.java, step for step.
 *
 * SongMap hears a song 60 times a second and writes down what a landscape can be made of: every hit and which thing it
 * becomes, how the tune rises and falls, where the bars begin, how loud and how deep it is, and which passage this is.
 * Live, it knows only what it has heard. A recorded song is heard to its end first and then finished (finish()): the
 * passages are found, and one that comes back gets the number it had before, so the same land comes back with it.
 *
 * Score is the picture of the map around one moment that shaders read (uScore, common.glsl).
 */
(function (global) {
  'use strict';

  const NB = 128;
  const SLOT = 0.1, HALF = 0.5;
  const COLS = 1024, MID = 512;
  const LANES = 7;                     // the verge, five rows of trees, landmarks
  const TUNE = 14, LAND = 15, PART = 16, MOOD = 17, ROWS = 18;
  const KICK = 1, SNARE = 2, NOTE = 3, HAT = 4, RARE = 5;
  const SHAPE = 16;                    // numbers that say what a sound is like
  const LATE = 0.025;                  // seconds from a sound to the ear's being sure of it
  const VEC = SHAPE + 5;               // numbers that say what a passage is like

  function clamp(v, a, b) { return v < a ? a : v > b ? b : v; }
  function ease(cur, target, dt, up, down) { return cur + (target - cur) * (1 - Math.exp(-dt / (target > cur ? up : down))); }
  function smooth(a, b, v) { const t = clamp((v - a) / (b - a), 0, 1); return t * t * (3 - 2 * t); }
  /** 0..1 out of whole numbers, the same in Java. */
  function dice(a, b) {
    let h = (Math.imul(a | 0, 374761393) + Math.imul(b | 0, 668265263)) | 0;
    h = Math.imul(h ^ (h >>> 13), 1274126177);
    h ^= h >>> 16;
    return (h & 0xffff) / 65536;
  }

  class SongMap {
    constructor() {
      const binOf = SongMap.binOf;
      this.time = 0;
      this.whole = false;              // heard to its end and finished
      this.lanes = [];                 // per lane: times, kinds with strength, pitches, seeds
      for (let l = 0; l < LANES; l++) this.lanes.push({ t: [], what: [], pitch: [], seed: [] });
      this.poles = [];
      this.tune = []; this.tuneOn = [];                    // by slot
      this.loud = []; this.deep = []; this.midd = []; this.keen = [];   // by half second, 0..1
      this.lift = []; this.mood = []; this.gust = [];
      this.seed = []; this.into = []; this.left = [];
      this.loudDb = []; this.deepDb = []; this.vec = [];   // for finish()

      this.n0 = binOf(200); this.n1 = binOf(1800);
      this.note = new global.VisAudio.OnsetDetector(this.n0, this.n1, 0.022, 0.11, 0.1);
      this.prev = new Float32Array(NB);
      this.p0 = binOf(220); this.p1 = binOf(2400);
      this.pitch = 0.5; this.on = 0; this.lo = 0.35; this.hi = 0.65;
      this.slotT = 0; this.slotP = 0; this.slotO = 0;
      this.halfT = 0; this.h = new Float64Array(4); this.v = new Float64Array(VEC);
      this.refLoud = -30; this.refDeep = -30; this.swell = 0; this.slowLift = 0; this.slowMood = 0.3; this.wind = 0;
      this.bar = -1; this.lastPole = -9; this.drum = -9;
      this.shapes = []; this.lastRare = -99; this.count = 0;
      this.hits = [0, 0, 0, 0, 0, 0];
    }

    /** The ear's own bin for a frequency. */
    static binOf(f) { return clamp(Math.round(Math.log(f / 30) / Math.log(16000 / 30) * NB), 0, NB); }

    /** The song goes on: it was `f` for `dt` seconds. */
    hear(f, dt) {
      if (!(dt > 0)) return;
      const t = this.time += dt;
      // What stands by the road: one thing for each hit, near for the strong ones.
      const noted = this.note.update(f.raw, this.prev, dt);
      const full = 0.55 + 0.45 * clamp(f.level, 0, 1);
      if (f.punch > 0) this._plant(KICK, t, f.punch * full, 0, 0.44, 1, 3);
      if (f.snareHit > 0) this._plant(SNARE, t, f.snareHit * full, 0, 0.40, 2, 4);
      if (f.punch > 0 || f.snareHit > 0) this.drum = t;
      if (noted > 0 && t - this.drum > 0.07) this._plant(NOTE, t, noted * full, this.pitch, 0.34, 2, 5);   // (a drum is heard in the middle too)
      if (f.hatHit > 0) this._plant(HAT, t, f.hatHit * full, 0, 0.09, 0, 0);
      if (f.punch > 0 || f.snareHit > 0 || noted > 0) this._rare(f, t, full);
      this.prev.set(f.raw);

      // The tune: where the strongest voice of the middle sits.
      let s = 0, c = 0, m = 0;
      for (let k = this.p0; k < this.p1; k++) {
        const r = f.raw[k], w = r * r * r * r;
        s += w; c += w * k;
        if (r > m) m = r;
      }
      if (s > 1e-5) this.pitch = ease(this.pitch, (c / s - this.p0) / (this.p1 - this.p0), dt, 0.05, 0.05);
      this.on = ease(this.on, smooth(0.15, 0.6, m), dt, 0.06, 0.35);
      // Its own range, so a tune that moves little still moves the line.
      if (this.on > 0.3) {
        this.lo = ease(this.lo, this.pitch, dt, 20, 0.5);
        this.hi = ease(this.hi, this.pitch, dt, 0.5, 20);
      }
      const wide = Math.max(this.hi - this.lo, 0.10), mid = (this.hi + this.lo) / 2;
      this.slotP += clamp(0.5 + (this.pitch - mid) / wide, 0, 1) * dt;
      this.slotO += this.on * dt;
      this.slotT += dt;
      if (this.slotT >= SLOT - 1e-6) {
        this.tune.push(this.slotP / this.slotT); this.tuneOn.push(this.slotO / this.slotT);
        this.slotT = this.slotP = this.slotO = 0;
      }

      // A pole at each bar; with no bar to go by, the line still goes on.
      if ((this.bar >= 0 && f.barPhase < this.bar - 0.5 && t - this.lastPole > 1.1) || t - this.lastPole > 3.2) {
        this.poles.push(t);
        this.lastPole = t;
      }
      this.bar = f.barPhase;

      // Each half second: how loud, how deep, and what it is like.
      const h = this.h, v = this.v;
      h[0] += f.loudDb * dt; h[1] += f.deepDb * dt; h[2] += f.mid * dt; h[3] += f.high * dt;
      for (let i = 0; i < SHAPE; i++) {
        let a = 0;
        for (let k = i * 8; k < i * 8 + 8; k++) a += f.raw[k];
        v[i] += a / 8 * dt;
      }
      this.halfT += dt;
      if (this.halfT >= HALF - 1e-6) this._half(f);
    }

    _half(f) {
      const w = this.halfT, h = this.h, v = this.v;
      const loudDb = h[0] / w, deepDb = h[1] / w;
      this.refLoud = Math.max(loudDb, this.refLoud - 0.06); this.refDeep = Math.max(deepDb, this.refDeep - 0.06);
      const loud = SongMap.part(loudDb, this.refLoud), deep = SongMap.part(deepDb, this.refDeep);
      this.loud.push(loud); this.deep.push(deep); this.midd.push(h[2] / w); this.keen.push(h[3] / w);
      this.loudDb.push(loudDb); this.deepDb.push(deepDb);
      const vec = new Float32Array(VEC);
      for (let i = 0; i < SHAPE; i++) vec[i] = v[i] / w;
      vec[SHAPE] = loud; vec[SHAPE + 1] = deep;
      vec[SHAPE + 2] = Math.min(this.hits[KICK], 2) * 0.35; vec[SHAPE + 3] = Math.min(this.hits[SNARE], 2) * 0.35;
      vec[SHAPE + 4] = Math.min(this.hits[HAT], 4) * 0.15;
      this.vec.push(vec);
      // Live, the passage is how the last while has been.
      const was = this.slowLift;
      this.swell = ease(this.swell, 0.4 * loud + 0.6 * deep, w, 4, 5);
      this.slowLift = ease(this.slowLift, this.swell, w, 4, 5);         // twice, so no ripple of it reaches the land
      this.slowMood = ease(this.slowMood, clamp(0.65 * this.slowLift + 0.9 * (f.bright - 0.25), 0, 1), w, 6, 6);
      this.wind = Math.max(this.wind * Math.exp(-w / 2.2), smooth(0.02, 0.06, this.slowLift - was));
      this.lift.push(this.slowLift); this.mood.push(this.slowMood); this.gust.push(this.wind);
      this.seed.push(0); this.into.push(this.seed.length * HALF); this.left.push(99);
      h.fill(0); v.fill(0); this.hits.fill(0); this.halfT = 0;
    }

    /** 0..1: how loud this is beside the loudest of the song. */
    static part(db, ref) { return db < -68 ? 0 : clamp(1 + (db - ref) / 26, 0, 1); }

    /** One thing by the road, in the first lane from `a` to `b` with room for it. */
    _plant(kind, t, strength, pitch, gap, a, b) {
      this.hits[kind]++;
      const n = b - a + 1, step = Math.round(pitch * 12);
      // The strong ones stand nearest; among equals they take turns, so a steady drum is not a fence.
      let at = Math.min(n - 1, Math.floor((1 - clamp((strength - 0.40) / 0.45, 0, 1)) * n * 0.8 + dice(this.count, kind) * n * 0.55));
      for (let i = 0; i < n; i++, at = (at + 1) % n) {
        const L = this.lanes[a + at], last = L.t.length - 1;
        if (last >= 0 && t - L.t[last] < gap) continue;
        L.t.push(t); L.what.push(kind + clamp(strength, 0, 0.99)); L.pitch.push(pitch);
        L.seed.push(dice(kind * 31 + step, this.count % 5));       // the same sound makes the same few trees
        break;
      }
      this.count++;
    }

    /** A sound unlike the others of the last while gets a landmark. */
    _rare(f, t, strength) {
      const s = new Float32Array(SHAPE);
      let n = 0;
      for (let i = 0; i < SHAPE; i++) {
        let a = 0;
        for (let k = i * 8; k < i * 8 + 8; k++) a += Math.max(0, f.raw[k] - 0.6 * this.prev[k]);
        s[i] = a; n += a * a;
      }
      n = Math.sqrt(n);
      if (n < 0.05) return;
      let near = 0;
      for (let i = 0; i < SHAPE; i++) s[i] /= n;
      for (const o of this.shapes) {
        let d = 0;
        for (let i = 0; i < SHAPE; i++) d += s[i] * o[i];
        if (d > near) near = d;
      }
      if (this.shapes.length >= 12 && near < 0.80 && t - this.lastRare > 9) {
        const L = this.lanes[6];
        L.t.push(t); L.what.push(RARE + clamp(strength, 0, 0.99)); L.pitch.push(this.pitch);
        L.seed.push(dice(77, L.t.length));
        this.lastRare = t;
      }
      this.shapes.push(s);
      if (this.shapes.length > 96) this.shapes.shift();
    }

    // ---------------------------------------------------------------- the whole song, once heard to its end

    finish() {
      const n = this.loud.length;
      this.whole = true;
      // A hit is known a moment after it sounds; looking back, each goes where it belongs.
      for (const L of this.lanes) for (let i = 0; i < L.t.length; i++) L.t[i] -= LATE;
      for (let i = 0; i < this.poles.length; i++) this.poles[i] -= LATE;
      if (n < 4) return this;
      const top = (a) => { const s = Float64Array.from(a).sort(); return s[Math.min(s.length - 1, Math.floor(s.length * 0.95))]; };
      const rl = top(this.loudDb), rd = top(this.deepDb);
      for (let i = 0; i < n; i++) {
        this.loud[i] = SongMap.part(this.loudDb[i], rl); this.deep[i] = SongMap.part(this.deepDb[i], rd);
        this.vec[i][SHAPE] = this.loud[i]; this.vec[i][SHAPE + 1] = this.deep[i];
      }
      // The tune eased both ways, so the line leads into each note.
      this.tune = SongMap.soften(this.tune, 1);
      this._parts(n);
      this.loud = SongMap.soften(this.loud, 3); this.deep = SongMap.soften(this.deep, 3);
      this.midd = SongMap.soften(this.midd, 3); this.keen = SongMap.soften(this.keen, 3);
      return this;
    }

    /** Each number with its neighbours, `r` to each side, the near ones most. */
    static soften(a, r) {
      const n = a.length, o = new Array(n);
      for (let i = 0; i < n; i++) {
        let s = 0, w = 0;
        for (let j = -r; j <= r; j++) {
          const k = clamp(i + j, 0, n - 1), g = r + 1 - Math.abs(j);
          s += a[k] * g; w += g;
        }
        o[i] = s / w;
      }
      return o;
    }

    /** Finds the passages: where the sound changes for good, which of them are the same again, how big each one is. */
    _parts(n) {
      const R = 12;                    // six seconds to each side
      const mean = (from, to) => {
        const m = new Float64Array(VEC);
        for (let i = from; i < to; i++) for (let k = 0; k < VEC; k++) m[k] += this.vec[i][k] / (to - from);
        return m;
      };
      const far = (a, b) => { let d = 0; for (let k = 0; k < VEC; k++) d += (a[k] - b[k]) * (a[k] - b[k]); return Math.sqrt(d); };
      // How different the six seconds before are from the six after, against how much each of them varies.
      const news = new Float64Array(n);
      for (let i = 4; i <= n - 4; i++) {
        const a = Math.max(0, i - R), b = Math.min(n, i + R);
        news[i] = far(mean(a, i), mean(i, b));
      }
      const starts = [0];
      const order = [];
      for (let i = 4; i <= n - 4; i++) if (news[i] >= 0.26) order.push(i);
      order.sort((x, y) => news[y] - news[x] || x - y);
      for (const i of order) {
        let ok = i >= 8 && i <= n - 8;
        for (const s of starts) if (Math.abs(s - i) < 12) ok = false;
        if (ok) starts.push(i);
      }
      starts.sort((x, y) => x - y);
      const means = [], label = [], size = [];
      let labels = 0;
      for (let p = 0; p < starts.length; p++) {
        const a = starts[p], b = p + 1 < starts.length ? starts[p + 1] : n;
        const m = mean(Math.min(a + 1, b - 1), b);
        means.push(m);
        let best = -1, bd = 0.24;
        for (let q = 0; q < p; q++) { const d = far(m, means[q]); if (d < bd) { bd = d; best = q; } }
        label.push(best >= 0 ? label[best] : labels++);
        size.push(0.4 * m[SHAPE] + 0.6 * m[SHAPE + 1]);
      }
      // Two alike side by side are one.
      for (let p = starts.length - 1; p > 0; p--) {
        if (label[p] !== label[p - 1]) continue;
        size[p - 1] = (size[p - 1] + size[p]) / 2;
        starts.splice(p, 1); label.splice(p, 1); size.splice(p, 1);
      }
      const P = starts.length;
      // A passage that returns is the same size and the same mood each time.
      const sum = new Float64Array(labels), cnt = new Float64Array(labels);
      for (let p = 0; p < P; p++) { sum[label[p]] += size[p]; cnt[label[p]]++; }
      const big = Array.from(sum, (v, l) => v / cnt[l]);
      const lo = Math.min(...big), hi = Math.max(...big);
      const rank = big.map((v, l) => labels < 2 ? 0.4 : big.filter((o, j) => o < v || (o === v && j < l)).length / (labels - 1));
      for (let p = 0; p < P; p++) {
        const a = starts[p], b = p + 1 < P ? starts[p + 1] : n, l = label[p];
        const even = hi - lo > 0.08 ? (big[l] - lo) / (hi - lo) : big[l];
        const lift = clamp(big[l] * (0.45 + 0.55 * even), 0, 1);
        const up = p > 0 ? lift - this.lift[a - 1] : 0;
        for (let i = a; i < b; i++) {
          this.lift[i] = lift; this.mood[i] = rank[l];
          this.seed[i] = l; this.into[i] = (i - a) * HALF; this.left[i] = (b - i) * HALF;
          this.gust[i] = smooth(0.10, 0.35, up) * Math.exp(-(i - a) * HALF / 2.6);
        }
      }
      this.starts = starts; this.label = label;
      // Nothing turns on the spot: the land takes some seconds to rise, the sky to change.
      this.lift = SongMap.soften(this.lift, 12);
      this.mood = SongMap.soften(this.mood, 5);
    }

    /** One of the half-second lists at `t`, between its numbers. */
    at(a, t) {
      const n = a.length;
      if (!n) return 0;
      const x = clamp(t / HALF - 0.5, 0, n - 1), i = Math.floor(x), j = Math.min(n - 1, i + 1);
      return a[i] + (a[j] - a[i]) * (x - i);
    }
  }

  class Score {
    constructor() {
      this.rows = new Float32Array(COLS * ROWS * 4);
      this.slot = -1; this.map = null; this.count = -1; this.over = 1; this.loop = 0;
      this.now = 0; this.fresh = true;
    }

    /**
     * Stands at `t` seconds of `map`.
     *
     * loop:  seconds in one turn of a song that goes round (t keeps counting up); its end then runs on into its start.
     *        0 = it plays once.
     * heard: the map that was made while listening, when the whole song became known in the middle of it, and
     * over:  how far the land has gone over from the one to the other, 0..1.
     */
    stand(map, t, loop = 0, heard = null, over = 1) {
      this.now = t;
      if (!heard) over = 1;
      const slot = Math.floor(t / SLOT + 1e-6);
      if (map === this.map && slot === this.slot && map.count === this.count && over === this.over && loop === this.loop) return;
      this.map = map; this.slot = slot; this.count = map.count; this.over = over; this.loop = loop;
      this.fresh = true;
      const o = this.rows;
      for (let l = 0; l < LANES; l++) this._lane(map.lanes[l], l * 2 * COLS, slot, loop);
      this._line(map, slot, loop);
      const half = Math.floor(t / HALF + 1e-6), hn = map.loud.length;
      for (let c = 0; c < COLS; c++) {
        // Past either end of the song the same land runs on and sinks into the plain.
        const h = half - MID + c;
        let k = hn ? clamp(h, 0, hn - 1) : 0, out = Math.abs(h - k), turn = 0, in_ = (h - k) * HALF;
        if (loop > 0 && hn && h >= 0) {
          turn = Math.floor(h * HALF / loop);
          k = Math.min(hn - 1, Math.floor((h * HALF - turn * loop) / HALF + 1e-6));
          out = 0; in_ = 0;
        }
        const still = hn ? 1 - smooth(0, 1, out / 20) : 0, hush = hn ? 1 - smooth(0, 1, out / 8) : 0;
        let x = (LAND * COLS + c) * 4;
        o[x] = Score.of(map.loud, k, turn, loop) * hush; o[x + 1] = Score.of(map.deep, k, turn, loop) * hush;
        o[x + 2] = Score.of(map.midd, k, turn, loop) * hush; o[x + 3] = Score.of(map.keen, k, turn, loop) * hush;
        x = (PART * COLS + c) * 4;
        o[x] = Score.of(map.lift, k, turn, loop) * still; o[x + 1] = hn ? map.seed[k] : 0;
        o[x + 2] = (hn ? map.into[k] : 0) + in_; o[x + 3] = hn && out === 0 ? map.left[k] : 99;
        x = (MOOD * COLS + c) * 4;
        o[x] = hn ? Score.of(map.mood, k, turn, loop) : 0.3; o[x + 1] = hn ? map.gust[k] * hush : 0; o[x + 2] = 0; o[x + 3] = 0;
        if (over < 1) {
          const at = (h + 0.5) * HALF + heard.time - t;
          x = (LAND * COLS + c) * 4;
          o[x] = Score.mix(heard.at(heard.loud, at), o[x], over); o[x + 1] = Score.mix(heard.at(heard.deep, at), o[x + 1], over);
          o[x + 2] = Score.mix(heard.at(heard.midd, at), o[x + 2], over); o[x + 3] = Score.mix(heard.at(heard.keen, at), o[x + 3], over);
          x = (PART * COLS + c) * 4;
          o[x] = Score.mix(heard.at(heard.lift, at), o[x], over);
          x = (MOOD * COLS + c) * 4;
          o[x] = Score.mix(heard.at(heard.mood, at), o[x], over); o[x + 1] *= over;
        }
      }
    }

    /** Two lines of the picture: by each column the last thing of the lane by then, and the next after it. */
    _lane(L, row, slot, loop) {
      const n = L.t.length, from = (slot - MID) * SLOT;
      let turn = loop > 0 ? Math.max(0, Math.floor(from / loop)) : 0;
      let i = Score.after(L.t, from - turn * loop);          // the first one later than this column
      for (let c = 0; c < COLS; c++) {
        const at = (slot - MID + c) * SLOT;
        while (n > 0) {
          if (i === n) { if (!(loop > 0)) break; i = 0; turn++; }
          if (L.t[i] + turn * loop > at) break;
          i++;
        }
        if (i > 0) this._put(row + c, L, i - 1, turn * loop - at);
        else if (turn > 0 && n > 0) this._put(row + c, L, n - 1, (turn - 1) * loop - at);
        else this._put(row + c, L, -1, 0);
        this._put(row + COLS + c, L, i < n ? i : -1, turn * loop - at);
      }
    }

    _put(x, L, i, off) {
      const o = this.rows;
      x *= 4;
      o[x] = i >= 0 ? L.t[i] + off : 99; o[x + 1] = i >= 0 ? L.what[i] : 0;
      o[x + 2] = i >= 0 ? L.pitch[i] : 0; o[x + 3] = i >= 0 ? L.seed[i] : 0;
    }

    /** The tune and the poles. Before the song and after it the line goes on, a pole every 2.4 seconds. */
    _line(map, slot, loop) {
      const o = this.rows, P = map.poles, n = P.length, end = map.tune.length, from = (slot - MID) * SLOT;
      const first = n ? P[0] : 0, last = n ? P[n - 1] : 0;
      let turn = loop > 0 ? Math.max(0, Math.floor(from / loop)) : 0;
      let p = Score.after(P, from - turn * loop);
      for (let c = 0; c < COLS; c++) {
        const s = slot - MID + c, at = s * SLOT, x = (TUNE * COLS + c) * 4;
        while (n > 0) {
          if (p === n) { if (!(loop > 0)) break; p = 0; turn++; }
          if (P[p] + turn * loop > at) break;
          p++;
        }
        const k = loop > 0 && s >= 0 ? Math.floor((at - Math.floor(at / loop) * loop) / SLOT + 1e-6) : s, in_ = k >= 0 && k < end;
        o[x] = in_ ? map.tune[k] : 0.5; o[x + 1] = in_ ? map.tuneOn[k] : 0;
        let was, next;
        if (p > 0) was = p < n ? P[p - 1] + turn * loop : last + Math.floor((at - last) / 2.4) * 2.4;
        else if (turn > 0 && n > 0) was = last + (turn - 1) * loop;
        else was = first - Math.ceil((first - at) / 2.4) * 2.4;
        next = p < n && (p > 0 || turn > 0) ? P[p] + turn * loop : was + 2.4;
        o[x + 2] = was - at; o[x + 3] = next - at;
      }
    }

    /** Number `k` of a half-second list; where a song that goes round meets itself, its end leans to its start and back. */
    static of(a, k, turn, loop) {
      const n = a.length;
      if (!n) return 0;
      if (!(loop > 0)) return a[k];
      const lean = (a[0] - a[n - 1]) * 0.5;
      let v = a[k] + lean * (1 - smooth(0, 1, (n - 1 - k) / 12));
      if (turn > 0) v -= lean * (1 - smooth(0, 1, k / 12));
      return v;
    }

    static mix(a, b, k) { return a + (b - a) * k; }

    /** One number of a half-second line `back` seconds before now, as shaders read it (scoreHalf). */
    half(line, i, back = 0) {
      const t = this.now, x = clamp(MID + (t - Math.floor(t / HALF + 1e-6) * HALF - back) / HALF - 0.5, 0, COLS - 1);
      const c = Math.floor(x), o = (line * COLS + c) * 4 + i, e = (line * COLS + Math.min(COLS - 1, c + 1)) * 4 + i;
      return this.rows[o] + (this.rows[e] - this.rows[o]) * (x - c);
    }

    static after(a, t) {
      let lo = 0, hi = a.length;
      while (lo < hi) { const m = (lo + hi) >> 1; if (a[m] <= t) lo = m + 1; else hi = m; }
      return lo;
    }
  }
  Score.COLS = COLS; Score.ROWS = ROWS; Score.SLOT = SLOT; Score.HALF = HALF; Score.PART = PART; Score.MOOD = MOOD;

  global.VisScore = { SongMap, Score };
})(typeof window !== 'undefined' ? window : globalThis);
