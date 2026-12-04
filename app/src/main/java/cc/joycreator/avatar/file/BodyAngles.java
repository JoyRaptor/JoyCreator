package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The body's own turn drawings (PARITY row 33; the pilot's {@code bodyAngles} in al-cards.js): a front view, the other side. The body
 * turns through them as the head turns, and "Follows the head" says how far. Edits the live JSON of one part; the room wraps each call in
 * one named undo step.
 */
public final class BodyAngles {
    private BodyAngles() {}

    /** Does this part already hold its own angles (a set that picks by turn)? */
    public static boolean hasAngles(JSONObject n) {
        JSONObject pk = n.optJSONObject("pick");
        return "set".equals(n.optString("type")) && pk != null && "turn".equals(pk.optString("by"));
    }

    /**
     * The drawing you have becomes the first angle, on the side it is drawn facing ({@code facing}: left, right or front).
     * Returns false (nothing changed) for anything but a single drawing.
     */
    public static boolean giveOwnAngles(JSONObject art, String facing, String kidId) throws JSONException {
        if (!"art".equals(art.optString("type"))) return false;
        double fx = "left".equals(facing) ? -0.6 : "right".equals(facing) ? 0.6 : 0;
        JSONObject kid = new JSONObject().put("id", kidId).put("name", art.optString("name")).put("type", "art")
                .put("at", new JSONArray().put(fx).put(0));
        for (String k : new String[]{"img", "x", "y"}) if (art.has(k)) { kid.put(k, art.get(k)); art.remove(k); }
        for (String k : new String[]{"breathe", "mesh", "shapes", "opacity"}) if (art.has(k)) { kid.put(k, art.get(k)); art.remove(k); }
        art.put("type", "set").put("kids", new JSONArray().put(kid));
        art.put("pick", new JSONObject().put("by", "turn").put("depth", 0).put("rest", kidId).put("fade", 90).put("gain", 1));
        return true;
    }

    /** "Follows the head", in percent (100 when never set). */
    public static int follows(JSONObject set) {
        JSONObject pk = set.optJSONObject("pick");
        return pk == null || !pk.has("gain") ? 100 : (int) Math.round(pk.optDouble("gain", 1) * 100);
    }

    /** How far the body turns when the head turns all the way: 0 to 150 percent. */
    public static void setFollows(JSONObject set, int percent) throws JSONException {
        JSONObject pk = set.optJSONObject("pick");
        if (pk == null) return;
        pk.put("gain", Math.max(0, Math.min(150, percent)) / 100.0);
    }

    private static boolean side(JSONObject set, boolean left) {
        JSONArray k = set.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject q = k.optJSONObject(i);
            JSONArray at = q == null || "mirror".equals(q.optString("type")) ? null : q.optJSONArray("at");
            if (at != null && (left ? at.optDouble(0) < -0.1 : at.optDouble(0) > 0.1)) return true;
        }
        return false;
    }

    /** Drawings on one side only: the other side can be made by flipping them. */
    public static boolean canMirrorOtherSide(JSONObject set) {
        return hasAngles(set) && mirroredCount(set) == 0 && side(set, true) != side(set, false);
    }

    /** Makes the missing side by flipping each drawing that is off the middle. {@code ids} supplies the new ids. Returns how many were made. */
    public static int mirrorOtherSide(JSONObject set, String[] ids) throws JSONException {
        if (!canMirrorOtherSide(set)) return 0;
        JSONArray kids = set.getJSONArray("kids");
        int made = 0, n = kids.length();
        for (int i = 0; i < n; i++) {
            JSONObject k = kids.getJSONObject(i);
            JSONArray at = k.optJSONArray("at");
            if (at == null || "mirror".equals(k.optString("type")) || Math.abs(at.optDouble(0)) <= 0.1 || made >= ids.length) continue;
            kids.put(new JSONObject().put("id", ids[made++]).put("name", k.optString("name") + " (mirrored)").put("type", "mirror").put("of", k.optString("id"))
                    .put("at", new JSONArray().put(-at.optDouble(0)).put(at.optDouble(1, 0))).put("auto", true));
        }
        return made;
    }

    public static int mirroredCount(JSONObject set) {
        int c = 0;
        JSONArray k = set.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null && "mirror".equals(k.optJSONObject(i).optString("type"))) c++;
        return c;
    }

    /** Takes away the angles that were made by mirroring. Returns how many. */
    public static int removeMirrored(JSONObject set) throws JSONException {
        JSONArray k = set.optJSONArray("kids");
        if (k == null) return 0;
        JSONArray keep = new JSONArray();
        int gone = 0;
        for (int i = 0; i < k.length(); i++) {
            JSONObject q = k.optJSONObject(i);
            if (q != null && "mirror".equals(q.optString("type"))) gone++; else keep.put(k.get(i));
        }
        if (gone > 0) set.put("kids", keep);
        return gone;
    }
}
