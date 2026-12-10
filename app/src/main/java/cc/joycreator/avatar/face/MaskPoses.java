package cc.joycreator.avatar.face;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * FACE-2 on the phone: EXPRESSION POSES on the face mask (the pilot's {@code tools/avatarlab/al-mask-poses.js}, line for line, but
 * {@code weights} and {@code swapsNow}, which {@link MaskDrive} and the solver already have).
 *
 * <p>A creature is not a person, so a pose is two things: <b>Make the face</b> (you make it at the camera; only how the mask's face
 * points moved is kept) and <b>Pose</b> (you drag the mask's points on one drawing into your version; carried to the other drawings by
 * their real turns, a fix made on another drawing kept there). Optionally a part swaps to another of its drawings while the pose is
 * strong. Data in the head's {@code set.face}: {@code poses [{id, name, cue, idea, face, at, swap}]}; {@link #carry} writes
 * {@code posed} and {@code swapped} for every drawing, which the phone reads live.</p>
 */
public final class MaskPoses {
    private MaskPoses() {}

    /** The usual five: id, name, what to do at the camera, what to do with his points. */
    public static final String[][] DEFAULTS = {
            {"smile", "Smile", "Give a big smile.", "Pull his mouth ends up and back."},
            {"jaw", "Jaw open", "Drop your jaw open.", "Drop his chin and lower lip (and swap in an open mouth)."},
            {"brows", "Brows up", "Raise your eyebrows high.", "Lift his brows."},
            {"puff", "Cheeks puffed", "Puff your cheeks out.", "Push his cheeks out."},
            {"pucker", "Pucker", "Pucker your lips.", "Squeeze his muzzle in."}
    };

    private static int seq;

    public static JSONArray list(JSONObject set) {
        JSONObject f = set == null ? null : set.optJSONObject("face");
        JSONArray p = f == null ? null : f.optJSONArray("poses");
        return p == null ? new JSONArray() : p;
    }

    public static JSONObject get(JSONObject set, String id) {
        JSONArray l = list(set);
        for (int i = 0; i < l.length(); i++) if (id.equals(l.optJSONObject(i).optString("id"))) return l.optJSONObject(i);
        return null;
    }

    static JSONObject pose(String id, String name, String cue, String idea) {
        JSONObject p = new JSONObject();
        MaskModel.put(p, "id", id);
        MaskModel.put(p, "name", name);
        MaskModel.put(p, "cue", cue);
        MaskModel.put(p, "idea", idea);
        MaskModel.put(p, "face", JSONObject.NULL);
        MaskModel.put(p, "at", new JSONObject());
        MaskModel.put(p, "swap", new JSONObject());
        return p;
    }

    /** The usual five, the first time poses are opened (one undo step with the opening). */
    public static boolean ensure(JSONObject set) {
        JSONObject f = MaskModel.data(set);
        JSONArray p = f.optJSONArray("poses");
        if (p != null && p.length() > 0) return false;
        JSONArray l = new JSONArray();
        for (String[] d : DEFAULTS) l.put(pose(d[0], d[1], d[2], d[3]));
        MaskModel.put(f, "poses", l);
        return true;
    }

    public static String add(JSONObject set, String name) {
        JSONObject f = MaskModel.data(set);
        JSONArray l = f.optJSONArray("poses");
        if (l == null) { l = new JSONArray(); MaskModel.put(f, "poses", l); }
        seq++;
        String id = "pz" + Integer.toString(seq, 36) + Integer.toString((int) (Math.random() * 46655), 36);
        l.put(pose(id, name != null && !name.isEmpty() ? name : "Pose " + (l.length() + 1), "Make the face you want.", "Drag his points into your version of it."));
        return id;
    }

    public static void remove(JSONObject set, String id) {
        JSONObject f = MaskModel.data(set);
        JSONArray l = list(set), n = new JSONArray();
        for (int i = 0; i < l.length(); i++) if (!id.equals(l.optJSONObject(i).optString("id"))) n.put(l.optJSONObject(i));
        MaskModel.put(f, "poses", n);
        carry(set);
    }

    public static void rename(JSONObject set, String id, String name) {
        JSONObject p = get(set, id);
        if (p == null) return;
        String s = name == null ? "" : name.length() > 40 ? name.substring(0, 40) : name;
        if (!s.isEmpty()) MaskModel.put(p, "name", s);
    }

    /** Keep your face as it is now (the mask's raw movement, mask units, by point number) as this pose's face. */
    public static boolean capture(JSONObject set, String id, Map<String, double[]> raw) {
        JSONObject p = get(set, id);
        if (p == null || raw == null) return false;
        JSONObject face = new JSONObject();
        boolean any = false;
        for (Map.Entry<String, double[]> e : raw.entrySet()) {
            double[] v = e.getValue();
            MaskModel.put(face, e.getKey(), MaskModel.arr(Math.round(v[0] * 1000) / 1000.0, Math.round(v[1] * 1000) / 1000.0));
            if (Math.abs(v[0]) + Math.abs(v[1]) > 0.002) any = true;
        }
        MaskModel.put(p, "face", face);
        return any;
    }

    /** Point n of the mask moved by (dx, dy) in this pose on drawing a (the head's frame): yours there. */
    public static void move(JSONObject set, String id, String a, String n, double dx, double dy) {
        JSONObject p = get(set, id);
        if (p == null) return;
        JSONObject at = p.optJSONObject("at"), on = at.optJSONObject(a);
        if (on == null) { on = new JSONObject(); MaskModel.put(at, a, on); }
        MaskModel.put(on, n, MaskModel.arr(Math.round(dx * 10) / 10.0, Math.round(dy * 10) / 10.0));
        carry(set);
    }

    public static void clearAngle(JSONObject set, String id, String a) {
        JSONObject p = get(set, id);
        if (p == null) return;
        p.optJSONObject("at").remove(a);
        p.optJSONObject("swap").remove(a);
        carry(set);
    }

    /** A starting pose on drawing a: your captured face, turned to the drawing, at the drawing's size. */
    public static boolean guess(JSONObject set, String id, String a) {
        JSONObject p = get(set, id), f = set.optJSONObject("face"), fits = f == null ? null : f.optJSONObject("fit");
        JSONArray fit = fits == null ? null : fits.optJSONArray(a);
        JSONObject face = p == null ? null : p.optJSONObject("face");
        if (face == null || fit == null) return false;
        double[] r = MaskModel.R3(fit.optDouble(0), fit.optDouble(1));
        JSONObject at = new JSONObject();
        for (String n : MaskModel.keys(face)) {
            JSONArray q = face.optJSONArray(n);
            double[] v = MaskModel.fwd(r, new double[]{q.optDouble(0), q.optDouble(1), 0});
            if (Math.abs(v[0]) + Math.abs(v[1]) > 1e-4)
                MaskModel.put(at, n, MaskModel.arr(Math.round(v[0] * fit.optDouble(2) * 10) / 10.0, Math.round(v[1] * fit.optDouble(3) * 10) / 10.0));
        }
        MaskModel.put(p.optJSONObject("at"), a, at);
        carry(set);
        return true;
    }

    /** Which drawing a part shows while this pose is strong, on drawing a (null kid: as painted). */
    public static void swapSet(JSONObject set, String id, String a, String setId, String kidId) {
        JSONObject p = get(set, id);
        if (p == null) return;
        JSONObject sw = p.optJSONObject("swap"), on = sw.optJSONObject(a);
        if (on == null) { on = new JSONObject(); MaskModel.put(sw, a, on); }
        if (kidId != null) MaskModel.put(on, setId, kidId);
        else on.remove(setId);
        if (on.length() == 0) sw.remove(a);
        carry(set);
    }

    // ── carrying a pose to every drawing (by their real turns), and its swaps (by names) ──

    static double tdist(JSONArray a, JSONArray b) {
        double dx = a.optDouble(0) - b.optDouble(0), dy = a.optDouble(1) - b.optDouble(1);
        return dx * dx + dy * dy;
    }

    /** The drawing of {@code own} whose real turn is nearest drawing a's (first of equals, as the pilot's stable sort). */
    static String nearest(JSONObject fit, List<String> own, String a) {
        JSONArray t = fit.optJSONArray(a);
        if (t == null) return null;
        String best = null;
        double bd = 0;
        for (String o : own) {
            JSONArray q = fit.optJSONArray(o);
            if (q == null) continue;
            double d = tdist(q, t);
            if (best == null || d < bd) { best = o; bd = d; }
        }
        return best;
    }

    static String norm(String s) { return s == null ? "" : s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", ""); }

    /** The parts of one drawing that can show other drawings (a set of mouths). */
    public static List<JSONObject> swappable(JSONObject kid) {
        List<JSONObject> out = new ArrayList<>();
        MaskModel.walk(kid, k -> {
            JSONArray ks = k.optJSONArray("kids");
            if (k != kid && "set".equals(k.optString("type")) && ks != null && ks.length() > 1) out.add(k);
            return true;
        });
        return out;
    }

    public static void carry(JSONObject set) {
        JSONObject f = MaskModel.data(set), fit = f.optJSONObject("fit") == null ? new JSONObject() : f.optJSONObject("fit");
        List<JSONObject> kids = MaskModel.angles(set);
        JSONObject posed = new JSONObject(), swapped = new JSONObject();
        JSONArray l = list(set);
        for (int pi = 0; pi < l.length(); pi++) {
            JSONObject p = l.optJSONObject(pi), at = p.optJSONObject("at") == null ? new JSONObject() : p.optJSONObject("at");
            List<String> own = new ArrayList<>();
            for (String a : MaskModel.keys(at)) if (at.optJSONObject(a) != null && at.optJSONObject(a).length() > 0) own.add(a);
            JSONObject ps = new JSONObject();
            MaskModel.put(posed, p.optString("id"), ps);
            for (JSONObject k : kids) {
                String kid = k.optString("id");
                JSONObject mineAt = at.optJSONObject(kid);
                if (mineAt != null && mineAt.length() > 0) { MaskModel.put(ps, kid, mineAt); continue; }
                String src = nearest(fit, own, kid);
                if (src == null) continue;
                JSONArray fa = fit.optJSONArray(src), fb = fit.optJSONArray(kid);
                double[] ra = MaskModel.R3(fa.optDouble(0), fa.optDouble(1)), rb = MaskModel.R3(fb.optDouble(0), fb.optDouble(1));
                JSONObject o = new JSONObject(), from = at.optJSONObject(src);
                for (String n : MaskModel.keys(from)) {
                    JSONArray d = from.optJSONArray(n);
                    double[] v = MaskModel.fwd(rb, MaskModel.back(ra, new double[]{d.optDouble(0) / fa.optDouble(2), d.optDouble(1) / fa.optDouble(3), 0}));
                    MaskModel.put(o, n, MaskModel.arr(Math.round(v[0] * fb.optDouble(2) * 10) / 10.0, Math.round(v[1] * fb.optDouble(3) * 10) / 10.0));
                }
                MaskModel.put(ps, kid, o);
            }
            JSONObject sw = new JSONObject(), swap = p.optJSONObject("swap") == null ? new JSONObject() : p.optJSONObject("swap");
            MaskModel.put(swapped, p.optString("id"), sw);
            List<String> ownS = MaskModel.keys(swap);
            for (JSONObject k : kids) {
                String kid = k.optString("id");
                String src = swap.has(kid) ? kid : nearest(fit, ownS, kid);
                if (src == null) continue;
                JSONObject map = swap.optJSONObject(src);
                final String srcId = src;
                JSONObject srcKid = MaskModel.find(set, q -> srcId.equals(q.optString("id")));
                for (String sid : MaskModel.keys(map)) {
                    if (src.equals(kid)) { MaskModel.put(sw, sid, map.optString(sid)); continue; }
                    JSONObject sA = srcKid == null ? null : MaskModel.find(srcKid, q -> sid.equals(q.optString("id")));
                    JSONObject kA = sA == null ? null : kidById(sA, map.optString(sid));
                    if (sA == null || kA == null) continue;
                    JSONObject sB = null;
                    for (JSONObject q : swappable(k)) if (norm(q.optString("name")).equals(norm(sA.optString("name")))) { sB = q; break; }
                    JSONObject kB = null;
                    JSONArray bk = sB == null ? null : sB.optJSONArray("kids");
                    for (int i = 0; bk != null && i < bk.length(); i++) {
                        JSONObject q = bk.optJSONObject(i);
                        if (q != null && norm(nameOrShape(q)).equals(norm(nameOrShape(kA)))) { kB = q; break; }
                    }
                    if (sB != null && kB != null) MaskModel.put(sw, sB.optString("id"), kB.optString("id"));
                }
            }
        }
        MaskModel.put(f, "posed", posed);
        MaskModel.put(f, "swapped", swapped);
    }

    static String nameOrShape(JSONObject q) {
        String n = q.optString("name", "");
        return n.isEmpty() ? q.optString("shape", "") : n;
    }

    static JSONObject kidById(JSONObject s, String id) {
        JSONArray k = s.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null && id.equals(k.optJSONObject(i).optString("id"))) return k.optJSONObject(i);
        return null;
    }

    /** A pose's move of point n on drawing a now (carried or yours), or null. */
    public static double[] offsetOf(JSONObject set, String id, String a, String n) {
        JSONObject f = set == null ? null : set.optJSONObject("face"), po = f == null ? null : f.optJSONObject("posed");
        JSONObject on = po == null || po.optJSONObject(id) == null ? null : po.optJSONObject(id).optJSONObject(a);
        JSONArray v = on == null ? null : on.optJSONArray(n);
        return v == null ? null : new double[]{v.optDouble(0), v.optDouble(1)};
    }

    /** "you" (posed on this drawing), "carried" or "none". */
    public static String statusOn(JSONObject set, String id, String a) {
        JSONObject p = get(set, id);
        if (p == null) return "none";
        JSONObject at = p.optJSONObject("at");
        if (at != null && at.optJSONObject(a) != null && at.optJSONObject(a).length() > 0) return "you";
        return offsetOf(set, id, a, "") != null || hasPosed(set, id, a) ? "carried" : "none";
    }

    static boolean hasPosed(JSONObject set, String id, String a) {
        JSONObject f = set.optJSONObject("face"), po = f == null ? null : f.optJSONObject("posed");
        return po != null && po.optJSONObject(id) != null && po.optJSONObject(id).optJSONObject(a) != null;
    }
}
