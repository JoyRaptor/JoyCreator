package cc.joycreator.avatar.file;

import cc.joycreator.avatar.solve.Pics;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * A sheet's mouths put on a character (P113): one drawing per sound at every head angle. Where the character has a mouth the new ones take
 * its place and width there, squeezed on a turned head as the old one was; where it has none they go under the nose, or where a mouth
 * would be. The old drawings stay among the mouth's drawings (the voice no longer picks them, their buttons still do). Edits the live JSON;
 * the room wraps it in ONE undo step. Pure Java.
 */
public final class MouthFit {
    private MouthFit() {
    }

    /** One mouth: its sound (a room's shape), its number on the sheet, its picture and that picture's size. */
    public static final class Mouth {
        public final String sound, dataUrl;
        public final int n, w, h;

        public Mouth(String sound, int n, String dataUrl, int w, int h) {
            this.sound = sound;
            this.n = n;
            this.dataUrl = dataUrl;
            this.w = w;
            this.h = h;
        }
    }

    /** What was done, for saying it. */
    public static final class Done {
        /** The angles (or places) that talk now, by name. */
        public final List<String> on = new ArrayList<>();
        /** The angles left without a mouth because they never had one. */
        public final List<String> without = new ArrayList<>();
        /** True when there was no mouth and its place was worked out. */
        public boolean guessed;
        /** Why nothing was done: "head" (no drawing is called the head), "angle" (no angle of that name), or null. */
        public String why;
    }

    private static final Pattern BACK = Pattern.compile("\\b(back|behind|rear)\\b", Pattern.CASE_INSENSITIVE);

    /** One place for a mouth: the group it goes into or the mouth node it replaces, its middle, width and squeeze. */
    private static final class Spot {
        JSONObject mouth, view;
        double cx, cy, w, turn;
        String name;
    }

    /**
     * {@code angle}: only the head's drawing of that name (a sheet drawn for one angle), or null for all. {@code ids} makes fresh ids.
     */
    public static Done wear(JSONObject doc, Pics pics, List<Mouth> mouths, String angle, Supplier<String> ids) throws JSONException {
        Done done = new Done();
        JSONObject root = doc.getJSONObject("root");
        JSONObject head = firstWithRole(root, "head");
        List<Spot> spots = new ArrayList<>();
        List<JSONObject> views = new ArrayList<>();
        boolean turns = head != null && AngleOps.isTurnSet(head);
        if (turns) for (JSONObject k : kids(head)) if (!"mirror".equals(k.optString("type")) && (angle == null || k.optString("name").equalsIgnoreCase(angle.trim()))) views.add(k);
        if (angle != null && views.isEmpty()) {
            done.why = "angle";
            return done;
        }
        if (turns) for (JSONObject v : views) {
            JSONObject m = firstWithRole(v, "mouth");
            if (m == null) {
                done.without.add(v.optString("name"));
                continue;
            }
            Spot s = over(m, pics);
            if (s == null) continue;
            s.name = v.optString("name");
            double[] at = AngleOps.at(v);
            s.turn = at == null ? 0 : at[0];
            spots.add(s);
        }
        else {
            JSONObject m = firstWithRole(root, "mouth");
            Spot s = m == null ? null : over(m, pics);
            if (s != null) {
                s.name = m.optString("name");
                spots.add(s);
            }
        }
        if (spots.isEmpty()) {                                              // no mouth yet: under the nose, or where one would be
            if (head == null) {
                done.why = "head";
                return done;
            }
            done.guessed = true;
            done.without.clear();
            if (!turns) views.add(head);
            for (JSONObject v : views) {
                double[] at = turns ? AngleOps.at(v) : null;
                if (BACK.matcher(v.optString("name")).find()) {
                    done.without.add(v.optString("name"));
                    continue;
                }
                Spot s = guess(v, at, pics);
                if (s == null) continue;
                s.view = v;
                s.name = v.optString("name");
                spots.add(s);
            }
            if (spots.isEmpty()) {
                done.why = "head";
                return done;
            }
        }

        Mouth rest = resting(mouths);
        Spot front = spots.get(0);
        for (Spot s : spots) if (Math.abs(s.turn) < Math.abs(front.turn)) front = s;
        double base = front.w / Math.max(1, rest.w);
        JSONObject pictures = new JSONObject(), old = doc.optJSONObject("pictures");       // (a NEW object: the stage loads the pictures of a new one)
        if (old != null) for (String k : Js.keys(old)) pictures.put(k, old.get(k));
        doc.put("pictures", pictures);
        JSONObject fine = doc.optJSONObject("fine");
        if (fine == null) doc.put("fine", fine = new JSONObject());
        Map<String, String> made = new HashMap<>();                          // angles of one squeeze share their pictures
        for (Spot s : spots) {
            double by = Math.max(0.35, Math.min(1.6, s.w / Math.max(1, front.w)));
            boolean side = Math.abs(s.turn) > 0.2 && by < 1;
            double sx = base * by, sy = side ? base : base * by;
            JSONObject set = s.mouth == null ? null : asSet(root, s.mouth, ids);
            JSONArray kids = new JSONArray();
            String restId = null;
            double restH = rest.h * sy;
            for (Mouth m : mouths) {
                long w = Math.max(1, Math.round(m.w * sx)), h = Math.max(1, Math.round(m.h * sy));
                String key = m.n + ":" + w + "x" + h, img = made.get(key);
                if (img == null) {
                    made.put(key, img = "i" + ids.get());
                    pictures.put(img, m.dataUrl);
                    fine.put(img, new JSONArray().put(w).put(h));
                }
                // the corners stay and the jaw drops: a taller mouth grows mostly downward from the closed line
                double top = s.cy - restH / 2 - (h - restH) * (h > restH ? 0.3 : 0.5);
                String id = ids.get();
                if (m == rest) restId = id;
                kids.put(new JSONObject().put("type", "art").put("id", id).put("name", "Mouth " + m.sound).put("shape", m.sound)
                        .put("sheet", m.n).put("x", round(s.cx - w / 2.0)).put("y", round(top)).put("img", img));
            }
            JSONObject pick = set == null ? null : set.optJSONObject("pick");
            JSONObject now = new JSONObject().put("by", "viseme").put("rest", restId);
            if (pick != null && pick.has("fade")) now.put("fade", pick.get("fade"));
            if (set != null) {
                for (JSONObject k : kids(set)) if (!k.has("sheet")) {        // (an earlier sheet's mouths make way; his own drawings stay)
                    k.remove("shape");
                    kids.put(k);
                }
                set.put("kids", kids).put("pick", now);
            } else {
                JSONObject group = asGroup(root, doc, s.view, ids);
                set = new JSONObject().put("type", "set").put("id", ids.get()).put("name", "Mouth").put("role", "mouth").put("depth", 0.8).put("pick", now).put("kids", kids);
                addBehindNose(group, set);
            }
            done.on.add(s.name);
        }
        return done;
    }

    /**
     * This drawing says {@code sound}: at every angle the same drawing of the sheet does, and the drawing that had the sound takes this one's.
     * {@code n}: its number on the sheet. False when no mouth has a drawing of that number.
     */
    public static boolean say(JSONObject root, int n, String sound) throws JSONException {
        boolean any = false;
        List<JSONObject> all = new ArrayList<>();
        withRole(root, "mouth", all);
        for (JSONObject m : all) {
            JSONObject mine = null;
            for (JSONObject k : kids(m)) if (k.optInt("sheet", -1) == n) mine = k;
            if (mine == null) continue;
            any = true;
            String had = mine.optString("shape", "");
            if (had.equals(sound)) continue;
            for (JSONObject k : kids(m)) if (k != mine && sound.equals(k.optString("shape"))) {
                if (had.isEmpty()) k.remove("shape");
                else k.put("shape", had);
                if (k.has("sheet") && !had.isEmpty()) k.put("name", "Mouth " + had);
            }
            mine.put("shape", sound).put("name", "Mouth " + sound);
        }
        return any;
    }

    private static void withRole(JSONObject n, String role, List<JSONObject> out) {
        if (role.equals(n.optString("role"))) out.add(n);
        for (JSONObject k : kids(n)) withRole(k, role, out);
    }

    /** The closed mouth: Neutral, else M, else the flattest. */
    static Mouth resting(List<Mouth> mouths) {
        for (String want : new String[]{"Neutral", "M"}) for (Mouth m : mouths) if (want.equals(m.sound)) return m;
        Mouth best = mouths.get(0);
        for (Mouth m : mouths) if (m.h < best.h) best = m;
        return best;
    }

    /** Where the mouth that is there sits: the drawing it rests on (an open drawing that shuts itself is closed near its top). */
    private static Spot over(JSONObject mouth, Pics pics) {
        JSONObject art = mouth;
        for (int depth = 0; depth < 6 && !"art".equals(art.optString("type", "art")); depth++) {
            JSONObject pk = art.optJSONObject("pick"), next = null;
            for (JSONObject k : kids(art)) if (next == null || (pk != null && pk.optString("rest").equals(k.optString("id")))) next = k;
            if (next == null) return null;
            art = next;
        }
        double[] b = tight(art, pics);
        if (b == null) return null;
        Spot s = new Spot();
        s.mouth = mouth;
        double sc = art.optDouble("sc", 1), w = b[2] - b[0], h = b[3] - b[1];
        s.w = w * (sc > 0 ? sc : 1);
        s.cx = (b[0] + b[2]) / 2 + art.optDouble("dx", 0);
        JSONObject shuts = art.optJSONObject("hinge") != null ? art.optJSONObject("hinge") : art.optJSONObject("squash");
        boolean open = shuts != null ? !"closed".equals(shuts.optString("rest", "open")) : h > w * 0.6;
        s.cy = b[1] + h * (open ? 0.28 : 0.5) + art.optDouble("dy", 0);
        return s;
    }

    /** Where a mouth would be on a head's drawing without one. */
    private static Spot guess(JSONObject view, double[] at, Pics pics) {
        double[] b = boxAll(view, pics), nose = null;
        if (b == null) return null;
        JSONObject n = firstWithRole(view, "nose");
        if (n != null) nose = boxAll(n, pics);
        double w = b[2] - b[0], h = b[3] - b[1], tx = at == null ? 0 : at[0], ty = at == null ? 0 : at[1];
        Spot s = new Spot();
        s.turn = tx;
        s.w = w * 0.3 * (1 - 0.45 * Math.abs(tx));
        s.cx = nose != null ? (nose[0] + nose[2]) / 2 : (b[0] + b[2]) / 2 + tx * w * 0.24;
        s.cy = nose != null ? Math.min(b[1] + h * 0.92, nose[3] + h * 0.1) : b[1] + h * (0.72 + 0.08 * ty);
        return s;
    }

    /** The painted part of one drawing (a layer may be mostly see-through). */
    private static double[] tight(JSONObject n, Pics pics) {
        String img = n.optString("img", "");
        if (img.isEmpty() || !pics.has(img)) return null;
        byte[] a = pics.alpha(img);
        int w = pics.w(img), h = pics.h(img), x0 = w, y0 = h, x1 = -1, y1 = -1;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if ((a[y * w + x] & 255) > 40) {
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            y0 = Math.min(y0, y);
            y1 = y;
        }
        if (x1 < 0) return null;
        double x = n.optDouble("x", 0), y = n.optDouble("y", 0);
        return new double[]{x + x0, y + y0, x + x1 + 1, y + y1 + 1};
    }

    private static double[] boxAll(JSONObject n, Pics pics) {
        if (n.optBoolean("hidden", false)) return null;
        if ("art".equals(n.optString("type", "art"))) {
            return tight(n, pics);
        }
        double[] all = null;
        List<JSONObject> ks = kids(n);
        if ("set".equals(n.optString("type")) && !ks.isEmpty()) {            // one of its drawings is on show
            JSONObject pk = n.optJSONObject("pick"), one = ks.get(0);
            for (JSONObject k : ks) if (pk != null && pk.optString("rest").equals(k.optString("id"))) one = k;
            ks = Arrays.asList(one);
        }
        for (JSONObject k : ks) {
            double[] b = boxAll(k, pics);
            if (b == null) continue;
            if (all == null) all = b;
            else all = new double[]{Math.min(all[0], b[0]), Math.min(all[1], b[1]), Math.max(all[2], b[2]), Math.max(all[3], b[3])};
        }
        return all;
    }

    /** The mouth as a set of drawings: itself, or a set round the one drawing it was (which keeps how it is drawn; the set takes its place in the character). */
    private static JSONObject asSet(JSONObject root, JSONObject mouth, Supplier<String> ids) throws JSONException {
        if ("set".equals(mouth.optString("type"))) return mouth;
        return wrap(root, mouth, "set", ids);
    }

    /** The head (or one angle of it) as a group a mouth can go into. */
    private static JSONObject asGroup(JSONObject root, JSONObject doc, JSONObject view, Supplier<String> ids) throws JSONException {
        if ("group".equals(view.optString("type"))) return view;
        String was = view.optString("id");
        JSONObject g = wrap(root, view, "group", ids);
        JSONArray fp = doc.optJSONArray("facePins");                          // a face pin holds on to the drawing its pin is in
        for (int i = 0; fp != null && i < fp.length(); i++) if (was.equals(fp.getJSONObject(i).optString("node"))) fp.getJSONObject(i).put("node", view.getString("id"));
        return g;
    }

    /** What belongs to the part and not to its drawing: it goes to the wrapper, with the id everything else knows the part by. */
    private static final String[] PART = {"role", "links", "attach", "at", "trig", "shape", "depth", "hidden", "zo", "free", "ride", "masks", "name"};

    private static JSONObject wrap(JSONObject root, JSONObject n, String type, Supplier<String> ids) throws JSONException {
        JSONObject par = PartOps.parent(root, n.optString("id"));
        JSONArray ks = par == null ? null : par.optJSONArray("kids");
        JSONObject out = new JSONObject().put("type", type).put("id", n.getString("id"));
        for (String k : PART) if (n.has(k)) {
            out.put(k, n.get(k));
            if (!k.equals("name")) n.remove(k);
        }
        if (n.has("pivot")) out.put("pivot", new JSONObject(n.getJSONObject("pivot").toString()));
        n.put("id", ids.get());
        out.put("kids", new JSONArray().put(n));
        for (int i = 0; ks != null && i < ks.length(); i++) if (ks.optJSONObject(i) == n) ks.put(i, out);
        return out;
    }

    /** Just behind the nose, or in front of everything (the first in a group is drawn in front). */
    private static void addBehindNose(JSONObject group, JSONObject set) throws JSONException {
        List<JSONObject> ks = kids(group);
        int at = 0;
        for (int i = 0; i < ks.size(); i++) if ("nose".equals(ks.get(i).optString("role"))) at = i + 1;
        ks.add(at, set);
        JSONArray out = new JSONArray();
        for (JSONObject k : ks) out.put(k);
        group.put("kids", out);
    }

    static List<JSONObject> kids(JSONObject n) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null) out.add(k.optJSONObject(i));
        return out;
    }

    static JSONObject firstWithRole(JSONObject n, String role) {
        if (role.equals(n.optString("role"))) return n;
        for (JSONObject k : kids(n)) {
            JSONObject q = firstWithRole(k, role);
            if (q != null) return q;
        }
        return null;
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
