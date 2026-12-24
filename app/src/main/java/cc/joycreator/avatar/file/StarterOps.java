package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The walk-through's three picks as edits of the live character file (AVA-i path B). Each is meant to run inside ONE named undo
 * step ({@code RoomEdit.apply}): a step keeps everything but the pictures, so a pick brings its pictures in as a NEW pictures object
 * (the stage reloads its textures for a new object) holding the old ones too, and an Undo puts the old tree back on pictures that
 * are all still there.
 *
 * <ul>
 *   <li>{@link #useBody}: the whole character becomes the starter body (a body is a whole rigged character, so it moves at once);
 *   it keeps its uid and takes the walk's name.</li>
 *   <li>{@link #useFace}: the head set is swapped for the starter's, moved so its pivot (the neck) lands where the old one was, on the
 *   old head's place in the tree (its id and what it hangs from stay, so stances and attachments still find it).</li>
 *   <li>{@link #recolour}: every drawing (but those that keep their own colours) shows a hue-turned copy of its picture, always
 *   made from the drawing as drawn, so colours never stack; 0 is as drawn. Hair, beards and brows (a drawing marked {@link #HAIR}) stay out of it.</li>
 *   <li>{@link #recolourHair}: those take their own colour, from the drawing as drawn, bows and ties left alone.</li>
 * </ul>
 * Pure Java; the picture pixels are turned by {@link #hueShift} (the phone decodes and encodes them).
 */
public final class StarterOps {
    /** The walk's record in the file: {"body": id, "face": id, "hair": id, "colour": id, "spare": [picture ids only an Undo needs]}. */
    public static final String STARTER = "starter";
    private static final String PICTURES = "pictures";
    private static final String HUE_MARK = "_h", DYE_MARK = "_d", FINE = "fine";
    static final String SPARE = "spare";
    /** On a drawing of hair, a beard or a brow: the colour it was painted in ("#2c1b28"). Its line is that colour toward {@link #INK}. */
    public static final String HAIR = "hair";
    /** The plum every starter's line leans to (art/starters/st-kit.js ST.INK). */
    private static final int INK = 0x22112E;

    private StarterOps() {}

    // ── body ──

    /** The character becomes {@code src} (another character file, not changed), named {@code name}, keeping its own uid. */
    public static void useBody(JSONObject doc, JSONObject src, String name, String entryId) throws JSONException {
        if (src == null || src.optJSONObject("root") == null) throw new JSONException("no starter body");
        Object uid = doc.opt("uid");
        JSONObject pictures = picturesCopy(doc);
        JSONObject from = src.optJSONObject(PICTURES);
        if (from != null) for (Iterator<String> it = from.keys(); it.hasNext(); ) {
            String k = it.next();
            pictures.put(k, from.get(k));
        }
        List<String> old = new ArrayList<>();
        for (Iterator<String> it = doc.keys(); it.hasNext(); ) old.add(it.next());
        for (String k : old) doc.remove(k);
        for (Iterator<String> it = src.keys(); it.hasNext(); ) {
            String k = it.next();
            if (PICTURES.equals(k) || "uid".equals(k)) continue;
            Object v = src.get(k);
            doc.put(k, copy(v));
        }
        if (uid != null) doc.put("uid", uid);
        if (name != null) doc.put("name", name);
        doc.put(PICTURES, pictures);
        doc.put(STARTER, new JSONObject().put("body", entryId));
        spare(doc);
    }

    // ── face ──

    /** The head set of {@code src} replaces this character's head, its pivot on the old pivot. */
    public static void useFace(JSONObject doc, JSONObject src, String entryId) throws JSONException {
        JSONObject root = doc.optJSONObject("root"), srcRoot = src == null ? null : src.optJSONObject("root");
        JSONObject head = find(root, "head"), srcHead = find(srcRoot, "head");
        if (head == null || srcHead == null) throw new JSONException("no head to swap");
        JSONObject parent = parentOf(root, head);
        if (parent == null) throw new JSONException("the head has no place");
        JSONObject made = (JSONObject) copy(srcHead);
        double[] to = pivot(head), at = pivot(srcHead);
        double dx = to == null || at == null ? 0 : to[0] - at[0], dy = to == null || at == null ? 0 : to[1] - at[1];
        shift(made, dx, dy);
        made.put("id", head.optString("id"));
        if (head.has("attach")) made.put("attach", head.get("attach"));
        else made.remove("attach");
        JSONArray kids = parent.getJSONArray("kids");
        for (int i = 0; i < kids.length(); i++) if (kids.opt(i) == head) {
            kids.put(i, made);
            break;
        }
        JSONObject pictures = picturesCopy(doc), srcPics = src.optJSONObject(PICTURES);
        Set<String> imgs = new LinkedHashSet<>(), trigs = new LinkedHashSet<>();
        collect(made, "img", imgs);
        collect(made, "trig", trigs);
        for (String img : imgs) if (!pictures.has(img) && srcPics != null && srcPics.has(img)) pictures.put(img, srcPics.get(img));
        doc.put(PICTURES, pictures);
        for (String img : imgs) fineAs(doc, src.optJSONObject(FINE), img, img);
        addTriggers(doc, src, trigs);
        starter(doc).put("face", entryId).remove("hair");                      // (a new head comes with its own hair)
        spare(doc);
    }

    /** The head's own pivot (its neck point), or null. */
    static double[] pivot(JSONObject n) {
        JSONObject p = n.optJSONObject("pivot");
        if (p == null || !p.has("x") || !p.has("y")) return null;
        return new double[]{p.optDouble("x", 0), p.optDouble("y", 0)};
    }

    /** Moves every point in the subtree (anything with an x and a y: drawings, pivots, pins, tips) and the turn axis. */
    static void shift(Object o, double dx, double dy) throws JSONException {
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            if (num(j.opt("x")) && num(j.opt("y"))) {
                j.put("x", j.getDouble("x") + dx);
                j.put("y", j.getDouble("y") + dy);
            }
            if (num(j.opt("axisX"))) j.put("axisX", j.getDouble("axisX") + dx);
            for (Iterator<String> it = j.keys(); it.hasNext(); ) {
                Object v = j.opt(it.next());
                if (v instanceof JSONObject || v instanceof JSONArray) shift(v, dx, dy);
            }
        } else if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) {
                Object v = a.opt(i);
                if (v instanceof JSONObject || v instanceof JSONArray) shift(v, dx, dy);
            }
        }
    }

    private static boolean num(Object v) {
        return v instanceof Number;
    }

    /** The buttons the new head's drawings answer to, brought from the starter when this character has none of that id. */
    private static void addTriggers(JSONObject doc, JSONObject src, Set<String> ids) throws JSONException {
        if (ids.isEmpty()) return;
        JSONArray have = doc.optJSONArray("triggers"), theirs = src.optJSONArray("triggers");
        if (theirs == null) return;
        Set<String> known = new LinkedHashSet<>();
        for (int i = 0; have != null && i < have.length(); i++) {
            JSONObject t = have.optJSONObject(i);
            if (t != null) known.add(t.optString("id"));
        }
        JSONArray out = have == null ? new JSONArray() : new JSONArray(have.toString());
        boolean added = false;
        for (int i = 0; i < theirs.length(); i++) {
            JSONObject t = theirs.optJSONObject(i);
            if (t != null && ids.contains(t.optString("id")) && !known.contains(t.optString("id"))) {
                out.put(copy(t));
                added = true;
            }
        }
        if (added) doc.put("triggers", out);
    }

    // ── colours ──

    private static final java.util.regex.Pattern MADE = java.util.regex.Pattern.compile("(.+)(?:" + HUE_MARK + "[0-9]+|" + DYE_MARK + "[0-9a-f]{6})");

    /** The id of the drawing as drawn: a turned copy is named "base_h<degrees>", a dyed one "base_d<rrggbb>". */
    public static String baseOf(String img, JSONObject pictures) {
        if (img == null) return null;
        java.util.regex.Matcher m = MADE.matcher(img);
        if (!m.matches()) return img;
        String base = m.group(1);
        return pictures != null && pictures.has(base) ? base : img;
    }

    /** The id of {@code base} turned {@code hue} degrees (the base itself at 0). */
    public static String idFor(String base, int hue) {
        int h = ((hue % 360) + 360) % 360;
        return h == 0 ? base : base + HUE_MARK + h;
    }

    /**
     * AVA-i3: takes out the turned and dyed copies of drawings (made by the walk-through's colours) that nothing in the file uses any
     * more (another colour or an undo left them behind), and the pictures of the body or head a pick replaced ({@link #SPARE}). Only
     * those: every other picture stays, and one the file still names anywhere (a drawing, a pose, a frame) stays. For the copy that is written at save; the room keeps them while it is
     * open, so Undo can still go back to them. Returns how many went.
     */
    public static int dropUnusedTurns(JSONObject doc) throws JSONException {
        JSONObject pictures = doc.optJSONObject(PICTURES);
        if (pictures == null) return 0;
        List<String> turned = new ArrayList<>();
        java.util.Iterator<String> keys = pictures.keys();
        while (keys.hasNext()) {
            String id = keys.next();
            if (!baseOf(id, pictures).equals(id)) turned.add(id);
        }
        JSONObject walk = doc.optJSONObject(STARTER);
        JSONArray spare = walk == null ? null : walk.optJSONArray(SPARE);
        if (walk != null) walk.remove(SPARE);
        JSONArray swapped = doc.optJSONArray(SPARE);                    // (drawings changed for another: PartOps.changePicture)
        doc.remove(SPARE);
        for (JSONArray list : new JSONArray[]{spare, swapped}) for (int i = 0; list != null && i < list.length(); i++) {
            String id = list.optString(i);
            if (pictures.has(id) && !turned.contains(id)) turned.add(id);
        }
        if (turned.isEmpty()) return 0;
        JSONObject rest = new JSONObject(doc.toString());
        rest.remove(PICTURES);
        JSONObject fine = rest.optJSONObject("fine");
        if (fine != null) for (String id : turned) fine.remove(id);
        String used = rest.toString();
        int gone = 0;
        JSONObject docFine = doc.optJSONObject("fine");
        for (String id : turned) {
            if (used.contains(JSONObject.quote(id))) continue;
            pictures.remove(id);
            if (docFine != null) docFine.remove(id);
            gone++;
        }
        return gone;
    }

    /** What a colour needs that the file does not have yet: the new picture's id to the base picture's text (the phone turns these). */
    public static Map<String, String> needed(JSONObject doc, int hue) {
        Map<String, String> need = new LinkedHashMap<>();
        JSONObject pictures = doc.optJSONObject(PICTURES);
        if (pictures == null) return need;
        List<String> imgs = new ArrayList<>();
        arts(doc.optJSONObject("root"), false, false, imgs, null);
        for (String img : imgs) {
            String base = baseOf(img, pictures), id = idFor(base, hue);
            if (!pictures.has(id) && pictures.has(base) && !need.containsKey(id)) need.put(id, pictures.optString(base));
        }
        return need;
    }

    /**
     * Every drawing that takes colours shows its picture turned {@code hue} degrees, from {@code made} (new id to picture text, from
     * {@link #needed}) or the file. A drawing whose turned picture is missing stays as it is. Returns how many changed.
     */
    public static int recolour(JSONObject doc, int hue, Map<String, String> made, String entryId) throws JSONException {
        JSONObject pictures = picturesCopy(doc);
        if (made != null) for (Map.Entry<String, String> e : made.entrySet()) if (e.getValue() != null) pictures.put(e.getKey(), e.getValue());
        List<JSONObject> nodes = new ArrayList<>();
        arts(doc.optJSONObject("root"), false, false, null, nodes);
        int changed = 0;
        for (JSONObject n : nodes) {
            String img = n.optString("img"), base = baseOf(img, pictures), id = idFor(base, hue);
            if (!id.equals(img) && pictures.has(id)) {
                n.put("img", id);
                fineAs(doc, doc.optJSONObject(FINE), base, id);
                changed++;
            }
        }
        doc.put(PICTURES, pictures);
        starter(doc).put("colour", entryId);
        return changed;
    }

    // ── hair ──

    /** One picture to dye: the drawing as drawn, and the colour it was painted in. */
    public static final class Dye {
        public final String picture;
        public final int from;

        Dye(String picture, int from) {
            this.picture = picture;
            this.from = from;
        }
    }

    /** Does it have hair, a beard or brows to colour? */
    public static boolean hasHair(JSONObject doc) {
        List<JSONObject> nodes = new ArrayList<>();
        arts(doc == null ? null : doc.optJSONObject("root"), false, true, null, nodes);
        return !nodes.isEmpty();
    }

    /** The colour its hair was painted in (0xRRGGBB), or -1. */
    public static int hairColour(JSONObject doc) {
        List<JSONObject> nodes = new ArrayList<>();
        arts(doc == null ? null : doc.optJSONObject("root"), false, true, null, nodes);
        return nodes.isEmpty() ? -1 : rgb(nodes.get(0).optString(HAIR));
    }

    /** What a hair colour (0xRRGGBB) needs that the file does not have yet: the new picture's id to what to dye. */
    public static Map<String, Dye> neededHair(JSONObject doc, int colour) {
        Map<String, Dye> need = new LinkedHashMap<>();
        JSONObject pictures = doc.optJSONObject(PICTURES);
        if (pictures == null || colour < 0) return need;
        List<JSONObject> nodes = new ArrayList<>();
        arts(doc.optJSONObject("root"), false, true, null, nodes);
        for (JSONObject n : nodes) {
            String base = baseOf(n.optString("img"), pictures), id = dyeId(base, colour);
            int from = rgb(n.optString(HAIR));
            if (from >= 0 && !pictures.has(id) && pictures.has(base)) need.put(id, new Dye(pictures.optString(base), from));
        }
        return need;
    }

    /** Hair, beards and brows take {@code colour} (0xRRGGBB; below 0 is as drawn), from {@code made} or the file. How many changed. */
    public static int recolourHair(JSONObject doc, int colour, Map<String, String> made, String entryId) throws JSONException {
        JSONObject pictures = picturesCopy(doc);
        if (made != null) for (Map.Entry<String, String> e : made.entrySet()) if (e.getValue() != null) pictures.put(e.getKey(), e.getValue());
        List<JSONObject> nodes = new ArrayList<>();
        arts(doc.optJSONObject("root"), false, true, null, nodes);
        int changed = 0;
        for (JSONObject n : nodes) {
            String img = n.optString("img"), base = baseOf(img, pictures), id = colour < 0 ? base : dyeId(base, colour);
            if (!id.equals(img) && pictures.has(id)) {
                n.put("img", id);
                fineAs(doc, doc.optJSONObject(FINE), base, id);
                changed++;
            }
        }
        doc.put(PICTURES, pictures);
        starter(doc).put("hair", entryId);
        return changed;
    }

    private static String dyeId(String base, int colour) {
        return base + DYE_MARK + String.format(java.util.Locale.ROOT, "%06x", colour & 0xFFFFFF);
    }

    /** "#rrggbb" as 0xRRGGBB, or -1. */
    static int rgb(String s) {
        try {
            return s != null && s.length() == 7 && s.charAt(0) == '#' ? Integer.parseInt(s.substring(1), 16) : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Dyes ARGB pixels in place. Hair is painted in one colour, its line and shades that colour toward the ink, its shine that colour
     * toward white; each pixel keeps its place on that scale and the scale moves to the new colour. A pixel far off the scale is
     * something else (a bow, a hair tie) and stays.
     */
    public static void dye(int[] px, int from, int to) {
        double[] f = parts(from), t = parts(to), ink = parts(INK), white = {255, 255, 255}, at = new double[2];
        for (int i = 0; i < px.length; i++) {
            int a = px[i] >>> 24;
            if (a == 0) continue;
            double[] p = parts(px[i]);
            place(p, f, ink, at);
            double k = at[0], off = at[1];
            place(p, f, white, at);
            boolean light = at[1] < off;
            if (light) {
                k = at[0];
                off = at[1];
            }
            if (off > 30 + 400.0 / a) continue;                                     // (a faint edge pixel's colour is only roughly kept)
            double[] end = light ? white : ink;
            px[i] = (a << 24) | (byteAt(t[0], end[0], k) << 16) | (byteAt(t[1], end[1], k) << 8) | byteAt(t[2], end[2], k);
        }
    }

    /** The nearest place to {@code p} on the way from {@code f} to {@code end}: how far along (0..1), and how far off. */
    private static void place(double[] p, double[] f, double[] end, double[] out) {
        double dot = 0, len = 0, off = 0;
        for (int c = 0; c < 3; c++) {
            dot += (p[c] - f[c]) * (end[c] - f[c]);
            len += (end[c] - f[c]) * (end[c] - f[c]);
        }
        double k = len == 0 ? 0 : Math.max(0, Math.min(1, dot / len));
        for (int c = 0; c < 3; c++) {
            double d = p[c] - f[c] - (end[c] - f[c]) * k;
            off += d * d;
        }
        out[0] = k;
        out[1] = Math.sqrt(off);
    }

    private static double[] parts(int c) {
        return new double[]{(c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF};
    }

    private static int byteAt(double from, double to, double k) {
        return byteOf((from + (to - from) * k) / 255);
    }

    /**
     * The drawings a colour is for: the hair ones ({@code hair}), or all the others. Never one that "Keeps its own colours", nor one
     * inside a part that does. Their picture ids, or the nodes.
     */
    private static void arts(JSONObject n, boolean keeps, boolean hair, List<String> imgs, List<JSONObject> nodes) {
        if (n == null) return;
        boolean k = keeps || n.optBoolean("noTone", false);
        if (!k && hair == n.has(HAIR) && "art".equals(n.optString("type")) && !n.optString("img").isEmpty()) {
            if (imgs != null) imgs.add(n.optString("img"));
            if (nodes != null) nodes.add(n);
        }
        JSONArray kids = n.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) arts(kids.optJSONObject(i), k, hair, imgs, nodes);
    }

    /**
     * Turns the hue of ARGB pixels in place by {@code deg} degrees; alpha, lightness and greys stay (the line work and the whites).
     */
    public static void hueShift(int[] px, double deg) {
        double turn = ((deg % 360) + 360) % 360;
        if (turn == 0) return;
        for (int i = 0; i < px.length; i++) {
            int c = px[i], a = c >>> 24;
            if (a == 0) continue;
            int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
            if (max - min < 3) continue;                                            // a grey has no hue to turn
            double v = max / 255.0, s = (max - min) / (double) max, h;
            if (max == r) h = 60 * (((g - b) / (double) (max - min)) % 6);
            else if (max == g) h = 60 * ((b - r) / (double) (max - min) + 2);
            else h = 60 * ((r - g) / (double) (max - min) + 4);
            h = ((h + turn) % 360 + 360) % 360;
            double cc = v * s, x = cc * (1 - Math.abs((h / 60) % 2 - 1)), m = v - cc, rr, gg, bb;
            if (h < 60) { rr = cc; gg = x; bb = 0; }
            else if (h < 120) { rr = x; gg = cc; bb = 0; }
            else if (h < 180) { rr = 0; gg = cc; bb = x; }
            else if (h < 240) { rr = 0; gg = x; bb = cc; }
            else if (h < 300) { rr = x; gg = 0; bb = cc; }
            else { rr = cc; gg = 0; bb = x; }
            px[i] = (a << 24) | (byteOf(rr + m) << 16) | (byteOf(gg + m) << 8) | byteOf(bb + m);
        }
    }

    private static int byteOf(double v) {
        return Math.max(0, Math.min(255, (int) Math.round(v * 255)));
    }

    // ── what moves ──

    /**
     * Does the character move by itself on the stage: a head that turns, a body, and idling, breathing or blinking on? (The walk's
     * promise: after any step there is a character that moves.)
     */
    public static boolean moves(JSONObject doc) {
        JSONObject root = doc == null ? null : doc.optJSONObject("root");
        JSONObject head = find(root, "head");
        if (head == null || find(root, "body") == null) return false;
        JSONObject pick = head.optJSONObject("pick");
        if (pick == null || pick.optString("by").isEmpty()) return false;
        JSONObject s = doc.optJSONObject("settings");
        return s != null && (s.optBoolean("idle") || s.optBoolean("breathe") || s.optBoolean("blinkAuto"));
    }

    // ── helpers ──

    /** The first part with this role, depth first. */
    public static JSONObject find(JSONObject n, String role) {
        if (n == null) return null;
        if (role.equals(n.optString("role"))) return n;
        JSONArray kids = n.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) {
            JSONObject hit = find(kids.optJSONObject(i), role);
            if (hit != null) return hit;
        }
        return null;
    }

    private static JSONObject parentOf(JSONObject n, JSONObject child) {
        if (n == null) return null;
        JSONArray kids = n.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) {
            Object k = kids.opt(i);
            if (k == child) return n;
            if (k instanceof JSONObject) {
                JSONObject hit = parentOf((JSONObject) k, child);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static void collect(Object o, String key, Set<String> out) {
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            Object v = j.opt(key);
            if (v instanceof String && !((String) v).isEmpty()) out.add((String) v);
            for (Iterator<String> it = j.keys(); it.hasNext(); ) collect(j.opt(it.next()), key, out);
        } else if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) collect(a.opt(i), key, out);
        }
    }

    /** A finer picture's size in the character ("fine") goes with it: {@code to} takes up what {@code from} does. */
    private static void fineAs(JSONObject doc, JSONObject sizes, String from, String to) throws JSONException {
        Object size = sizes == null ? null : sizes.opt(from);
        if (size == null) return;
        JSONObject fine = doc.optJSONObject(FINE);
        if (fine == null) doc.put(FINE, fine = new JSONObject());
        if (!fine.has(to)) fine.put(to, copy(size));
    }

    /** Notes the pictures nothing names after a pick: the replaced body's or head's, kept only so an Undo can show them. */
    private static void spare(JSONObject doc) throws JSONException {
        JSONObject rest = new JSONObject();
        for (Iterator<String> it = doc.keys(); it.hasNext(); ) {
            String k = it.next();
            if (!PICTURES.equals(k) && !FINE.equals(k) && !STARTER.equals(k)) rest.put(k, doc.get(k));
        }
        String used = rest.toString();
        JSONArray ids = new JSONArray();
        for (Iterator<String> it = doc.getJSONObject(PICTURES).keys(); it.hasNext(); ) {
            String id = it.next();
            if (!used.contains(JSONObject.quote(id))) ids.put(id);
        }
        starter(doc).put(SPARE, ids);
    }

    private static JSONObject starter(JSONObject doc) throws JSONException {
        JSONObject s = doc.optJSONObject(STARTER);
        if (s == null) doc.put(STARTER, s = new JSONObject());
        return s;
    }

    /** A NEW pictures object holding the old ones (the stage keeps its textures while the object is the same one). */
    private static JSONObject picturesCopy(JSONObject doc) throws JSONException {
        JSONObject out = new JSONObject(), old = doc.optJSONObject(PICTURES);
        if (old != null) for (Iterator<String> it = old.keys(); it.hasNext(); ) {
            String k = it.next();
            out.put(k, old.get(k));
        }
        return out;
    }

    private static Object copy(Object v) throws JSONException {
        if (v instanceof JSONObject) return new JSONObject(v.toString());
        if (v instanceof JSONArray) return new JSONArray(v.toString());
        return v;
    }
}
