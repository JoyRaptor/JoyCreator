package cc.joycreator.avatar.ui;

import java.util.List;

/**
 * The room's motion, the pilot's numbers (audit item 3; tools/avatarlab/index.html and al-stages.js): the path tabs slide in
 * ({@code crumbIn} .22 s ease-out, from 26 px to the left at 30% width) and fold away ({@code crumbOut} .15 s ease-in, to 20%
 * width) before the tap that backs out takes effect; chip and tab state changes ease over .15 s ({@code transition: all .15s});
 * presses .12 s. Pure Java so {@code RoomMotionTest} runs it; {@link RoomAnim} plays these on views.
 */
public final class RoomMotion {
    private RoomMotion() {}

    public static final int CRUMB_IN_MS = 220, CRUMB_OUT_MS = 150;
    /** How far left a tab starts (in) or ends (out), in dp (the pilot's 26 css px). */
    public static final float CRUMB_DX_DP = 26f;
    public static final float CRUMB_IN_SCALE = 0.3f, CRUMB_OUT_SCALE = 0.2f;
    /** A chip's or tab's colour change, and a panel coming in (the pilot's .15 s). */
    public static final int STATE_MS = 150;
    /** The hint pill's line changing: it comes in as a path tab does. */
    public static final int HINT_IN_MS = CRUMB_IN_MS;
    /** The Menu sheet rising from the bottom edge (ease-out, as the path tab comes in). */
    public static final int SHEET_UP_MS = CRUMB_IN_MS;

    /** CSS {@code ease-out} = cubic-bezier(0, 0, .58, 1); {@code ease-in} = cubic-bezier(.42, 0, 1, 1). */
    public static final float[] EASE_OUT = {0f, 0f, 0.58f, 1f}, EASE_IN = {0.42f, 0f, 1f, 1f};

    /**
     * The pilot's {@code stages.crumbs} rule: the tabs from the first one that differs from the last path slide in; none slide
     * when there was no path before (the room just opened). Returns that index, or {@code now.size()} when none slide.
     */
    public static int firstNew(List<String> was, List<String> now) {
        if (was == null || was.isEmpty()) return now.size();
        int same = 0;
        while (same < now.size() && same < was.size() && eq(now.get(same), was.get(same))) same++;
        return same;
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    /** A cubic-bezier ease (x1, y1, x2, y2) at time {@code t} in 0..1: the progress, 0..1. */
    public static float ease(float[] cb, float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        float lo = 0f, hi = 1f, s = t;
        for (int i = 0; i < 40; i++) {                        // solve x(s) = t by halving (x is monotonic on 0..1)
            s = (lo + hi) / 2f;
            if (bez(cb[0], cb[2], s) < t) lo = s; else hi = s;
        }
        return bez(cb[1], cb[3], s);
    }

    private static float bez(float p1, float p2, float s) {
        float u = 1f - s;
        return 3f * u * u * s * p1 + 3f * u * s * s * p2 + s * s * s;
    }

    /** {@code crumbIn} at time t (0..1): {translateX in dp, scaleX, alpha}. */
    public static float[] crumbIn(float t) {
        float p = ease(EASE_OUT, t);
        return new float[]{-CRUMB_DX_DP * (1f - p), CRUMB_IN_SCALE + (1f - CRUMB_IN_SCALE) * p, p};
    }

    /** {@code crumbOut} at time t (0..1): {translateX in dp, scaleX, alpha}. */
    public static float[] crumbOut(float t) {
        float p = ease(EASE_IN, t);
        return new float[]{-CRUMB_DX_DP * p, 1f - (1f - CRUMB_OUT_SCALE) * p, 1f - p};
    }
}
