package com.fadcam.ui.dialogkit;

/**
 * The resting heat shimmer under Joybot in a pop-up (UI-DIALOGS step 5, POINTS DLG-b): a few faint strands of heat
 * that waver up from his seat while he hovers, the way air shimmers over something hot. Pure arithmetic, no Android,
 * so the JVM test can hold it (tools/jvm-harness/run-dialogkit.sh).
 *
 * <p>Cheap by construction: {@link #STRANDS} strands of {@link #POINTS} points, drawn by {@link RestingHazeView} in
 * the same frames Joybot already draws (his view redraws every frame anyway), so it adds a few path strokes and no
 * extra frames, textures or shaders. It loops every {@link #PERIOD_MS} with no seam, and only shows once he has
 * landed ({@link #level}).</p>
 */
public final class RestingHaze {

    private RestingHaze() { }

    /** How many strands, and points along each. */
    public static final int STRANDS = 3;
    public static final int POINTS = 12;
    /** One loop of the waver, ms. */
    public static final long PERIOD_MS = 2400L;
    /** How long the shimmer takes to come up once he has landed, ms. */
    public static final long RISE_MS = 700L;
    /** The strongest a strand gets (alpha 0..1): faint, an ambient extra (owner: subtle and cheap). */
    public static final float PEAK = 0.16f;
    /** Sideways waver at most, as a share of the haze box's width. */
    public static final float AMP = 0.035f;

    /** Where each strand stands across the box (0 = left edge, 1 = right edge). */
    private static final float[] AT = {0.38f, 0.5f, 0.62f};
    /** Each strand's own phase, so they never move together. */
    private static final float[] PHASE = {0f, 2.1f, 4.2f};

    /** How strong the shimmer is {@code msSinceLanded} after he landed: 0 before, easing up to 1 over {@link #RISE_MS}. */
    public static float level(long msSinceLanded) {
        if (msSinceLanded <= 0L) return 0f;
        if (msSinceLanded >= RISE_MS) return 1f;
        float u = msSinceLanded / (float) RISE_MS;
        return u * u * (3f - 2f * u);
    }

    /**
     * Strand {@code i} at time {@code ms}, in a unit box (x 0..1 across, y 0 = his seat at the bottom, 1 = the top of
     * the haze). Fills {@code x}, {@code y} and {@code alpha} ({@link #POINTS} each); alpha is before {@link #level}.
     */
    public static void strand(int i, long ms, float[] x, float[] y, float[] alpha) {
        double t = (ms % PERIOD_MS) / (double) PERIOD_MS;
        for (int k = 0; k < POINTS; k++) {
            float u = k / (float) (POINTS - 1);
            // the waver travels up the strand, two crests a strand, wider as the heat rises
            double wave = Math.sin(2 * Math.PI * (2.0 * u - t) + PHASE[i]);
            float env = (float) Math.sin(Math.PI * u);
            x[k] = AT[i] + AMP * (0.4f + 0.6f * u) * env * (float) wave;
            y[k] = u;
            // faint at the seat and the top, strongest a third of the way up; each strand breathes on its own
            float breathe = 0.75f + 0.25f * (float) Math.sin(2 * Math.PI * t + PHASE[i] * 1.7);
            alpha[k] = PEAK * (float) Math.sin(Math.PI * Math.pow(u, 0.7)) * breathe;
        }
    }
}
