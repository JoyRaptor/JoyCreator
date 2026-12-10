package cc.joycreator.avatar.face;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * FACE-2 on the phone: MAKING the face mask (the pilot's {@code tools/avatarlab/al-mask.js}, the model, line for line; phone and
 * pilot are checked equal by {@code tools/jvm-harness/mask_parity.mjs}). The live half ({@link MaskDrive}, the solver's
 * {@code MaskBend}) only READS what this writes.
 *
 * <p>The mask IS the head's own landmarks: the turn set's whole-drawing piece ({@code set.marks['']}). Each mask point is an ordinary
 * numbered landmark that also says what it is ({@code key}, {@code name}, {@code face}: the MediaPipe points it follows,
 * {@code handle}). What the landmarks cannot say lives in {@code set.face}: {@code turn} (a drawing's real turn when the user set
 * it), {@code mine} (places put by hand: they never move again), {@code hid} (hidden / not here / shown, when the user said so),
 * {@code ok} ("Looks right"). Every other place is a GUESS, rewritten by {@link #carry}: the mask in 3D, turned to each drawing's
 * real turn, fitted to the user's places (and to slices named Left Eye, Nose...: Snap to parts), bent by what is left over; with
 * places on drawings turned apart, each point's depth is learned. {@code fit}, written by carry, is what the phone reads live.</p>
 *
 * <p>Frame: the turn set's own. Yaw + turns toward the character's left (the picture's right); pitch + looks up. Mask x + = the
 * character's left, y down, z toward the viewer, about one unit = half a face. Every edit is meant to run inside one undo step.</p>
 */
public final class MaskModel {
    private MaskModel() {}

    /** A picture's size by its image id ({@code {w, h}}), or null when unknown (the room passes its pictures). */
    public interface Sizes {
        double[] wh(String img);
    }

    static final double DG = Math.PI / 180;

    /** The template: key, name, x, y, z, big handle, the face points it follows (MediaPipe; the character's right = the person's right). */
    static final Object[][] TPL = {
            {"foreTop", "Top of the forehead", 0.0, -1.0, 0.3, 0, new int[]{10}}, {"foreMid", "Mid forehead", 0.0, -0.76, 0.52, 0, new int[]{151}},
            {"browMid", "Between the brows", 0.0, -0.52, 0.66, 0, new int[]{9}}, {"bridge", "Bridge of the nose", 0.0, -0.24, 0.8, 0, new int[]{168}},
            {"snout", "Nose", 0.0, 0.1, 1.0, 1, new int[]{1}}, {"lipU", "Upper lip", 0.0, 0.38, 0.86, 0, new int[]{0}}, {"lipD", "Lower lip", 0.0, 0.6, 0.8, 0, new int[]{17}},
            {"chin", "Chin", 0.0, 0.88, 0.62, 0, new int[]{152}},
            {"browRi", "Right brow, inner", -0.26, -0.55, 0.62, 0, new int[]{107}}, {"browRo", "Right brow, outer", -0.78, -0.5, 0.3, 0, new int[]{70}},
            {"eyeR", "Right eye", -0.45, -0.28, 0.55, 1, new int[]{33, 133}}, {"cheekR", "Right cheek", -0.68, 0.2, 0.4, 0, new int[]{205}},
            {"mouthR", "Right mouth end", -0.4, 0.46, 0.5, 1, new int[]{61}}, {"jawR", "Right jaw", -0.72, 0.58, 0.1, 0, new int[]{172}},
            {"browLi", "Left brow, inner", 0.26, -0.55, 0.62, 0, new int[]{336}}, {"browLo", "Left brow, outer", 0.78, -0.5, 0.3, 0, new int[]{300}},
            {"eyeL", "Left eye", 0.45, -0.28, 0.55, 1, new int[]{263, 362}}, {"cheekL", "Left cheek", 0.68, 0.2, 0.4, 0, new int[]{425}},
            {"mouthL", "Left mouth end", 0.4, 0.46, 0.5, 1, new int[]{291}}, {"jawL", "Left jaw", 0.72, 0.58, 0.1, 0, new int[]{397}}
    };
    /** The mask's lines, by key. */
    public static final String[][] EDGES = {{"foreTop", "foreMid"}, {"foreMid", "browMid"}, {"browMid", "bridge"}, {"bridge", "snout"}, {"snout", "lipU"},
            {"mouthR", "lipU"}, {"lipU", "mouthL"}, {"mouthL", "lipD"}, {"lipD", "mouthR"}, {"lipD", "chin"}, {"jawR", "chin"}, {"chin", "jawL"},
            {"browRo", "browRi"}, {"browRi", "browMid"}, {"browMid", "browLi"}, {"browLi", "browLo"}, {"browRo", "cheekR"}, {"cheekR", "jawR"},
            {"browLo", "cheekL"}, {"cheekL", "jawL"}, {"eyeR", "bridge"}, {"bridge", "eyeL"}};
    /** The naming guide for Snap to parts: { names, also }. */
    public static final String[][] NAMING = {{"Left Eye, Right Eye", "or Left Pupil, Right Pupil"}, {"Left Brow, Right Brow", "or Left Eyebrow, Right Eyebrow"},
            {"Nose", "or Snout, Beak, Bill"}, {"Mouth", ""}, {"Chin", ""}, {"Forehead", ""}};

    static Object[] tpl(String key) {
        if (key == null) return null;
        for (Object[] t : TPL) if (t[0].equals(key)) return t;
        return null;
    }

    // ── the tree (the pilot's AL.walk / AL.find: depth first, the node itself first) ──

    interface Visit {
        /** false: do not go into this node's kids. */
        boolean at(JSONObject k);
    }

    static void walk(JSONObject n, Visit fn) {
        if (n == null || !fn.at(n)) return;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) walk(k.optJSONObject(i), fn);
    }

    static JSONObject find(JSONObject n, java.util.function.Predicate<JSONObject> test) {
        final JSONObject[] hit = {null};
        walk(n, k -> {
            if (hit[0] != null) return false;
            if (test.test(k)) { hit[0] = k; return false; }
            return true;
        });
        return hit[0];
    }

    /** The bounds of every drawing under {@code n} in the set's frame ({x0, y0, x1, y1}), or null. */
    static double[] boundsOf(JSONObject n, Sizes sizes) {
        final double[][] b = {null};
        walk(n, k -> {
            if (!"art".equals(k.optString("type"))) return true;
            double[] wh = sizes == null ? null : sizes.wh(k.optString("img", ""));
            if (wh == null) return true;
            double x0 = k.optDouble("x", 0), y0 = k.optDouble("y", 0), x1 = x0 + wh[0], y1 = y0 + wh[1];
            b[0] = b[0] == null ? new double[]{x0, y0, x1, y1}
                    : new double[]{Math.min(b[0][0], x0), Math.min(b[0][1], y0), Math.max(b[0][2], x1), Math.max(b[0][3], y1)};
            return true;
        });
        return b[0];
    }

    // ── the landmarks (the pilot's AL.marks: al-format.js) ──

    // The landmark engine is the room's own (cc.joycreator.avatar.file.Marks, the pilot's AL.marks); these only drop its checked
    // JSONException, which org.json throws only for NaN or a null key.

    static JSONObject piece(JSONObject set, boolean make) {
        try { return cc.joycreator.avatar.file.Marks.piece(set, "", make); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** A drawing's row; made on first use with every point "not here", parked where {@code from} has it (else at 0, 0). */
    static JSONArray row(JSONObject mk, String id, String from) {
        try { return cc.joycreator.avatar.file.Marks.row(mk, id, from); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    static String stateOf(JSONArray q) { return cc.joycreator.avatar.file.Marks.stateOf(q); }

    /** A new landmark placed where {@code places} says; "not here" in every other drawing, parked at the first place. */
    static int addMark(JSONObject mk, Map<String, double[]> places) {
        try { return cc.joycreator.avatar.file.Marks.add(mk, places); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** Take landmark i out of every drawing; the rest are numbered again. An empty piece goes, and so do empty marks. */
    static void removeMark(JSONObject set, int i) {
        try { cc.joycreator.avatar.file.Marks.remove(set, "", i); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    // ── the head and its drawings ──

    /** The drawings of the head the user places on (a mirrored angle reads its source's places, as every landmark). */
    public static List<JSONObject> angles(JSONObject set) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray k = set.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject c = k.optJSONObject(i);
            if (c == null) continue;
            String t = c.optString("type");
            if (!"mirror".equals(t) && ("group".equals(t) || "art".equals(t) || "set".equals(t))) out.add(c);
        }
        return out;
    }

    /** Is this a point the mask moves (a template point or one added on the mask), not a landmark made elsewhere? */
    public static boolean ours(JSONObject p) {
        return p != null && (p.has("key") || p.optBoolean("mask", false));
    }

    public static boolean has(JSONObject set) {
        JSONObject mk = set == null ? null : piece(set, false);
        if (mk == null) return false;
        JSONArray pts = mk.optJSONArray("pts");
        for (int i = 0; i < pts.length(); i++) if (ours(pts.optJSONObject(i))) return true;
        return false;
    }

    /** {@code set.face}, with its turn / mine / hid / ok made. */
    public static JSONObject data(JSONObject set) {
        JSONObject f = set.optJSONObject("face");
        if (f == null) { f = new JSONObject(); put(set, "face", f); }
        for (String k : new String[]{"turn", "mine", "hid", "ok"}) if (f.optJSONObject(k) == null) put(f, k, new JSONObject());
        return f;
    }

    static JSONArray mineList(JSONObject set, String a) {
        JSONObject m = data(set).optJSONObject("mine");
        JSONArray l = m.optJSONArray(a);
        if (l == null) { l = new JSONArray(); put(m, a, l); }
        return l;
    }

    public static boolean isMine(JSONObject set, String a, int i) {
        JSONObject f = set.optJSONObject("face"), m = f == null ? null : f.optJSONObject("mine");
        JSONArray l = m == null ? null : m.optJSONArray(a);
        return l != null && indexOf(l, i) >= 0;
    }

    static String said(JSONObject set, String a, int i) {
        JSONObject f = set.optJSONObject("face"), h = f == null ? null : f.optJSONObject("hid"), r = h == null ? null : h.optJSONObject(a);
        return r == null || !r.has(String.valueOf(i)) ? null : r.optString(String.valueOf(i));
    }

    static boolean gone(String st) { return "behind".equals(st) || "off".equals(st); }

    /** The 3D place of point p: the template's, else the one an added point was given. */
    static double[] base3(JSONObject p) {
        Object[] t = tpl(p.optString("key", null));
        if (t != null) return new double[]{(double) t[2], (double) t[3], (double) t[4]};
        JSONArray x = p.optJSONArray("xyz");
        return x == null ? null : new double[]{x.optDouble(0), x.optDouble(1), x.optDouble(2)};
    }

    // ── geometry: turning the mask, and fitting it to a drawing ──

    /** {cy, sy, cp, sp} */
    static double[] R3(double yaw, double pitch) {
        return new double[]{Math.cos(yaw * DG), Math.sin(yaw * DG), Math.cos(pitch * DG), Math.sin(pitch * DG)};
    }

    static double[] fwd(double[] r, double[] p) {
        double x = p[0] * r[0] + p[2] * r[1], z = -p[0] * r[1] + p[2] * r[0], y = p[1];
        return new double[]{x, y * r[2] - z * r[3], y * r[3] + z * r[2]};
    }

    static double[] back(double[] r, double[] q) {
        double y1 = q[1] * r[2] + q[2] * r[3], z1 = -q[1] * r[3] + q[2] * r[2];
        return new double[]{q[0] * r[0] - z1 * r[1], y1, q[0] * r[1] + z1 * r[0]};
    }

    /** Across and down scaled on their own, no shear. L: {x, y, u, v}. Returns {sx, sy, tx, ty} or null. */
    static double[] solveMap(List<double[]> L) {
        int n = L.size();
        if (n < 2) return null;
        double mx = 0, my = 0, mu = 0, mv = 0;
        for (double[] l : L) { mx += l[0]; my += l[1]; mu += l[2]; mv += l[3]; }
        mx /= n; my /= n; mu /= n; mv /= n;
        double cx = 0, vx = 0, cy = 0, vy = 0;
        for (double[] l : L) {
            cx += (l[0] - mx) * (l[2] - mu); vx += (l[0] - mx) * (l[0] - mx);
            cy += (l[1] - my) * (l[3] - mv); vy += (l[1] - my) * (l[1] - my);
        }
        Double sx = vx > 1e-5 ? cx / vx : null, sy = vy > 1e-5 ? cy / vy : null;
        if (sx == null && sy == null) return null;
        if (sx == null) sx = sy;
        if (sy == null) sy = sx;
        return new double[]{sx, sy, mu - sx * mx, mv - sy * my};
    }

    /** What holds the mask on one drawing: point i, its 3D place, its place in the drawing, and whether the user put it there. */
    static final class Con {
        final int i;
        final double[] p3, uv;
        final boolean mine;

        Con(int i, double[] p3, double[] uv, boolean mine) { this.i = i; this.p3 = p3; this.uv = uv; this.mine = mine; }
    }

    static double turnCost(List<Con> cons, double yaw, double pitch, double[] prior) {
        double[] r = R3(yaw, pitch);
        int behind = 0;
        List<double[]> L = new ArrayList<>();
        for (Con c : cons) {
            double[] q = fwd(r, c.p3);
            if (q[2] < -0.08) behind++;
            L.add(new double[]{q[0], q[1], c.uv[0], c.uv[1]});
        }
        double[] m = solveMap(L);
        if (m == null || m[0] <= 0 || m[1] <= 0) return 1e9;
        double e = 0;
        for (double[] l : L) {
            double ex = m[0] * l[0] + m[2] - l[2], ey = m[1] * l[1] + m[3] - l[3];
            e += ex * ex + ey * ey;
        }
        e = e / L.size() / ((m[0] * m[0] + m[1] * m[1]) / 2);
        double ratio = Math.log(m[0] / m[1]);
        return e + 0.01 * ratio * ratio + 0.04 * behind + 2e-6 * (yaw - prior[0]) * (yaw - prior[0]) + 1.2e-5 * (pitch - prior[1]) * (pitch - prior[1]);
    }

    /** A drawing's real turn from where its points are (a coarse look over every turn, then a fine one): {yaw, pitch, sure 0/1}. */
    static double[] fitTurn(List<Con> cons, double[] prior) {
        if (cons.size() < 3) return new double[]{prior[0], prior[1], 0};
        double bc = 1e9, by = prior[0], bp = prior[1];
        for (int y = -90; y <= 90; y += 3) for (int p = -45; p <= 45; p += 5) {
            double c = turnCost(cons, y, p, prior);
            if (c < bc) { bc = c; by = y; bp = p; }
        }
        double y0 = by, p0 = bp;
        for (double y = y0 - 3; y <= y0 + 3; y++) for (double p = p0 - 5; p <= p0 + 5; p++) {
            if (Math.abs(y) > 90 || Math.abs(p) > 50) continue;
            double c = turnCost(cons, y, p, prior);
            if (c < bc) { bc = c; by = y; bp = p; }
        }
        return new double[]{by, bp, cons.size() >= 4 ? 1 : 0};
    }

    /** Only a nudge: the dot on the pad (the profiles about 75 degrees, up and down about 30). */
    static double[] prior(JSONObject kid) {
        JSONArray at = kid == null ? null : kid.optJSONArray("at");
        double ax = at == null ? 0 : at.optDouble(0, 0), ay = at == null ? 0 : at.optDouble(1, 0);
        return new double[]{Math.max(-1, Math.min(1, ax)) * 75, -Math.max(-1, Math.min(1, ay)) * 30};
    }

    static double[] solve3(double[][] A, double[] b) {
        double[][] M = new double[3][4];
        for (int i = 0; i < 3; i++) { System.arraycopy(A[i], 0, M[i], 0, 3); M[i][3] = b[i]; }
        for (int c = 0; c < 3; c++) {
            int pv = c;
            for (int r = c + 1; r < 3; r++) if (Math.abs(M[r][c]) > Math.abs(M[pv][c])) pv = r;
            double[] t = M[c]; M[c] = M[pv]; M[pv] = t;
            double d = M[c][c] != 0 ? M[c][c] : 1e-9;
            for (int r = 0; r < 3; r++) if (r != c) {
                double f = M[r][c] / d;
                for (int k = c; k < 4; k++) M[r][k] -= f * M[c][k];
            }
        }
        return new double[]{M[0][3] / (M[0][0] != 0 ? M[0][0] : 1e-9), M[1][3] / (M[1][1] != 0 ? M[1][1] : 1e-9), M[2][3] / (M[2][2] != 0 ? M[2][2] : 1e-9)};
    }

    // ── Snap to parts: slices whose names say what they are ──

    static String norm(String s) { return s == null ? "" : s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", ""); }

    static Map<String, double[]> partsOf(JSONObject kid, Sizes sizes) {
        Map<String, double[]> out = new LinkedHashMap<>();
        walk(kid, k -> {
            if (k == kid || !k.has("name") || k.optString("name").isEmpty()) return true;
            double[] b = boundsOf(k, sizes);
            if (b != null) {
                String n = norm(k.optString("name"));
                if (!out.containsKey(n)) out.put(n, b);
            }
            return true;
        });
        return out;
    }

    static double[] partOf(Map<String, double[]> P, String... keys) {
        for (String k : keys) if (P.containsKey(k)) return P.get(k);
        for (String key : keys) {
            String best = null;
            for (String n : P.keySet()) {
                if (!n.startsWith(key)) continue;
                if (key.endsWith("eye") && n.substring(key.length()).startsWith("brow")) continue;
                if (best == null || n.length() < best.length()) best = n;
            }
            if (best != null) return P.get(best);
        }
        return null;
    }

    /** Where the named slices put the mask's points on one drawing ({ key: {x, y} }); {@code "_flipped"} marks a flipped copy. */
    public static Map<String, double[]> snapOf(JSONObject kid, double[] turn, Sizes sizes) {
        Map<String, double[]> P = partsOf(kid, sizes), t = new LinkedHashMap<>();
        double[] r = R3(turn[0], turn[1]), b;
        java.util.function.Predicate<String> vis = key -> {
            Object[] q = tpl(key);
            return fwd(r, new double[]{(double) q[2], (double) q[3], (double) q[4]})[2] > -0.05;
        };
        if ((b = partOf(P, "lefteye", "leftpupil")) != null && vis.test("eyeL")) t.put("eyeL", mid(b));
        if ((b = partOf(P, "righteye", "rightpupil")) != null && vis.test("eyeR")) t.put("eyeR", mid(b));
        if ((b = partOf(P, "nose", "snout", "beak", "bill")) != null) {
            double w = b[2] - b[0], s = Math.min(1, Math.abs(Math.sin(turn[0] * DG)) * 1.1);
            t.put("snout", new double[]{mid(b)[0] * (1 - s) + (turn[0] < 0 ? b[0] + w * 0.02 : b[2] - w * 0.02) * s, mid(b)[1]});
        }
        if ((b = partOf(P, "mouth")) != null) {
            double cy = (b[1] + b[3]) / 2, ww = b[2] - b[0];
            if (vis.test("mouthR")) t.put("mouthR", new double[]{b[0] + ww * 0.06, cy});
            if (vis.test("mouthL")) t.put("mouthL", new double[]{b[2] - ww * 0.06, cy});
        }
        if ((b = partOf(P, "chin")) != null) t.put("chin", new double[]{(b[0] + b[2]) / 2, b[1] + (b[3] - b[1]) * 0.7});
        if ((b = partOf(P, "forehead")) != null) t.put("foreMid", mid(b));
        boolean flipped = false;
        if (t.containsKey("eyeL") && t.containsKey("eyeR") && t.get("eyeL")[0] < t.get("eyeR")[0]) {
            flipped = true;
            double[] e = t.get("eyeL");
            t.put("eyeL", t.get("eyeR"));
            t.put("eyeR", e);
        }
        Double eyeMid = t.containsKey("eyeL") && t.containsKey("eyeR") ? (Double) ((t.get("eyeL")[0] + t.get("eyeR")[0]) / 2)
                : t.containsKey("snout") ? (Double) t.get("snout")[0] : null;
        String[][][] sides = flipped
                ? new String[][][]{{{"R"}, {"lefteyebrow", "leftbrow"}}, {{"L"}, {"righteyebrow", "rightbrow"}}}
                : new String[][][]{{{"L"}, {"lefteyebrow", "leftbrow"}}, {{"R"}, {"righteyebrow", "rightbrow"}}};
        for (String[][] sk : sides) {
            String s2 = sk[0][0];
            if ((b = partOf(P, sk[1])) == null || !vis.test("brow" + s2 + "i") || eyeMid == null) continue;
            double cy2 = (b[1] + b[3]) / 2, w2 = b[2] - b[0];
            double[] e0 = {b[0] + w2 * 0.06, cy2}, e1 = {b[2] - w2 * 0.06, cy2};
            double[] inner = Math.abs(e0[0] - eyeMid) < Math.abs(e1[0] - eyeMid) ? e0 : e1;
            t.put("brow" + s2 + "i", inner);
            if (vis.test("brow" + s2 + "o")) t.put("brow" + s2 + "o", inner == e0 ? e1 : e0);
        }
        if (flipped) t.put("_flipped", new double[0]);
        return t;
    }

    static double[] mid(double[] q) { return new double[]{(q[0] + q[2]) / 2, (q[1] + q[3]) / 2}; }

    // ── the model: every drawing's real turn, the mask fitted to it, and where each point sits ──

    /** Where one point sits on one drawing. */
    public static final class Pt {
        public double x, y, z;
        public String state, how;
        public boolean auto;
    }

    /** One drawing: its real turn, how sure, the fit {sx, sy, tx, ty}, and every point (null: a landmark made elsewhere, unplaced). */
    public static final class Angle {
        public double[] turn, map;
        public boolean sure, said, flipped, ok;
        public int placed;
        public Pt[] pts;
    }

    public static final class Solution {
        public final Map<String, Angle> angles = new LinkedHashMap<>();
        public double[][] shape = new double[0][];
        public final Map<String, Map<String, double[]>> snaps = new LinkedHashMap<>();
    }

    public static Solution solve(JSONObject set, Sizes sizes) { return solve(set, sizes, false); }

    /** Works everything out from the user's places. {@code noLearn}: keep the template's shape. */
    public static Solution solve(JSONObject set, Sizes sizes, boolean noLearn) {
        JSONObject mk = piece(set, false), f = data(set);
        List<JSONObject> kids = angles(set);
        Solution out = new Solution();
        if (mk == null) return out;
        JSONArray P = mk.optJSONArray("pts");
        JSONObject turnsSaid = f.optJSONObject("turn");
        for (JSONObject k : kids) {
            String id = k.optString("id");
            double[] tr = turnsSaid.has(id) ? pair(turnsSaid.optJSONArray(id)) : prior(k);
            out.snaps.put(id, snapOf(k, tr, sizes));
        }
        double[][] shape0 = new double[P.length()][];
        for (int i = 0; i < P.length(); i++) shape0[i] = base3(P.optJSONObject(i));
        Map<String, double[]> turns = new LinkedHashMap<>(), maps = new LinkedHashMap<>();
        Map<String, Boolean> sure = new LinkedHashMap<>();
        for (JSONObject k : kids) {
            String id = k.optString("id");
            if (turnsSaid.has(id)) {
                turns.put(id, pair(turnsSaid.optJSONArray(id)));
                maps.put(id, mapFor(k, turns.get(id), consOf(set, mk, out, k, shape0), sizes));
            }
        }
        double[][] known = learn(set, mk, kids, turns, maps, noLearn);
        for (JSONObject k : kids) {
            String id = k.optString("id");
            if (turnsSaid.has(id)) { sure.put(id, true); continue; }
            List<Con> cons = consOf(set, mk, out, k, known);
            double[] ft = fitTurn(cons, prior(k));
            turns.put(id, new double[]{ft[0], ft[1]});
            int mine = 0;
            for (Con c : cons) if (c.mine) mine++;
            sure.put(id, mine >= 3);
        }
        for (JSONObject k : kids) maps.put(k.optString("id"), mapFor(k, turns.get(k.optString("id")), consOf(set, mk, out, k, known), sizes));
        double[][] shape = learn(set, mk, kids, turns, maps, noLearn);
        out.shape = shape;
        JSONObject mineAll = f.optJSONObject("mine"), okAll = f.optJSONObject("ok");
        for (JSONObject k : kids) {
            String id = k.optString("id");
            double[] tn = turns.get(id), r = R3(tn[0], tn[1]);
            List<Con> cons = consOf(set, mk, out, k, shape);
            double[] m = mapFor(k, tn, cons, sizes);
            JSONArray rowA = mk.optJSONObject("at").optJSONArray(id);
            List<double[]> res = new ArrayList<>();   // {fx, fy, dx, dy}
            for (Con c : cons) {
                double[] q = proj(r, m, c.p3);
                res.add(new double[]{q[2], q[3], c.uv[0] - q[0], c.uv[1] - q[1]});
            }
            Pt[] pts = new Pt[P.length()];
            Map<String, double[]> sn = out.snaps.get(id);
            for (int i = 0; i < P.length(); i++) {
                JSONObject p = P.optJSONObject(i);
                JSONArray cur = rowA == null ? null : rowA.optJSONArray(i);
                if (!ours(p)) {
                    if (cur == null) continue;
                    Pt t = new Pt();
                    t.x = cur.optDouble(0); t.y = cur.optDouble(1); t.z = 0; t.state = stateOf(cur); t.how = "theirs";
                    pts[i] = t;
                    continue;
                }
                double[] q = proj(r, m, shape[i] != null ? shape[i] : new double[]{0, 0, 0});
                String st = said(set, id, i);
                boolean auto = q[4] < -0.05;
                String how = "follow";
                double x = q[0], y = q[1];
                String key = p.optString("key", null);
                if (isMine(set, id, i) && cur != null) { x = cur.optDouble(0); y = cur.optDouble(1); how = "mine"; }
                else if (key != null && sn.containsKey(key) && !gone(st)) { x = sn.get(key)[0]; y = sn.get(key)[1]; how = "snap"; }
                else if (!res.isEmpty()) {
                    double wx = 0, wy = 0, ws = 0;
                    for (double[] o : res) {
                        double w = 1 / ((o[0] - q[2]) * (o[0] - q[2]) + (o[1] - q[3]) * (o[1] - q[3]) + 0.06);
                        wx += o[2] * w; wy += o[3] * w; ws += w;
                    }
                    x += wx / ws * 0.85; y += wy / ws * 0.85;
                }
                Pt t = new Pt();
                t.x = x; t.y = y; t.z = q[4]; t.state = st != null ? st : (auto ? "behind" : "here"); t.how = how; t.auto = st == null && auto;
                pts[i] = t;
            }
            Angle A = new Angle();
            A.turn = tn; A.sure = Boolean.TRUE.equals(sure.get(id)); A.said = turnsSaid.has(id); A.map = m; A.pts = pts;
            A.flipped = sn.containsKey("_flipped");
            JSONArray ml = mineAll.optJSONArray(id);
            A.placed = ml == null ? 0 : ml.length();
            A.ok = okAll.optBoolean(id, false);
            out.angles.put(id, A);
        }
        return out;
    }

    /** {x, y, fx, fy, z} */
    static double[] proj(double[] r, double[] m, double[] p3) {
        double[] q = fwd(r, p3);
        return new double[]{m[0] * q[0] + m[2], m[1] * q[1] + m[3], q[0], q[1], q[2]};
    }

    static List<Con> consOf(JSONObject set, JSONObject mk, Solution out, JSONObject k, double[][] shape) {
        String id = k.optString("id");
        JSONArray rowA = mk.optJSONObject("at").optJSONArray(id), P = mk.optJSONArray("pts");
        Map<String, double[]> sn = out.snaps.get(id);
        List<Con> c = new ArrayList<>();
        for (int i = 0; i < P.length(); i++) {
            JSONObject p = P.optJSONObject(i);
            if (!ours(p) || shape[i] == null) continue;
            if (gone(said(set, id, i))) continue;
            JSONArray q = rowA == null ? null : rowA.optJSONArray(i);
            String key = p.optString("key", null);
            if (isMine(set, id, i) && q != null) c.add(new Con(i, shape[i], new double[]{q.optDouble(0), q.optDouble(1)}, true));
            else if (key != null && sn.containsKey(key)) c.add(new Con(i, shape[i], sn.get(key), false));
        }
        return c;
    }

    static double[] mapFor(JSONObject k, double[] turn, List<Con> cons, Sizes sizes) {
        double[] r = R3(turn[0], turn[1]);
        List<double[]> L = new ArrayList<>();
        for (Con c : cons) {
            double[] q = fwd(r, c.p3);
            L.add(new double[]{q[0], q[1], c.uv[0], c.uv[1]});
        }
        double[] m = solveMap(L);
        if (m == null || m[0] <= 0 || m[1] <= 0) {
            double[] b = boundsOf(k, sizes);
            if (b == null) b = new double[]{0, 0, 100, 100};
            double w = b[2] - b[0], hh = b[3] - b[1], sc = Math.min(w, hh) * 0.16;
            m = new double[]{sc, sc, b[0] + w * 0.5, b[1] + hh * 0.62};
        }
        return m;
    }

    /** The creature's own face shape: each point lifted into 3D from the drawings it was placed on (depth from two turned apart). */
    static double[][] learn(JSONObject set, JSONObject mk, List<JSONObject> kids, Map<String, double[]> turns, Map<String, double[]> maps, boolean noLearn) {
        JSONArray P = mk.optJSONArray("pts");
        double[][] out = new double[P.length()][];
        for (int i = 0; i < P.length(); i++) {
            JSONObject p = P.optJSONObject(i);
            double[] b3 = base3(p);
            if (!ours(p) || b3 == null || noLearn) { out[i] = b3; continue; }
            List<double[]> rs = new ArrayList<>(), ms = new ArrayList<>();
            List<Double> yaws = new ArrayList<>();
            for (JSONObject k : kids) {
                String id = k.optString("id");
                if (!turns.containsKey(id) || !isMine(set, id, i)) continue;
                if (gone(said(set, id, i))) continue;
                JSONArray rowA = mk.optJSONObject("at").optJSONArray(id), q = rowA == null ? null : rowA.optJSONArray(i);
                double[] m = maps.get(id);
                if (q == null || m == null) continue;
                double[] tn = turns.get(id);
                rs.add(R3(tn[0], tn[1]));
                yaws.add(tn[0]);
                ms.add(new double[]{(q.optDouble(0) - m[2]) / m[0], (q.optDouble(1) - m[3]) / m[1]});
            }
            if (rs.isEmpty()) { out[i] = b3; continue; }
            double spread = Collections.max(yaws) - Collections.min(yaws);
            if (rs.size() >= 2 && spread >= 15) {
                double[][] A = new double[3][3];
                double[] bb = new double[3];
                double w0 = 0.15;
                for (int o = 0; o < rs.size(); o++) {
                    double[] r = rs.get(o), om = ms.get(o);
                    double[][] rows = {{r[0], 0, r[1]}, {r[3] * r[1], r[2], -r[3] * r[0]}};
                    for (int k2 = 0; k2 < 2; k2++) for (int a = 0; a < 3; a++) {
                        bb[a] += rows[k2][a] * om[k2];
                        for (int j = 0; j < 3; j++) A[a][j] += rows[k2][a] * rows[k2][j];
                    }
                }
                for (int kk = 0; kk < 3; kk++) { A[kk][kk] += w0; bb[kk] += w0 * b3[kk]; }
                out[i] = solve3(A, bb);
                continue;
            }
            double[] r0 = rs.get(0), m0 = ms.get(0);
            double z = fwd(r0, b3)[2];
            out[i] = back(r0, new double[]{m0[0], m0[1], z});
        }
        return out;
    }

    /** Write the guesses into the landmark rows (every drawing; the user's places only take their hidden / shown state), then
     *  {@code face.fit}, then the poses ({@link MaskPoses#carry}). */
    public static Solution carry(JSONObject set, Sizes sizes) {
        JSONObject mk = piece(set, false);
        if (mk == null) return null;
        Solution sol = solve(set, sizes);
        for (Map.Entry<String, Angle> e : sol.angles.entrySet()) {
            JSONArray r = row(mk, e.getKey(), null);
            Pt[] pts = e.getValue().pts;
            for (int i = 0; i < pts.length; i++) {
                Pt q = pts[i];
                if (q == null || "theirs".equals(q.how)) continue;
                double x = Math.round(q.x * 10) / 10.0, y = Math.round(q.y * 10) / 10.0;
                put(r, i, gone(q.state) ? arr(x, y, q.state) : arr(x, y));
            }
            boolean any = false;
            for (int i = 0; i < r.length(); i++) {
                JSONArray q = r.optJSONArray(i);
                if (q != null && !"off".equals(q.optString(2, ""))) { any = true; break; }
            }
            if (!any && r.length() > 0) put(r, 0, arr(r.optJSONArray(0).optDouble(0), r.optJSONArray(0).optDouble(1)));
        }
        JSONObject f = data(set), fit = new JSONObject();
        put(f, "fit", fit);
        for (Map.Entry<String, Angle> e : sol.angles.entrySet()) {
            Angle A = e.getValue();
            put(fit, e.getKey(), arr(A.turn[0], A.turn[1], Math.round(A.map[0] * 100) / 100.0, Math.round(A.map[1] * 100) / 100.0));
        }
        MaskPoses.carry(set);
        return sol;
    }

    // ── edits (each inside one undo step) ──

    /** Put the mask on a head: the template's points after any landmarks it already has, guessed on every drawing. */
    public static int create(JSONObject set, Sizes sizes) {
        JSONObject mk = piece(set, true);
        data(set);
        int first = mk.optJSONArray("pts").length();
        for (JSONObject k : angles(set)) row(mk, k.optString("id"), null);
        JSONArray pts = mk.optJSONArray("pts");
        JSONObject at = mk.optJSONObject("at");
        for (Object[] t : TPL) {
            JSONObject p = obj("n", pts.length() + 1);
            put(p, "name", t[1]);
            put(p, "key", t[0]);
            JSONArray face = new JSONArray();
            for (int v : (int[]) t[6]) face.put(v);
            put(p, "face", face);
            if ((int) t[5] != 0) put(p, "handle", true);
            pts.put(p);
            for (String id : keys(at)) at.optJSONArray(id).put(arr(0, 0));
        }
        carry(set, sizes);
        return first;
    }

    /** Place point i on drawing a by hand: it is yours there and stays put. */
    public static void place(JSONObject set, String a, int i, double x, double y, Sizes sizes) {
        JSONObject mk = piece(set, false);
        if (mk == null) return;
        JSONArray r = row(mk, a, null);
        String st = said(set, a, i);
        put(r, i, gone(st) ? arr(x, y, st) : arr(x, y));
        JSONArray L = mineList(set, a);
        if (indexOf(L, i) < 0) L.put(i);
        carry(set, sizes);
    }

    /** Let point i follow the mask again on drawing a. */
    public static void follow(JSONObject set, String a, int i, Sizes sizes) {
        JSONArray L = mineList(set, a);
        int k = indexOf(L, i);
        if (k >= 0) L.remove(k);
        carry(set, sizes);
    }

    /** Hidden on this drawing ("behind"), not on it ("off"), shown ("here"), or back to the guess (null). */
    public static void hide(JSONObject set, String a, int i, String st, Sizes sizes) {
        JSONObject f = data(set), h = f.optJSONObject("hid"), r = h.optJSONObject(a);
        if (r == null) { r = new JSONObject(); put(h, a, r); }
        if (st == null) r.remove(String.valueOf(i));
        else put(r, String.valueOf(i), st);
        if (r.length() == 0) h.remove(a);
        carry(set, sizes);
    }

    /** A drawing's real turn as the user says it ({yaw, pitch}), or null to work it out from the points again. */
    public static void setTurn(JSONObject set, String a, double[] t, Sizes sizes) {
        JSONObject tn = data(set).optJSONObject("turn");
        if (t != null) put(tn, a, arr(Math.round(t[0]), Math.round(t[1])));
        else tn.remove(a);
        carry(set, sizes);
    }

    public static void setOk(JSONObject set, String a, boolean on) {
        JSONObject ok = data(set).optJSONObject("ok");
        if (on) put(ok, a, true);
        else ok.remove(a);
    }

    /** A point of your own (a horn tip): placed here, then carried to every drawing (its depth from the mask around it). */
    public static int addPoint(JSONObject set, String a, double x, double y, String name, Sizes sizes) {
        JSONObject mk = piece(set, false);
        if (mk == null) return -1;
        Solution sol = solve(set, sizes);
        Angle A = sol.angles.get(a);
        if (A == null) return -1;
        double[] m = A.map, r = R3(A.turn[0], A.turn[1]);
        double fx = (x - m[2]) / m[0], fy = (y - m[3]) / m[1], zs = 0, ws = 0;
        JSONArray P = mk.optJSONArray("pts");
        for (int i = 0; i < sol.shape.length; i++) {
            double[] s = sol.shape[i];
            if (s == null || !ours(P.optJSONObject(i))) continue;
            double[] q = fwd(r, s);
            double w = 1 / ((q[0] - fx) * (q[0] - fx) + (q[1] - fy) * (q[1] - fy) + 0.02);
            zs += q[2] * w; ws += w;
        }
        double[] xyz = back(r, new double[]{fx, fy, ws != 0 ? zs / ws : 0.5});
        Map<String, double[]> places = new LinkedHashMap<>();
        places.put(a, new double[]{x, y});
        int i = addMark(mk, places);
        JSONObject p = P.optJSONObject(i);
        put(p, "name", name != null && !name.isEmpty() ? name : "Point " + (i + 1));
        put(p, "mask", true);
        put(p, "xyz", arr(Math.round(xyz[0] * 1000) / 1000.0, Math.round(xyz[1] * 1000) / 1000.0, Math.round(xyz[2] * 1000) / 1000.0));
        mineList(set, a).put(i);
        carry(set, sizes);
        return i;
    }

    /** Take an added point off every drawing (the points after it, and the user's places and hidings, are numbered again). */
    public static void removePoint(JSONObject set, int i, Sizes sizes) {
        JSONObject f = data(set);
        removeMark(set, i);
        JSONObject mine = f.optJSONObject("mine");
        for (String a : keys(mine)) {
            JSONArray l = mine.optJSONArray(a), n = new JSONArray();
            for (int k = 0; k < l.length(); k++) {
                int j = l.optInt(k);
                if (j != i) n.put(j > i ? j - 1 : j);
            }
            put(mine, a, n);
        }
        JSONObject hid = f.optJSONObject("hid");
        for (String a : keys(hid)) {
            JSONObject o = new JSONObject(), src = hid.optJSONObject(a);
            for (String js : keys(src)) {
                int j = Integer.parseInt(js);
                if (j != i) put(o, String.valueOf(j > i ? j - 1 : j), src.optString(js));
            }
            put(hid, a, o);
        }
        if (piece(set, false) != null) carry(set, sizes);
    }

    public static void rename(JSONObject set, int i, String name) {
        JSONObject mk = piece(set, false);
        JSONObject p = mk == null ? null : mk.optJSONArray("pts").optJSONObject(i);
        if (p == null) return;
        String s = name == null ? "" : name.length() > 40 ? name.substring(0, 40) : name;
        put(p, "name", s.isEmpty() ? "Point " + (i + 1) : s);
    }

    public static void setHandle(JSONObject set, int i, boolean on) {
        JSONObject mk = piece(set, false);
        JSONObject p = mk == null ? null : mk.optJSONArray("pts").optJSONObject(i);
        if (p == null) return;
        if (on) put(p, "handle", true);
        else p.remove("handle");
    }

    /** Start this drawing again: every place on it back to the guess. */
    public static void resetAngle(JSONObject set, String a, Sizes sizes) {
        JSONObject f = data(set);
        for (String k : new String[]{"mine", "hid", "ok", "turn"}) f.optJSONObject(k).remove(a);
        carry(set, sizes);
    }

    /** Snap to parts on one drawing: the handles go to the named slices, as your places. Returns how many snapped. */
    public static int snapAngle(JSONObject set, String a, Sizes sizes) {
        JSONObject mk = piece(set, false), k = null;
        for (JSONObject q : angles(set)) if (q.optString("id").equals(a)) { k = q; break; }
        if (mk == null || k == null) return 0;
        Solution sol = solve(set, sizes);
        Map<String, double[]> sn = sol.snaps.containsKey(a) ? sol.snaps.get(a) : new LinkedHashMap<>();
        JSONArray L = mineList(set, a), P = mk.optJSONArray("pts");
        int n = 0;
        for (int i = 0; i < P.length(); i++) {
            String key = P.optJSONObject(i).optString("key", null);
            if (key == null || !sn.containsKey(key)) continue;
            put(row(mk, a, null), i, arr(sn.get(key)[0], sn.get(key)[1]));
            if (indexOf(L, i) < 0) L.put(i);
            n++;
        }
        carry(set, sizes);
        return n;
    }

    /** Take the mask off: its points go (landmarks made elsewhere stay), and set.face with them. */
    public static void remove(JSONObject set) {
        JSONObject mk = piece(set, false);
        if (mk == null) return;
        JSONArray P = mk.optJSONArray("pts");
        for (int i = P.length() - 1; i >= 0; i--) if (ours(P.optJSONObject(i))) removeMark(set, i);
        set.remove("face");
    }

    /** Plain words for a turn: "25° left", "face on", "12° left, 30° up" (long: "about 25° toward Left Profile, ..."). */
    public static String turnWords(double[] t, boolean lng) {
        long y = Math.round(t[0]), p = Math.round(t[1]);
        String s = Math.abs(y) < 6 ? "face on" : lng ? "about " + Math.abs(y) + "° toward " + (y < 0 ? "Left Profile" : "Right Profile")
                : Math.abs(y) + "° " + (y < 0 ? "left" : "right");
        if (Math.abs(p) >= 6) s += lng ? ", " + Math.abs(p) + "° " + (p > 0 ? "looking up" : "looking down") : ", " + Math.abs(p) + "° " + (p > 0 ? "up" : "down");
        return s;
    }

    // ── small JSON helpers ──

    static double[] pair(JSONArray a) { return new double[]{a.optDouble(0), a.optDouble(1)}; }

    static int indexOf(JSONArray l, int v) {
        for (int k = 0; k < l.length(); k++) if (l.optInt(k, Integer.MIN_VALUE) == v) return k;
        return -1;
    }

    static List<String> keys(JSONObject o) {
        List<String> out = new ArrayList<>();
        if (o == null) return out;
        for (Iterator<String> it = o.keys(); it.hasNext(); ) out.add(it.next());
        return out;
    }

    static JSONArray arr(Object... v) {
        JSONArray a = new JSONArray();
        for (Object o : v) {
            if (o instanceof Double) {
                double d = (Double) o;
                if (d == Math.rint(d) && Math.abs(d) < 1e15) a.put((long) d);
                else put(a, d);
            } else a.put(o);
        }
        return a;
    }

    static JSONObject obj(String k, Object v) {
        JSONObject o = new JSONObject();
        put(o, k, v);
        return o;
    }

    static void put(JSONObject o, String k, Object v) {
        try { o.put(k, v); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    static void put(JSONArray a, int i, Object v) {
        try { a.put(i, v); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    static void put(JSONArray a, double v) {
        try { a.put(v); } catch (JSONException e) { throw new IllegalStateException(e); }
    }
}
