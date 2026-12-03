package cc.joycreator.avatar.file;

import cc.joycreator.avatar.solve.Pics;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Eyelids made by code (the pilot's {@code AL.addLids}, {@code removeLids}, {@code lidMode} in al-autorig.js): every eye gets an upper and a
 * lower lid with no art. Mode "cut": invisible lids that hide the eye where they sit, so what is painted underneath shows (right for a
 * pupil painted onto a face). Mode "drawn": skin-coloured lids kept inside the white of the eye (the default when there is a white).
 * Pure Java: the lid pictures are made as pixels here and stored by a {@link Store}; the solver already moves them (Frame, {@code lid}).
 */
public final class Lids {
    private Lids() {
    }

    /** Where the lid pictures go, and the skin colour it can read from the character's drawings. */
    public interface Store {
        /** Keeps a made picture ({@code argb} row by row, w*h) and returns the id the nodes use for it. */
        String put(int w, int h, int[] argb, String name);

        /** RGBA of a drawing at a pixel of that drawing, or null when out of it. */
        int[] rgba(String img, int x, int y);
    }

    private static int idN = 0;

    private static String id(String p) {
        return p + Long.toString(System.nanoTime() % 1000000007L, 36) + (idN++);
    }

    // ── queries ──

    private static void collect(JSONObject n, String role, List<JSONObject> out) {
        if (role.equals(n.optString("role", ""))) out.add(n);
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null) collect(k.optJSONObject(i), role, out);
    }

    /** Every lid of the character, upper ones then lower ones. */
    public static List<JSONObject> all(JSONObject root) {
        List<JSONObject> l = new ArrayList<>();
        collect(root, "lidU", l);
        collect(root, "lidL", l);
        return l;
    }

    public static boolean has(JSONObject root) {
        return !all(root).isEmpty();
    }

    /** "cut" (invisible), "drawn", or null when the character has no lids. */
    public static String mode(JSONObject root) {
        List<JSONObject> l = all(root);
        if (l.isEmpty()) return null;
        return l.get(0).optBoolean("maskOnly", false) ? "cut" : "drawn";
    }

    public static boolean hasWhite(JSONObject root) {
        List<JSONObject> l = new ArrayList<>();
        collect(root, "eyeball", l);
        return !l.isEmpty();
    }

    // ── remove ──

    private static void removeMade(JSONObject n) {
        JSONArray k = n.optJSONArray("kids");
        if (k == null) return;
        JSONArray keep = new JSONArray();
        for (int i = 0; i < k.length(); i++) {
            JSONObject c = k.optJSONObject(i);
            if (c == null) continue;
            String r = c.optString("role", "");
            if (("lidU".equals(r) || "lidL".equals(r)) && c.optBoolean("made", false)) continue;
            removeMade(c);
            keep.put(c);
        }
        if (keep.length() != k.length()) try {
            n.put("kids", keep);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void ids(JSONObject n, java.util.Set<String> out) {
        out.add(n.optString("id", ""));
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null) ids(k.optJSONObject(i), out);
    }

    private static void prune(JSONObject n, java.util.Set<String> live) throws JSONException {
        JSONArray cl = n.optJSONArray("clips");
        if (cl != null) {
            JSONArray keep = new JSONArray();
            for (int i = 0; i < cl.length(); i++) if (cl.optJSONObject(i) != null && live.contains(cl.optJSONObject(i).optString("by", ""))) keep.put(cl.optJSONObject(i));
            if (keep.length() == 0) n.remove("clips");
            else n.put("clips", keep);
        }
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null) prune(k.optJSONObject(i), live);
    }

    /** Takes the made lids off every eye and the clips that pointed at them. */
    public static void remove(JSONObject root) throws JSONException {
        removeMade(root);
        java.util.Set<String> live = new java.util.HashSet<>();
        ids(root, live);
        prune(root, live);
    }

    // ── the lid picture ──

    /** The pilot's {@code lidPicture}: a lid shape with a sagging curved edge; with a colour, a darker line along the edge. */
    public static int[] picture(int w, int h, boolean upper, int[] colour) {
        int[] px = new int[w * h];
        double sag = h * 0.22;
        int fill = colour == null ? 0xFFFFFFFF : 0xFF000000 | colour[0] << 16 | colour[1] << 8 | colour[2];
        int line = colour == null ? 0 : 0xFF000000 | (int) Math.round(colour[0] * 0.45) << 16 | (int) Math.round(colour[1] * 0.4) << 8 | (int) Math.round(colour[2] * 0.42);
        double lw = Math.max(1.5, h * 0.05);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double t = (x + 0.5) / w, curve = 4 * t * (1 - t);        // 0 at the sides, 1 in the middle
                // the pilot's quadratic curve: ends at h - sag (sag for the lower), control point 0.9 sag beyond; its middle sits 0.95 sag off the ends
                double edge;
                edge = upper ? (h - sag) + curve * sag * 0.95 : sag - curve * sag * 0.95;
                boolean in = upper ? y + 0.5 <= edge : y + 0.5 >= edge;
                if (!in) continue;
                px[y * w + x] = fill;
                if (colour != null && Math.abs(y + 0.5 - edge) <= lw / 2) px[y * w + x] = line;
            }
        }
        return px;
    }

    // ── add ──

    private static double[] boundsOf(JSONObject n, Pics pics) {
        double[] b = null;
        if ("art".equals(n.optString("type", ""))) {
            String img = n.optString("img", "");
            if (!img.isEmpty() && pics.has(img)) {
                double x = n.optDouble("x", 0), y = n.optDouble("y", 0);
                b = new double[]{x, y, x + pics.w(img), y + pics.h(img)};
            }
        }
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject c = k.optJSONObject(i);
            if (c == null) continue;
            double[] q = boundsOf(c, pics);
            if (q == null) continue;
            b = b == null ? q : new double[]{Math.min(b[0], q[0]), Math.min(b[1], q[1]), Math.max(b[2], q[2]), Math.max(b[3], q[3])};
        }
        return b;
    }

    private static JSONObject firstRole(JSONObject n, String role) {
        List<JSONObject> l = new ArrayList<>();
        collect(n, role, l);
        return l.isEmpty() ? null : l.get(0);
    }

    private static void eyes(JSONObject n, List<JSONObject> out) {
        String r = n.optString("role", "");
        if (("eyeL".equals(r) || "eyeR".equals(r)) && !n.optBoolean("hidden", false)) out.add(n);
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null) eyes(k.optJSONObject(i), out);
    }

    /** The colour of whatever is painted just above an eye (the first opaque drawing there that is not part of the eye): the lid is made of it. */
    private static int[] skinAbove(JSONObject scope, JSONObject eye, double x, double y, Store st, Pics pics) {
        java.util.Set<String> skip = new java.util.HashSet<>();
        ids(eye, skip);
        int[][] hit = {null};
        skin(scope, skip, x, y, st, hit);
        return hit[0] != null ? hit[0] : new int[]{217, 160, 116};
    }

    private static void skin(JSONObject n, java.util.Set<String> skip, double x, double y, Store st, int[][] hit) {
        if (hit[0] != null || skip.contains(n.optString("id", "")) || n.optBoolean("hidden", false)) return;
        if ("art".equals(n.optString("type", ""))) {
            int[] p = st.rgba(n.optString("img", ""), (int) Math.floor(x - n.optDouble("x", 0)), (int) Math.floor(y - n.optDouble("y", 0)));
            if (p != null && p[3] > 200) hit[0] = new int[]{p[0], p[1], p[2]};
        }
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null) skin(k.optJSONObject(i), skip, x, y, st, hit);
    }

    private static JSONObject lid(boolean upper, double[] b, double cx, double cy, double gap, int[] colour, int sign, String side, JSONObject ball, Store st) throws JSONException {
        double w = b[2] - b[0], h = b[3] - b[1];
        int W = (int) Math.max(4, Math.round(w * 2.3)), H = (int) Math.max(4, Math.round(h * (upper ? 1.7 : 1.1)));
        String img = st.put(W, H, picture(W, H, upper, colour), upper ? "Upper lid" : "Lower lid");
        double sag = H * 0.22;
        JSONObject n = new JSONObject().put("id", id("n")).put("name", upper ? "Upper lid" : "Lower lid").put("type", "art").put("role", upper ? "lidU" : "lidL")
                .put("made", true).put("side", side).put("img", img).put("x", cx - W / 2.0).put("y", upper ? b[1] - gap - H : b[3] + gap - sag * 0.05)
                .put("pivot", new JSONObject().put("x", cx).put("y", cy))
                .put("lid", new JSONObject().put("kind", upper ? "upper" : "lower").put("travel", upper ? h + gap + sag : h * 0.62 + gap).put("tilt", 24).put("sign", sign));
        if (colour != null && ball != null) n.put("clips", new JSONArray().put(new JSONObject().put("by", ball.optString("id", ""))));
        else n.put("maskOnly", true);
        return n;
    }

    /**
     * Gives every eye an upper and a lower lid (replacing any made ones). {@code mode} null picks drawn when there is a white of the eye.
     * Returns how many eyes got lids.
     */
    public static int add(JSONObject root, Pics pics, Store st, String mode) throws JSONException {
        remove(root);
        JSONObject head = firstRole(root, "head");
        List<JSONObject> scopes = new ArrayList<>();
        if (head != null && "set".equals(head.optString("type", ""))) {
            JSONArray k = head.optJSONArray("kids");
            for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null && "group".equals(k.optJSONObject(i).optString("type", ""))) scopes.add(k.optJSONObject(i));
        } else scopes.add(head != null ? head : root);
        double chW = root.optDouble("w", 0);
        int made = 0;
        for (JSONObject scope : scopes) {
            JSONObject face = firstRole(scope, "face");
            double[] fb = boundsOf(face != null ? face : scope, pics);
            double faceCx = fb != null ? (fb[0] + fb[2]) / 2 : chW / 2;
            List<JSONObject> eyeList = new ArrayList<>();
            eyes(scope, eyeList);
            List<JSONObject> real = new ArrayList<>();
            for (JSONObject e : eyeList) if (!"art".equals(e.optString("type", ""))) real.add(e);
            JSONObject nose = firstRole(scope, "nose");
            double[] nb = nose == null ? null : boundsOf(nose, pics);
            for (JSONObject eye : real) {
                double[] q = boundsOf(eye, pics);
                double cxe = q == null ? 0 : (q[0] + q[2]) / 2;
                int sg;
                if (real.size() >= 2) {
                    JSONObject other = real.get(0) == eye ? real.get(1) : real.get(0);
                    double[] oq = boundsOf(other, pics);
                    sg = cxe <= (oq == null ? 0 : (oq[0] + oq[2]) / 2) ? 1 : -1;
                } else sg = cxe < (nb != null ? (nb[0] + nb[2]) / 2 : faceCx) ? 1 : -1;
                if (eye.optBoolean("lidFlip", false)) sg = -sg;
                JSONArray kids = eye.optJSONArray("kids");
                if (kids == null) continue;
                List<JSONObject> open = new ArrayList<>();
                double[] b = null;
                for (int i = 0; i < kids.length(); i++) {
                    JSONObject k = kids.optJSONObject(i);
                    if (k == null || "closed".equals(k.optString("blink", "")) || "lidU".equals(k.optString("role")) || "lidL".equals(k.optString("role"))
                            || "mouth".equals(k.optString("role")) || k.optBoolean("hidden", false)) continue;
                    open.add(k);
                    double[] kb = boundsOf(k, pics);
                    if (kb != null) b = b == null ? kb : new double[]{Math.min(b[0], kb[0]), Math.min(b[1], kb[1]), Math.max(b[2], kb[2]), Math.max(b[3], kb[3])};
                }
                if (b == null) continue;
                double w = b[2] - b[0], h = b[3] - b[1], cx = (b[0] + b[2]) / 2, cy = (b[1] + b[3]) / 2, gap = Math.max(1.5, h * 0.12);
                JSONObject ball = null;
                for (int i = 0; i < kids.length(); i++) if (kids.optJSONObject(i) != null && "eyeball".equals(kids.optJSONObject(i).optString("role"))) { ball = kids.optJSONObject(i); break; }
                boolean drawn = ("drawn".equals(mode) || mode == null && ball != null) && ball != null;
                int[] colour = drawn ? skinAbove(scope, eye, cx, b[1] - h * 0.45, st, pics) : null;
                String side = "eyeR".equals(eye.optString("role")) ? "R" : "L";
                JSONObject up = lid(true, b, cx, cy, gap, colour, sg, side, ball, st), low = lid(false, b, cx, cy, gap, colour, sg, side, ball, st);
                JSONArray nk = new JSONArray().put(up).put(low);
                for (int i = 0; i < kids.length(); i++) nk.put(kids.get(i));
                eye.put("kids", nk);
                if (!drawn) for (JSONObject k : open) {
                    JSONArray cl = k.optJSONArray("clips");
                    JSONArray c2 = new JSONArray();
                    for (int i = 0; cl != null && i < cl.length(); i++) c2.put(cl.get(i));
                    c2.put(new JSONObject().put("by", up.optString("id")).put("cut", true)).put(new JSONObject().put("by", low.optString("id")).put("cut", true));
                    k.put("clips", c2);
                }
                made++;
            }
        }
        return made;
    }

    /** Tilt reach for every lid (degrees, the upper lids'). */
    public static void setTilt(JSONObject root, double deg) throws JSONException {
        for (JSONObject l : all(root)) if (l.optJSONObject("lid") != null) l.getJSONObject("lid").put("tilt", deg);
    }

    /** Cheek reach as a percent of each lower lid's first reach (the pilot keeps the first as {@code base}). */
    public static void setCheek(JSONObject root, double pct) throws JSONException {
        for (JSONObject l : all(root)) {
            JSONObject d = l.optJSONObject("lid");
            if (d == null || !"lower".equals(d.optString("kind"))) continue;
            if (!d.has("base")) d.put("base", d.optDouble("travel", 0));
            d.put("travel", d.optDouble("base") * pct / 100);
        }
    }

    public static double cheekPct(JSONObject root) {
        for (JSONObject l : all(root)) {
            JSONObject d = l.optJSONObject("lid");
            if (d != null && "lower".equals(d.optString("kind"))) return Math.round(d.optDouble("travel", 0) / Math.max(1, d.optDouble("base", d.optDouble("travel", 0))) * 100);
        }
        return 100;
    }

    public static double tilt(JSONObject root) {
        for (JSONObject l : all(root)) {
            JSONObject d = l.optJSONObject("lid");
            if (d != null && "upper".equals(d.optString("kind"))) return d.optDouble("tilt", 24);
        }
        return 24;
    }

    /** Turns one eye's tilt the other way at this angle (the pilot's "tilt the other way"). */
    public static void flip(JSONObject eye) throws JSONException {
        eye.put("lidFlip", !eye.optBoolean("lidFlip", false));
        JSONArray k = eye.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject d = k.optJSONObject(i) == null ? null : k.optJSONObject(i).optJSONObject("lid");
            if (d != null) d.put("sign", -d.optDouble("sign", 1));
        }
    }
}
