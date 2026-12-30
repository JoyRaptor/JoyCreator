package cc.joycreator.avatar.file;

import cc.joycreator.avatar.face.FacePins;

import com.fadcam.ui.faditor.avatar.face.FacePoints;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rigging by talking (P112): "pins 1 and 2 follow my shoulders, 4 and 5 sway". A person's words to pins, to what they follow and to
 * places on a drawing, and what a set of pins still lacks. What a pin follows is kept as a named shape of its part ({@link ShapeOps}),
 * or a face pin ({@link FacePins}), so every one of them is there on Set up to change by hand. These edit the live JSON of one part;
 * the room makes each call ONE named undo step. Pure Java.
 */
public final class PinTalk {
    /** Marks the shapes made here: {@code say:<pin>:<what>:<n>}. */
    private static final String SAY = "say:";
    /** Moves to and fro all the time, by itself (the solver's own signal). */
    public static final String ROCK = "rock";

    private PinTalk() {
    }

    /** What to follow, said in one of these ways: {key, what it is called, words that mean it}. The first that fits wins. */
    private static final String[][] MOVES = {
            {"none", "nothing", "\\b(nothing|none|still|stay|hold|stop|freeze)\\b"},
            {"smile", "your smile", "\\b(smil\\w*|grin\\w*)\\b"},
            {"puff", "your cheeks puffed out", "\\bpuff\\w*\\b"},
            {"shoulder", "your shoulders", "\\b(shoulders?|shrugs?|shrugging)\\b"},
            {"lean", "the body leaning", "\\b(lean\\w*|body)\\b"},
            {"tilt", "the head tilting", "\\b(tilt\\w*|roll\\w*)\\b"},
            {"head", "the head turning", "\\b(head|turn\\w*|nod\\w*)\\b"},
            {"eyes", "the eyes looking", "\\b(eyes?|look\\w*|gaze|pupils?)\\b"},
            {"blink", "a blink", "\\b(blink\\w*|lids?|eyelids?)\\b"},
            {"brows", "the brows", "\\b(eye)?brows?\\b"},
            {"mouth", "the mouth opening", "\\b(mouth|talk\\w*|speak\\w*|voice|jaw|lips?)\\b"},
            {"breath", "breathing", "\\bbreath\\w*\\b"},
            {"bounce", "the body bouncing", "\\b(bounc\\w*|jump\\w*|hop\\w*)\\b"},
            {"sway", "all the time, to and fro", "\\b(sway\\w*|swing\\w*|wave|waving|rock\\w*|wag\\w*|to and fro|back and forth|side to side|float\\w*|drift\\w*|by itself|wiggle\\w*)\\b"}};

    /** What a pin can follow, for telling somebody. */
    public static final String CAN = "my shoulders (or my left shoulder), sway, the head, the head tilting, the eyes, a blink, the brows, the mouth, my smile, my cheeks puffed, breathing,"
            + " the body leaning or bouncing, a point of my face (my left mouth corner, my chin, my nose tip), one of the character's buttons by its name, or nothing";

    /** How the words were understood: which pins (places in the list), and the words that name no pin. */
    public static final class Which {
        public final List<Integer> at = new ArrayList<>();
        public final List<String> missing = new ArrayList<>();
    }

    /** What was done: lines to say, or why not. */
    public static final class Told {
        public final List<String> did = new ArrayList<>();
        public String why;
    }

    // ---- which pins ----------------------------------------------------------------------------------

    /** "1, 2 and 4", "1-3", "all", "left cuff and pin 3": numbers as they stand on the picture, or the pins' own names. */
    public static Which which(JSONObject part, String said) {
        Which w = new Which();
        JSONArray pins = ShapeOps.pins(part);
        int n = pins == null ? 0 : pins.length();
        String s = " " + (said == null ? "" : said.toLowerCase(Locale.ROOT)) + " ";
        if (s.matches(".*\\b(all|every)\\b.*")) {
            for (int i = 0; i < n; i++) w.at.add(i);
            return w;
        }
        List<Integer> byLength = new ArrayList<>();
        for (int i = 0; i < n; i++) if (PinName.own(pins.optJSONObject(i)) != null) byLength.add(i);
        byLength.sort((a, b) -> PinName.own(pins.optJSONObject(b)).length() - PinName.own(pins.optJSONObject(a)).length());
        for (int i : byLength) {
            String name = PinName.own(pins.optJSONObject(i)).toLowerCase(Locale.ROOT), was = s;
            s = s.replaceFirst("(?<![\\p{L}\\p{N}])" + Pattern.quote(name) + "(?![\\p{L}\\p{N}])", " , ");
            if (!s.equals(was)) w.at.add(i);
        }
        Matcher m = Pattern.compile("(\\d+)\\s*(?:-|to|through)\\s*(\\d+)").matcher(s);
        Set<Integer> nums = new LinkedHashSet<>();
        while (m.find()) for (int i = Integer.parseInt(m.group(1)); i <= Integer.parseInt(m.group(2)) && nums.size() < 60; i++) nums.add(i);
        s = m.replaceAll(" , ");
        m = Pattern.compile("\\d+").matcher(s);
        while (m.find()) nums.add(Integer.parseInt(m.group()));
        s = m.replaceAll(" , ");
        for (int i : nums) {
            if (i < 1 || i > n) w.missing.add(String.valueOf(i));
            else if (!w.at.contains(i - 1)) w.at.add(i - 1);
        }
        for (String left : s.split(",|\\band\\b|&|\\+")) {
            String t = left.replaceAll("\\b(the|pins?|number|numbers|my|called|named|both|on|of|with)\\b", " ").replaceAll("[^\\p{L}\\p{N}' ]", " ").trim().replaceAll("\\s+", " ");
            if (!t.isEmpty()) w.missing.add(t);
        }
        java.util.Collections.sort(w.at);
        return w;
    }

    private static JSONObject pin(JSONObject part, int at) {
        return ShapeOps.pins(part).optJSONObject(at);
    }

    /** "1" or "2 (Left cuff)". */
    public static String call(JSONObject part, int at) {
        String own = PinName.own(pin(part, at));
        return (at + 1) + (own == null ? "" : " (" + own + ")");
    }

    // ---- what they follow ----------------------------------------------------------------------------

    /** Where the arms grow from: {x, y} of the character's left and right one, or null where there is none. */
    public static double[][] shoulders(JSONObject root) {
        return new double[][]{anchor(root, "armL"), anchor(root, "armR")};
    }

    private static double[] anchor(JSONObject root, String role) {
        JSONObject arm = cc.joycreator.avatar.face.Shrugs.firstRole(root, role);
        if (arm == null) return null;
        JSONObject rest = "set".equals(arm.optString("type")) ? LimbOps.resting(arm) : arm;
        JSONObject l = rest == null ? null : rest.optJSONObject("limb"), a = l == null ? null : l.optJSONObject("a");
        if (a == null) a = arm.optJSONObject("pivot");
        return a == null ? null : new double[]{a.optDouble("x"), a.optDouble("y")};
    }

    /** True: this x belongs to the character's left arm (their left is the picture's right when nobody says otherwise). */
    private static boolean leftArm(double x, double[] box, double[][] arms) {
        if (arms != null && arms[0] != null && arms[1] != null && arms[0][0] != arms[1][0]) return Math.abs(x - arms[0][0]) < Math.abs(x - arms[1][0]);
        return x >= (box[0] + box[2]) / 2;
    }

    /**
     * These pins follow what {@code said} means. {@code box}: the part's [x0, y0, x1, y1]; {@code percent}: 100 is the usual size;
     * {@code toward}: up, down, left, right, out, in, or null for the usual way; {@code faceSize}: the room's size of a face pin's move.
     */
    public static Told follow(JSONObject doc, JSONObject part, List<Integer> at, String said, double percent, String toward, boolean bouncy, double[] box, double[][] arms, double faceSize) throws JSONException {
        Told told = new Told();
        String s = said == null ? "" : said.toLowerCase(Locale.ROOT).trim();
        double[] way = way(toward);
        if (toward != null && !toward.trim().isEmpty() && way == null) {
            told.why = "Toward is up, down, left, right, out or in.";
            return told;
        }
        double k = Math.max(0, Math.min(400, percent)) / 100, w = box[2] - box[0], h = box[3] - box[1];
        JSONObject button = button(doc, s);
        Object[] point = button == null ? face(s) : null;
        String key = null, name = null;
        for (String[] m : MOVES) if (key == null && Pattern.compile(m[2]).matcher(s).find()) {
            key = m[0];
            name = m[1];
        }
        if (button == null && point == null && key == null) {
            told.why = "I don't know what “" + said + "” is. A pin can follow " + CAN + ".";
            return told;
        }
        for (int i : at) {
            JSONObject p = pin(part, i);
            String id = p.getString("id"), call = "Pin " + call(part, i);
            double x = p.optDouble("x"), y = p.optDouble("y"), side = x >= (box[0] + box[2]) / 2 ? 1 : -1;
            if (button != null) {
                String t = button.optString("id"), called = "the “" + button.optString("name") + "” button";
                put(part, i, t, called, 0, "trig:" + t, 0, -0.12 * h, k, way, bouncy, box);
                told.did.add(call + " follows " + called + ".");
            } else if (point != null) {
                int pt = point(point, side);
                forget(doc, part, id, pt);
                String made = FacePins.bind(doc, part, id, pt, false, faceSize);
                FacePins.strength(doc, made, k);
                told.did.add(call + " follows " + FacePins.nameOf(pt) + ".");
            } else if (key.equals("none")) {
                int gone = clear(doc, part, id);
                told.did.add(call + (gone == 0 ? " followed nothing already: it holds still." : " follows nothing now: it holds still."));
            } else if (key.equals("shoulder")) {
                boolean l = s.contains("left"), r = s.contains("right"), one = at.size() == 1 && !l && !r;
                // your own left shoulder is the one on the left of a mirror, and the picture is one
                boolean rightOfPicture = l != r ? r : side > 0, mine = arms == null || arms[0] == null || arms[1] == null ? rightOfPicture
                        : l != r ? (arms[0][0] > arms[1][0]) == r : leftArm(x, box, arms);
                if (arms != null && arms[0] != null && arms[1] != null && l == r) rightOfPicture = (arms[0][0] > arms[1][0]) == mine;
                String called = one ? "your shoulders" : rightOfPicture ? "your right shoulder" : "your left shoulder";
                clearMove(part, id, key);
                put(part, i, key, called, 0, one ? "shrug" : mine ? "shrugL" : "shrugR", 0, -0.12 * h, k, way, bouncy, box);
                told.did.add(call + " follows " + called + ".");
            } else {
                clearMove(part, id, key);
                switch (key) {
                    case "smile": put(part, i, key, name, 0, "face.smile", side * 0.05 * w, -0.05 * h, k, way, bouncy, box); break;
                    case "puff": put(part, i, key, name, 0, "face.cheekPuff", side * 0.08 * w, 0, k, way, bouncy, box); break;
                    case "lean": put(part, i, key, name, 0, "sway", 0.1 * w, 0, k, way, bouncy, box); break;
                    case "tilt": put(part, i, key, name, 0, "roll", 0.1 * w, 0, k, way, bouncy, box); break;
                    case "head":
                        put(part, i, key, name, 0, "turnX", 0.1 * w, 0, k, way, bouncy, box);
                        if (way == null) put(part, i, key, name + ", up and down", 1, "turnY", 0, 0.06 * h, k, null, bouncy, box);
                        break;
                    case "eyes":
                        put(part, i, key, name, 0, "lookX", 0.06 * w, 0, k, way, bouncy, box);
                        if (way == null) put(part, i, key, name + ", up and down", 1, "lookY", 0, 0.05 * h, k, null, bouncy, box);
                        break;
                    case "blink": put(part, i, key, name, 0, "blinkL", 0, 0.05 * h, k, way, bouncy, box); break;
                    case "brows": put(part, i, key, name, 0, "browL", 0, -0.06 * h, k, way, bouncy, box); break;
                    case "mouth": put(part, i, key, name, 0, "mouth", 0, 0.08 * h, k, way, bouncy, box); break;
                    case "breath": put(part, i, key, name, 0, "breath", 0, -0.03 * h, k, way, bouncy, box); break;
                    case "bounce": put(part, i, key, name, 0, "bounce", 0, -0.1 * h, k, way, bouncy, box); break;
                    default: put(part, i, key, name, 0, ROCK, 0.07 * w, 0, k, way, bouncy, box);
                }
                told.did.add(call + (key.equals("sway") ? " sways to and fro by itself." : " follows " + name + "."));
            }
        }
        if (told.did.isEmpty()) told.why = "Which pins? Say their numbers or names.";
        return told;
    }

    private static double[] way(String toward) {
        switch (toward == null ? "" : toward.trim().toLowerCase(Locale.ROOT)) {
            case "up": return new double[]{0, -1};
            case "down": return new double[]{0, 1};
            case "left": return new double[]{-1, 0};
            case "right": return new double[]{1, 0};
            case "out": case "outward": case "outwards": return new double[]{0, 0, 1};
            case "in": case "inward": case "inwards": return new double[]{0, 0, -1};
            default: return null;
        }
    }

    /** One named shape that moves one pin by this much when its signal is full. */
    private static void put(JSONObject part, int at, String key, String called, int nth, String sig, double dx, double dy, double k, double[] way, boolean bouncy, double[] box) throws JSONException {
        JSONObject p = pin(part, at);
        double far = Math.max(3, Math.hypot(dx, dy));
        if (way != null) {
            if (way.length == 3) {
                double cx = p.optDouble("x") - (box[0] + box[2]) / 2, cy = p.optDouble("y") - (box[1] + box[3]) / 2, l = Math.hypot(cx, cy);
                dx = l < 1 ? 0 : cx / l * far * way[2];
                dy = l < 1 ? -far * way[2] : cy / l * far * way[2];
            } else {
                dx = way[0] * far;
                dy = way[1] * far;
            }
        } else if (Math.hypot(dx, dy) < far) {
            double l = Math.max(1e-6, Math.hypot(dx, dy));
            dx *= far / l;
            dy *= far / l;
        }
        String id = SAY + p.getString("id") + ":" + key + ":" + nth, own = PinName.own(p);
        JSONArray all = part.optJSONArray("shapes"), keep = new JSONArray();
        for (int i = 0; all != null && i < all.length(); i++) if (!id.equals(all.getJSONObject(i).optString("id"))) keep.put(all.get(i));
        JSONObject sh = new JSONObject().put("id", id).put("name", (own == null ? "Pin " + (at + 1) : own) + ": " + called).put("sig", sig).put("amt", 1)
                .put("d", new JSONObject().put(p.getString("id"), new JSONArray().put(r1(dx * k)).put(r1(dy * k))));
        if (bouncy) sh.put("bounce", true);
        part.put("shapes", keep.put(sh));
    }

    private static double r1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    /** The button somebody means: its name is in what they said, the longest one. */
    private static JSONObject button(JSONObject doc, String s) {
        JSONArray t = doc.optJSONArray("triggers");
        JSONObject best = null;
        for (int i = 0; t != null && i < t.length(); i++) {
            JSONObject b = t.optJSONObject(i);
            String n = b == null ? "" : b.optString("name").trim().toLowerCase(Locale.ROOT);
            if (n.isEmpty() || !Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(n) + "(?![\\p{L}\\p{N}])").matcher(s).find()) continue;
            if (!s.equals(n) && !s.contains("button")) continue;                     // ("my smile" is the smile; "the smile button" is the button)
            if (best == null || n.length() > best.optString("name").trim().length()) best = b;
        }
        return best;
    }

    /** The face points somebody means, as {name in FacePoints, side or 0}: "my left mouth corner", "my chin". */
    private static Object[] face(String s) {
        String[][] also = {{"mouth corner", "corner of (my|the|your) mouth"}, {"nose tip", "\\bnose\\b"}, {"cheek", "\\bcheeks?\\b"}, {"brow, inner", "inner (eye)?brow"},
                {"brow, outer", "outer (eye)?brow"}, {"upper lip", "upper lip|top lip"}, {"lower lip", "lower lip|bottom lip"}, {"nostril", "nostrils?"}, {"jaw corner", "jaw corners?"}};
        if (s.contains("puff")) return null;
        int side = s.contains("left") == s.contains("right") ? 0 : s.contains("right") ? 1 : -1;
        String hit = null;
        for (Object[] r : FacePoints.NAMED) {
            String n = (String) r[2];
            if (!n.contains(",") && s.contains(n) && (hit == null || n.length() > hit.length())) hit = n;
        }
        for (String[] a : also) if (hit == null && Pattern.compile(a[1]).matcher(s).find()) hit = a[0];
        return hit == null ? null : new Object[]{hit, side};
    }

    private static int point(Object[] face, double pinSide) {
        int want = (Integer) face[1] != 0 ? (Integer) face[1] : (int) pinSide, any = -1;
        for (Object[] r : FacePoints.NAMED) if (r[2].equals(face[0])) {
            any = (Integer) r[0];
            if ((Integer) r[1] == 0 || (Integer) r[1] == want) return any;
        }
        return any;
    }

    /** This face point off this pin, if it is on it. */
    private static void forget(JSONObject doc, JSONObject part, String pinId, int pt) throws JSONException {
        JSONArray l = FacePins.list(doc);
        for (int i = l.length() - 1; i >= 0; i--) {
            JSONObject q = l.getJSONObject(i);
            if (part.optString("id").equals(q.optString("node")) && pinId.equals(q.optString("pin")) && (pt < 0 || pt == q.optInt("point"))) {
                q.put("made", false);                                                  // (the pin stays)
                FacePins.unbind(doc, q.getString("id"));
            }
        }
    }

    private static void clearMove(JSONObject part, String pinId, String key) throws JSONException {
        drop(part, SAY + pinId + ":" + key + ":");
    }

    private static int drop(JSONObject part, String prefix) throws JSONException {
        JSONArray all = part.optJSONArray("shapes"), keep = new JSONArray();
        if (all == null) return 0;
        for (int i = 0; i < all.length(); i++) if (!all.getJSONObject(i).optString("id").startsWith(prefix)) keep.put(all.get(i));
        if (keep.length() == 0) part.remove("shapes");
        else part.put("shapes", keep);
        return all.length() - keep.length();
    }

    /**
     * A new pin that holds still: the drawing does not move as it lands, and what other pins were told here to follow does not carry it
     * along (it would hold nothing). A shape made by hand keeps its pose, so there it rides along.
     */
    public static JSONObject add(JSONObject part, double x, double y, Reshape.Warp warp) throws JSONException {
        Reshape.on(part, null);
        JSONObject q = Reshape.dropPin(part, null, x, y, warp);
        JSONArray all = part.optJSONArray("shapes");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject sh = all.optJSONObject(i), d = sh == null ? null : sh.optJSONObject("d");
            if (d != null && (sh.optString("id").startsWith("say:") || sh.optString("sig").startsWith("pt."))) d.remove(q.optString("id"));
        }
        return q;
    }

    /** Everything this pin was told to follow, off; and out of the shapes made by hand that something moves. The standing shape stays. */
    private static int clear(JSONObject doc, JSONObject part, String pinId) throws JSONException {
        int had = follows(doc, part, pinId).size();
        drop(part, SAY + pinId + ":");
        forget(doc, part, pinId, -1);
        for (JSONObject sh : ShapeOps.named(part)) if (sh.optJSONObject("d") != null) sh.getJSONObject("d").remove(pinId);
        return had;
    }

    /** What this pin follows now: the shapes' own names that move it, face points included. */
    public static List<String> follows(JSONObject doc, JSONObject part, String pinId) {
        List<String> out = new ArrayList<>();
        for (JSONObject sh : ShapeOps.named(part)) {
            JSONArray d = sh.optJSONObject("d") == null ? null : sh.optJSONObject("d").optJSONArray(pinId);
            if (d == null || d.optDouble(0) == 0 && d.optDouble(1) == 0 || sh.optString("sig").isEmpty() || sh.optString("id").endsWith(":1")) continue;
            String n = sh.optString("name");
            out.add(sh.optString("id").startsWith(SAY) && n.contains(": ") ? n.substring(n.lastIndexOf(": ") + 2) : "the shape " + n);
        }
        JSONArray l = FacePins.list(doc);
        for (int i = 0; i < l.length(); i++) if (part.optString("id").equals(l.optJSONObject(i).optString("node")) && pinId.equals(l.optJSONObject(i).optString("pin")))
            out.add(FacePins.nameOf(l.optJSONObject(i).optInt("point")));
        return out;
    }

    /** The character without its pictures, as text: enough to try an edit on. */
    public static String bare(JSONObject doc) throws JSONException {
        JSONObject o = new JSONObject();
        for (java.util.Iterator<String> it = doc.keys(); it.hasNext(); ) {
            String k = it.next();
            if (!"pictures".equals(k)) o.put(k, doc.get(k));
        }
        return o.toString();
    }

    // ---- where on the drawing ------------------------------------------------------------------------

    /** Whether the drawing has something at this spot (null: nobody knows). */
    public interface Solid {
        boolean at(double x, double y);
    }

    /**
     * A place in somebody's words: "left shoulder" (the arm called so), "top left", "middle", "bottom", "opposite 1". Null when it is no
     * place. A spot beside the drawing moves in toward its middle until it is on it.
     */
    public static double[] place(JSONObject part, String said, double[] box, double[][] arms, Solid solid) {
        String s = said == null ? "" : said.toLowerCase(Locale.ROOT);
        double x0 = box[0], y0 = box[1], w = box[2] - x0, h = box[3] - y0, x, y;
        Matcher m = Pattern.compile("(?:opposite|across from|mirror(?: of)?|other side of)\\s*(.*)").matcher(s);
        boolean left = s.contains("left"), right = s.contains("right");
        if (m.find()) {
            Which one = which(part, m.group(1));
            if (one.at.size() != 1) return null;
            JSONObject p = pin(part, one.at.get(0));
            double cx = arms != null && arms[0] != null && arms[1] != null ? (arms[0][0] + arms[1][0]) / 2 : x0 + w / 2;
            if (cx < x0 || cx > box[2]) cx = x0 + w / 2;
            x = 2 * cx - p.optDouble("x");
            y = p.optDouble("y");
        } else if (s.contains("shoulder")) {
            if (left == right) return null;
            double[] a = arms == null ? null : arms[left ? 0 : 1];
            boolean pictureRight = arms != null && arms[0] != null && arms[1] != null ? (arms[0][0] > arms[1][0]) == left : left;
            x = a != null ? a[0] : x0 + w * (pictureRight ? 0.8 : 0.2);
            y = a != null ? a[1] : y0 + h * 0.15;
        } else {
            boolean up = s.matches(".*\\b(top|upper|up)\\b.*"), down = s.matches(".*\\b(bottom|lower|low|down|base|foot|hips?)\\b.*"), mid = s.matches(".*\\b(middle|centre|center|halfway)\\b.*");
            if (!up && !down && !left && !right && !mid) return null;
            x = x0 + w * (left ? 0.12 : right ? 0.88 : 0.5);
            y = y0 + h * (up ? 0.1 : down ? 0.9 : 0.5);
        }
        x = Math.max(x0 + 1, Math.min(box[2] - 1, x));
        y = Math.max(y0 + 1, Math.min(box[3] - 1, y));
        double cx = x0 + w / 2, cy = y0 + h / 2;
        for (int i = 0; solid != null && i <= 40; i++) {
            double tx = Math.round(x + (cx - x) * i / 40), ty = Math.round(y + (cy - y) * i / 40);
            if (solid.at(tx, ty)) return new double[]{tx, ty};
        }
        return new double[]{Math.round(x), Math.round(y)};
    }

    /** Where a spot is, in words: "top left", "middle". As the picture is seen. */
    public static String where(double x, double y, double[] box) {
        double fx = (x - box[0]) / Math.max(1, box[2] - box[0]), fy = (y - box[1]) / Math.max(1, box[3] - box[1]);
        String v = fy < 0.33 ? "top" : fy > 0.67 ? "bottom" : "", u = fx < 0.36 ? "left" : fx > 0.64 ? "right" : "";
        return v.isEmpty() && u.isEmpty() ? "middle" : v.isEmpty() ? u : u.isEmpty() ? v : v + " " + u;
    }

    // ---- what is there, what is missing --------------------------------------------------------------

    /** Each pin in a line: its number and name, where it is, what it follows. */
    public static String list(JSONObject doc, JSONObject part, double[] box) {
        JSONArray pins = ShapeOps.pins(part);
        StringBuilder b = new StringBuilder();
        for (int i = 0; pins != null && i < pins.length(); i++) {
            JSONObject p = pins.optJSONObject(i);
            List<String> f = follows(doc, part, p.optString("id"));
            b.append(i == 0 ? "" : "; ").append(call(part, i)).append(", ").append(where(p.optDouble("x"), p.optDouble("y"), box)).append(", ")
                    .append(f.isEmpty() ? "holds still" : "follows " + String.join(" and ", f));
        }
        return b.toString();
    }

    /** What these pins lack to move well, each with the fix to offer. Empty when nothing does. */
    public static List<String> lacks(JSONObject doc, JSONObject part, double[] box) {
        List<String> out = new ArrayList<>();
        JSONArray pins = ShapeOps.pins(part);
        int n = pins == null ? 0 : pins.length();
        if (n == 0) {
            out.add("It has no pins yet. Fix: avatar_pin_add, one for each spot that should move and one that holds the rest still.");
            return out;
        }
        int moving = 0, lifts = 0, left = -1, right = -1;
        for (int i = 0; i < n; i++) {
            List<String> f = follows(doc, part, pins.optJSONObject(i).optString("id"));
            if (!f.isEmpty()) moving++;
            if (f.contains("your left shoulder")) left = i;
            if (f.contains("your right shoulder")) right = i;
            if (pins.optJSONObject(i).optDouble("y") > box[1] + (box[3] - box[1]) * 0.5) lifts++;
        }
        if (left >= 0 != right >= 0) {
            int has = Math.max(left, right);
            out.add("Only one shoulder: pin " + call(part, has) + " follows your " + (left >= 0 ? "left" : "right") + " one and no pin follows the other. Fix: avatar_pin_add at “opposite "
                    + (has + 1) + "”, then have it follow my " + (left >= 0 ? "right" : "left") + " shoulder.");
        }
        if (moving > 0 && moving == n)
            out.add("Every pin moves, so the whole part slides along instead of bending. Fix: avatar_pin_add at “" + (lifts * 2 > n ? "top" : "bottom") + "” named “Holds still”.");
        double near = Math.hypot(box[2] - box[0], box[3] - box[1]) * 0.03;
        for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
            JSONObject a = pins.optJSONObject(i), b = pins.optJSONObject(j);
            if (Math.hypot(a.optDouble("x") - b.optDouble("x"), a.optDouble("y") - b.optDouble("y")) < near)
                out.add("Pins " + call(part, i) + " and " + call(part, j) + " are almost on one spot, which pinches the drawing. Fix: the person drags one away on Set up, Reshape.");
        }
        return out;
    }
}
