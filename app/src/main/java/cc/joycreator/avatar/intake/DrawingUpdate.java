package cc.joycreator.avatar.intake;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Random;

/**
 * AVA-v: the same drawing sent from JoyBrush again updates the character made from it, instead of making a second one.
 *
 * <p>A character made from a JoyBrush drawing remembers it ({@link JoyBrushDoor#drawingOf}, W1-P026). When the drawing comes
 * again, only its pictures change: the body's resting drawing, each mouth shape (by its sound) and each face button (by its name).
 * Everything the artist did in the room stays: the bones, the pins, the motion, the settings, the name. A board that is new in
 * the drawing comes in as a new look beside the others. Pure Java: changes the JSON it is given, nothing else.</p>
 */
public final class DrawingUpdate {

    /** What changed, for one plain sentence. */
    public static final class Result {
        public int replaced, added;
        /** The drawing's size is not the one the character was made from: the pins sit where they were, so they may need a look. */
        public boolean resized;
    }

    private DrawingUpdate() {
    }

    /**
     * Puts [incoming]'s pictures (a character {@link JoyBrushDoor} just made from the drawing) into [doc] (the one made from it
     * before, as the room has it now). Returns what changed; nothing else in [doc] is touched.
     */
    public static Result apply(JSONObject doc, JSONObject incoming) throws JSONException {
        Result r = new Result();
        JSONObject pics = doc.getJSONObject("pictures"), inPics = incoming.getJSONObject("pictures");
        JSONObject top = top(doc), inTop = top(incoming);
        if (top == null || inTop == null) throw new JSONException("not a drawing's character");
        JSONObject rest = rest(top), inRest = rest(inTop);
        if (rest == null || inRest == null) throw new JSONException("not a drawing's character");
        r.resized = put(pics, rest, inPics.optString(inRest.optString("img"), null), r);
        if (!"set".equals(inTop.optString("type"))) return r;
        JSONArray inLooks = inTop.optJSONArray("kids");
        for (int i = 0; inLooks != null && i < inLooks.length(); i++) {
            JSONObject in = inLooks.optJSONObject(i);
            if (in == null || in == inRest) continue;
            String url = inPics.optString(in.optString("img"), null);
            JSONObject mine = match(doc, top, incoming, in);
            if (mine != null) {
                put(pics, mine, url, r);
                continue;
            }
            top = asSet(doc, top);                                          // a board new in the drawing: a new look beside the others
            JSONObject look = new JSONObject(rest.toString()).put("id", id("n")).put("img", id("i"));
            freshPinIds(look);
            pics.put(look.getString("img"), url);
            if (in.has("shape")) {
                look.put("name", in.optString("name")).put("shape", in.optString("shape"));
                top.getJSONObject("pick").put("by", "viseme");
            } else {
                JSONArray triggers = doc.optJSONArray("triggers");
                if (triggers == null) doc.put("triggers", triggers = new JSONArray());
                JSONObject t = new JSONObject().put("id", id("t")).put("name", in.optString("name"));
                triggers.put(t);
                look.put("name", in.optString("name")).put("trig", t.getString("id"));
            }
            top.getJSONArray("kids").put(look);
            r.added++;
        }
        return r;
    }

    /** The look in [doc] that is [in]'s: the same mouth shape, or a button of the same name. */
    private static JSONObject match(JSONObject doc, JSONObject top, JSONObject incoming, JSONObject in) {
        if (!"set".equals(top.optString("type"))) return null;
        JSONArray ks = top.optJSONArray("kids");
        String shape = in.optString("shape", ""), name = trigName(incoming, in);
        for (int i = 0; ks != null && i < ks.length(); i++) {
            JSONObject k = ks.optJSONObject(i);
            if (k == null) continue;
            if (!shape.isEmpty() && shape.equals(k.optString("shape"))) return k;
            if (shape.isEmpty() && name != null && name.equals(trigName(doc, k))) return k;
        }
        return null;
    }

    private static String trigName(JSONObject doc, JSONObject look) {
        String id = look.optString("trig", "");
        JSONArray ts = doc.optJSONArray("triggers");
        for (int i = 0; !id.isEmpty() && ts != null && i < ts.length(); i++) {
            JSONObject t = ts.optJSONObject(i);
            if (t != null && id.equals(t.optString("id"))) return t.optString("name");
        }
        return null;
    }

    /**
     * The new picture under a new id, the look pointed at it. The old picture stays in the file: Undo restores the tree, not the
     * pictures (as PsdUpdate). True when its size is not the old one's.
     */
    private static boolean put(JSONObject pics, JSONObject look, String url, Result r) throws JSONException {
        if (url == null) return false;
        int[] was = size(pics.optString(look.optString("img"), null)), now = size(url);
        String img = id("i");
        pics.put(img, url);
        look.put("img", img);
        r.replaced++;
        return was != null && now != null && (was[0] != now[0] || was[1] != now[1]);
    }

    private static JSONObject top(JSONObject doc) {
        JSONObject root = doc.optJSONObject("root");
        JSONArray kids = root == null ? null : root.optJSONArray("kids");
        return kids == null ? null : kids.optJSONObject(0);
    }

    private static JSONObject rest(JSONObject top) {
        if (top == null) return null;
        if (!"set".equals(top.optString("type"))) return "art".equals(top.optString("type")) ? top : null;
        JSONObject pick = top.optJSONObject("pick");
        String rest = pick == null ? "" : pick.optString("rest", "");
        JSONArray ks = top.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) if (rest.equals(ks.optJSONObject(i).optString("id"))) return ks.optJSONObject(i);
        return ks == null ? null : ks.optJSONObject(0);
    }

    /** The drawing's own node made a set of looks (it stays its resting look), as {@link BoardDrawings#attach} makes one. */
    private static JSONObject asSet(JSONObject doc, JSONObject top) throws JSONException {
        if ("set".equals(top.optString("type"))) return top;
        JSONObject set = new JSONObject().put("id", id("n")).put("name", top.optString("name")).put("type", "set")
                .put("role", top.optString("role", "torso")).put("pick", new JSONObject().put("by", "default").put("rest", top.getString("id")))
                .put("kids", new JSONArray().put(top));
        doc.getJSONObject("root").getJSONArray("kids").put(0, set);
        return set;
    }

    private static void freshPinIds(JSONObject look) throws JSONException {
        JSONObject mesh = look.optJSONObject("mesh");
        JSONArray pins = mesh == null ? null : mesh.optJSONArray("pins");
        for (int i = 0; pins != null && i < pins.length(); i++) pins.getJSONObject(i).put("id", id("p"));
    }

    /** Width and height of a PNG data URL, or null. */
    static int[] size(String url) {
        int comma = url == null ? -1 : url.indexOf(',');
        if (comma < 0) return null;
        // the PNG header (its first 24 bytes) is in the first 32 letters; decoded here (java.util.Base64 needs Android 8)
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        byte[] head = new byte[24];
        int bits = 0, nbits = 0, n = 0;
        for (int i = comma + 1; i < url.length() && n < head.length; i++) {
            int v = abc.indexOf(url.charAt(i));
            if (v < 0) return null;
            bits = (bits << 6) | v;
            nbits += 6;
            if (nbits >= 8) {
                nbits -= 8;
                head[n++] = (byte) ((bits >> nbits) & 0xFF);
            }
        }
        return n < head.length ? null : JoyBrushDoor.pngSize(head);
    }

    private static String id(String p) {
        return p + Long.toString((long) (new Random().nextDouble() * 60466176L), 36);
    }
}
