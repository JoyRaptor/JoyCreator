package com.fadcam.vislab.view;

/**
 * How sharp a live picture may be: less when its frames run long, more again when there is room. The view asks for a smaller
 * buffer by it ({@link VisTextureView}). No Android in it, so it can be tried on a PC.
 */
final class Sharpness {
    /** Share of the view's size. */
    volatile float scale = 1f;
    /** Frames of the second that is being judged. */
    int frames;
    /** After a scale proves too slow, stay below it for a while: no sharpen-blur pumping. */
    private float ceiling = 1f;
    private long ceilingUntilNs;
    private int ceilingStrikes;
    private long statsStartNs;
    private final double[] frameTimes = new double[240];

    /** Another picture, which may be lighter: let it climb. */
    void fresh() {
        ceilingUntilNs = 0;
        ceilingStrikes = 0;
    }

    /**
     * A frame was drawn.
     *
     * @param dt   seconds since the one before, 0.1 at most
     * @param took seconds this one itself took
     * @param auto false: the sharpness is left as it is
     * @return true when a second is over and was judged; {@link #next} then begins another
     */
    boolean frame(double dt, double took, long nowNs, boolean auto) {
        if (frames < frameTimes.length) frameTimes[frames] = dt;
        frames++;
        if (statsStartNs == 0) statsStartNs = nowNs;
        if (nowNs - statsStartNs < 1_000_000_000L) return false;
        if (auto && frames > 3) {
            // Judge the slower quarter of frames (75th percentile): one stall (an app switch, a
            // screenshot) changes nothing, but a look that drops every third frame (45 fps on a
            // 60 Hz screen, a visible stutter) is caught, not just one slow on every frame.
            // The pixel cost goes with scale squared, hence the square root.
            int n = Math.min(frames, frameTimes.length);
            double[] sorted = java.util.Arrays.copyOf(frameTimes, n);
            java.util.Arrays.sort(sorted);
            double median = sorted[(n * 3) / 4];
            float s = scale;
            if (median > 1.0 / 48 && s > 0.4f) {
                float want = (float) (s * Math.sqrt((1.0 / 56) / median));
                scale = Math.max(0.4f, Math.max(s - 0.25f, Math.min(s - 0.05f, want)));
                // Remember what failed; each repeat failure holds off longer (10, 20, 40 s...).
                ceiling = s - 0.05f;
                ceilingStrikes = Math.min(ceilingStrikes + 1, 5);
                ceilingUntilNs = nowNs + (10_000_000_000L << (ceilingStrikes - 1));
            } else if (median < 1.0 / 58 && s < 1f) {
                float cap = nowNs < ceilingUntilNs ? ceiling : 1f;
                if (s + 0.05f <= cap + 1e-4f) scale = Math.min(1f, s + 0.05f);
            }
        }
        return true;
    }

    /** The next second begins. */
    void next(long nowNs) {
        frames = 0;
        statsStartNs = nowNs;
    }
}
