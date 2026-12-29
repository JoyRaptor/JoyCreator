package com.fadcam.ui.faditor.markers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Auto-markers beyond Detect: the loud moments of a clip's sound (a bang, a clap, a shout), as moments for
 * {@link AutoMarkMapper}. Pure Java so it is tested off the device. Works on the per-bucket peak level (0..1) the
 * waveform analysis already makes, so it costs nothing extra when the waveform has been shown.
 */
public final class LoudMoments {
    private LoudMoments() {}

    /** Never below this, even in a very quiet recording (quiet rooms must not make every rustle a moment). */
    static final float FLOOR = 0.08f;
    /** A moment must stand this many times above the clip's typical level. */
    static final float TIMES_TYPICAL = 4f;
    /** ...and this many times above its talk: in a take with pauses the typical level is the silence, and every sentence stood out. */
    static final float TIMES_TALK = 2.5f;

    /**
     * @param amps         peak level per bucket as it is in the file, 0..1 (WaveformData.levels; in its amplitudes a bang is cut off)
     * @param bucketMs     milliseconds per bucket
     * @param startMs      source time of the first bucket
     * @param max          the most moments to give (the loudest are kept)
     * @param minGapMs     two moments closer than this are one (the louder stays)
     * @return moments labelled "Loud", in time order; confidence is the level
     */
    public static List<AutoMarkMapper.Moment> find(float[] amps, double bucketMs, long startMs, int max, long minGapMs) {
        List<AutoMarkMapper.Moment> out = new ArrayList<>();
        if (amps == null || amps.length == 0 || bucketMs <= 0 || max <= 0) return out;
        float[] sorted = amps.clone();
        Arrays.sort(sorted);
        float typical = sorted[sorted.length / 2];
        float talk = sorted[(int) (sorted.length * 0.8f)];           // a fifth of the clip is at least this loud
        final float threshold = Math.max(FLOOR, Math.max(typical * TIMES_TYPICAL, talk * TIMES_TALK));

        List<Integer> peaks = new ArrayList<>();
        for (int i = 0; i < amps.length; i++) {
            float v = amps[i];
            if (v < threshold) continue;
            boolean up = i == 0 || v >= amps[i - 1];
            boolean down = i == amps.length - 1 || v > amps[i + 1];
            if (up && down) peaks.add(i);
        }
        Collections.sort(peaks, new Comparator<Integer>() {
            @Override public int compare(Integer p, Integer q) { return Float.compare(amps[q], amps[p]); }
        });
        List<Integer> kept = new ArrayList<>();
        for (int p : peaks) {
            if (kept.size() >= max) break;
            boolean near = false;
            for (int k : kept) if (Math.abs(k - p) * bucketMs < minGapMs) { near = true; break; }
            if (!near) kept.add(p);
        }
        Collections.sort(kept);
        for (int p : kept) {
            long t = startMs + Math.round(p * bucketMs);
            out.add(new AutoMarkMapper.Moment(t, t + Math.max(1, Math.round(bucketMs)), "Loud", Math.min(1f, amps[p]), null));
        }
        return out;
    }
}
