package cc.joycreator.avatar.ui;

import com.fadcam.ui.faditor.Studio;

import cc.joycreator.avatar.file.CharacterDoc;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The whole character's pins on Set up (audit item 21; the pilot's bodyCard {@code pinProvider}, al-cards.js): with nothing in hand
 * the card is the body's, and the picture shows Chest (where the chest swells, with its ring), Size (a handle on the ring),
 * Hips (what it leans from: the torso's pivot) and Ground (the walk's ground line, on the middle line). The body is the pilot's
 * {@code zoneNode('body')}: the first torso, else the first part called body; never a group that only holds the legs and tail.
 * Pure Java, so the JVM check reads it.
 */
public final class BodyPins {
    private BodyPins() {
    }

    /** One pin: what it is ({@code key}), where it writes ({@code nodeId} + {@code path}; "" = the character's settings), where it sits. */
    public static final class Pin {
        public final String key, label, nodeId, path;
        public final double x, y, ring;
        public final int color;

        Pin(String key, String label, String nodeId, String path, double x, double y, double ring, int color) {
            this.key = key;
            this.label = label;
            this.nodeId = nodeId;
            this.path = path;
            this.x = x;
            this.y = y;
            this.ring = ring;
            this.color = color;
        }
    }

    /** The pilot's colours: Ground and Size violet, Chest the default cyan, Hips amber. */
    public static final int VIOLET = 0xFFA78BFA, CYAN = Studio.ARMED, AMBER = 0xFFFBBF24;

    /** The paths a body pin writes (read back by {@link #move}). */
    public static final String CHEST = "breathe.c", SIZE = "breathe.r", HIPS = "pivot", GROUND = "settings.walk.groundY";

    /** The body zone's part: the first torso, else the first part called body (the pilot's zoneNode('body')). */
    public static CharacterDoc.Node torso(CharacterDoc doc) {
        if (doc == null) return null;
        CharacterDoc.Node t = first(doc.root, "torso");
        return t != null ? t : first(doc.root, "body");
    }

    private static CharacterDoc.Node first(CharacterDoc.Node n, String role) {
        if (role.equals(n.role)) return n;
        for (CharacterDoc.Node k : n.kids) {
            CharacterDoc.Node r = first(k, role);
            if (r != null) return r;
        }
        return null;
    }

    /** The drawing that breathes: the torso itself, or for a torso with drawings the one shown ({@code shownKid}), its rest one, its first. */
    static CharacterDoc.Node breather(CharacterDoc.Node t, String shownKid) {
        if (t == null || !"set".equals(t.type) || t.kids.isEmpty()) return t;
        String rest = t.json.optJSONObject("pick") == null ? null : t.json.optJSONObject("pick").optString("rest", null);
        CharacterDoc.Node pick = null;
        for (CharacterDoc.Node k : t.kids) if (k.id.equals(shownKid)) pick = k;
        if (pick == null) for (CharacterDoc.Node k : t.kids) if (k.id.equals(rest)) pick = k;
        return pick != null ? pick : t.kids.get(0);
    }

    /** Can it walk (the pilot's walkDefaults is not null): two legs with drawings, the first of each with limb pins. */
    static boolean hasLegs(CharacterDoc doc) {
        return legReady(first(doc.root, "legL")) && legReady(first(doc.root, "legR"));
    }

    private static boolean legReady(CharacterDoc.Node leg) {
        if (leg == null || !"set".equals(leg.type) || leg.kids.isEmpty()) return false;
        return leg.kids.get(0).json.optJSONObject("limb") != null;
    }

    /** The whole character's pins, in the pilot's order (Ground, Chest, Size, Hips); empty when it has no body. */
    public static List<Pin> of(CharacterDoc doc, String shownKid) {
        List<Pin> out = new ArrayList<>();
        if (doc == null) return out;
        JSONObject st = doc.json.optJSONObject("settings");
        JSONObject wk = st == null ? null : st.optJSONObject("walk");
        if (wk != null && hasLegs(doc) && wk.optBoolean("on", true) && !"plane".equals(wk.optString("ground")) && wk.has("groundY")) {
            double ax = st.has("axisX") && !st.isNull("axisX") ? st.optDouble("axisX") : doc.w / 2.0;
            out.add(new Pin("ground", "Ground", "", GROUND, ax, wk.optDouble("groundY"), 0, VIOLET));
        }
        CharacterDoc.Node t = torso(doc);
        CharacterDoc.Node tb = breather(t, shownKid);
        JSONObject b = tb == null ? null : tb.json.optJSONObject("breathe");
        if (b != null && b.has("cx") && b.has("cy")) {
            double r = b.optDouble("r", 0);
            out.add(new Pin("chest", "Chest", tb.id, CHEST, b.optDouble("cx"), b.optDouble("cy"), r, CYAN));
            out.add(new Pin("size", "Size", tb.id, SIZE, b.optDouble("cx") + r, b.optDouble("cy"), 0, VIOLET));
        }
        JSONObject pv = t == null ? null : t.json.optJSONObject("pivot");
        if (pv != null && pv.has("x") && pv.has("y")) out.add(new Pin("hips", "Hips", t.id, HIPS, pv.optDouble("x"), pv.optDouble("y"), 0, AMBER));
        return out;
    }

    /**
     * A body pin let go at x, y, written into {@code d} as the pilot's: Chest moves the ring's middle, Size sets its radius (8 at
     * least), Ground the walk's ground line (whole pixels). False when the path is not a body pin's own (the caller writes x, y).
     */
    public static boolean move(CharacterDoc d, String nodeId, String path, double x, double y) throws JSONException {
        if (GROUND.equals(path)) {
            JSONObject st = d.json.optJSONObject("settings");
            JSONObject wk = st == null ? null : st.optJSONObject("walk");
            if (wk == null) return true;
            wk.put("groundY", Math.round(y));
            return true;
        }
        if (!CHEST.equals(path) && !SIZE.equals(path)) return false;
        CharacterDoc.Node n = d.find(nodeId);
        JSONObject b = n == null ? null : n.json.optJSONObject("breathe");
        if (b == null) return true;
        if (CHEST.equals(path)) {
            b.put("cx", x);
            b.put("cy", y);
        } else {
            b.put("r", Math.max(8, Math.hypot(x - b.optDouble("cx"), y - b.optDouble("cy"))));
        }
        return true;
    }
}
