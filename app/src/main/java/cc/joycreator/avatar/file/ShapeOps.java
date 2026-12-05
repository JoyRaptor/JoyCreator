package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Set up's named shapes (PARITY row 16; the pilot's {@code shapesSection} and {@code ringPins} in al-cards.js): a part with pins can be
 * pushed into other shapes, each blended in by something (the mouth, a blink, a button, all the time), How far, Bouncy. The standing
 * reshape ({@link Reshape#FIX}), a stance's shape ({@code pose:...}) and a face pin's shapes are not named shapes and are left alone here.
 * These edit the live JSON of one part; the room wraps each call in ONE named undo step. Pure Java.
 */
public final class ShapeOps {
    private ShapeOps() {}

    /** The pilot's names for the eight pins round the edge, from the right going clockwise. */
    static final String[] RING = {"Right", "Lower right", "Bottom", "Lower left", "Left", "Upper left", "Top", "Upper right"};

    public static JSONArray pins(JSONObject n) {
        JSONObject mesh = n.optJSONObject("mesh");
        return mesh == null ? null : mesh.optJSONArray("pins");
    }

    public static boolean hasPins(JSONObject n) {
        JSONArray p = pins(n);
        return p != null && p.length() > 0;
    }

    /** A shape the person made and named (not the standing reshape, a stance's, or a face pin's). */
    public static boolean isNamed(JSONObject sh) {
        if (sh == null) return false;
        String id = sh.optString("id");
        return !Reshape.FIX.equals(id) && !id.startsWith("pose:") && !sh.has("face");
    }

    public static List<JSONObject> named(JSONObject n) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray s = n.optJSONArray("shapes");
        for (int i = 0; s != null && i < s.length(); i++) if (isNamed(s.optJSONObject(i))) out.add(s.optJSONObject(i));
        return out;
    }

    public static JSONObject find(JSONObject n, String shapeId) {
        JSONArray s = n.optJSONArray("shapes");
        for (int i = 0; s != null && i < s.length(); i++) {
            JSONObject q = s.optJSONObject(i);
            if (q != null && q.optString("id").equals(shapeId)) return q;
        }
        return null;
    }

    /** Add pins around it: eight round its edge (86% of its box) and one in the middle; the pins only shape the part (quiet). */
    public static boolean ringPins(JSONObject n, double[] box, Supplier<String> ids) throws JSONException {
        if (box == null || hasPins(n)) return false;
        double cx = (box[0] + box[2]) / 2, cy = (box[1] + box[3]) / 2, rx = (box[2] - box[0]) / 2 * 0.86, ry = (box[3] - box[1]) / 2 * 0.86;
        JSONObject mesh = n.optJSONObject("mesh");
        if (mesh == null) n.put("mesh", mesh = new JSONObject());
        JSONArray p = mesh.optJSONArray("pins");
        if (p == null) mesh.put("pins", p = new JSONArray());
        mesh.put("quiet", true);
        for (int i = 0; i < RING.length; i++) {
            double a = i * Math.PI / 4;
            p.put(new JSONObject().put("id", ids.get()).put("name", RING[i]).put("x", Math.round(cx + Math.cos(a) * rx)).put("y", Math.round(cy + Math.sin(a) * ry)));
        }
        p.put(new JSONObject().put("id", ids.get()).put("name", "Middle").put("x", Math.round(cx)).put("y", Math.round(cy)));
        return true;
    }

    /** Add a pin: one more, in the middle of its box, named Pin n. */
    public static boolean addPin(JSONObject n, double[] box, String id) throws JSONException {
        JSONArray p = pins(n);
        if (p == null || box == null) return false;
        p.put(new JSONObject().put("id", id).put("name", "Pin " + (p.length() + 1)).put("x", Math.round((box[0] + box[2]) / 2)).put("y", Math.round((box[1] + box[3]) / 2)));
        return true;
    }

    /** Add a shape: named, driven by nothing yet, How far 100%, no pin moved. Returns it. */
    public static JSONObject add(JSONObject n, String name, String id) throws JSONException {
        JSONArray s = n.optJSONArray("shapes");
        if (s == null) n.put("shapes", s = new JSONArray());
        JSONObject sh = new JSONObject().put("id", id).put("name", name).put("sig", "").put("amt", 1).put("d", new JSONObject());
        s.put(sh);
        return sh;
    }

    /** The default name of the next shape: Shape n. */
    public static String nextName(JSONObject n) {
        return "Shape " + (named(n).size() + 1);
    }

    public static boolean remove(JSONObject n, String shapeId) throws JSONException {
        JSONArray s = n.optJSONArray("shapes");
        if (s == null || !isNamed(find(n, shapeId))) return false;
        JSONArray keep = new JSONArray();
        for (int i = 0; i < s.length(); i++) if (s.optJSONObject(i) == null || !shapeId.equals(s.optJSONObject(i).optString("id"))) keep.put(s.get(i));
        if (keep.length() == 0) n.remove("shapes");
        else n.put("shapes", keep);
        return true;
    }

    public static void rename(JSONObject n, String shapeId, String name) throws JSONException {
        JSONObject sh = find(n, shapeId);
        if (sh != null && name != null && !name.trim().isEmpty()) sh.put("name", name.trim());
    }

    /** What blends this shape in: a signal ("mouth", "blinkL", "trig:id", "always", "" = nothing yet). */
    public static void setSig(JSONObject n, String shapeId, String sig) throws JSONException {
        JSONObject sh = find(n, shapeId);
        if (sh != null) sh.put("sig", sig == null ? "" : sig);
    }

    /** How far, in percent (-150..150): below zero it goes the other way. */
    public static void setHowFar(JSONObject n, String shapeId, double percent) throws JSONException {
        JSONObject sh = find(n, shapeId);
        if (sh != null) sh.put("amt", Math.max(-150, Math.min(150, Math.round(percent))) / 100.0);
    }

    public static int howFar(JSONObject sh) {
        return (int) Math.round(sh.optDouble("amt", 1) * 100);
    }

    /** Bouncy: it overshoots and settles, like something soft. */
    public static void setBouncy(JSONObject n, String shapeId, boolean on) throws JSONException {
        JSONObject sh = find(n, shapeId);
        if (sh == null) return;
        if (on) sh.put("bounce", true);
        else sh.remove("bounce");
    }

    /** Start again: every pin back where it rests, for this shape only. */
    public static void startAgain(JSONObject n, String shapeId) throws JSONException {
        JSONObject sh = find(n, shapeId);
        if (sh != null) sh.put("d", new JSONObject());
    }

    /** Handles in Perform: on, each pin can be dragged while performing; off, the pins only shape the part. */
    public static boolean handles(JSONObject n) {
        JSONObject mesh = n.optJSONObject("mesh");
        return mesh != null && !mesh.optBoolean("quiet", false);
    }

    public static void setHandles(JSONObject n, boolean on) throws JSONException {
        JSONObject mesh = n.optJSONObject("mesh");
        if (mesh == null) return;
        if (on) mesh.remove("quiet");
        else mesh.put("quiet", true);
    }

    /** A new button for the Perform room, for a shape to follow: added to the character's buttons. Returns its id. */
    public static String newButton(JSONObject doc, String name, String id) throws JSONException {
        JSONArray t = doc.optJSONArray("triggers");
        if (t == null) doc.put("triggers", t = new JSONArray());
        t.put(new JSONObject().put("id", id).put("name", name));
        return id;
    }
}
