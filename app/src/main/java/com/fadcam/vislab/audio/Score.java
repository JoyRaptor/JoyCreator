package com.fadcam.vislab.audio;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The picture of a {@link SongMap} around one moment that shaders read ({@code uScore}, common.glsl): 1024 columns, now
 * in the middle, and a line for each thing the map knows. The lanes, the tune and the poles go by tenths of a second,
 * the rest by half seconds.
 *
 * <p>The web pilot's {@code Score} (tools/vislab-web/vislab-score.js) is the same, step for step. Plain Java:
 * {@code tools/jvm-harness/run-songmap.sh}.</p>
 */
public final class Score {

    public static final int COLS = 1024, ROWS = 18;
    /** Lines: two for each lane, then the tune and poles, how loud, which passage, the mood and the wind. */
    public static final int TUNE = 14, LAND = 15, PART = 16, MOOD = 17;
    public static final double SLOT = SongMap.SLOT, HALF = SongMap.HALF;
    private static final int MID = COLS / 2;

    /** {@link #ROWS} lines of {@link #COLS} times four numbers. */
    public final float[] rows = new float[COLS * ROWS * 4];

    private long slot = Long.MIN_VALUE;
    @Nullable private SongMap map;
    private int count = -1;
    private double over = 1, loop;
    private double now;
    private boolean fresh = true;

    /**
     * Stands at {@code t} seconds of {@code map}.
     *
     * @param loop  seconds in one turn of a song that goes round ({@code t} keeps counting up); its end then runs on into
     *              its start. 0 = it plays once
     * @param heard the map that was made while listening, when the whole song became known in the middle of it
     * @param over  how far the land has gone over from the one to the other, 0..1
     */
    public void stand(@NonNull SongMap map, double t, double loop, @Nullable SongMap heard, double over) {
        now = t;
        if (heard == null) over = 1;
        long slot = (long) Math.floor(t / SLOT + 1e-6);
        if (map == this.map && slot == this.slot && map.count == count && over == this.over && loop == this.loop) return;
        this.map = map;
        this.slot = slot;
        this.count = map.count;
        this.over = over;
        this.loop = loop;
        fresh = true;
        float[] o = rows;
        for (int l = 0; l < SongMap.LANES; l++) lane(map.lanes[l], l * 2 * COLS);
        line(map);
        long half = (long) Math.floor(t / HALF + 1e-6);
        int hn = map.loud.n;
        for (int c = 0; c < COLS; c++) {
            // Past either end of the song the same land runs on and sinks into the plain.
            long h = half - MID + c;
            int k = hn > 0 ? (int) Math.max(0, Math.min(hn - 1, h)) : 0;
            long out = Math.abs(h - k), turn = 0;
            double in = (h - k) * HALF;
            if (loop > 0 && hn > 0 && h >= 0) {
                turn = (long) Math.floor(h * HALF / loop);
                k = Math.min(hn - 1, (int) Math.floor((h * HALF - turn * loop) / HALF + 1e-6));
                out = 0;
                in = 0;
            }
            double still = hn > 0 ? 1 - SongMap.smooth(0, 1, out / 20.0) : 0, hush = hn > 0 ? 1 - SongMap.smooth(0, 1, out / 8.0) : 0;
            int a = (LAND * COLS + c) * 4, p = (PART * COLS + c) * 4, m = (MOOD * COLS + c) * 4;
            o[a] = (float) (of(map.loud, k, turn) * hush);
            o[a + 1] = (float) (of(map.deep, k, turn) * hush);
            o[a + 2] = (float) (of(map.midd, k, turn) * hush);
            o[a + 3] = (float) (of(map.keen, k, turn) * hush);
            o[p] = (float) (of(map.lift, k, turn) * still);
            o[p + 1] = hn > 0 ? (float) map.seed.a[k] : 0f;
            o[p + 2] = (float) ((hn > 0 ? map.into.a[k] : 0) + in);
            o[p + 3] = hn > 0 && out == 0 ? (float) map.left.a[k] : 99f;
            o[m] = hn > 0 ? (float) of(map.mood, k, turn) : 0.3f;
            o[m + 1] = hn > 0 ? (float) (map.gust.a[k] * hush) : 0f;
            o[m + 2] = 0f;
            o[m + 3] = 0f;
            if (over < 1) {
                double at = (h + 0.5) * HALF + heard.time - t;
                o[a] = mix(SongMap.at(heard.loud, at), o[a], over);
                o[a + 1] = mix(SongMap.at(heard.deep, at), o[a + 1], over);
                o[a + 2] = mix(SongMap.at(heard.midd, at), o[a + 2], over);
                o[a + 3] = mix(SongMap.at(heard.keen, at), o[a + 3], over);
                o[p] = mix(SongMap.at(heard.lift, at), o[p], over);
                o[m] = mix(SongMap.at(heard.mood, at), o[m], over);
                o[m + 1] *= (float) over;
            }
        }
    }

    /** Two lines of the picture: by each column the last thing of the lane by then, and the next after it. */
    private void lane(@NonNull SongMap.Lane l, int row) {
        int n = l.t.n;
        double from = (slot - MID) * SLOT;
        long turn = loop > 0 ? Math.max(0, (long) Math.floor(from / loop)) : 0;
        int i = after(l.t, from - turn * loop);          // the first one later than this column
        for (int c = 0; c < COLS; c++) {
            double at = (slot - MID + c) * SLOT;
            while (n > 0) {
                if (i == n) {
                    if (!(loop > 0)) break;
                    i = 0;
                    turn++;
                }
                if (l.t.a[i] + turn * loop > at) break;
                i++;
            }
            if (i > 0) put(row + c, l, i - 1, turn * loop - at);
            else if (turn > 0 && n > 0) put(row + c, l, n - 1, (turn - 1) * loop - at);
            else put(row + c, l, -1, 0);
            put(row + COLS + c, l, i < n ? i : -1, turn * loop - at);
        }
    }

    private void put(int x, @NonNull SongMap.Lane l, int i, double off) {
        x *= 4;
        rows[x] = i >= 0 ? (float) (l.t.a[i] + off) : 99f;
        rows[x + 1] = i >= 0 ? (float) l.what.a[i] : 0f;
        rows[x + 2] = i >= 0 ? (float) l.pitch.a[i] : 0f;
        rows[x + 3] = i >= 0 ? (float) l.seed.a[i] : 0f;
    }

    /** The tune and the poles. Before the song and after it the line goes on, a pole every 2.4 seconds. */
    private void line(@NonNull SongMap map) {
        double[] p = map.poles.a;
        int n = map.poles.n, end = map.tune.n;
        double from = (slot - MID) * SLOT, first = n > 0 ? p[0] : 0, last = n > 0 ? p[n - 1] : 0;
        long turn = loop > 0 ? Math.max(0, (long) Math.floor(from / loop)) : 0;
        int i = after(map.poles, from - turn * loop);
        for (int c = 0; c < COLS; c++) {
            long s = slot - MID + c;
            double at = s * SLOT;
            int x = (TUNE * COLS + c) * 4;
            while (n > 0) {
                if (i == n) {
                    if (!(loop > 0)) break;
                    i = 0;
                    turn++;
                }
                if (p[i] + turn * loop > at) break;
                i++;
            }
            long k = loop > 0 && s >= 0 ? (long) Math.floor((at - Math.floor(at / loop) * loop) / SLOT + 1e-6) : s;
            boolean in = k >= 0 && k < end;
            rows[x] = in ? (float) map.tune.a[(int) k] : 0.5f;
            rows[x + 1] = in ? (float) map.tuneOn.a[(int) k] : 0f;
            double was;
            if (i > 0) was = i < n ? p[i - 1] + turn * loop : last + Math.floor((at - last) / 2.4) * 2.4;
            else if (turn > 0 && n > 0) was = last + (turn - 1) * loop;
            else was = first - Math.ceil((first - at) / 2.4) * 2.4;
            double next = i < n && (i > 0 || turn > 0) ? p[i] + turn * loop : was + 2.4;
            rows[x + 2] = (float) (was - at);
            rows[x + 3] = (float) (next - at);
        }
    }

    /** Number {@code k} of a half-second list; where a song that goes round meets itself, its end leans to its start and back. */
    private double of(@NonNull SongMap.Nums a, int k, long turn) {
        int n = a.n;
        if (n == 0) return 0;
        if (!(loop > 0)) return a.a[k];
        double lean = (a.a[0] - a.a[n - 1]) * 0.5;
        double v = a.a[k] + lean * (1 - SongMap.smooth(0, 1, (n - 1 - k) / 12.0));
        if (turn > 0) v -= lean * (1 - SongMap.smooth(0, 1, k / 12.0));
        return v;
    }

    private static float mix(double a, double b, double k) {
        return (float) (a + (b - a) * k);
    }

    private static int after(@NonNull SongMap.Nums a, double t) {
        int lo = 0, hi = a.n;
        while (lo < hi) {
            int m = (lo + hi) >>> 1;
            if (a.a[m] <= t) lo = m + 1;
            else hi = m;
        }
        return lo;
    }

    /** One number of a half-second line {@code back} seconds before now, as shaders read it (scoreHalf). */
    public float half(int line, int i, double back) {
        double x = SongMap.clamp(MID + (intoHalf() - back) / HALF - 0.5, 0, COLS - 1);
        int c = (int) Math.floor(x), o = (line * COLS + c) * 4 + i, e = (line * COLS + Math.min(COLS - 1, c + 1)) * 4 + i;
        return (float) (rows[o] + (rows[e] - rows[o]) * (x - c));
    }

    /** Seconds since this tenth of a second began. */
    public double intoSlot() {
        return now - slot * SLOT;
    }

    /** Seconds since this half second began. */
    public double intoHalf() {
        return now - Math.floor(now / HALF + 1e-6) * HALF;
    }

    /** The moment it stands at. */
    public double now() {
        return now;
    }

    /** True once after the picture changed. */
    public boolean takeFresh() {
        boolean f = fresh;
        fresh = false;
        return f;
    }

    /** The picture has to be sent again (the GPU lost its copy). */
    public void touch() {
        fresh = true;
    }
}
