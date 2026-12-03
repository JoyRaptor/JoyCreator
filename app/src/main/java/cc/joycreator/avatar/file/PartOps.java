package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The Arrange and Set up edits of any part, as plain data (a port of the pilot's al-cards.js and al-stack.js):
 * a drawing of a limb in front of, behind or half behind the body (PARITY row 9), a limb that comes round (the hand in front,
 * "Comes in front from"), masks (row 18), carried by / its looks / its usual look / a new picture (row 19), Mirror (row 23).
 * Every method is one edit; the room wraps each call in one undo step.
 */
public final class PartOps {
    private PartOps() {
    }

    // ── a drawing of a limb and the body (row 9) ─────────────────────────────────────────────────

    public static final String FRONT = "front", BEHIND = "behind", HALF = "half";

    /** Where this drawing sits against the body: front, behind, or half (one end behind, the other in front). */
    public static String side(JSONObject drawing) {
        return drawing.has("zSplit") ? HALF : drawing.has("zUnder") ? BEHIND : FRONT;
    }

    /** In front / Behind / Half and half. {@code bodyId} is what it passes behind when nothing remembers better. */
    public static void setSide(JSONObject drawing, String bodyId, String mode) throws JSONException {
        JSONObject sp = drawing.optJSONObject("zSplit");
        double at = sp == null ? 0.5 : sp.optDouble("at", 0.5);
        String end = sp == null ? "root" : sp.optString("behind", "root");
        String tgt = sp != null && sp.has("under") ? sp.optString("under") : drawing.has("zUnder") ? drawing.optString("zUnder")
                : drawing.has("zWas") ? drawing.optString("zWas") : bodyId;
        drawing.remove("zSplit");
        if (drawing.has("zUnder")) drawing.put("zWas", drawing.get("zUnder"));
        drawing.remove("zUnder");
        if (BEHIND.equals(mode)) drawing.put("zUnder", tgt);
        else if (HALF.equals(mode)) drawing.put("zSplit", new JSONObject().put("at", at).put("behind", end).put("under", tgt));
    }

    /** Which end is behind in half and half: "root" (shoulder or hip) or "tip" (hand or foot). */
    public static void setSplitEnd(JSONObject drawing, String end) throws JSONException {
        JSONObject sp = drawing.optJSONObject("zSplit");
        if (sp != null) sp.put("behind", "tip".equals(end) ? "tip" : "root");
    }

    /** Where along it the drawing changes over, 10 to 90 percent. */
    public static void setSplitAt(JSONObject drawing, double percent) throws JSONException {
        JSONObject sp = drawing.optJSONObject("zSplit");
        if (sp != null) sp.put("at", Math.max(10, Math.min(90, percent)) / 100.0);
    }

    /** "The hand comes in front": the near end stays behind the other part, the end passes in front (only for a word that is "under"). */
    public static boolean setTipFront(JSONObject z, boolean on) throws JSONException {
        if (z == null || !"under".equals(z.optString("how"))) return false;
        if (on) z.put("tip", 0.5);
        else z.remove("tip");
        return true;
    }

    /** "Comes in front from", 10 to 90 percent along the limb. */
    public static void setTipAt(JSONObject z, double percent) throws JSONException {
        if (z != null && z.has("tip")) z.put("tip", Math.max(10, Math.min(90, percent)) / 100.0);
    }

    // ── masks (row 18) ───────────────────────────────────────────────────────────────────────────

    private static void walk(JSONObject n, JSONObject par, List<JSONObject[]> out) {
        out.add(new JSONObject[]{n, par});
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null) walk(k.optJSONObject(i), n, out);
    }

    public static JSONObject find(JSONObject root, String id) {
        List<JSONObject[]> all = new ArrayList<>();
        walk(root, null, all);
        for (JSONObject[] p : all) if (id.equals(p[0].optString("id"))) return p[0];
        return null;
    }

    public static JSONObject parent(JSONObject root, String id) {
        List<JSONObject[]> all = new ArrayList<>();
        walk(root, null, all);
        for (JSONObject[] p : all) if (id.equals(p[0].optString("id"))) return p[1];
        return null;
    }

    private static boolean contains(JSONObject top, JSONObject n) {
        List<JSONObject[]> all = new ArrayList<>();
        walk(top, null, all);
        for (JSONObject[] p : all) if (p[0] == n) return true;
        return false;
    }

    /** The layers beside this one, and beside its parent, that may be used as a mask (not itself, not a mirror, not what holds it). */
    public static List<JSONObject> maskCandidates(JSONObject root, JSONObject n) {
        List<JSONObject> list = new ArrayList<>();
        JSONObject par = parent(root, n.optString("id")), gp = par == null ? null : parent(root, par.optString("id"));
        for (JSONObject g : new JSONObject[]{par, gp}) {
            JSONArray ks = g == null ? null : g.optJSONArray("kids");
            for (int i = 0; ks != null && i < ks.length(); i++) {
                JSONObject k = ks.optJSONObject(i);
                if (k == null || k == n || "mirror".equals(k.optString("type")) || contains(k, n) || list.contains(k)) continue;
                list.add(k);
            }
        }
        return list;
    }

    /** Show only inside {@code byId} ({@code cut} false) or hide where it is ({@code cut} true). */
    public static void addMask(JSONObject n, String byId, boolean cut) throws JSONException {
        JSONArray cl = n.optJSONArray("clips");
        if (cl == null) n.put("clips", cl = new JSONArray());
        JSONObject q = new JSONObject().put("by", byId);
        if (cut) q.put("cut", true);
        cl.put(q);
    }

    public static void removeMask(JSONObject n, int index) {
        JSONArray cl = n.optJSONArray("clips");
        if (cl == null || index < 0 || index >= cl.length()) return;
        cl.remove(index);
        if (cl.length() == 0) n.remove("clips");
    }

    /** Is the mask shape drawn as well (false: used only as a mask). */
    public static void setMaskDrawn(JSONObject by, boolean drawn) throws JSONException {
        if (drawn) by.remove("maskOnly");
        else by.put("maskOnly", true);
    }

    // ── carried by (row 19) ──────────────────────────────────────────────────────────────────────

    /** The parts that can carry this one: the hand or foot of a limb, the tip of something that swings; never itself or what it holds. */
    public static List<JSONObject> carriers(JSONObject root, JSONObject n) {
        List<JSONObject[]> all = new ArrayList<>();
        walk(root, null, all);
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject[] p : all) {
            JSONObject q = p[0];
            if (q == n || contains(n, q)) continue;
            JSONObject pick = q.optJSONObject("pick"), sw = q.optJSONObject("swing");
            boolean reach = "set".equals(q.optString("type")) && pick != null && "reach".equals(pick.optString("by"));
            if (reach || (sw != null && sw.has("tip"))) out.add(q);
        }
        return out;
    }

    /** The pilot's word for a carrier: "Left arm: its hand", "The tip of “tail”". */
    public static String carrierName(JSONObject q, String roleLabel) {
        boolean limb = "set".equals(q.optString("type"));
        if (limb && roleLabel != null && !roleLabel.isEmpty()) return roleLabel + (q.optString("role").startsWith("leg") ? ": its foot" : ": its hand");
        return limb ? "The end of “" + q.optString("name") + "”" : "The tip of “" + q.optString("name") + "”";
    }

    /** Carry this part by {@code hostId}'s end, or by nothing (null). Turns fully with it unless it said otherwise. */
    public static void setCarrier(JSONObject n, String hostId) throws JSONException {
        JSONObject rd = n.optJSONObject("ride");
        if (hostId == null) {
            n.remove("ride");
            return;
        }
        n.put("ride", new JSONObject().put("of", hostId).put("turn", rd != null && rd.has("turn") ? rd.get("turn") : 1));
    }

    /** "turn" (0 to 100 percent: how much it turns with the arm) or "loose" (0 to 100: loose wrist) of a carried part. */
    public static void setRide(JSONObject n, String key, double percent) throws JSONException {
        JSONObject rd = n.optJSONObject("ride");
        if (rd != null && ("turn".equals(key) || "loose".equals(key))) rd.put(key, Math.max(0, Math.min(100, percent)) / 100.0);
    }

    public static void setRideFront(JSONObject n, boolean front) throws JSONException {
        JSONObject rd = n.optJSONObject("ride");
        if (rd == null) return;
        if (front) rd.put("front", true);
        else rd.remove("front");
    }

    // ── its looks (row 19) ───────────────────────────────────────────────────────────────────────

    /** Make this look the one it shows when left alone (and it needs no button any more). */
    public static boolean setUsualLook(JSONObject set, String kidId) throws JSONException {
        JSONObject pick = set.optJSONObject("pick");
        if (pick == null) set.put("pick", pick = new JSONObject().put("by", "default"));
        JSONArray ks = set.optJSONArray("kids");
        JSONObject kid = null;
        for (int i = 0; ks != null && i < ks.length(); i++) if (kidId.equals(ks.optJSONObject(i).optString("id"))) kid = ks.optJSONObject(i);
        if (kid == null || kidId.equals(pick.optString("rest"))) return false;
        pick.put("rest", kidId);
        kid.remove("trig");
        return true;
    }

    /** The first picture inside a look (the look itself when it is a picture). */
    public static JSONObject pictureOf(JSONObject look) {
        if ("art".equals(look.optString("type"))) return look;
        JSONArray ks = look.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) {
            JSONObject f = ks.optJSONObject(i) == null ? null : pictureOf(ks.optJSONObject(i));
            if (f != null) return f;
        }
        return null;
    }

    /**
     * Put a different picture in this look; its place, button and settings are kept. The new picture is centred on the old one
     * (same middle), and the old picture is dropped from the file when nothing else uses it.
     */
    public static boolean changePicture(JSONObject doc, String lookId, int w, int h, String dataUrl, java.util.Random rnd) throws JSONException {
        JSONObject root = doc.getJSONObject("root"), look = find(root, lookId), art = look == null ? null : pictureOf(look);
        if (art == null) return false;
        JSONObject pics = doc.optJSONObject("pictures");
        if (pics == null) doc.put("pictures", pics = new JSONObject());
        String old = art.optString("img");
        double ow = art.optDouble("w", w), oh = art.optDouble("h", h);
        double cx = art.optDouble("x", 0) + ow / 2, cy = art.optDouble("y", 0) + oh / 2;
        String img;
        do img = "i" + Integer.toString(rnd.nextInt(Integer.MAX_VALUE), 36); while (pics.has(img));
        pics.put(img, dataUrl);
        art.put("img", img).put("x", Math.round(cx - w / 2.0)).put("y", Math.round(cy - h / 2.0));
        if (art.has("w")) art.put("w", w);
        if (art.has("h")) art.put("h", h);
        boolean used = false;
        List<JSONObject[]> all = new ArrayList<>();
        walk(root, null, all);
        for (JSONObject[] p : all) if (old.equals(p[0].optString("img"))) used = true;
        if (!used) pics.remove(old);
        return true;
    }

    // ── Mirror (row 23) ──────────────────────────────────────────────────────────────────────────

    /**
     * Flip this part left to right. A folder with no turning point flips about the middle of what it holds ({@code centre} x, y).
     */
    public static boolean toggleMirror(JSONObject n, double[] centre) throws JSONException {
        if (!"art".equals(n.optString("type")) && !n.has("pivot") && centre != null)
            n.put("pivot", new JSONObject().put("x", centre[0]).put("y", centre[1]));
        boolean now = !n.optBoolean("flip", false);
        if (now) n.put("flip", true);
        else n.remove("flip");
        return now;
    }
}
