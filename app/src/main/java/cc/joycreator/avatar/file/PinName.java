package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.List;

/**
 * The names a person gives to pins (NAME-2b). A reshape pin keeps its name on the pin itself; a limb's three pins keep theirs in the
 * limb's {@code pinNames}, and an empty one there means the body's own word (Shoulder, Elbow, Hand). Taking a name away brings the
 * number, or the body's word, back.
 */
public final class PinName {
    private static final String LIMB = "pinNames", OWN = "own";
    private static final List<String> RING = Arrays.asList(
            "Right", "Lower right", "Bottom", "Lower left", "Left", "Upper left", "Top", "Upper right", "Middle");

    private PinName() {
    }

    /** The name somebody gave this pin, or null when it only has the one it was made with. */
    public static String own(JSONObject pin) {
        String s = pin == null ? "" : pin.optString("name", "").trim();
        if (s.isEmpty()) return null;
        if (pin.optBoolean(OWN)) return s;
        return s.matches("(Pin )?\\d+") || RING.contains(s) ? null : s;
    }

    /** What the pin is called on the picture: its own name, else its number. */
    public static String of(JSONObject pin, int index) {
        String s = own(pin);
        return s == null ? String.valueOf(index + 1) : s;
    }

    /** Name one pin of a part; an empty name takes the name away. */
    public static void set(JSONObject part, String pinId, String name) throws JSONException {
        JSONObject mesh = part.optJSONObject("mesh");
        JSONArray pins = mesh == null ? null : mesh.optJSONArray("pins");
        for (int i = 0; pins != null && i < pins.length(); i++) {
            JSONObject q = pins.optJSONObject(i);
            if (q == null || !pinId.equals(q.optString("id"))) continue;
            String s = name == null ? "" : name.trim();
            if (s.isEmpty()) {
                q.put("name", "Pin " + (i + 1));
                q.remove(OWN);
            } else {
                q.put("name", s);
                q.put(OWN, true);
            }
        }
    }

    /** A limb's three names, with the person's own in place of the body's words. */
    static String[] limb(JSONObject set, String[] body) {
        JSONArray a = set == null ? null : set.optJSONArray(LIMB);
        for (int i = 0; a != null && i < body.length; i++) {
            String s = a.optString(i, "").trim();
            if (!s.isEmpty()) body[i] = s;
        }
        return body;
    }

    /** Name one of a limb's three pins (0 where it joins, 1 the bend, 2 the end); empty, or the body's word, takes the name away. */
    public static void setLimb(JSONObject set, int which, String name) throws JSONException {
        String[] body = LimbOps.bodyNames(set);
        JSONArray old = set.optJSONArray(LIMB), now = new JSONArray();
        boolean any = false;
        for (int i = 0; i < body.length; i++) {
            String s = i == which ? (name == null ? "" : name.trim()) : old == null ? "" : old.optString(i, "");
            if (s.equals(body[i])) s = "";
            any |= !s.isEmpty();
            now.put(s);
        }
        if (any) set.put(LIMB, now);
        else set.remove(LIMB);
    }
}
