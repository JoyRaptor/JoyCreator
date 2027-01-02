package com.fadcam.vislab.audio;

import androidx.annotation.NonNull;

import java.util.Arrays;

/**
 * The map of a song, for looks made of it (Northern Highway): every hit and which thing it becomes, how the tune rises
 * and falls, where the bars begin, how loud and how deep it is, and which passage this is.
 *
 * <p>It hears the song as the looks do ({@link #hear}). Live, it knows only what it has heard. A recorded song is heard
 * to its end first and then finished ({@link #finish}): the passages are found, and one that comes back gets the number
 * it had before, so the same land comes back with it. A finished map never changes, so any thread may read it.</p>
 *
 * <p>The web pilot's {@code SongMap} (tools/vislab-web/vislab-score.js) is the same, step for step. Plain Java:
 * {@code tools/jvm-harness/run-songmap.sh}.</p>
 */
public final class SongMap {

    static final int NB = Features.NB;
    /** Seconds in one number of the tune, and in one of everything slower. */
    static final double SLOT = 0.1, HALF = 0.5;
    /** The verge, five rows of trees, landmarks. */
    static final int LANES = 7;
    static final int KICK = 1, SNARE = 2, NOTE = 3, HAT = 4, RARE = 5;
    private static final int SHAPE = 16;            // numbers that say what a sound is like
    private static final int VEC = SHAPE + 5;       // numbers that say what a passage is like
    private static final double LATE = 0.025;       // seconds from a sound to the ear's being sure of it

    /** A list that grows. */
    static final class Nums {
        double[] a = new double[64];
        int n;

        void add(double v) {
            if (n == a.length) a = Arrays.copyOf(a, n * 2);
            a[n++] = v;
        }
    }

    /** What stands along one lane: when, which kind (and, behind the point, how strong), how high, which of its kind. */
    static final class Lane {
        final Nums t = new Nums(), what = new Nums(), pitch = new Nums(), seed = new Nums();
    }

    double time;
    /** Heard to its end and finished. */
    boolean whole;
    final Lane[] lanes = new Lane[LANES];
    final Nums poles = new Nums();
    final Nums tune = new Nums(), tuneOn = new Nums();                                       // by slot
    final Nums loud = new Nums(), deep = new Nums(), midd = new Nums(), keen = new Nums();   // by half second, 0..1
    final Nums lift = new Nums(), mood = new Nums(), gust = new Nums();
    final Nums seed = new Nums(), into = new Nums(), left = new Nums();
    /** Things heard so far: it changes when the map has more to show. */
    int count;

    /** For {@link #finish}; a map that only listens does not keep them. */
    private final boolean toFinish;
    private final Nums loudDb = new Nums(), deepDb = new Nums();
    private float[][] vec = new float[64][];

    private final int p0 = FeatureExtractor.binOf(220), p1 = FeatureExtractor.binOf(2400);
    private final OnsetDetector note = new OnsetDetector(FeatureExtractor.binOf(200), FeatureExtractor.binOf(1800), 0.022, 0.11, 0.1);
    private final float[] prev = new float[NB];
    private double pitch = 0.5, on, lo = 0.35, hi = 0.65;
    private double slotT, slotP, slotO;
    private double halfT;
    private final double[] h = new double[4], v = new double[VEC];
    private double refLoud = -30, refDeep = -30, swell, slowLift, slowMood = 0.3, wind;
    private double bar = -1, lastPole = -9, drum = -9;
    private final float[][] shapes = new float[96][];
    private int shapeN, shapeAt;
    private double lastRare = -99;
    private final int[] hits = new int[6];

    /** @param toFinish the whole song will be heard and {@link #finish}ed; false = it only listens */
    public SongMap(boolean toFinish) {
        this.toFinish = toFinish;
        for (int l = 0; l < LANES; l++) lanes[l] = new Lane();
    }

    /** The map of no sound at all. */
    @NonNull
    public static SongMap silence() {
        return new SongMap(true).finish();
    }

    /** Seconds heard. */
    public double seconds() {
        return time;
    }

    /** 0..1 out of whole numbers, the same in the pilot. */
    static double dice(int a, int b) {
        int h = a * 374761393 + b * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xffff) / 65536.0;
    }

    /** The song goes on: it was {@code f} for {@code dt} seconds. */
    public void hear(@NonNull Features f, double dt) {
        if (!(dt > 0)) return;
        double t = time += dt;
        // What stands by the road: one thing for each hit, near for the strong ones.
        double noted = note.update(f.raw, prev, dt);
        double full = 0.55 + 0.45 * clamp(f.level, 0, 1);
        if (f.punch > 0) plant(KICK, t, f.punch * full, 0, 0.44, 1, 3);
        if (f.snareHit > 0) plant(SNARE, t, f.snareHit * full, 0, 0.40, 2, 4);
        if (f.punch > 0 || f.snareHit > 0) drum = t;
        if (noted > 0 && t - drum > 0.07) plant(NOTE, t, noted * full, pitch, 0.34, 2, 5);   // (a drum is heard in the middle too)
        if (f.hatHit > 0) plant(HAT, t, f.hatHit * full, 0, 0.09, 0, 0);
        if (f.punch > 0 || f.snareHit > 0 || noted > 0) rare(f, t, full);
        System.arraycopy(f.raw, 0, prev, 0, NB);

        // The tune: where the strongest voice of the middle sits.
        double s = 0, c = 0, m = 0;
        for (int k = p0; k < p1; k++) {
            double r = f.raw[k], w = r * r * r * r;
            s += w;
            c += w * k;
            if (r > m) m = r;
        }
        if (s > 1e-5) pitch = ease(pitch, (c / s - p0) / (p1 - p0), dt, 0.05, 0.05);
        on = ease(on, smooth(0.15, 0.6, m), dt, 0.06, 0.35);
        // Its own range, so a tune that moves little still moves the line.
        if (on > 0.3) {
            lo = ease(lo, pitch, dt, 20, 0.5);
            hi = ease(hi, pitch, dt, 0.5, 20);
        }
        double wide = Math.max(hi - lo, 0.10), mid = (hi + lo) / 2;
        slotP += clamp(0.5 + (pitch - mid) / wide, 0, 1) * dt;
        slotO += on * dt;
        slotT += dt;
        if (slotT >= SLOT - 1e-6) {
            tune.add(slotP / slotT);
            tuneOn.add(slotO / slotT);
            slotT = slotP = slotO = 0;
        }

        // A pole at each bar; with no bar to go by, the line still goes on.
        if ((bar >= 0 && f.barPhase < bar - 0.5 && t - lastPole > 1.1) || t - lastPole > 3.2) {
            poles.add(t);
            lastPole = t;
        }
        bar = f.barPhase;

        // Each half second: how loud, how deep, and what it is like.
        h[0] += f.loudDb * dt;
        h[1] += f.deepDb * dt;
        h[2] += f.mid * dt;
        h[3] += f.high * dt;
        for (int i = 0; i < SHAPE; i++) {
            double a = 0;
            for (int k = i * 8; k < i * 8 + 8; k++) a += f.raw[k];
            v[i] += a / 8 * dt;
        }
        halfT += dt;
        if (halfT >= HALF - 1e-6) half(f);
    }

    private void half(@NonNull Features f) {
        double w = halfT, loudNow = h[0] / w, deepNow = h[1] / w;
        refLoud = Math.max(loudNow, refLoud - 0.06);
        refDeep = Math.max(deepNow, refDeep - 0.06);
        double l = part(loudNow, refLoud), d = part(deepNow, refDeep);
        loud.add(l);
        deep.add(d);
        midd.add(h[2] / w);
        keen.add(h[3] / w);
        if (toFinish) {
            loudDb.add(loudNow);
            deepDb.add(deepNow);
            float[] o = new float[VEC];
            for (int i = 0; i < SHAPE; i++) o[i] = (float) (v[i] / w);
            o[SHAPE] = (float) l;
            o[SHAPE + 1] = (float) d;
            o[SHAPE + 2] = (float) (Math.min(hits[KICK], 2) * 0.35);
            o[SHAPE + 3] = (float) (Math.min(hits[SNARE], 2) * 0.35);
            o[SHAPE + 4] = (float) (Math.min(hits[HAT], 4) * 0.15);
            if (loud.n > vec.length) vec = Arrays.copyOf(vec, vec.length * 2);
            vec[loud.n - 1] = o;
        }
        // Live, the passage is how the last while has been.
        double was = slowLift;
        swell = ease(swell, 0.4 * l + 0.6 * d, w, 4, 5);
        slowLift = ease(slowLift, swell, w, 4, 5);         // twice, so no ripple of it reaches the land
        slowMood = ease(slowMood, clamp(0.65 * slowLift + 0.9 * (f.bright - 0.25), 0, 1), w, 6, 6);
        wind = Math.max(wind * Math.exp(-w / 2.2), smooth(0.02, 0.06, slowLift - was));
        lift.add(slowLift);
        mood.add(slowMood);
        gust.add(wind);
        seed.add(0);
        into.add(seed.n * HALF);
        left.add(99);
        Arrays.fill(h, 0);
        Arrays.fill(v, 0);
        Arrays.fill(hits, 0);
        halfT = 0;
    }

    /** 0..1: how loud this is beside the loudest of the song. */
    private static double part(double db, double ref) {
        return db < -68 ? 0 : clamp(1 + (db - ref) / 26, 0, 1);
    }

    /** One thing by the road, in the first lane from {@code a} to {@code b} with room for it. */
    private void plant(int kind, double t, double strength, double high, double gap, int a, int b) {
        hits[kind]++;
        int n = b - a + 1, step = (int) Math.round(high * 12);
        // The strong ones stand nearest; among equals they take turns, so a steady drum is not a fence.
        int at = Math.min(n - 1, (int) Math.floor((1 - clamp((strength - 0.40) / 0.45, 0, 1)) * n * 0.8 + dice(count, kind) * n * 0.55));
        for (int i = 0; i < n; i++, at = (at + 1) % n) {
            Lane l = lanes[a + at];
            if (l.t.n > 0 && t - l.t.a[l.t.n - 1] < gap) continue;
            l.t.add(t);
            l.what.add(kind + clamp(strength, 0, 0.99));
            l.pitch.add(high);
            l.seed.add(dice(kind * 31 + step, count % 5));       // the same sound makes the same few trees
            break;
        }
        count++;
    }

    /** A sound unlike the others of the last while gets a landmark. */
    private void rare(@NonNull Features f, double t, double strength) {
        float[] s = new float[SHAPE];
        double n = 0;
        for (int i = 0; i < SHAPE; i++) {
            double a = 0;
            for (int k = i * 8; k < i * 8 + 8; k++) a += Math.max(0, f.raw[k] - 0.6 * prev[k]);
            s[i] = (float) a;
            n += a * a;
        }
        n = Math.sqrt(n);
        if (n < 0.05) return;
        for (int i = 0; i < SHAPE; i++) s[i] = (float) (s[i] / n);
        double near = 0;
        for (int j = 0; j < shapeN; j++) {
            double d = 0;
            for (int i = 0; i < SHAPE; i++) d += (double) s[i] * shapes[j][i];
            if (d > near) near = d;
        }
        if (shapeN >= 12 && near < 0.80 && t - lastRare > 9) {
            Lane l = lanes[6];
            l.t.add(t);
            l.what.add(RARE + clamp(strength, 0, 0.99));
            l.pitch.add(pitch);
            l.seed.add(dice(77, l.t.n));
            lastRare = t;
        }
        shapes[shapeAt] = s;                      // the oldest goes
        shapeAt = (shapeAt + 1) % shapes.length;
        shapeN = Math.min(shapeN + 1, shapes.length);
    }

    // ---------------------------------------------------------------- the whole song, once heard to its end

    /** The song is over: what only its end tells. */
    @NonNull
    public SongMap finish() {
        int n = loud.n;
        whole = true;
        // A hit is known a moment after it sounds; looking back, each goes where it belongs.
        for (Lane l : lanes) for (int i = 0; i < l.t.n; i++) l.t.a[i] -= LATE;
        for (int i = 0; i < poles.n; i++) poles.a[i] -= LATE;
        if (n >= 4) {
            double rl = top(loudDb), rd = top(deepDb);
            for (int i = 0; i < n; i++) {
                loud.a[i] = part(loudDb.a[i], rl);
                deep.a[i] = part(deepDb.a[i], rd);
                vec[i][SHAPE] = (float) loud.a[i];
                vec[i][SHAPE + 1] = (float) deep.a[i];
            }
            // The tune eased both ways, so the line leads into each note.
            soften(tune, 1);
            parts(n);
            soften(loud, 3);
            soften(deep, 3);
            soften(midd, 3);
            soften(keen, 3);
        }
        vec = new float[0][];
        return this;
    }

    private static double top(@NonNull Nums a) {
        double[] s = Arrays.copyOf(a.a, a.n);
        Arrays.sort(s);
        return s[Math.min(s.length - 1, (int) Math.floor(s.length * 0.95))];
    }

    /** Each number with its neighbours, {@code r} to each side, the near ones most. */
    private static void soften(@NonNull Nums a, int r) {
        double[] o = new double[a.a.length];
        for (int i = 0; i < a.n; i++) {
            double s = 0, w = 0;
            for (int j = -r; j <= r; j++) {
                int k = Math.max(0, Math.min(a.n - 1, i + j)), g = r + 1 - Math.abs(j);
                s += a.a[k] * g;
                w += g;
            }
            o[i] = s / w;
        }
        a.a = o;
    }

    private double[] mean(int from, int to) {
        double[] m = new double[VEC];
        for (int i = from; i < to; i++) for (int k = 0; k < VEC; k++) m[k] += (double) vec[i][k] / (to - from);
        return m;
    }

    private static double far(@NonNull double[] a, @NonNull double[] b) {
        double d = 0;
        for (int k = 0; k < VEC; k++) d += (a[k] - b[k]) * (a[k] - b[k]);
        return Math.sqrt(d);
    }

    /** Finds the passages: where the sound changes for good, which of them are the same again, how big each one is. */
    private void parts(int n) {
        int reach = 12;                  // six seconds to each side
        // How different the six seconds before are from the six after.
        double[] news = new double[n];
        java.util.List<Integer> order = new java.util.ArrayList<>();
        for (int i = 4; i <= n - 4; i++) {
            news[i] = far(mean(Math.max(0, i - reach), i), mean(i, Math.min(n, i + reach)));
            if (news[i] >= 0.26) order.add(i);
        }
        order.sort((x, y) -> news[x] != news[y] ? Double.compare(news[y], news[x]) : x - y);
        java.util.List<Integer> starts = new java.util.ArrayList<>();
        starts.add(0);
        for (int i : order) {
            boolean ok = i >= 8 && i <= n - 8;
            for (int s : starts) if (Math.abs(s - i) < 12) ok = false;
            if (ok) starts.add(i);
        }
        java.util.Collections.sort(starts);
        java.util.List<double[]> means = new java.util.ArrayList<>();
        java.util.List<Integer> label = new java.util.ArrayList<>();
        java.util.List<Double> size = new java.util.ArrayList<>();
        int labels = 0;
        for (int p = 0; p < starts.size(); p++) {
            int a = starts.get(p), b = p + 1 < starts.size() ? starts.get(p + 1) : n;
            double[] m = mean(Math.min(a + 1, b - 1), b);
            means.add(m);
            int best = -1;
            double bd = 0.24;
            for (int q = 0; q < p; q++) {
                double d = far(m, means.get(q));
                if (d < bd) {
                    bd = d;
                    best = q;
                }
            }
            label.add(best >= 0 ? label.get(best) : labels++);
            size.add(0.4 * m[SHAPE] + 0.6 * m[SHAPE + 1]);
        }
        // Two alike side by side are one.
        for (int p = starts.size() - 1; p > 0; p--) {
            if (!label.get(p).equals(label.get(p - 1))) continue;
            size.set(p - 1, (size.get(p - 1) + size.get(p)) / 2);
            starts.remove(p);
            label.remove(p);
            size.remove(p);
        }
        int count = starts.size();
        // A passage that returns is the same size and the same mood each time.
        double[] big = new double[labels];
        int[] times = new int[labels];
        for (int p = 0; p < count; p++) {
            big[label.get(p)] += size.get(p);
            times[label.get(p)]++;
        }
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (int l = 0; l < labels; l++) {
            big[l] /= times[l];
            low = Math.min(low, big[l]);
            high = Math.max(high, big[l]);
        }
        double[] rank = new double[labels];
        for (int l = 0; l < labels; l++) {
            int under = 0;
            for (int j = 0; j < labels; j++) if (big[j] < big[l] || (big[j] == big[l] && j < l)) under++;
            rank[l] = labels < 2 ? 0.4 : under / (double) (labels - 1);
        }
        for (int p = 0; p < count; p++) {
            int a = starts.get(p), b = p + 1 < count ? starts.get(p + 1) : n, l = label.get(p);
            double even = high - low > 0.08 ? (big[l] - low) / (high - low) : big[l];
            double rise = clamp(big[l] * (0.45 + 0.55 * even), 0, 1);
            double up = p > 0 ? rise - lift.a[a - 1] : 0;
            for (int i = a; i < b; i++) {
                lift.a[i] = rise;
                mood.a[i] = rank[l];
                seed.a[i] = l;
                into.a[i] = (i - a) * HALF;
                left.a[i] = (b - i) * HALF;
                gust.a[i] = smooth(0.10, 0.35, up) * Math.exp(-(i - a) * HALF / 2.6);
            }
        }
        // Nothing turns on the spot: the land takes some seconds to rise, the sky to change.
        soften(lift, 12);
        soften(mood, 5);
    }

    /** One of the half-second lists at {@code t}, between its numbers. */
    static double at(@NonNull Nums a, double t) {
        if (a.n == 0) return 0;
        double x = clamp(t / HALF - 0.5, 0, a.n - 1);
        int i = (int) Math.floor(x), j = Math.min(a.n - 1, i + 1);
        return a.a[i] + (a.a[j] - a.a[i]) * (x - i);
    }

    static double clamp(double v, double a, double b) {
        return v < a ? a : (v > b ? b : v);
    }

    private static double ease(double cur, double target, double dt, double up, double down) {
        return cur + (target - cur) * (1 - Math.exp(-dt / (target > cur ? up : down)));
    }

    static double smooth(double a, double b, double v) {
        double t = clamp((v - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
