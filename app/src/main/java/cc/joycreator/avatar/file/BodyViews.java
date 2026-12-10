package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * Further body angles by picture (AVA-d; PARITY row 33 "Adding further angles by picture"). A body that already turns through its own
 * drawings ({@link BodyAngles#giveOwnAngles}) takes one more picture as a new angle: the person says which way the picture faces (front,
 * left, right, or three-quarters either way) and it lands on that spot of the turn pad, drawn the same height as the first drawing and
 * centred on it. Pure data, no Android: the room reads the picture and hands in its size and data URL.
 */
public final class BodyViews {
    private BodyViews() {}

    /** The ways a picture can face, in the order the chips show them. */
    public static final String[] VIEWS = {"front", "left", "right", "left34", "right34"};

    /** Where a view sits on the turn pad (x -1..1 across, y 0), or null for a name we do not know. Left and right match {@link BodyAngles#giveOwnAngles}. */
    public static double[] spot(String view) {
        if (view == null) return null;
        switch (view) {
            case "front": return new double[]{0, 0};
            case "left": return new double[]{-0.6, 0};
            case "right": return new double[]{0.6, 0};
            case "left34": return new double[]{-0.3, 0};
            case "right34": return new double[]{0.3, 0};
            default: return null;
        }
    }

    /** A plain-words name for a new angle with no name given. */
    public static String defaultName(String view) {
        switch (view == null ? "" : view) {
            case "front": return "Front";
            case "left": return "Left side";
            case "right": return "Right side";
            case "left34": return "Left three-quarter";
            case "right34": return "Right three-quarter";
            default: return "Angle";
        }
    }

    /** Is there already a drawing of the body at this view? A mirrored one does not count: it gives way to a real drawing. */
    public static boolean hasDrawingAt(JSONObject set, String view) {
        return drawingAt(set, view, false) != null;
    }

    private static JSONObject drawingAt(JSONObject set, String view, boolean orMirror) {
        double[] sp = spot(view);
        JSONArray ks = set.optJSONArray("kids");
        if (sp == null || ks == null) return null;
        for (int i = 0; i < ks.length(); i++) {
            JSONObject k = ks.optJSONObject(i);
            JSONArray at = k == null ? null : k.optJSONArray("at");
            if (at == null || Math.abs(at.optDouble(0) - sp[0]) > 0.05 || Math.abs(at.optDouble(1, 0) - sp[1]) > 0.05) continue;
            if ("mirror".equals(k.optString("type")) && !orMirror) continue;
            return k;
        }
        return null;
    }

    /**
     * Adds the picture as the body's angle for {@code view}. Returns the new angle's id, or null with nothing changed when the part is not a
     * body with its own angles, the view is unknown, or that view already has a drawing of its own (use Change picture on it). A mirrored
     * drawing at that view is replaced.
     */
    public static String addAngle(JSONObject doc, String setId, String view, String name, int w, int h, String dataUrl, double[] refSize, Random rnd) throws JSONException {
        double[] sp = spot(view);
        JSONObject set = find(doc.optJSONObject("root"), setId);
        if (sp == null || set == null || !BodyAngles.hasAngles(set) || w <= 0 || h <= 0 || dataUrl == null) return null;
        if (drawingAt(set, view, false) != null) return null;
        JSONArray ks = set.getJSONArray("kids");
        JSONObject ref = reference(set);
        double nw = w, nh = h, x = 0, y = 0;
        boolean sized = false;
        if (ref != null) {
            double rw = refSize == null ? 0 : refSize[0], rh = refSize == null ? 0 : refSize[1];
            if (rw > 0 && rh > 0) {
                nh = rh;
                nw = Math.round(w * (rh / h));
                x = ref.optDouble("x", 0) + rw / 2 - nw / 2;
                y = ref.optDouble("y", 0) + rh / 2 - nh / 2;
                sized = true;
            } else {
                x = ref.optDouble("x", 0);
                y = ref.optDouble("y", 0);
            }
        }
        JSONObject mirror = drawingAt(set, view, true);
        if (mirror != null) {
            JSONArray keep = new JSONArray();
            for (int i = 0; i < ks.length(); i++) if (ks.get(i) != mirror) keep.put(ks.get(i));
            set.put("kids", ks = keep);
        }
        Set<String> used = new HashSet<>();
        collectIds(doc.optJSONObject("root"), used);
        JSONObject pics = doc.optJSONObject("pictures");
        if (pics == null) doc.put("pictures", pics = new JSONObject());
        String img, id;
        do img = "i" + Integer.toString(rnd.nextInt(Integer.MAX_VALUE), 36); while (pics.has(img));
        do id = "n" + Integer.toString(rnd.nextInt(Integer.MAX_VALUE), 36); while (used.contains(id));
        pics.put(img, dataUrl);
        JSONObject kid = new JSONObject().put("id", id).put("name", name == null || name.isEmpty() ? defaultName(view) : name).put("type", "art")
                .put("img", img).put("x", Math.round(x)).put("y", Math.round(y)).put("at", new JSONArray().put(sp[0]).put(sp[1]));
        if (sized && (Math.round(nw) != w || Math.round(nh) != h)) {           // drawn at another size than its pixels: the file says so (fine)
            JSONObject fine = doc.optJSONObject("fine");
            if (fine == null) doc.put("fine", fine = new JSONObject());
            fine.put(img, new JSONArray().put(Math.round(nw)).put(Math.round(nh)));
        }
        ks.put(kid);
        return id;
    }

    /**
     * The size the resting drawing takes up in the character: the file's {@code fine} entry for its picture, or null when the file does not
     * say (the room then measures the picture itself).
     */
    public static double[] restingSize(JSONObject doc, String setId) {
        JSONObject set = find(doc.optJSONObject("root"), setId), ref = set == null ? null : reference(set), fine = doc.optJSONObject("fine");
        JSONArray wh = ref == null || fine == null ? null : fine.optJSONArray(ref.optString("img"));
        return wh == null || wh.optDouble(0) <= 0 || wh.optDouble(1) <= 0 ? null : new double[]{wh.optDouble(0), wh.optDouble(1)};
    }

    /** The picture the body rests on: its id in the file's pictures, or null. */
    public static String restingPicture(JSONObject doc, String setId) {
        JSONObject set = find(doc.optJSONObject("root"), setId), ref = set == null ? null : reference(set);
        return ref == null || !ref.has("img") ? null : ref.optString("img");
    }

    /** The drawing the body rests on (the first one when none is named): the others are sized and centred against it. */
    private static JSONObject reference(JSONObject set) {
        JSONArray ks = set.optJSONArray("kids");
        JSONObject pk = set.optJSONObject("pick");
        String rest = pk == null ? "" : pk.optString("rest");
        JSONObject first = null;
        for (int i = 0; ks != null && i < ks.length(); i++) {
            JSONObject k = ks.optJSONObject(i);
            if (k == null || !"art".equals(k.optString("type"))) continue;
            if (rest.equals(k.optString("id"))) return k;
            if (first == null) first = k;
        }
        return first;
    }

    private static JSONObject find(JSONObject n, String id) {
        if (n == null) return null;
        if (id.equals(n.optString("id"))) return n;
        JSONArray ks = n.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) {
            JSONObject f = find(ks.optJSONObject(i), id);
            if (f != null) return f;
        }
        return null;
    }

    private static void collectIds(JSONObject n, Set<String> out) {
        if (n == null) return;
        out.add(n.optString("id"));
        JSONArray ks = n.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) collectIds(ks.optJSONObject(i), out);
    }
}
