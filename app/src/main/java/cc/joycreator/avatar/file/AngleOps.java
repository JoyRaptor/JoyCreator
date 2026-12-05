package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Set up's head angles (PARITY row 6; the pilot's {@code headCard}, {@code turnPad}, {@code copyAngle} and {@code angleTools} in
 * al-cards.js). A set that picks by turn holds one drawing per angle, each with a dot on the pad ({@code at}: -1..1 each way).
 * These edit the live JSON of that set; the room wraps each call in ONE named undo step. Mirror the other side reuses
 * {@link BodyAngles}. Pure Java (tested on the PC).
 */
public final class AngleOps {
    private AngleOps() {}

    /** A set that turns on its own pad (the head, or anything else picked by turn). */
    public static boolean isTurnSet(JSONObject n) {
        JSONObject pk = n == null ? null : n.optJSONObject("pick");
        return n != null && "set".equals(n.optString("type")) && pk != null && "turn".equals(pk.optString("by"));
    }

    public static JSONObject kid(JSONObject set, String id) {
        JSONArray k = set.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject q = k.optJSONObject(i);
            if (q != null && id != null && id.equals(q.optString("id"))) return q;
        }
        return null;
    }

    /** A drawing's dot on the pad, or null (a drawing with no dot never shows by turning). */
    public static double[] at(JSONObject kid) {
        JSONArray a = kid == null ? null : kid.optJSONArray("at");
        return a == null || a.length() < 2 ? null : new double[]{a.optDouble(0, 0), a.optDouble(1, 0)};
    }

    /** The drawings that have a dot. */
    public static List<JSONObject> angles(JSONObject set) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray k = set.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject q = k.optJSONObject(i);
            if (at(q) != null) out.add(q);
        }
        return out;
    }

    /** The drawing whose dot is nearest x, y (as the pad snaps a tap to a drawing), or null. */
    public static String nearest(JSONObject set, double x, double y) {
        String best = null;
        double bd = Double.MAX_VALUE;
        for (JSONObject q : angles(set)) {
            double[] a = at(q);
            double d = Math.hypot(a[0] - x, a[1] - y);
            if (d < bd) {
                bd = d;
                best = q.optString("id");
            }
        }
        return best;
    }

    private static double snap(double v) {
        return Math.max(-1, Math.min(1, Math.round(v * 20) / 20.0));
    }

    /** Move the dots: the drawing now shows when the head is turned to x, y (snapped to 0.05, as the pilot). False = nothing moved. */
    public static boolean moveDot(JSONObject set, String kidId, double x, double y) throws JSONException {
        JSONObject k = kid(set, kidId);
        double[] was = at(k);
        if (was == null) return false;
        double nx = snap(x), ny = snap(y);
        if (nx == was[0] && ny == was[1]) return false;
        k.put("at", new JSONArray().put(nx).put(ny));
        return true;
    }

    /** Remove is offered only while another drawing keeps a dot. */
    public static boolean canRemove(JSONObject set) {
        return angles(set).size() > 1;
    }

    /** Takes the angle away, with any mirror made of it and any pairing that named it; the resting angle moves to the first left. */
    public static boolean remove(JSONObject set, String kidId) throws JSONException {
        if (!canRemove(set) || kid(set, kidId) == null) return false;
        JSONArray k = set.getJSONArray("kids"), keep = new JSONArray();
        for (int i = 0; i < k.length(); i++) {
            JSONObject q = k.optJSONObject(i);
            if (q != null && (kidId.equals(q.optString("id")) || ("mirror".equals(q.optString("type")) && kidId.equals(q.optString("of"))))) continue;
            keep.put(k.get(i));
        }
        set.put("kids", keep);
        JSONArray br = set.optJSONArray("bridges");
        if (br != null) {
            JSONArray kb = new JSONArray();
            for (int i = 0; i < br.length(); i++) {
                JSONObject b = br.optJSONObject(i);
                if (b != null && kid(set, b.optString("a")) != null && kid(set, b.optString("b")) != null) kb.put(b);
            }
            set.put("bridges", kb);
        }
        JSONObject pk = set.optJSONObject("pick");
        if (pk != null && kidId.equals(pk.optString("rest")) && keep.length() > 0) pk.put("rest", keep.getJSONObject(0).optString("id"));
        JSONObject marks = set.optJSONObject("marks");                     // its landmark rows go with it
        if (marks != null) for (String key : Js.keys(marks)) {
            JSONObject mk = marks.optJSONObject(key);
            JSONObject atm = mk == null ? null : mk.optJSONObject("at");
            if (atm != null) atm.remove(kidId);
        }
        return true;
    }

    /** Where a copied dot goes: the first free spot round the one it came from (the pilot's tries), else a little up and right. */
    static double[] freeSpot(JSONObject set, double[] a) {
        double[][] tries = {{0, -0.5}, {0, 0.5}, {-0.5, 0}, {0.5, 0}, {-0.5, -0.5}, {0.5, -0.5}, {-0.5, 0.5}, {0.5, 0.5}, {0, -0.25}, {0, 0.25}};
        for (double[] t : tries) {
            double x = a[0] + t[0], y = a[1] + t[1];
            if (Math.abs(x) > 1 || Math.abs(y) > 1) continue;
            boolean taken = false;
            for (JSONObject q : angles(set)) {
                double[] b = at(q);
                if (Math.hypot(b[0] - x, b[1] - y) < 0.2) taken = true;
            }
            if (!taken) return new double[]{x, y};
        }
        return new double[]{Math.max(-1, Math.min(1, a[0] + 0.15)), Math.max(-1, Math.min(1, a[1] - 0.15))};
    }

    /**
     * Copy this angle: a full copy (every layer, mask, pin and shape, every id inside renewed and every link inside it following), its own
     * dot on a free spot, named "... copy", starting matched to the angle it came from (its landmark rows copied). A mirrored angle copies as
     * another mirror. {@code ids} makes fresh ids. Returns the copy's id, or null.
     */
    public static String copy(JSONObject set, String kidId, Supplier<String> ids) throws JSONException {
        JSONObject k = kid(set, kidId);
        if (k == null || at(k) == null) return null;
        JSONObject c2;
        if ("mirror".equals(k.optString("type"))) {
            c2 = new JSONObject().put("id", ids.get()).put("name", k.optString("name")).put("type", "mirror").put("of", k.optString("of"))
                    .put("rot", k.optDouble("rot", 0)).put("sc", k.optDouble("sc", 1));
        } else {
            String txt = k.toString();
            List<String> old = new ArrayList<>();
            collectIds(k, old);
            for (String o : old) txt = txt.replace("\"" + o + "\"", "\"" + ids.get() + "\"");
            c2 = new JSONObject(txt);
            JSONObject pv = k.optJSONObject("pivot");
            if (pv == null) pv = set.optJSONObject("pivot");
            if (pv != null) {
                if (!k.has("pivot")) k.put("pivot", new JSONObject().put("x", pv.optDouble("x")).put("y", pv.optDouble("y")));
                c2.put("pivot", new JSONObject().put("x", pv.optDouble("x")).put("y", pv.optDouble("y")));
            }
            Marks.copyRows(set, kidId, c2.optString("id"));
        }
        String base = k.optString("name").replaceAll(" copy( \\d+)?$", "") + " copy", name = base;
        for (int n = 2; nameTaken(set, name); n++) name = base + " " + n;
        c2.put("name", name);
        double[] spot = freeSpot(set, at(k));
        c2.put("at", new JSONArray().put(spot[0]).put(spot[1]));
        c2.remove("auto");
        set.getJSONArray("kids").put(c2);
        return c2.optString("id");
    }

    private static boolean nameTaken(JSONObject set, String name) {
        JSONArray k = set.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null && name.equals(k.optJSONObject(i).optString("name"))) return true;
        return false;
    }

    private static void collectIds(JSONObject n, List<String> out) {
        String id = n.optString("id", "");
        if (!id.isEmpty()) out.add(id);
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null) collectIds(k.optJSONObject(i), out);
    }

    /** The angle turns and sizes from its own pivot: given the set's (the neck), else the middle of its box, the first time. */
    private static void pivot(JSONObject set, JSONObject k, double[] box) throws JSONException {
        if ("mirror".equals(k.optString("type")) || k.has("pivot")) return;
        JSONObject sp = set.optJSONObject("pivot");
        if (sp != null) k.put("pivot", new JSONObject().put("x", sp.optDouble("x")).put("y", sp.optDouble("y")));
        else if (box != null) k.put("pivot", new JSONObject().put("x", (box[0] + box[2]) / 2).put("y", (box[1] + box[3]) / 2));
    }

    /** Tip the whole angle, in degrees (-60..60): every layer of it together, from the neck. {@code box}: its drawn box, for a pivot. */
    public static void tip(JSONObject set, String kidId, double deg, double[] box) throws JSONException {
        JSONObject k = kid(set, kidId);
        if (k == null) return;
        double v = Math.max(-60, Math.min(60, deg));
        if (v == k.optDouble("rot", 0)) return;
        pivot(set, k, box);
        k.put("rot", v);
    }

    /** Size of the whole angle, in percent (60..160). */
    public static void size(JSONObject set, String kidId, double percent, double[] box) throws JSONException {
        JSONObject k = kid(set, kidId);
        if (k == null) return;
        double v = Math.max(60, Math.min(160, percent)) / 100.0;
        if (v == k.optDouble("sc", 1)) return;
        pivot(set, k, box);
        k.put("sc", v);
    }
}
