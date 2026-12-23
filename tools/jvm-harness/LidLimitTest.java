import cc.joycreator.avatar.perform.Moods;
import cc.joycreator.avatar.solve.CharacterSolver;
import cc.joycreator.avatar.solve.Item;
import cc.joycreator.avatar.solve.Signals;
import cc.joycreator.avatar.solve.SolveOut;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The owner, 12-22, on Happy's eyes: "somewhere between as they are and middle ... The only risk is the eyes looking closed with
 * extreme expressions". Happy lifts the lower lid by 0.55, and an upper and a lower lid together never close an eye by accident, on
 * Topps, Pip and every starter, at every head angle. What is meant to close still does: a blink, a wink, the upper lid by itself.
 *
 * It measures what is drawn: where the middle of each lid's edge lands, as a share of the eye's own height in that pose.
 * Run: bash tools/jvm-harness/run-avatar-lidlimit.sh
 */
public class LidLimitTest {
    static final double OPEN = 0.38;                                  // the least of an eye's height left open by lids adding up
    static int pass, fail;

    static void ok(boolean b, String what) {
        if (b) pass++; else fail++;
        if (!b || what.charAt(0) != ' ') System.out.println((b ? "OK    " : "FAIL  ") + what.trim());
    }

    public static void main(String[] a) throws Exception {
        double[] happy = Moods.TABLE.get("Cheery");
        ok(Math.abs(happy[2] - 0.55) < 1e-9, "Happy lifts the lower lid by 0.55 (" + happy[2] + ")");
        List<String> files = new ArrayList<>(Arrays.asList("app/src/main/assets/avatar/topps.character.json", "app/src/main/assets/avatar/pip.character.json"));
        File[] st = new File("app/src/main/assets/avatar/starters").listFiles((d, n) -> n.endsWith(".character.json"));
        Arrays.sort(st);
        for (File f : st) files.add(f.getPath());
        for (String f : files) character(CharacterSolverTest.read(f), new File(f).getName().replace(".character.json", ""));
        System.out.println("LidLimitTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** What stacks: name to {lidUp, lidTilt, lidLow}. */
    static Map<String, double[]> strong() {
        double[] h = Moods.TABLE.get("Cheery");
        Map<String, double[]> m = new LinkedHashMap<>();
        for (Map.Entry<String, double[]> e : Moods.TABLE.entrySet()) {
            double[] q = e.getValue();
            m.put("Happy with " + e.getKey(), new double[]{Math.max(h[0], q[0]), q[1], Math.max(h[2], q[2])});
        }
        m.put("a laugh on the camera", new double[]{0.6, 0, 1});
        m.put("the hardest laugh and squint", new double[]{0.8, 0, 1});
        m.put("a frowning laugh", new double[]{0.8, 1, 1});
        m.put("a worried laugh", new double[]{0.8, -1, 1});
        m.put("a squint alone", new double[]{0, 0, 1});
        return m;
    }

    static void character(String text, String name) throws Exception {
        double least = 9;
        String at = "";
        double[][] heads = {{0, 0, 0}, {-0.45, 0, 0}, {0.45, 0, 0}, {-0.9, 0, 0}, {0.9, 0, 0}, {0, -0.8, 0}, {0, 0.8, 0}, {0.4, 0.4, 0.5}, {0, 0, -0.6}};
        int seen = 0;
        for (double[] hd : heads) for (Map.Entry<String, double[]> e : strong().entrySet()) {
            double[] q = e.getValue();
            for (double o : open(text, hd, q[0], q[1], q[2], 0, 0, false).values()) {
                seen++;
                if (o < least) { least = o; at = e.getKey() + ", head " + Arrays.toString(hd); }
            }
        }
        ok(seen > 0 && least >= OPEN, String.format("%s: the eye stays at least %.0f%% open however the lids add up (least %.0f%%: %s; %d looks)", name, OPEN * 100, least * 100, at, seen));
        /* a harder cheek reach than the maker's own (the eye card goes to 150%) */
        String cheek = cheeks(text, 1.5);
        least = 9;
        for (double[] hd : heads) for (double[] q : strong().values()) for (double o : open(cheek, hd, q[0], q[1], q[2], 0, 0, false).values()) least = Math.min(least, o);
        ok(least >= OPEN, String.format("%s: also with Cheek reach at 150%% (least %.0f%%)", name, least * 100));

        double[] f = {0, 0, 0};
        /* the moods by themselves are as they were: each lid where its own number puts it */
        for (double o : open(text, f, 0, 0, 0, 0, 0, false).values()) ok(o > 0.99, "  " + name + ": Neutral is wide open (" + o + ")");
        for (Map.Entry<String, double[]> e : Moods.TABLE.entrySet()) {
            double[] q = e.getValue();
            Map<String, Double> both = open(text, f, q[0], 0, q[2], 0, 0, false), up = open(text, f, q[0], 0, 0, 0, 0, false), low = open(text, f, 0, 0, q[2], 0, 0, false);
            for (String k : both.keySet()) ok(Math.abs(both.get(k) - (up.get(k) + low.get(k) - 1)) < 0.01, "  " + name + ": " + e.getKey() + " by itself is not trimmed (" + k + ")");
        }
        for (double o : open(text, f, 1, 0, 0, 0, 0, false).values()) ok(o <= 0, "  " + name + ": the upper lid by itself still closes the eye");
        /* what is meant to close, closes: the lids' own blink (Blink by closing the lids), also under the biggest laugh */
        for (double[] q : strong().values()) {
            for (double o : open(text, f, q[0], q[1], q[2], 1, 1, true).values()) ok(o <= 0.001, "  " + name + ": a blink shuts the eye (" + o + ")");
            for (Map.Entry<String, Double> o : open(text, f, q[0], q[1], q[2], 1, 0, true).entrySet())
                ok(o.getKey().startsWith("L") ? o.getValue() <= 0.001 : o.getValue() >= OPEN, "  " + name + ": a wink shuts one eye only (" + o + ")");
        }
        /* nothing jumps: a blink under a laugh, and a squint coming up under half-closed eyes, move a little at a time */
        double jump = 0, back = 0;
        for (double[] q : strong().values()) {
            Map<String, Double> was = null;
            for (int i = 0; i <= 50; i++) {
                Map<String, Double> now = open(text, f, q[0], q[1], q[2], i / 50.0, i / 50.0, true);
                if (was != null) for (String k : now.keySet()) {
                    jump = Math.max(jump, Math.abs(now.get(k) - was.get(k)));
                    back = Math.max(back, now.get(k) - was.get(k));
                }
                was = now;
            }
        }
        Map<String, Double> was = null;
        for (int i = 0; i <= 50; i++) {
            Map<String, Double> now = open(text, f, 0.72, 0, i / 50.0, 0, 0, false);
            if (was != null) for (String k : now.keySet()) jump = Math.max(jump, Math.abs(now.get(k) - was.get(k)));
            was = now;
        }
        ok(jump < 0.1 && back < 0.002, String.format("%s: no jump as the lids move (biggest step %.3f of the eye), and a blink never opens the eye on its way down (%.3f)", name, jump, back));
        System.out.printf("      %s: open: Happy %.0f%%, Happy with Sleepy %.0f%%, Wary %.0f%%, Sleepy %.0f%%%n", name, 100 * min(open(text, f, 0, 0, 0.55, 0, 0, false)),
                100 * min(open(text, f, 0.72, 0, 0.55, 0, 0, false)), 100 * min(open(text, f, 0.4, 0.35, 0.45, 0, 0, false)), 100 * min(open(text, f, 0.72, 0, 0.12, 0, 0, false)));
    }

    static double min(Map<String, Double> m) {
        double b = 9;
        for (double v : m.values()) b = Math.min(b, v);
        return b;
    }

    static String cheeks(String text, double by) throws Exception {
        JSONObject ch = new JSONObject(text);
        CharacterSolverTest.walk(ch.getJSONObject("root"), n -> {
            JSONObject l = n.optJSONObject("lid");
            if (l != null && "lower".equals(l.optString("kind"))) try { l.put("travel", l.optDouble("travel") * by); } catch (org.json.JSONException e) { throw new IllegalStateException(e); }
        });
        return ch.toString();
    }

    /** Each eye showing, by side and place: how much of its height is open between the middles of the two lids' edges (below 0: they cross). */
    static Map<String, Double> open(String text, double[] head, double up, double tilt, double low, double bl, double br, boolean lidBlink) throws Exception {
        Map<String, double[][]> now = edges(text, head, up, tilt, low, bl, br, lidBlink), rest = edges(text, head, 0, 0, 0, 0, 0, lidBlink);
        Map<String, Double> o = new LinkedHashMap<>();
        for (String k : now.keySet()) {
            double[][] n = now.get(k), r = rest.get(k);
            if (r == null || n[0] == null || n[1] == null || r[0] == null || r[1] == null) continue;
            double dx = r[1][0] - r[0][0], dy = r[1][1] - r[0][1], d = Math.hypot(dx, dy), h = d / (1 + 0.12 + 0.12 + 0.0187);     // (at rest the edges wait just outside the eye)
            if (d < 1e-3) continue;
            // along the eye, 0 its top, 1 its bottom (a made lid waits 0.139 above it and 0.12 below it); a lid outside the eye covers nothing
            double top = ((n[0][0] - r[0][0]) * dx + (n[0][1] - r[0][1]) * dy) / d / h - 0.1387, bot = ((n[1][0] - r[0][0]) * dx + (n[1][1] - r[0][1]) * dy) / d / h - 0.1387;
            o.put(k, Math.min(1, bot) - Math.max(0, top));
        }
        return o;
    }

    static final Map<String, JSONObject> CH = new LinkedHashMap<>();
    static final Map<String, CharacterSolver> SV = new LinkedHashMap<>();

    static Map<String, double[][]> edges(String text, double[] head, double up, double tilt, double low, double bl, double br, boolean lidBlink) throws Exception {
        String key = text.hashCode() + "|" + lidBlink;
        if (!SV.containsKey(key)) {
            JSONObject c = new JSONObject(text);
            c.getJSONObject("settings").put("blinkLids", lidBlink);
            CH.put(key, c);
            SV.put(key, new CharacterSolver(c, new CharacterSolverTest.PngPics(c)));
        }
        JSONObject ch = CH.get(key);
        Signals s = new Signals();
        s.turnX = head[0]; s.turnY = head[1]; s.roll = head[2];
        s.lidUp = up; s.lidTilt = tilt; s.lidLow = low; s.blinkL = bl; s.blinkR = br;
        CharacterSolver.Opt opt = new CharacterSolver.Opt();
        opt.live = false;
        SolveOut out = SV.get(key).eval(s, opt);
        Map<String, Item> by = new LinkedHashMap<>();
        IdentityHashMap<Item, Boolean> had = new IdentityHashMap<>();
        for (Item it : out.items) gather(it, by, had);
        Map<String, double[][]> r = new LinkedHashMap<>();
        CharacterSolverTest.walk(ch.getJSONObject("root"), n -> {
            JSONArray k = n.optJSONArray("kids");
            if (k == null) return;
            for (int i = 0; i < k.length(); i++) {
                JSONObject c = k.optJSONObject(i);
                if (c == null || c.optJSONObject("lid") == null) continue;
                Item it = by.get(c.optString("id"));
                if (it == null) continue;
                boolean upper = "upper".equals(c.optJSONObject("lid").optString("kind"));
                double[][] e = r.computeIfAbsent(c.optString("side") + " " + n.optString("id"), q -> new double[2][]);
                e[upper ? 0 : 1] = place(it, 0.5, upper ? 1 - 0.011 : 0.011);
            }
        });
        return r;
    }

    static void gather(Item it, Map<String, Item> by, IdentityHashMap<Item, Boolean> had) {
        if (it == null || had.put(it, true) != null) return;
        by.put(it.id, it);
        if (it.mask == null) return;
        if (it.mask.inside != null) for (Item q : it.mask.inside) gather(q, by, had);
        if (it.mask.cuts != null) for (List<Item> l : it.mask.cuts) for (Item q : l) gather(q, by, had);
        if (it.mask.more != null) for (List<Item> l : it.mask.more) for (Item q : l) gather(q, by, had);
    }

    /** Where a place of a drawing (u, v in 0..1) is drawn. */
    static double[] place(Item it, double u, double v) {
        double[] best = null;
        double worst = -1e9;
        for (int t = 0; t + 2 < it.idx.length; t += 3) {
            int a = it.idx[t] * 2, b = it.idx[t + 1] * 2, c = it.idx[t + 2] * 2;
            double x0 = it.uv[a], y0 = it.uv[a + 1], x1 = it.uv[b] - x0, y1 = it.uv[b + 1] - y0, x2 = it.uv[c] - x0, y2 = it.uv[c + 1] - y0, d = x1 * y2 - x2 * y1;
            if (Math.abs(d) < 1e-12) continue;
            double p = ((u - x0) * y2 - x2 * (v - y0)) / d, q = (x1 * (v - y0) - (u - x0) * y1) / d, in = Math.min(Math.min(p, q), 1 - p - q);
            if (in <= worst) continue;
            worst = in;
            best = new double[]{it.v[a] + p * (it.v[b] - it.v[a]) + q * (it.v[c] - it.v[a]), it.v[a + 1] + p * (it.v[b + 1] - it.v[a + 1]) + q * (it.v[c + 1] - it.v[a + 1])};
        }
        return best;
    }
}
