package com.fadcam.ui.faditor.puppet;

import com.fadcam.ui.faditor.model.SpeedSpan;

import com.fadcam.ui.faditor.transform.mesh.MeshPoseTrack;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import java.util.Arrays;

/**
 * A picture rig's pin FOLLOWS A VOICE (puppet ledger C4): the pin travels the way it was told while the sound is loud and
 * comes home when it is quiet, so a jaw talks, a head nods or a chest heaves with the words.
 *
 * <p>Baked to ordinary keys, like a dangling pin's swing: what lands scrubs, exports, can be edited by hand and is one
 * undo step. The pin starts and ends where it already stood, so running it again replaces the take instead of stacking
 * on it. Only this pin is written; every other pin keeps its pose or its animation.</p>
 *
 * <p>Plain Java: tested by {@code run-puppet.sh}.</p>
 */
public final class PuppetVoiceDrive {

    private PuppetVoiceDrive() {}

    /** One sound layer as it sits on the timeline, with its analysed loudness. */
    public static final class Sound {
        public final long timelineStartMs, timelineEndMs, sourceInMs, firstBucketMs;
        public final double bucketMs;
        public final float[] amplitudes;
        /** The layer's own speed (STU-8p): source ms per timeline ms. */
        public final float speed;

        /**
         * @param sourceInMs    where in the file the sound starts playing at {@code timelineStartMs}
         * @param amplitudes    peak loudness 0..1 per bucket
         * @param firstBucketMs the file time of the first bucket
         */
        public Sound(long timelineStartMs, long timelineEndMs, long sourceInMs, float[] amplitudes,
                     double bucketMs, long firstBucketMs) {
            this(timelineStartMs, timelineEndMs, sourceInMs, amplitudes, bucketMs, firstBucketMs, 1f);
        }

        public Sound(long timelineStartMs, long timelineEndMs, long sourceInMs, float[] amplitudes,
                     double bucketMs, long firstBucketMs, float speed) {
            this.speed = speed > 0f ? speed : 1f;
            this.timelineStartMs = timelineStartMs;
            this.timelineEndMs = timelineEndMs;
            this.sourceInMs = sourceInMs;
            this.amplitudes = amplitudes;
            this.bucketMs = bucketMs > 0 ? bucketMs : 1;
            this.firstBucketMs = firstBucketMs;
        }
    }

    /** One look per video frame at 30 a second. */
    public static final long STEP_MS = 33L;
    /** A take longer than this is cut here: it is a key per frame before thinning. */
    public static final long MAX_SPAN_MS = 120_000L;
    private static final long MIN_SPAN_MS = 200L;
    /** The quietest recording still treated as full voice; below it, hiss would be amplified into talk. */
    private static final float QUIETEST_VOICE = 0.08f;
    private static final float GATE = 0.12f;
    private static final float ATTACK = 0.7f, RELEASE = 0.35f;
    /** In unit picture space: about two pixels on a thousand-pixel character. */
    private static final float TOLERANCE = 0.002f;
    private static final String LINEAR = "LINEAR";

    /** The stretch both the sound and the picture cover, in timeline ms, or null when there is too little. */
    public static long[] span(Sound sound, long itemStartMs, long itemEndMs) {
        long from = Math.max(itemStartMs, sound.timelineStartMs);
        long to = Math.min(Math.min(itemEndMs, sound.timelineEndMs), from + MAX_SPAN_MS);
        return to - from < MIN_SPAN_MS ? null : new long[]{from, to};
    }

    /**
     * Write the take.
     *
     * @param dx,dy how far the pin travels at full voice, in unit picture space
     * @return how many instants of the voice were sampled and kept as keys; 0 when nothing was written (no overlap,
     *         silence, or a rig that cannot take it)
     */
    public static int drive(MeshWarpSpec spec, PuppetRig rig, int pin, float dx, float dy, Sound sound,
                            long itemStartMs, long itemEndMs) {
        if (spec == null || rig == null || sound == null || sound.amplitudes == null) return 0;
        if (pin < 0 || pin >= rig.pinCount()) return 0;
        int[] comps = PuppetKeys.componentsOf(pin);
        int arity = spec.arity();
        if (comps[1] >= arity) return 0;
        long[] span = span(sound, itemStartMs, itemEndMs);
        if (span == null) return 0;

        float[] level = levels(sound, span[0], span[1]);
        if (level == null) return 0;

        long first = span[0] - itemStartMs, last = span[1] - itemStartMs;
        int n = level.length;
        level[0] = 0f;
        level[n - 1] = 0f;
        long[] at = new long[n];
        for (int i = 0; i < n; i++) at[i] = i == n - 1 ? last : first + i * STEP_MS;

        float[] stood = new float[arity];
        if (!PuppetKeys.readPose(spec, first, stood)) return 0;
        // A bend that was never animated has to be written down first: an empty track would read the OTHER pins as
        // unbent from here on.
        if (!PuppetKeys.isAnimated(spec) && !spec.ensureTrack().put(first, stood.clone(), LINEAR)) return 0;
        MeshPoseTrack track = spec.track();
        dropPosesOnlyThisPinNeeded(track, comps, first, last);
        float[] home = {stood[comps[0]], stood[comps[1]]};

        // Only the instants the shape of the voice needs become keys, and straight lines between them stay within
        // TOLERANCE of what was heard.
        boolean[] keep = new boolean[n];
        keep[0] = true;
        keep[n - 1] = true;
        corners(at, level, 0, n - 1, TOLERANCE / Math.max(1e-6f, Math.max(Math.abs(dx), Math.abs(dy))), keep);
        int kept = 0;
        for (int i = 0; i < n; i++) {
            if (!keep[i]) continue;
            put(track, comps, at[i], home, dx, dy, level[i]);
            kept++;
        }
        // Keys that are there for another pin now say, for this one, what the voice says at their instant.
        for (long t : track.times()) {
            if (t <= first || t >= last) continue;
            int hi = 1;
            while (!keep[hi] || at[hi] < t) hi++;
            int lo = hi - 1;
            while (!keep[lo]) lo--;
            float u = at[hi] == at[lo] ? 0f : (t - at[lo]) / (float) (at[hi] - at[lo]);
            put(track, comps, t, home, dx, dy, level[lo] + (level[hi] - level[lo]) * u);
        }
        return kept;
    }

    /** Write this pin at {@code t}; a key already there keeps its own curve, a new one is straight. */
    private static void put(MeshPoseTrack track, int[] comps, long t, float[] home, float dx, float dy, float v) {
        String curve = LINEAR;
        for (MeshPoseTrack.Pose p : track.poses()) if (p.timeMs == t) curve = p.easing;
        track.putComponents(t, comps, new float[]{home[0] + dx * v, home[1] + dy * v}, curve);
    }

    /** Clear out the range: a key that says nothing about any other pin was only ever the old take. */
    private static void dropPosesOnlyThisPinNeeded(MeshPoseTrack track, int[] comps, long first, long last) {
        int[] others = new int[track.arity() - comps.length];
        for (int c = 0, k = 0; c < track.arity(); c++) if (c != comps[0] && c != comps[1]) others[k++] = c;
        for (int i = track.poses().size() - 2; i > 0; i--) {
            MeshPoseTrack.Pose a = track.poses().get(i - 1), m = track.poses().get(i), b = track.poses().get(i + 1);
            if (m.timeMs <= first || m.timeMs >= last || m.presetOwned) continue;
            float u = (m.timeMs - a.timeMs) / (float) Math.max(1L, b.timeMs - a.timeMs);
            boolean says = false;
            for (int c : others) says |= Math.abs(m.values[c] - (a.values[c] + (b.values[c] - a.values[c]) * u)) > 1e-4f;
            if (!says) track.removeAt(m.timeMs);
        }
    }

    /** Ramer-Douglas-Peucker on loudness against time: keep the sample furthest off the straight line, and recurse. */
    private static void corners(long[] at, float[] v, int lo, int hi, float tolerance, boolean[] keep) {
        int worst = -1;
        float off = tolerance;
        for (int i = lo + 1; i < hi; i++) {
            float u = (at[i] - at[lo]) / (float) (at[hi] - at[lo]);
            float d = Math.abs(v[i] - (v[lo] + (v[hi] - v[lo]) * u));
            if (d > off) {
                off = d;
                worst = i;
            }
        }
        if (worst < 0) return;
        keep[worst] = true;
        corners(at, v, lo, worst, tolerance, keep);
        corners(at, v, worst, hi, tolerance, keep);
    }

    /** Voice strength 0..1 at each step across the span, gated and eased; null when nothing is heard. */
    private static float[] levels(Sound s, long fromMs, long toMs) {
        int n = (int) ((toMs - fromMs + STEP_MS - 1) / STEP_MS) + 1;
        float[] peak = new float[n];
        for (int i = 0; i < n; i++) {
            long source = s.sourceInMs + SpeedSpan.mediaRound(s.speed, fromMs + i * STEP_MS - s.timelineStartMs);
            long a = (long) Math.floor((source - s.firstBucketMs) / s.bucketMs);
            long b = (long) Math.floor((source + STEP_MS - 1 - s.firstBucketMs) / s.bucketMs);
            for (long k = Math.max(0, a); k <= b && k < s.amplitudes.length; k++) {
                peak[i] = Math.max(peak[i], s.amplitudes[(int) k]);
            }
        }
        float[] sorted = peak.clone();
        Arrays.sort(sorted);
        // the 95th percentile, so one cough does not make the rest of the speech a whisper
        float full = Math.max(QUIETEST_VOICE, sorted[(int) ((n - 1) * 0.95f)]);
        float[] out = new float[n];
        float env = 0f;
        boolean heard = false;
        for (int i = 0; i < n; i++) {
            float want = Math.max(0f, Math.min(1f, (peak[i] / full - GATE) / (1f - GATE)));
            env += (want - env) * (want > env ? ATTACK : RELEASE);
            out[i] = env < 0.01f ? 0f : env;
            heard |= out[i] > 0f;
        }
        return heard ? out : null;
    }
}
