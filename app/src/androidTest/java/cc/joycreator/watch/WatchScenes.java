package cc.joycreator.watch;

import java.util.Random;

/**
 * Scenes for the camera that waits for movement, drawn point by point with the noise of a real sensor, so that what is really in
 * them is known. 320 by 180, 6 looks a second; the same number gives the same pictures. Plain Java: the PC tests
 * (tools/jvm-harness/run-watch.sh, run-watcholdnew.sh) compile this very file, and the phone test uses it too.
 */
public final class WatchScenes {
    public static final int W = 320, H = 180, FPS = 6;
    /** What happens, happens between these two seconds. */
    public static final int FROM = 10, TO = 20, LONG = 50;

    /** The scene; whether a take must begin (1) or must not (0). */
    public static final String[][] ALL = {
            {"quiet room, day", "0"}, {"quiet room, night", "0"}, {"somebody walks by", "1"}, {"somebody far away", "1"},
            {"somebody at night", "1"}, {"a hand at the edge", "1"}, {"somebody in dark clothes", "1"}, {"a cat runs through", "1"},
            {"somebody comes and stays, still", "1"}, {"the light grows and fades", "0"}, {"a lamp is switched on", "0"},
            {"the camera is knocked", "0"}, {"a curtain sways, always", "0"}, {"rain on the window", "0"},
            {"somebody walks by a swaying curtain", "1"}, {"somebody sits and talks", "1"}};

    /**
     * More ways a camera itself is moved, and one where somebody walks by meanwhile. Kept apart from the sixteen, so that those
     * stay as they were drawn, point for point. Made with {@link #knock}.
     */
    public static final String[][] KNOCKS = {
            {"the camera is tapped once and rings out", "0"}, {"the camera shakes a little for five seconds", "0"},
            {"the camera is pushed slowly to another view", "0"}, {"somebody walks by while the camera is knocked", "1"}};

    private final String what;
    private final Random r;
    private final float[] place = new float[(W + 40) * (H + 40)];
    /** How hard the one tap is, in points of the picture, and to which side. */
    private final float tap;

    public WatchScenes(int kind, long seed) {
        this(ALL[kind][0], seed * 100 + kind);
    }

    /** Scene {@code kind} of {@link #KNOCKS}. */
    public static WatchScenes knock(int kind, long seed) {
        return new WatchScenes(KNOCKS[kind][0], seed * 100 + ALL.length + kind);
    }

    private WatchScenes(String scene, long number) {
        what = scene;
        r = new Random(number);
        float[][] waves = new float[14][];
        for (int i = 0; i < waves.length; i++) {
            waves[i] = new float[]{0.01f + r.nextFloat() * 0.12f, 0.01f + r.nextFloat() * 0.12f, r.nextFloat() * 6, 3 + r.nextFloat() * 9};
        }
        for (int y = 0; y < H + 40; y++) {
            for (int x = 0; x < W + 40; x++) {
                float v = 105;
                for (float[] w : waves) v += w[3] * (float) Math.sin(x * w[0] + y * w[1] + w[2]);
                if (x > 200 && x < 270 && y > 30 && y < 110) v += 45;                 // a window
                if (y > 150) v -= 30;                                                 // the floor
                place[y * (W + 40) + x] = v;
            }
        }
        tap = what.contains("tapped") ? (3 + r.nextFloat() * 5) * (r.nextBoolean() ? 1 : -1) : 0;
    }

    /** Look number {@code n}; to be asked for in order. */
    public byte[] look(int n) {
        float t = n / (float) FPS, e = t - FROM;
        boolean on = t >= FROM && t < TO, night = what.contains("night");
        float noise = night ? 6f : 2.2f, dim = night ? 0.35f : 1f, gain = 0, slope = 0, jx = 0, jy = 0;
        if (what.startsWith("the light")) gain = 22 * (float) Math.sin(t * 0.35);
        if (what.startsWith("a lamp") && on) {
            gain = 35;
            slope = 45;
        }
        if (what.contains("knocked") && on && e < 2.5f) {
            jx = r.nextInt(15) - 7;
            jy = r.nextInt(11) - 5;
        }
        if (what.contains("tapped") && on) {                                          // to one side, back beyond, and less each time
            float swing = tap * (float) (Math.exp(-e * FPS / 1.5) * Math.cos(Math.PI * Math.round(e * FPS)));
            if (Math.abs(swing) > 0.1f) {
                jx = swing;
                jy = swing / 2;
            }
        }
        if (what.contains("shakes") && on && e < 5) {
            jx = (r.nextFloat() * 2 - 1) * 2;
            jy = r.nextInt(3) - 1;
        }
        if (what.contains("pushed") && t >= FROM) {                                   // and there it stays
            jx = 5 * Math.min(3, e);
            jy = 2 * Math.min(3, e);
        }
        float sway = what.contains("curtain") ? 3.2f * (float) Math.sin(t * 2.4) : 0;
        byte[] out = new byte[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                float px = x + 20 + jx;
                if (x >= 200 && x < 250 && y > 20 && y < 140) px += sway;
                int ix = (int) Math.floor(px), row = (y + 20 + (int) jy) * (W + 40);
                float f = px - ix, v = (place[row + ix] * (1 - f) + place[row + ix + 1] * f) * dim + gain + slope * x / W;
                if (on) v = thing(x, y, e, v, dim);
                out[y * W + x] = (byte) Math.max(0, Math.min(255, Math.round(v + (float) r.nextGaussian() * noise)));
            }
        }
        if (what.startsWith("rain")) {
            for (int k = 0; k < 40; k++) {
                int x = r.nextInt(W), y = r.nextInt(H - 8);
                for (int j = 0; j < 7; j++) out[(y + j) * W + x] = (byte) Math.min(255, (out[(y + j) * W + x] & 255) + 25);
            }
        }
        return out;
    }

    private float thing(int x, int y, float e, float v, float dim) {
        if (what.startsWith("somebody walks") || what.contains("night") && what.startsWith("somebody")) return body(x, y, 20 + e * 24, 100, 17, 55, 60 * dim, v);
        if (what.startsWith("somebody far")) return body(x, y, 60 + e * 7, 80, 4, 9, 52, v);
        if (what.contains("dark clothes")) return body(x, y, 20 + e * 24, 100, 17, 55, 88, v);
        if (what.startsWith("a hand")) return body(x, y, 318 - 9 * (float) Math.abs(Math.sin(e * 1.6)), 95, 9, 13, 170, v);
        if (what.startsWith("a cat")) return e < 2.2f ? body(x, y, e * 150, 158, 13, 7, 40, v) : v;
        if (what.contains("stays")) return body(x, y, Math.min(150, 20 + e * 50), 100, 17, 55, 60, v);
        if (!what.contains("sits")) return v;
        float w = body(x, y, 120, 125, 24, 45, 70, v);
        w = body(x, y, 120 + 3 * (float) Math.sin(e * 1.3), 70 + 2 * (float) Math.sin(e * 2.1), 10, 13, 165, w);
        return body(x, y, 146 + 12 * (float) Math.sin(e * 2.7), 118 + 14 * (float) Math.cos(e * 1.9), 6, 6, 165, w);
    }

    private static float body(int x, int y, float cx, float cy, float rx, float ry, float bright, float v) {
        float dx = (x - cx) / rx, dy = (y - cy) / ry, d = dx * dx + dy * dy;
        if (d >= 1.1f) return v;
        float cloth = bright + 9 * (float) Math.sin((x - cx) * 0.5 + (y - cy) * 0.23);
        return v + (cloth - v) * Math.min(1, (1.1f - d) * 5);
    }
}
