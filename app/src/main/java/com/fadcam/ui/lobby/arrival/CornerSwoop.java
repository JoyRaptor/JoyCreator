package com.fadcam.ui.lobby.arrival;

import androidx.annotation.NonNull;

/**
 * Joybot's flight to his corner (BOT5-d, the owner's picks of 12-10 on the options page, section B): a wind-up, then a
 * swoop, one big arc toward you (2.5 times his size at the top) and down to his seat, then a plop (a squash that springs
 * back, and a ring). The swoop takes 1.8 s; a tap anywhere skips to the landing ({@link #skipTo}). Pure Java: the times
 * and shapes, nothing drawn. {@link HomeFlight} draws it when a chat closes.
 *
 * <p>The arc is the options page's cubic, generalised to any start, seat and screen: both inner points push away from
 * the seat's side of the screen and up, so he swings out over the middle and comes down onto the seat. The inner points
 * are kept on screen, so the whole curve is (a cubic stays inside its four points).</p>
 */
public final class CornerSwoop {

    /** The wind-up before he goes (a crouch back, away from where he is going), the swoop (B8: 1.8 s) and the plop. */
    public static final long WIND_MS = 350L, FLY_MS = 1800L, PLOP_MS = 700L;
    /** B3: how big he gets at the top of the arc, times his size. */
    public static final float PEAK = 2.5f;
    /** Lean into the flight at most this many degrees either way. */
    public static final float MAX_LEAN = 20f;

    public static final int WIND = 0, FLY = 1, PLOP = 2, DONE = 3;

    /** Where he is and how he looks at one moment. */
    public static final class Pose {
        public int phase;
        /** His body centre, in the same space as the start and seat. */
        public float x, y;
        /** Size: 1 = the size he starts at; {@code endScale} on the seat. */
        public float scale = 1f;
        /** Lean, degrees clockwise (a clock-hand turn only: his card always faces you). */
        public float rot;
        /** Squash and stretch on top of the size: 1 = none. */
        public float sx = 1f, sy = 1f;
        /** The landing ring's progress 0..1 while it shows, else -1. */
        public float ring = -1f;
    }

    private final float sx, sy, ex, ey, c1x, c1y, c2x, c2y, w, dp, endScale, backX, backY;

    /**
     * @param fromX    his body centre now
     * @param toX      his seat
     * @param width    the screen (or whatever he flies over), same units
     * @param dp       px per dp
     * @param endScale his size on the seat, as a share of his size now
     */
    public CornerSwoop(float fromX, float fromY, float toX, float toY, float width, float height, float dp, float endScale) {
        sx = fromX;
        sy = fromY;
        ex = toX;
        ey = toY;
        w = Math.max(1f, width);
        this.dp = dp;
        this.endScale = endScale;
        float h = Math.max(1f, height), m = Math.min(24f * dp, Math.min(w, h) / 4f);
        float side = toX < w / 2f ? 1f : -1f;                       // swing out away from the seat's side
        c1x = clamp(fromX + side * .42f * w, m, w - m);
        c1y = clamp(fromY - .24f * h, m, h - m);
        c2x = clamp(toX + side * .56f * w, m, w - m);
        c2y = clamp(toY - .335f * h, m, h - m);
        float bx = c1x - fromX, by = c1y - fromY, len = (float) Math.max(1e-3, Math.hypot(bx, by));
        backX = -bx / len;                                           // the wind-up crouches away from where he goes
        backY = -by / len;
    }

    /** From the start of the wind-up to the end of the plop, ms. */
    public static long totalMs() { return WIND_MS + FLY_MS + PLOP_MS; }

    /** From the start of the wind-up until he touches the seat, ms. */
    public static long landsAtMs() { return WIND_MS + FLY_MS; }

    /** A tap at {@code t} ms: where the clock goes (B8: a tap anywhere skips the flight to the landing). */
    public static long skipTo(long t) { return t < landsAtMs() ? landsAtMs() : t; }

    /** The pose {@code t} ms after the wind-up began. */
    @NonNull
    public Pose at(long t, @NonNull Pose p) {
        p.rot = 0f;
        p.sx = p.sy = 1f;
        p.ring = -1f;
        if (t < WIND_MS) {
            float v = Math.max(0f, t) / (float) WIND_MS, s = (float) Math.sin(Math.PI * v);
            p.phase = WIND;
            p.x = sx + backX * 10f * dp * s;
            p.y = sy + backY * 10f * dp * s + 7f * dp * s;           // and a little dip, a crouch
            p.scale = 1f;
            p.sx = 1f + .08f * s;
            p.sy = 1f - .10f * s;
            return p;
        }
        if (t < WIND_MS + FLY_MS) {
            float k = (t - WIND_MS) / (float) FLY_MS, u = easeIO(k);
            p.phase = FLY;
            p.x = bez(sx, c1x, c2x, ex, u);
            p.y = bez(sy, c1y, c2y, ey, u);
            // toward you and back: a smooth bump to PEAK at the top, handing over to his seat size as he comes down; on
            // the clock rather than along the eased path, so the size changes at an even, followable rate
            float wgt = smooth((k - .55f) / .45f);
            p.scale = (1f - wgt) * (1f + (PEAK - 1f) * (float) Math.sin(Math.PI * k)) + wgt * endScale;
            // head first: he leans the way he is going, upright again as he comes down onto the seat
            float lean = 12.4f * bezD(sx, c1x, c2x, ex, u) / w;
            p.rot = clamp(lean, -MAX_LEAN, MAX_LEAN) * smooth(u / .12f) * (1f - smooth((u - .8f) / .2f));
            return p;
        }
        p.x = ex;
        p.y = ey;
        p.scale = endScale;
        if (t < totalMs()) {
            float v = (t - WIND_MS - FLY_MS) / (float) PLOP_MS;
            // B4 plop: squashed on touching down, springs back past round a couple of times, settles
            float q = (float) (Math.exp(-6.0 * v) * Math.cos(v * 18.0)) * (1f - smooth((v - .85f) / .15f));
            p.phase = PLOP;
            p.sx = 1f + .22f * q;
            p.sy = 1f - .22f * q;
            p.ring = v;
            return p;
        }
        p.phase = DONE;
        return p;
    }

    /** The landing ring's radius at progress {@code v}, px (the options page: 10 growing to 56). */
    public float ringRadius(float v) { return (10f + 46f * v) * dp; }

    static float bez(float a, float b, float c, float d, float u) {
        float m = 1f - u;
        return m * m * m * a + 3f * m * m * u * b + 3f * m * u * u * c + u * u * u * d;
    }

    static float bezD(float a, float b, float c, float d, float u) {
        float m = 1f - u;
        return 3f * m * m * (b - a) + 6f * m * u * (c - b) + 3f * u * u * (d - c);
    }

    static float easeIO(float t) {
        t = clamp(t, 0f, 1f);
        return t < .5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    }

    static float smooth(float t) {
        t = clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    static float clamp(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }
}
