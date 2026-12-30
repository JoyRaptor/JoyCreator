package cc.joycreator.avatar.ui;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The angles pad's diamonds (audit item 22): between the drawing in hand and each drawing whose territory touches it, the
 * pilot's pad draws a line and a diamond at the midpoint, pink when the two share landmarks. Pure: tested by
 * tools/jvm-harness/CardOrderTest.java.
 */
final class PadDiamonds {
    private PadDiamonds() {
    }

    /**
     * The pilot's AL.bridge.neighbours: the dots whose midpoint with {@code cur} is no nearer (by 0.02) to any third dot than
     * to the two of them. {@code at[i]} = {x, y} in -1..1. Returns their indexes.
     */
    static List<Integer> neighbours(float[][] at, int cur) {
        List<Integer> out = new ArrayList<>();
        if (cur < 0 || cur >= at.length || at[cur] == null) return out;
        for (int o = 0; o < at.length; o++) {
            if (o == cur || at[o] == null) continue;
            double mx = (at[cur][0] + at[o][0]) / 2.0, my = (at[cur][1] + at[o][1]) / 2.0;
            double d = Math.hypot(at[cur][0] - mx, at[cur][1] - my);
            boolean ok = true;
            for (int k = 0; k < at.length && ok; k++)
                if (k != cur && k != o && at[k] != null && Math.hypot(at[k][0] - mx, at[k][1] - my) < d - 0.02) ok = false;
            if (ok) out.add(o);
        }
        return out;
    }

    /**
     * Whether drawings {@code a} and {@code b} of a turning set share landmarks: some part's marks have points and both
     * drawings have places for them (the set's "marks": {part: {pts: [...], at: {drawingId: [...]}}}). A plain reading of
     * the pilot's bridge.count &gt; 0, not the solver's full bridge.
     */
    static boolean shared(JSONObject set, String a, String b) {
        JSONObject marks = set == null ? null : set.optJSONObject("marks");
        if (marks == null) return false;
        for (Iterator<String> it = marks.keys(); it.hasNext(); ) {
            JSONObject mk = marks.optJSONObject(it.next());
            JSONArray pts = mk == null ? null : mk.optJSONArray("pts");
            JSONObject at = mk == null ? null : mk.optJSONObject("at");
            if (pts == null || pts.length() == 0 || at == null) continue;
            JSONArray ra = at.optJSONArray(a), rb = at.optJSONArray(b);
            if (ra != null && rb != null && ra.length() > 0 && rb.length() > 0) return true;
        }
        return false;
    }

    /**
     * The diamond a tap at (px, py) means, or -1: within reach, and nearer than every dot (a tap on a dot stays a tap on that dot).
     * {@code diamonds[i]} and {@code dots[i]} are x, y in pixels.
     */
    static int hit(List<float[]> diamonds, List<float[]> dots, float px, float py, float reach) {
        int best = -1;
        double bd = reach;
        for (int i = 0; i < diamonds.size(); i++) {
            double d = Math.hypot(diamonds.get(i)[0] - px, diamonds.get(i)[1] - py);
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        if (best < 0) return -1;
        for (float[] q : dots) if (Math.hypot(q[0] - px, q[1] - py) <= bd) return -1;
        return best;
    }
}
