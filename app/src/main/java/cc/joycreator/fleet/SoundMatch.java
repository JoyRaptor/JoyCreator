package cc.joycreator.fleet;

/**
 * Finds how far apart two recordings of the same moment are, from their sound (FLD-e, G4). It compares when each gets
 * suddenly louder, not how loud it is, so a phone across the room still matches, looks only around where the clocks
 * put it, and says when it cannot tell (a steady beat). Studio's Sync clips by sound (TrackAligner) searches widely
 * around zero for clips nobody timed. Plain Java for the JVM harness.
 */
public final class SoundMatch {

    /** Loudness steps a second, as Studio's waveforms have them: 20 ms each, less than a video frame. */
    public static final int STEPS_PER_S = 50;
    /** Below this the best place is no better than the others, so the sound says nothing. */
    static final float SURE = 0.25f;

    public static final class Result {
        /** How many ms later the same moment is in the second recording; meaningless unless {@link #sure}. */
        public final long offsetMs;
        public final boolean sure;
        public final float score;

        Result(long offsetMs, boolean sure, float score) {
            this.offsetMs = offsetMs;
            this.sure = sure;
            this.score = score;
        }
    }

    private SoundMatch() {}

    /**
     * @param a        loudness of the first recording, {@link #STEPS_PER_S} a second
     * @param b        loudness of the second
     * @param guessMs  where the clocks say the offset is
     * @param aroundMs how far either side of that to look
     */
    public static Result find(float[] a, float[] b, long guessMs, long aroundMs) {
        float[] x = rises(a), y = rises(b);
        int mid = (int) Math.round(guessMs * STEPS_PER_S / 1000.0), around = (int) (aroundMs * STEPS_PER_S / 1000);
        int need = Math.max(2 * STEPS_PER_S, Math.min(x.length, y.length) / 4);   // enough of both must overlap
        float best = -1f;
        int at = mid;
        float[] scores = new float[2 * around + 1];
        for (int d = mid - around; d <= mid + around; d++) {
            float s = score(x, y, d, need);
            scores[d - mid + around] = s;
            if (s > best) {
                best = s;
                at = d;
            }
        }
        // Sure only when it is good AND clearly better than anywhere else: a steady beat matches at every beat.
        float next = 0f;
        for (int i = 0; i < scores.length; i++) {
            if (Math.abs(i + mid - around - at) > STEPS_PER_S / 10) next = Math.max(next, scores[i]);
        }
        return new Result(Math.round(at * 1000.0 / STEPS_PER_S), best >= SURE && best > next * 1.25f, best);
    }

    /** Where the sound grows, in relative terms, with its average taken away. */
    static float[] rises(float[] loud) {
        float[] r = new float[loud.length];
        double sum = 0;
        for (int i = 1; i < loud.length; i++) {
            r[i] = Math.max(0f, (float) (Math.log(loud[i] + 1e-3) - Math.log(loud[i - 1] + 1e-3)));
            sum += r[i];
        }
        float mean = loud.length == 0 ? 0f : (float) (sum / loud.length);
        for (int i = 0; i < r.length; i++) r[i] -= mean;
        return r;
    }

    /** How alike the two are when b runs d steps late: 1 is the same, 0 unrelated. */
    private static float score(float[] x, float[] y, int d, int need) {
        int from = Math.max(0, -d), to = Math.min(x.length, y.length - d);
        if (to - from < need) return 0f;
        double xy = 0, xx = 0, yy = 0;
        for (int i = from; i < to; i++) {
            float p = x[i], q = y[i + d];
            xy += p * q;
            xx += p * p;
            yy += q * q;
        }
        return xx <= 0 || yy <= 0 ? 0f : (float) (xy / Math.sqrt(xx * yy));
    }
}
