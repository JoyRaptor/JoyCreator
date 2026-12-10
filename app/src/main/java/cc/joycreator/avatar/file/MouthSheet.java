package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

/**
 * P113, a sheet of mouths becomes the character's talking mouth. The cut drawings, each told its mouth shape, become ONE mouth set
 * that picks by sound ({@code pick.by = "viseme"}, the set the voice already drives) and that set is put in every place the
 * character has a mouth: each head angle's own mouth is swapped for it (keeping that mouth's id, place in the stack and what it
 * follows), so the new mouth turns, tips and sizes with the head as the old one did. A character with no mouth yet gets one in each
 * head angle, low in the middle of the face.
 *
 * <p>The drawings keep their places from the sheet (a sheet drawn in register stays in register) and are sized so the resting mouth
 * is as wide as the mouth it replaces; a picture painted larger is kept sharp ({@code fine}, AVA_FORMAT.md). Edits the live JSON of
 * the character: the room wraps the call in ONE named undo step. Pure Java (tested on the PC with the solver).</p>
 */
public final class MouthSheet {
    private MouthSheet() {
    }

    /** One cut drawing: its picture (a {@code data:} text), its size, where it sat inside its cell of the sheet, its shape or null. */
    public static final class Cut {
        public final String dataUrl, shape;
        public final int w, h, ox, oy;

        public Cut(String dataUrl, int w, int h, int ox, int oy, String shape) {
            this.dataUrl = dataUrl;
            this.w = w;
            this.h = h;
            this.ox = ox;
            this.oy = oy;
            this.shape = shape;
        }
    }

    /** A picture's size in the character (the solver's working size), or null when it is not known. */
    public interface Sizes {
        int[] of(String img);
    }

    /** What was done, for the one sentence the room says after. */
    public static final class Result {
        public int places, drawings, shapes;
        /** Words for the person when nothing could be done (null when it was). */
        public String refused;
    }

    /** Record kinds of the old mouth that belong to its drawing, not to the place it is in: they do not carry over to the set. */
    private static final List<String> DRAWING_ONLY = Arrays.asList("type", "kids", "img", "pick", "hinge", "squash", "x", "y", "mesh", "shapes",
            "limb", "look", "blink", "lid", "clips", "shape", "made", "fine");

    /** Puts the sheet's mouths on the character {@code doc} (its live JSON). */
    public static Result attach(JSONObject doc, List<Cut> cuts, Sizes sizes, Supplier<String> ids) throws JSONException {
        Result res = new Result();
        List<Cut> usable = new ArrayList<>();
        for (Cut c : cuts) if (c != null && c.w > 0 && c.h > 0 && c.dataUrl != null) usable.add(c);
        if (usable.isEmpty()) {
            res.refused = "There are no mouths to put on.";
            return res;
        }
        JSONObject root = doc.getJSONObject("root");
        List<JSONObject[]> mouths = new ArrayList<>();                       // {parent, mouth}
        collect(root, null, mouths, false);
        List<JSONObject[]> angles = new ArrayList<>();                       // {angle group, null}: where a new mouth goes
        double[] target = null;
        if (mouths.isEmpty()) {
            JSONObject head = firstRole(root, "head");
            if (head == null) {
                res.refused = "This character has no head to put a mouth on. Tell me which part is the head first.";
                return res;
            }
            if (AngleOps.isTurnSet(head)) {
                JSONArray k = head.optJSONArray("kids");
                for (int i = 0; k != null && i < k.length(); i++) {
                    JSONObject a = k.optJSONObject(i);
                    if (a != null && "group".equals(a.optString("type", "group")) && a.has("kids")) angles.add(new JSONObject[]{a, null});
                }
            } else if ("group".equals(head.optString("type", "group")) && head.has("kids")) angles.add(new JSONObject[]{head, null});
            if (angles.isEmpty()) {
                res.refused = "The head is one drawing, so a mouth cannot sit inside it. Bring the head in with its face parts as layers first.";
                return res;
            }
        }

        Cut rest = null;                                                     // the resting mouth: the one that fits the old mouth's width
        for (Cut c : usable) if ("Neutral".equals(c.shape)) rest = c;
        int widest = 0;
        for (Cut c : usable) widest = Math.max(widest, c.w);
        if (rest == null) for (Cut c : usable) if (c.w == widest) {
            rest = c;
            break;
        }
        // how big the mouth is drawn: the old resting mouth's width, else a little over a quarter of the face
        double want;
        if (!mouths.isEmpty()) {
            target = restBox(mouths.get(0)[1], sizes);
            want = target == null ? rest.w : target[2] - target[0];
        } else {
            double[] face = faceBox(angles.get(0)[0], sizes);
            want = face == null ? rest.w : (face[2] - face[0]) * 0.28 * rest.w / widest;
        }
        double scale = Math.max(0.02, want / rest.w);

        JSONObject oldPics = doc.optJSONObject("pictures"), pictures = new JSONObject();
        if (oldPics != null) for (String k : Js.keys(oldPics)) pictures.put(k, oldPics.get(k));
        JSONObject fine = doc.optJSONObject("fine");
        if (fine == null) fine = new JSONObject();
        String[] img = new String[usable.size()];
        double[][] size = new double[usable.size()][];
        for (int i = 0; i < usable.size(); i++) {
            Cut c = usable.get(i);
            String id;
            do id = "m" + ids.get(); while (pictures.has(id));
            img[i] = id;
            pictures.put(id, c.dataUrl);
            int fw = (int) Math.max(1, Math.round(c.w * scale)), fh = (int) Math.max(1, Math.round(c.h * scale));
            if (fw < c.w) {
                fine.put(id, new JSONArray().put(fw).put(fh));                // painted finer than the character: kept sharp
                size[i] = new double[]{fw, fh};
            } else size[i] = new double[]{c.w, c.h};                          // (never drawn larger than painted: the solver cannot)
        }
        doc.put("pictures", pictures);                                        // a new pictures object: the stage reads them again
        if (fine.length() > 0) doc.put("fine", fine);

        int restIx = usable.indexOf(rest);
        for (JSONObject[] pm : mouths) {
            double[] box = restBox(pm[1], sizes);
            if (box == null) continue;
            JSONObject set = mouthSet(pm[1], usable, img, size, restIx, scale, box, ids);
            replace(pm[0], pm[1], set);
            res.places++;
        }
        for (JSONObject[] ag : angles) {
            double[] face = faceBox(ag[0], sizes);
            if (face == null) continue;
            double cx = (face[0] + face[2]) / 2, cy = face[1] + (face[3] - face[1]) * 0.72;
            double rw = size[restIx][0], rh = size[restIx][1];
            double[] box = {cx - rw / 2, cy - rh / 2, cx + rw / 2, cy + rh / 2};
            JSONObject set = mouthSet(new JSONObject().put("id", "n" + ids.get()).put("name", "Mouth").put("role", "mouth"), usable, img, size, restIx, scale, box, ids);
            ag[0].getJSONArray("kids").put(set);                              // on top of the face
            res.places++;
        }
        if (res.places == 0) {
            res.refused = "I could not find where the mouth is drawn.";
            return res;
        }
        res.drawings = usable.size();
        for (Cut c : usable) if (c.shape != null && !c.shape.isEmpty()) res.shapes++;
        return res;
    }

    /** The mouth set for one place: the old mouth's id, name and place records, one drawing per cut, the resting one on {@code box}. */
    private static JSONObject mouthSet(JSONObject old, List<Cut> cuts, String[] img, double[][] size, int restIx, double scale, double[] box,
                                       Supplier<String> ids) throws JSONException {
        JSONObject set = new JSONObject();
        for (String k : Js.keys(old)) if (!DRAWING_ONLY.contains(k)) set.put(k, old.get(k));
        set.put("type", "set").put("role", "mouth");
        if (set.optString("name").isEmpty()) set.put("name", "Mouth");
        Cut rest = cuts.get(restIx);
        // the resting drawing sits centred on where the old one was; the others keep their places relative to it, as on the sheet
        double rx = (box[0] + box[2]) / 2 - size[restIx][0] / 2, ry = (box[1] + box[3]) / 2 - size[restIx][1] / 2;
        JSONArray kids = new JSONArray();
        String restId = null;
        int n = 0;
        for (int i = 0; i < cuts.size(); i++) {
            Cut c = cuts.get(i);
            n++;
            String id = "n" + ids.get();
            if (i == restIx) restId = id;
            double s = Math.min(1, scale);                                    // (drawn no larger than painted: neither are the gaps)
            double kx = rx + (c.ox - rest.ox) * s, ky = ry + (c.oy - rest.oy) * s;
            JSONObject k = new JSONObject().put("type", "art").put("id", id).put("img", img[i])
                    .put("x", Math.round(kx * 10) / 10.0).put("y", Math.round(ky * 10) / 10.0);
            if (c.shape != null && !c.shape.isEmpty()) k.put("name", c.shape).put("shape", c.shape);
            else k.put("name", "Mouth " + n);
            kids.put(k);
        }
        set.put("kids", kids);
        set.put("pick", new JSONObject().put("by", "viseme").put("rest", restId));
        return set;
    }

    private static void replace(JSONObject parent, JSONObject old, JSONObject set) throws JSONException {
        JSONArray k = parent.getJSONArray("kids");
        for (int i = 0; i < k.length(); i++) if (k.opt(i) == old) {
            k.put(i, set);
            return;
        }
    }

    /** Every mouth (the top-most of each branch), with its parent; mirrored angles are left to mirror. */
    private static void collect(JSONObject n, JSONObject parent, List<JSONObject[]> out, boolean inMouth) {
        if (!inMouth && "mouth".equals(n.optString("role"))) {
            if (parent != null) out.add(new JSONObject[]{parent, n});
            return;
        }
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject q = k.optJSONObject(i);
            if (q != null) collect(q, n, out, inMouth);
        }
    }

    private static JSONObject firstRole(JSONObject n, String role) {
        if (role.equals(n.optString("role"))) return n;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject q = k.optJSONObject(i);
            JSONObject hit = q == null ? null : firstRole(q, role);
            if (hit != null) return hit;
        }
        return null;
    }

    /** The box of the drawing a mouth rests on: itself, or its set's resting (else first) drawing. [x0, y0, x1, y1] or null. */
    static double[] restBox(JSONObject mouth, Sizes sizes) {
        JSONObject art = mouth;
        if ("set".equals(mouth.optString("type"))) {
            JSONArray k = mouth.optJSONArray("kids");
            String rest = mouth.optJSONObject("pick") == null ? "" : mouth.optJSONObject("pick").optString("rest", "");
            art = null;
            for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null && rest.equals(k.optJSONObject(i).optString("id"))) art = k.optJSONObject(i);
            for (int i = 0; art == null && k != null && i < k.length(); i++) {
                JSONObject q = k.optJSONObject(i);
                if (q != null && "Neutral".equals(q.optString("shape"))) art = q;
            }
            if (art == null && k != null && k.length() > 0) art = k.optJSONObject(0);
        }
        return art == null ? null : box(art, sizes);
    }

    /** The face in an angle (its "face" drawing, else every drawing in it). */
    static double[] faceBox(JSONObject angle, Sizes sizes) {
        JSONObject face = firstRole(angle, "face");
        return face != null && box(face, sizes) != null ? box(face, sizes) : box(angle, sizes);
    }

    /** A node's box as laid out (every drawing under it), or null. */
    static double[] box(JSONObject n, Sizes sizes) {
        if ("art".equals(n.optString("type", "group"))) {
            int[] s = sizes.of(n.optString("img"));
            if (s == null) return null;
            double x = n.optDouble("x", 0), y = n.optDouble("y", 0);
            return new double[]{x, y, x + s[0], y + s[1]};
        }
        double[] u = null;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject q = k.optJSONObject(i);
            double[] b = q == null ? null : box(q, sizes);
            if (b == null) continue;
            u = u == null ? b : new double[]{Math.min(u[0], b[0]), Math.min(u[1], b[1]), Math.max(u[2], b[2]), Math.max(u[3], b[3])};
        }
        return u;
    }
}
