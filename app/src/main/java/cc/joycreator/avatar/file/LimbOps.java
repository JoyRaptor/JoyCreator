package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * What a limb's card does to the file (PARITY rows 7, 8, 10, 11, 12, 26), line for line from the pilot's armCard / limbWalk
 * / copyLimb (al-cards.js). A limb is a {@code set} with {@code pick.by == "reach"} and a {@code pick.hand} key ("L", "R" for
 * arms, "FL", "FR" for legs); each drawing in it is an art with a {@code limb} record {@code {a, b, c}} (shoulder, elbow,
 * hand). Pure data: no Android, so the host tests can run it. The room calls each of these inside ONE named undo step.
 */
public final class LimbOps {
    private LimbOps() {
    }

    // ── reading ──────────────────────────────────────────────────────────────────────────────────

    public static boolean isLimb(JSONObject n) {
        JSONObject pick = n == null ? null : n.optJSONObject("pick");
        return n != null && "set".equals(n.optString("type")) && pick != null && "reach".equals(pick.optString("by")) && !pick.optString("hand", "").isEmpty();
    }

    /** A leg (its hand key starts with F). */
    public static boolean isLeg(JSONObject set) {
        JSONObject pick = set.optJSONObject("pick");
        return pick != null && pick.optString("hand", "").startsWith("F");
    }

    /** The three pins' names: Hip, Knee, Foot or Shoulder, Elbow, Hand, or the ones somebody gave them ({@link PinName}). */
    public static String[] pinNames(JSONObject set) {
        return PinName.limb(set, bodyNames(set));
    }

    /** The body's own words for the three pins. */
    static String[] bodyNames(JSONObject set) {
        return isLeg(set) ? new String[]{"Hip", "Knee", "Foot"} : new String[]{"Shoulder", "Elbow", "Hand"};
    }

    /** The drawings of a limb, in order (art only). */
    public static List<JSONObject> drawings(JSONObject set) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray ks = set.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) {
            JSONObject k = ks.optJSONObject(i);
            if (k != null && "art".equals(k.optString("type", "art"))) out.add(k);
        }
        return out;
    }

    public static String restId(JSONObject set) {
        JSONObject pick = set.optJSONObject("pick");
        return pick == null ? "" : pick.optString("rest", "");
    }

    /** The drawing that rests: the named one, else the first. */
    public static JSONObject resting(JSONObject set) {
        List<JSONObject> ds = drawings(set);
        for (JSONObject d : ds) if (d.optString("id").equals(restId(set))) return d;
        return ds.isEmpty() ? null : ds.get(0);
    }

    /** Is the limb a hose (every drawing with a limb record says so, or the first does)? */
    public static boolean isHose(JSONObject set) {
        JSONObject k = resting(set);
        JSONObject l = k == null ? null : k.optJSONObject("limb");
        return l != null && "hose".equals(l.optString("style"));
    }

    /** True when the limb walks (a leg unless told not to; an arm once it may). Same rule as the Walker's. */
    public static boolean walksOn(JSONObject set) {
        if (!isLimb(set)) return false;
        JSONObject w = set.optJSONObject("pick").optJSONObject("walk");
        if (w != null) return w.optBoolean("on", true);
        String role = set.optString("role");
        return role.equals("legL") || role.equals("legR");
    }

    /** The step timing shown on its slider (0..1): its own, or the side's (right 0.5) plus a quarter for an arm. */
    public static double phase(JSONObject set) {
        JSONObject w = set.optJSONObject("pick") == null ? null : set.optJSONObject("pick").optJSONObject("walk");
        if (w != null && w.has("phase")) return w.optDouble("phase");
        return (set.optString("role").endsWith("R") ? 0.5 : 0) + (isLeg(set) ? 0 : 0.25);
    }

    /** The riders of a limb: what it holds, or the shoe on its foot. */
    public static List<JSONObject> riders(JSONObject root, JSONObject set) {
        List<JSONObject> out = new ArrayList<>();
        collect(root, set.optString("id"), out);
        return out;
    }

    private static void collect(JSONObject n, String of, List<JSONObject> out) {
        JSONObject r = n.optJSONObject("ride");
        if (r != null && of.equals(r.optString("of"))) out.add(n);
        JSONArray ks = n.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) if (ks.optJSONObject(i) != null) collect(ks.optJSONObject(i), of, out);
    }

    // ── editing ──────────────────────────────────────────────────────────────────────────────────

    /** Use this drawing when the limb is left alone. */
    public static void setResting(JSONObject set, String kidId) throws JSONException {
        set.getJSONObject("pick").put("rest", kidId);
    }

    /** Bend this one drawing the other way. */
    public static void flip(JSONObject kid) throws JSONException {
        JSONObject l = kid.optJSONObject("limb");
        if (l != null) l.put("flip", !l.optBoolean("flip", false));
    }

    /** Joint (two stiff halves) or hose (bows along its length, can stretch). A hose that cannot stretch much is given 60%. */
    public static void setHose(JSONObject set, boolean hose) throws JSONException {
        for (JSONObject k : drawings(set)) {
            JSONObject l = k.optJSONObject("limb");
            if (l == null) continue;
            if (hose) {
                l.put("style", "hose");
                if (!l.has("stretch") || l.optDouble("stretch") < 0.5) l.put("stretch", 0.6);
            } else l.remove("style");
        }
    }

    /** One number of every drawing's limb record (stretch, give, bow, wave, thick, soft). */
    public static void setAll(JSONObject set, String key, double v) throws JSONException {
        for (JSONObject k : drawings(set)) {
            JSONObject l = k.optJSONObject("limb");
            if (l != null) l.put(key, v);
        }
    }

    /** Bend to reach: off means the drawing only swings from the shoulder. */
    public static void setBend(JSONObject set, boolean bend) throws JSONException {
        for (JSONObject k : drawings(set)) {
            JSONObject l = k.optJSONObject("limb");
            if (l != null) l.put("bend", bend);
        }
    }

    /** Cross-fade, in ms (0 = cut). */
    public static void setFade(JSONObject set, int ms) throws JSONException {
        set.getJSONObject("pick").put("fade", ms);
    }

    /** Its drawings are frames of a loop (fps), or each is an angle (fps 0). */
    public static void setLoop(JSONObject set, int fps) throws JSONException {
        JSONObject pick = set.getJSONObject("pick");
        if (fps > 0) pick.put("loop", fps);
        else pick.remove("loop");
    }

    /** Choose where the hand rests: on = the pin starts at the resting hand (40 lower for a hose); off forgets it. */
    public static void setRestAt(JSONObject set, boolean on) throws JSONException {
        JSONObject pick = set.getJSONObject("pick");
        if (!on) {
            pick.remove("restAt");
            return;
        }
        JSONObject rk = resting(set), l = rk == null ? null : rk.optJSONObject("limb"), c = l == null ? null : l.optJSONObject("c");
        if (c == null) return;
        pick.put("restAt", new JSONObject().put("x", c.optDouble("x")).put("y", c.optDouble("y") + (isHose(set) ? 40 : 0)));
    }

    /** Arms can become feet: sets (or clears) the walk record of each arm given. */
    public static void setArmsWalk(List<JSONObject> arms, boolean on) throws JSONException {
        for (JSONObject a : arms) {
            JSONObject pick = a.getJSONObject("pick");
            if (on) {
                JSONObject w = pick.optJSONObject("walk");
                if (w == null) pick.put("walk", w = new JSONObject().put("lift", true));
                w.remove("on");
            } else pick.remove("walk");
        }
    }

    /** This leg walks (a leg that is not a body role; the body's own legs always do). */
    public static void setLegWalks(JSONObject set, boolean on) throws JSONException {
        walkRecord(set).put("on", on);
    }

    public static void setPhase(JSONObject set, double phase) throws JSONException {
        walkRecord(set).put("phase", phase);
    }

    public static void setWalkValue(JSONObject set, String key, Object v) throws JSONException {
        walkRecord(set).put(key, v);
    }

    private static JSONObject walkRecord(JSONObject set) throws JSONException {
        JSONObject pick = set.getJSONObject("pick");
        JSONObject w = pick.optJSONObject("walk");
        if (w == null) pick.put("walk", w = isLeg(set) ? new JSONObject() : new JSONObject().put("lift", true));
        return w;
    }

    /** A foot bar: where the sole is, so the foot stays level and rolls heel to toe. Off clears it. */
    public static void setFootBar(JSONObject set, boolean on) throws JSONException {
        for (JSONObject k : drawings(set)) {
            JSONObject l = k.optJSONObject("limb");
            if (l == null) continue;
            if (!on) {
                l.remove("foot");
                continue;
            }
            JSONObject c = l.optJSONObject("c"), b = l.optJSONObject("b");
            if (c == null || b == null || l.has("foot")) continue;
            double dx = c.optDouble("x") - b.optDouble("x"), dy = c.optDouble("y") - b.optDouble("y"), d = Math.max(1, Math.sqrt(dx * dx + dy * dy));
            double side = l.has("out") && l.optJSONArray("out") != null && l.optJSONArray("out").optDouble(0) < 0 ? -1 : 1;
            l.put("foot", new JSONObject()
                    .put("heel", new JSONObject().put("x", c.optDouble("x") - side * d * 0.2).put("y", c.optDouble("y") + d * 0.05))
                    .put("toe", new JSONObject().put("x", c.optDouble("x") + side * d * 0.45).put("y", c.optDouble("y") + d * 0.05)));
        }
    }

    /**
     * "One shoulder for all" (the pilot's default): the shoulder pin of one drawing moved to x, y moves the shoulder pin of every
     * drawing of the limb by the same amount. Returns how many drawings moved.
     */
    public static int moveShoulderAll(JSONObject set, String kidId, double x, double y) throws JSONException {
        JSONObject from = null;
        for (JSONObject k : drawings(set)) if (k.optString("id").equals(kidId)) from = k;
        JSONObject a = from == null || from.optJSONObject("limb") == null ? null : from.getJSONObject("limb").optJSONObject("a");
        if (a == null) return 0;
        double dx = x - a.optDouble("x"), dy = y - a.optDouble("y");
        int n = 0;
        for (JSONObject k : drawings(set)) {
            JSONObject l = k.optJSONObject("limb");
            if (l != null && l.optJSONObject("a") != null) {
                move(l.getJSONObject("a"), dx, dy);
                n++;
            }
        }
        return n;
    }

    // ── sliding a whole limb ─────────────────────────────────────────────────────────────────────

    /** Slides a limb, pins and all: every drawing, its limb pins, foot bar, pivot, and the "rests here" pin. */
    public static void shift(JSONObject set, double dx, double dy) throws JSONException {
        shiftNode(set, dx, dy);
    }

    private static void shiftNode(JSONObject n, double dx, double dy) throws JSONException {
        if ("art".equals(n.optString("type", "art"))) {
            if (n.has("x")) n.put("x", n.optDouble("x") + dx);
            if (n.has("y")) n.put("y", n.optDouble("y") + dy);
        }
        JSONObject l = n.optJSONObject("limb");
        if (l != null) {
            for (String k : new String[]{"a", "b", "c"}) move(l.optJSONObject(k), dx, dy);
            JSONObject f = l.optJSONObject("foot");
            if (f != null) {
                move(f.optJSONObject("heel"), dx, dy);
                move(f.optJSONObject("toe"), dx, dy);
            }
        }
        move(n.optJSONObject("pivot"), dx, dy);
        JSONObject pick = n.optJSONObject("pick");
        if (pick != null) move(pick.optJSONObject("restAt"), dx, dy);
        JSONArray ks = n.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) if (ks.optJSONObject(i) != null) shiftNode(ks.optJSONObject(i), dx, dy);
    }

    private static void move(JSONObject p, double dx, double dy) throws JSONException {
        if (p == null || !p.has("x") || !p.has("y")) return;
        p.put("x", p.optDouble("x") + dx);
        p.put("y", p.optDouble("y") + dy);
    }

    // ── copy, remove, riders ─────────────────────────────────────────────────────────────────────

    private static Set<String> ids(JSONObject n, Set<String> into) {
        into.add(n.optString("id"));
        JSONArray ks = n.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) if (ks.optJSONObject(i) != null) ids(ks.optJSONObject(i), into);
        return into;
    }

    private static String freshId(String prefix, Set<String> used, Random rnd) {
        String id;
        do id = prefix + Long.toString((long) (rnd.nextDouble() * 60466176L), 36);
        while (!used.add(id));
        return id;
    }

    private static JSONObject parent(JSONObject n, String id) {
        JSONArray ks = n.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) {
            JSONObject k = ks.optJSONObject(i);
            if (k == null) continue;
            if (id.equals(k.optString("id"))) return n;
            JSONObject p = parent(k, id);
            if (p != null) return p;
        }
        return null;
    }

    public static JSONObject find(JSONObject n, String id) {
        if (id.equals(n.optString("id"))) return n;
        JSONArray ks = n.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) {
            JSONObject f = ks.optJSONObject(i) == null ? null : find(ks.optJSONObject(i), id);
            if (f != null) return f;
        }
        return null;
    }

    /**
     * A full copy of a limb (every drawing, pin and setting, with new ids), placed just after it, slid 30 px along the body,
     * on its own hand key (H2, H3... or F2, F3...), walking with the next step timing (a quarter on). Returns the copy's id.
     */
    public static String copy(JSONObject doc, String setId, Random rnd) throws JSONException {
        JSONObject root = doc.getJSONObject("root"), set = find(root, setId);
        if (set == null || !isLimb(set)) throw new JSONException("not a limb");
        boolean leg = isLeg(set);
        Set<String> used = ids(root, new HashSet<>());
        String txt = set.toString();
        for (String old : ids(set, new HashSet<>())) txt = txt.replace("\"" + old + "\"", "\"" + freshId("n", used, rnd) + "\"");
        JSONObject c2 = new JSONObject(txt);
        Set<String> hands = new HashSet<>();
        collectHands(root, hands);
        int k = 2;
        while (hands.contains((leg ? "F" : "H") + k)) k++;
        JSONObject pick = c2.getJSONObject("pick"), src = set.getJSONObject("pick").optJSONObject("walk");
        double ph = src != null && src.has("phase") ? src.optDouble("phase") : (set.optString("role").endsWith("R") ? 0.5 : 0) + (leg ? 0 : 0.25);
        pick.put("hand", (leg ? "F" : "H") + k);
        c2.remove("role");
        c2.put("name", set.optString("name").replaceAll(" copy( \\d+)?$", "") + " copy" + (k > 2 ? " " + (k - 1) : ""));
        if (leg || src != null) {
            JSONObject w = new JSONObject().put("phase", Math.round(((ph + 0.25) % 1) * 100) / 100.0);
            if ((src != null && src.optBoolean("lift", false)) || !leg) w.put("lift", true);
            pick.put("walk", w);
        } else pick.remove("walk");
        JSONObject par = parent(root, setId);
        JSONArray ks = par.getJSONArray("kids");
        int at = 0;
        for (int i = 0; i < ks.length(); i++) if (setId.equals(ks.getJSONObject(i).optString("id"))) at = i;
        shift(c2, 30, 0);
        insert(ks, at + 1, c2);
        return c2.optString("id");
    }

    private static void collectHands(JSONObject n, Set<String> out) {
        JSONObject p = n.optJSONObject("pick");
        if (p != null && !p.optString("hand", "").isEmpty()) out.add(p.optString("hand"));
        JSONArray ks = n.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) if (ks.optJSONObject(i) != null) collectHands(ks.optJSONObject(i), out);
    }

    private static void insert(JSONArray a, int at, JSONObject o) throws JSONException {
        List<Object> all = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) all.add(a.get(i));
        all.add(Math.min(at, all.size()), o);
        while (a.length() > 0) a.remove(a.length() - 1);
        for (Object x : all) a.put(x);
    }

    /** The two arms and two legs of the body cannot be taken away; copies can. */
    public static boolean removable(JSONObject set) {
        String r = set.optString("role");
        return !(r.equals("armL") || r.equals("armR") || r.equals("legL") || r.equals("legR"));
    }

    /** Takes a limb away (its riders go with it so none is left carried by nothing). Returns false when it may not go. */
    public static boolean remove(JSONObject doc, String setId) throws JSONException {
        JSONObject root = doc.getJSONObject("root"), set = find(root, setId);
        if (set == null || !isLimb(set) || !removable(set)) return false;
        for (JSONObject r : riders(root, set)) detach(root, r.optString("id"));
        detach(root, setId);
        return true;
    }

    private static void detach(JSONObject root, String id) {
        JSONObject par = parent(root, id);
        JSONArray ks = par == null ? null : par.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) if (id.equals(ks.optJSONObject(i).optString("id"))) {
            ks.remove(i);
            return;
        }
    }

    /**
     * A drawing carried by the end of a limb ("In its hand" / "On its foot"): placed with its middle on the resting hand, turning
     * with the limb ({@code ride: {of, turn: 1}}, role prop), put straight above the limb it belongs to. Returns its id.
     */
    public static String addRider(JSONObject doc, String setId, String name, int w, int h, String dataUrl, Random rnd) throws JSONException {
        JSONObject root = doc.getJSONObject("root"), set = find(root, setId);
        if (set == null || !isLimb(set)) throw new JSONException("not a limb");
        JSONObject rk = resting(set), l = rk == null ? null : rk.optJSONObject("limb"), c = l == null ? null : l.optJSONObject("c");
        double cx = c == null ? doc.optDouble("w", 0) / 2 : c.optDouble("x"), cy = c == null ? doc.optDouble("h", 0) / 2 : c.optDouble("y");
        Set<String> used = ids(root, new HashSet<>());
        String img = freshId("i", used, rnd), id = freshId("n", used, rnd);
        JSONObject pics = doc.optJSONObject("pictures");
        if (pics == null) doc.put("pictures", pics = new JSONObject());
        pics.put(img, dataUrl);
        JSONObject node = new JSONObject().put("id", id).put("name", name).put("type", "art").put("img", img)
                .put("x", Math.round(cx - w / 2.0)).put("y", Math.round(cy - h / 2.0))
                .put("ride", new JSONObject().put("of", setId).put("turn", 1)).put("role", "prop");
        JSONObject top = set, par;                                   // straight above the limb it belongs to
        while ((par = parent(root, top.optString("id"))) != null && par != root) top = par;
        JSONArray ks = root.getJSONArray("kids");
        int at = 0;
        for (int i = 0; i < ks.length(); i++) if (top.optString("id").equals(ks.getJSONObject(i).optString("id"))) at = i;
        insert(ks, at, node);
        return id;
    }

    // ── named pins (row 26) ──────────────────────────────────────────────────────────────────────

    /** The pilot's word for a pin of a drawing: its path ("limb.a", "pivot", "swing.tip", "limb.foot.heel", "pick.restAt"). */
    public static String pinName(JSONObject set, String path) {
        String[] pn = set == null || !isLimb(set) ? new String[]{"Shoulder", "Elbow", "Hand"} : pinNames(set);
        switch (path) {
            case "limb.a": return pn[0];
            case "limb.b": return pn[1];
            case "limb.c": return pn[2];
            case "limb.foot.heel": return "Heel";
            case "limb.foot.toe": return "Toe";
            case "pick.restAt": return "Rests here";
            case "pivot": return pivotName(set);
            case "swing.tip": return "Tip";
            default: return null;
        }
    }

    /** What the turning point of a part is called: the head turns about the Neck, the torso about the Hips, the tail about its base. */
    public static String pivotName(JSONObject part) {
        String role = part == null ? "" : part.optString("role", "");
        switch (role) {
            case "head": return "Neck";
            case "torso": return "Hips";
            case "tail": return "Tail base";
            default: return "Turns about";
        }
    }
}
