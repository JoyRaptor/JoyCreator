package cc.joycreator.avatar.ui;

import java.util.Set;

/**
 * The pilot's small body map as numbers ({@code cards.bodyMap}, its {@code SHAPES} / {@code SHAPES4} in the viewBox 0 0 104 124,
 * drawn 74 x 92 at the left of the panel's head), and which zone a tap belongs to. Plain Java, so it is checked on the PC
 * ({@code tools/jvm-harness/run-avatar-panelhead.sh}).
 *
 * <p>A tap anywhere on the map picks the zone nearest to it (audit item 18: the old labelled map took only taps within a few units of
 * its thin lines, so its words did nothing). An empty zone's plus, when the tap is on it, wins first: it brings art in for that zone.
 */
final class MapZones {
    private MapZones() {
    }

    /** The viewBox. */
    static final float W = 104, H = 124;

    /**
     * {zone, kind, numbers, plus x, plus y}: kind L = line (x1 y1 x2 y2), Q = curve (x0 y0 cx cy x1 y1), R = rounded box (x y w h rx),
     * C = circle (cx cy r). In drawing order; the plus (and the middle of the zone) is where an empty zone shows its plus.
     */
    static final Object[][] TWO = {
            {"ground", "L", new float[]{24, 120, 78, 120}, 50f, 120f},
            {"tail", "Q", new float[]{64, 84, 82, 96, 92, 110}, 95f, 114f},
            {"legR", "L", new float[]{43, 84, 41, 112}, 38f, 116f}, {"legL", "L", new float[]{57, 84, 59, 112}, 62f, 116f},
            {"armR", "L", new float[]{34, 50, 17, 76}, 12f, 80f}, {"armL", "L", new float[]{66, 50, 83, 76}, 88f, 80f},
            {"body", "R", new float[]{33, 43, 34, 42, 13}, 50f, 64f}, {"head", "C", new float[]{50, 23, 17}, 50f, 23f},
            {"extra", "R", new float[]{82, 6, 13, 13, 4}, 88.5f, 12.5f}};
    /** Something on four legs, side on: its front legs where a biped has arms. */
    static final Object[][] FOUR = {
            {"ground", "L", new float[]{22, 117, 94, 117}, 58f, 117f},
            {"tail", "Q", new float[]{84, 58, 95, 54, 99, 42}, 99f, 37f},
            {"legR", "L", new float[]{71, 74, 69, 106}, 68f, 111f}, {"legL", "L", new float[]{80, 74, 84, 106}, 86f, 111f},
            {"armR", "L", new float[]{37, 74, 33, 106}, 31f, 111f}, {"armL", "L", new float[]{46, 74, 50, 106}, 52f, 111f},
            {"body", "R", new float[]{29, 48, 57, 28, 13}, 58f, 62f}, {"head", "C", new float[]{19, 40, 15}, 19f, 40f},
            {"extra", "R", new float[]{82, 6, 13, 13, 4}, 88.5f, 12.5f}};

    /** Is it a stroke (line or curve) rather than a filled shape. */
    static boolean isLine(Object[] z) {
        return "L".equals(z[1]) || "Q".equals(z[1]);
    }

    /** The zone a tap at (x, y) in map units belongs to: an empty zone's plus under it, else the nearest zone. Never null. */
    static String at(float x, float y, boolean four, Set<String> has) {
        Object[][] zs = four ? FOUR : TWO;
        String best = null;
        float bd = Float.MAX_VALUE;
        for (Object[] z : zs) {                                                      // an empty zone's plus (not the ground's, not Extras')
            if (has.contains(z[0]) || "ground".equals(z[0]) || "extra".equals(z[0])) continue;
            float d = (float) Math.hypot(x - (Float) z[3], y - (Float) z[4]);
            if (d < 8 && d < bd) {
                bd = d;
                best = (String) z[0];
            }
        }
        if (best != null) return best;
        for (Object[] z : zs) {
            float d = distance(z, x, y);
            if (d < bd) {
                bd = d;
                best = (String) z[0];
            }
        }
        return best;
    }

    /** How far (x, y) is from the zone's drawing, 0 inside a filled one. */
    static float distance(Object[] z, float x, float y) {
        float[] v = (float[]) z[2];
        switch ((String) z[1]) {
            case "R": {
                float dx = Math.max(Math.max(v[0] - x, 0), x - (v[0] + v[2])), dy = Math.max(Math.max(v[1] - y, 0), y - (v[1] + v[3]));
                return (float) Math.hypot(dx, dy);
            }
            case "C":
                return Math.max(0, (float) Math.hypot(x - v[0], y - v[1]) - v[2]);
            case "Q": {
                float d = Float.MAX_VALUE, px = v[0], py = v[1];
                for (int i = 1; i <= 8; i++) {                                       // the curve as eight short lines
                    float t = i / 8f, u = 1 - t;
                    float qx = u * u * v[0] + 2 * u * t * v[2] + t * t * v[4], qy = u * u * v[1] + 2 * u * t * v[3] + t * t * v[5];
                    d = Math.min(d, seg(x, y, px, py, qx, qy));
                    px = qx;
                    py = qy;
                }
                return d;
            }
            default:
                return seg(x, y, v[0], v[1], v[2], v[3]);
        }
    }

    private static float seg(float x, float y, float ax, float ay, float bx, float by) {
        float dx = bx - ax, dy = by - ay, l = dx * dx + dy * dy, t = l == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / l));
        return (float) Math.hypot(x - (ax + t * dx), y - (ay + t * dy));
    }
}
