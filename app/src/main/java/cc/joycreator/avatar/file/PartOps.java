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

    /** The node whose {@code kids} hold {@code id}; null for the root or an unknown id. */
    public static JSONObject parentOf(JSONObject root, String id) {
        List<JSONObject[]> all = new ArrayList<>();
        walk(root, null, all);
        for (JSONObject[] p : all) if (id.equals(p[0].optString("id"))) return p[1];
        return null;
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

    // ── Round shape, per layer (row 21) ──────────────────────────────────────────────────────────

    /** The nearest folder above {@code id} whose round head is switched on; null when there is none. */
    public static JSONObject roundHeadOf(JSONObject root, String id) {
        JSONObject p = parent(root, id);
        while (p != null) {
            JSONObject ball = p.optJSONObject("ball");
            if (ball != null && ball.optBoolean("on", true)) return p;
            p = parent(root, p.optString("id"));
        }
        return null;
    }

    /** How this layer rides the round head: "" stays put, "on" painted on, "out" sticks out. */
    public static String wrap(JSONObject n) {
        String w = n.optString("wrap", "");
        return "on".equals(w) || "out".equals(w) ? w : "";
    }

    /** Stays put clears every round-shape key; painted on and sticks out each keep only the keys that mean something for them. */
    public static void setWrap(JSONObject n, String mode) throws JSONException {
        if ("on".equals(mode) || "out".equals(mode)) {
            n.put("wrap", mode);
            if (!"out".equals(mode)) n.remove("flat");
            if (!"on".equals(mode)) n.remove("keep");
        } else {
            for (String k : new String[]{"wrap", "flat", "lift", "keep", "back"}) n.remove(k);
        }
    }

    /** A disc or plate on the side of the head: only for a part that sticks out. */
    public static void setFlat(JSONObject n, boolean on) throws JSONException {
        if (on && "out".equals(wrap(n))) n.put("flat", true);
        else n.remove("flat");
    }

    /** How far it stands off the surface, 0 to 50 percent; 0 is flat on it. Needs a round-shape mode. */
    public static void setLift(JSONObject n, double percent) throws JSONException {
        double v = Math.max(0, Math.min(50, percent)) / 100;
        if (v > 0 && !wrap(n).isEmpty()) n.put("lift", v);
        else n.remove("lift");
    }

    /** How much of its own shape a painted-on part keeps, 0 (a sticker) to 100 (never squashes). */
    public static void setKeep(JSONObject n, double percent) throws JSONException {
        if ("on".equals(wrap(n))) n.put("keep", Math.max(0, Math.min(100, percent)) / 100);
    }

    /** On the back of a turned-right-round character (a backpack, a tail). Needs a round-shape mode. */
    public static void setBack(JSONObject n, boolean on) throws JSONException {
        if (on && !wrap(n).isEmpty()) n.put("back", true);
        else n.remove("back");
    }

    // ── What is this? (row 22) ───────────────────────────────────────────────────────────────────

    /** The words for each role the picker offers, in the pilot's order: {role, label}. */
    public static final String[][] ROLE_CHOICES = {
            {"armL", "Left arm"}, {"armR", "Right arm"}, {"head", "Head"}, {"torso", "Torso (the body)"}, {"tail", "Tail (swings)"},
            {"legL", "Left leg"}, {"legR", "Right leg"}, {"mouth", "Mouth"}, {"pupil", "Pupil (follows the eyes)"}, {"nose", "Nose"},
            {"jaw", "Jaw or chin"}, {"hair", "Hair, ear or frill"}, {"browL", "Brow"}, {"prop", "Something else"}};

    private static String roleLabel(String role) {
        for (String[] r : ROLE_CHOICES) if (r[0].equals(role)) return r[1].replaceAll(" \\(.*\\)$", "");
        return role;
    }

    private static JSONObject firstWithRole(JSONObject n, String role) {
        if (role.equals(n.optString("role"))) return n;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject f = k.optJSONObject(i) == null ? null : firstWithRole(k.optJSONObject(i), role);
            if (f != null) return f;
        }
        return null;
    }

    /**
     * The person says "this layer is the left arm": give it that part's rig (a port of the pilot's {@code AL.applyRole}, the parts that
     * need no picture: arms and legs become a set that reaches, a tail and a head hang from the torso, brows, jaw, nose, mouth and hair get
     * their depth). Returns what the room should guess from the pixels in the same undo step: "fan", "swing:bendy" or "mouth"; null when
     * nothing, or when the layer is not there. "prop" (Something else) clears the role.
     */
    public static String setRole(JSONObject root, String nodeId, String role) throws JSONException {
        JSONObject n = find(root, nodeId);
        if (n == null || role == null) return null;
        if ("prop".equals(role)) {
            n.remove("role");
            return null;
        }
        JSONObject torso = firstWithRole(root, "torso");
        if (torso == n) torso = null;
        n.put("role", role);
        String after = null;
        if (role.equals("armL") || role.equals("armR") || ((role.equals("legL") || role.equals("legR")) && "art".equals(n.optString("type", "art")))) {
            boolean leg = role.startsWith("leg");
            JSONObject set = n;
            if ("art".equals(n.optString("type", "art"))) {
                List<JSONObject[]> all = new ArrayList<>();
                walk(root, null, all);
                JSONObject par = null;
                for (JSONObject[] p : all) if (p[0] == n) par = p[1];
                JSONArray ks = par == null ? null : par.optJSONArray("kids");
                if (ks == null) return null;
                set = new JSONObject().put("id", "n" + Long.toString(System.nanoTime(), 36)).put("name", roleLabel(role)).put("type", "set").put("role", role)
                        .put("kids", new JSONArray().put(n));
                n.remove("role");
                for (int i = 0; i < ks.length(); i++) if (ks.optJSONObject(i) == n) ks.put(i, set);
            } else set.put("type", "set");
            JSONArray kids = set.getJSONArray("kids");
            for (int i = 0; i < kids.length(); i++) kids.getJSONObject(i).remove("hidden");
            JSONObject oldPick = set.optJSONObject("pick");
            JSONObject pick = new JSONObject().put("by", "reach")
                    .put("hand", leg ? (role.equals("legR") ? "FR" : "FL") : (role.equals("armR") ? "R" : "L"))
                    .put("fade", oldPick != null && oldPick.has("fade") ? oldPick.get("fade") : 110);
            if (oldPick != null && oldPick.has("rest")) pick.put("rest", oldPick.get("rest"));
            set.put("pick", pick);
            if (torso != null) set.put("attach", torso.getString("id"));
            JSONArray links = set.optJSONArray("links");
            if (!leg && (links == null || links.length() == 0))
                set.put("links", new JSONArray().put(new JSONObject().put("sig", "breath").put("prop", "y").put("amt", -0.8)));
            after = "fan";
        } else if (role.equals("tail")) {
            if (torso != null && "art".equals(n.optString("type", "art")) && !n.has("attach")) n.put("attach", torso.getString("id"));
            after = "swing:bendy";
        } else if (role.equals("torso")) {
            for (String r : new String[]{"head", "armL", "armR"}) {
                JSONObject q = firstWithRole(root, r);
                if (q != null && q != n && !q.has("attach")) q.put("attach", n.getString("id"));
            }
        } else if (role.equals("head")) {
            JSONArray links = n.optJSONArray("links");
            if (links == null || links.length() == 0) {
                n.put("links", new JSONArray()
                        .put(new JSONObject().put("sig", "roll").put("prop", "rot").put("amt", 16))
                        .put(new JSONObject().put("sig", "breath").put("prop", "y").put("amt", -1.4))
                        .put(new JSONObject().put("sig", "turnX").put("prop", "x").put("amt", 3))
                        .put(new JSONObject().put("sig", "turnY").put("prop", "y").put("amt", 2.5)));
            }
            if (torso != null) n.put("attach", torso.getString("id"));
        } else if (role.equals("mouth")) {
            n.put("depth", 0.8);
            after = "mouth";
        } else if (role.equals("nose")) n.put("depth", 1);
        else if (role.equals("hair")) n.put("depth", -0.7);
        else if (role.equals("jaw")) {
            n.put("links", new JSONArray().put(new JSONObject().put("sig", "mouth").put("prop", "y").put("amt", 3).put("bias", -1)));
            n.put("depth", 0.8);
        } else if (role.equals("browL")) {
            n.put("links", new JSONArray().put(new JSONObject().put("sig", role).put("prop", "y").put("amt", -4)));
            n.put("depth", 0.6);
        }
        return after;
    }
}
