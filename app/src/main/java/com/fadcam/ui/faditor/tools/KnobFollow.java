package com.fadcam.ui.faditor.tools;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * W1-P007: "this knob follows that object". A glow that grows as a title moves across, a blur
 * that rises as a sticker grows.
 *
 * <p><b>Baked, not live</b>, for the reason {@code AudioReactiveLinker} gives: the result is
 * ordinary keyframes on the knob, which the user can see, nudge and delete, and which preview and
 * export already draw the same way. Nothing new runs at render time, so the two cannot disagree.</p>
 *
 * <p>The object's reading is sampled over its time on screen, its lowest value maps to
 * {@code from} and its highest to {@code to}, and the curve is thinned with Ramer-Douglas-Peucker
 * so it keeps the shape of the movement without a key every frame.</p>
 *
 * <p>Android-free; tested by {@code tools/jvm-harness/KnobFollowTest}.</p>
 */
public final class KnobFollow {

    /** One reading of an object over time (across, up, size or turn) at an absolute timeline ms. */
    public interface Sampler { float at(long timelineMs); }

    /** An object a knob can follow, as the editor offers it. */
    public static final class Source {
        @NonNull public final String label;
        public final long startMs, endMs;
        /** Across, Up, Size, Turn — in that order, matching {@link #PROPS}. */
        @NonNull public final Sampler[] readings;

        public Source(@NonNull String label, long startMs, long endMs, @NonNull Sampler across,
                      @NonNull Sampler up, @NonNull Sampler size, @NonNull Sampler turn) {
            this.label = label;
            this.startMs = startMs;
            this.endMs = endMs;
            this.readings = new Sampler[]{across, up, size, turn};
        }
    }

    /** The readings a knob can follow, in the order {@link Source#readings} holds them. */
    public static final String[] PROPS = {"across", "up", "size", "turn"};

    /** Sample step. 40 ms is a key per frame at 25 fps before thinning. */
    public static final long STEP_MS = 40;
    /** An object that moves less than this share of its own reading is "not moving". */
    public static final float STILL = 1e-4f;
    /** Longest stretch baked for an object that runs to the end of the project. */
    public static final long OPEN_END_MS = 20_000;

    /** The baked keys: absolute timeline ms and the knob's value there. */
    public static final class Keys {
        public final long[] ms;
        public final float[] value;
        Keys(long[] ms, float[] value) { this.ms = ms; this.value = value; }
        public int size() { return ms.length; }
    }

    private KnobFollow() { }

    /**
     * Bake {@code s} over {@code [startMs, endMs]} onto a knob running {@code from} → {@code to}.
     * Returns null when the object does not move over that time (nothing to follow), so the
     * caller can say so instead of writing a flat line.
     *
     * @param tolerance simplification tolerance as a share of {@code |to - from|}
     */
    public static Keys bake(@NonNull Sampler s, long startMs, long endMs,
                            float from, float to, float tolerance) {
        if (endMs == Long.MAX_VALUE || endMs <= startMs) endMs = startMs + OPEN_END_MS;
        // Steps strictly inside the span, then the end itself as the last sample.
        int n = (int) Math.max(1, Math.min(5000, (endMs - startMs + STEP_MS - 1) / STEP_MS));
        long[] ts = new long[n + 1];
        float[] raw = new float[n + 1];
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int i = 0; i <= n; i++) {
            long t = i == n ? endMs : startMs + i * STEP_MS;
            if (i > 0 && t <= ts[i - 1]) t = ts[i - 1] + 1;
            ts[i] = t;
            raw[i] = s.at(t);
            lo = Math.min(lo, raw[i]);
            hi = Math.max(hi, raw[i]);
        }
        float span = hi - lo;
        if (!(span > STILL * Math.max(1f, Math.abs(hi)))) return null;
        float[] vs = new float[ts.length];
        for (int i = 0; i < ts.length; i++) vs[i] = from + (raw[i] - lo) / span * (to - from);
        boolean[] keep = new boolean[ts.length];
        keep[0] = keep[ts.length - 1] = true;
        rdp(ts, vs, 0, ts.length - 1, Math.max(1e-6f, tolerance * Math.abs(to - from)), keep);
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < keep.length; i++) if (keep[i]) idx.add(i);
        long[] outT = new long[idx.size()];
        float[] outV = new float[idx.size()];
        for (int i = 0; i < idx.size(); i++) { outT[i] = ts[idx.get(i)]; outV[i] = vs[idx.get(i)]; }
        return new Keys(outT, outV);
    }

    /**
     * Where the knob goes as the object moves: from its current value, half its range toward the
     * end with more room, so the follow is visible and stays inside the knob's limits.
     */
    public static float target(float current, float min, float max) {
        float half = (max - min) * 0.5f;
        return (max - current >= current - min) ? Math.min(max, current + half)
                : Math.max(min, current - half);
    }

    private static void rdp(long[] ts, float[] vs, int a, int b, float eps, boolean[] keep) {
        if (b <= a + 1) return;
        double dt = ts[b] - ts[a];
        int worst = -1;
        double worstD = eps;
        for (int i = a + 1; i < b; i++) {
            double expect = vs[a] + (vs[b] - vs[a]) * ((ts[i] - ts[a]) / dt);
            double dist = Math.abs(vs[i] - expect);
            if (dist > worstD) { worstD = dist; worst = i; }
        }
        if (worst < 0) return;
        keep[worst] = true;
        rdp(ts, vs, a, worst, eps, keep);
        rdp(ts, vs, worst, b, eps, keep);
    }
}
