package cc.joycreator.avatar.draw;

/**
 * W1-P055: live motion blur on the puppet in the Avatar room, the cheap way. Pure Java (no Android), so a PC check can fail it.
 *
 * <p>Nothing is solved twice. The stage already poses the character once a frame; when it is moving fast, the same drawing is laid
 * a few more times, faintly, at poses part-way back to the previous frame's pose (every vertex blended between the two frames),
 * oldest first, with the true pose on top at full strength. At rest, or when the frame is late, this class says "none" and the
 * room draws exactly what it drew before: zero cost off, and it sheds itself first when the phone slows down.</p>
 */
public final class PuppetBlur {
    private PuppetBlur() {}

    /** The most extra drawings of the character on one frame. */
    public static final int MAX_GHOSTS = 3;
    /** Under this many pixels of travel in one frame nothing is drawn extra (and the blur fades in over the next {@link #RAMP_PX}). */
    public static final float START_PX = 4f;
    public static final float RAMP_PX = 8f;
    /** A ghost is laid about every this many pixels of travel. */
    public static final float SPACING_PX = 10f;
    /** A frame longer than this (under 50 per second): at most one ghost. */
    public static final float SLOW_FRAME_S = 0.022f;
    /** A frame longer than this (under 30 per second): none, the room is already struggling. */
    public static final float VERY_SLOW_FRAME_S = 0.034f;
    /** How strong the nearest ghost is at full speed (of a whole drawing). */
    public static final float GHOST_ALPHA = 0.45f;
    /** Vertices looked at per piece when measuring speed. */
    private static final int SAMPLES = 12;

    /** What to lay under the true pose: {@code back[i]} is how far toward the previous pose (0..1), {@code alpha[i]} its strength; oldest first. */
    public static final class Plan {
        public final int ghosts;
        public final float[] back, alpha;

        Plan(int ghosts, float[] back, float[] alpha) { this.ghosts = ghosts; this.back = back; this.alpha = alpha; }
    }

    public static final Plan NONE = new Plan(0, new float[0], new float[0]);

    /** Largest distance, in pixels of the screen, any sampled vertex of one piece moved between two frames (0 when they do not line up). */
    public static float movedPx(float[] prev, float[] cur, float scale) {
        if (prev == null || cur == null || prev.length != cur.length || cur.length < 2) return 0f;
        int n = cur.length / 2;
        int step = Math.max(1, n / SAMPLES);
        float best = 0f;
        for (int i = 0; i < n; i += step) {
            float dx = cur[2 * i] - prev[2 * i], dy = cur[2 * i + 1] - prev[2 * i + 1];
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d > best) best = d;
        }
        return best * Math.abs(scale);
    }

    /** The plan for one frame: {@code moved} pixels of travel since the last frame, {@code dtSeconds} since the last frame was drawn. */
    public static Plan plan(boolean on, float moved, float dtSeconds) {
        if (!on || !(dtSeconds > 0f) || dtSeconds > VERY_SLOW_FRAME_S) return NONE;   // (a stall or a jump is a long gap too: none)
        if (!(moved > START_PX)) return NONE;
        int cap = dtSeconds > SLOW_FRAME_S ? 1 : MAX_GHOSTS;
        int n = Math.min(cap, (int) Math.ceil(moved / SPACING_PX));
        if (n < 1) return NONE;
        float strength = Math.min(1f, (moved - START_PX) / RAMP_PX);
        float[] back = new float[n], alpha = new float[n];
        for (int i = 0; i < n; i++) {
            int k = n - i;                                       // oldest first: k = n .. 1
            back[i] = (float) k / (n + 1);
            alpha[i] = strength * GHOST_ALPHA * (float) (n - k + 1) / n;
        }
        return new Plan(n, back, alpha);
    }

    /** One vertex list blended toward the previous frame's: {@code cur + (prev - cur) * back}. {@code into} is reused when it fits. */
    public static float[] toward(float[] cur, float[] prev, float back, float[] into) {
        float[] o = into != null && into.length == cur.length ? into : new float[cur.length];
        for (int i = 0; i < cur.length; i++) o[i] = cur[i] + (prev[i] - cur[i]) * back;
        return o;
    }
}
