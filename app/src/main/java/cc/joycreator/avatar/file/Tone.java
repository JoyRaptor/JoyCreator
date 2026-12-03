package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Colour sets (PARITY row 14), from the pilot's al-tone.js: a set is a short lookup, "this colour becomes that colour", by hue.
 * <pre>
 *   palettes: [{ id, name, trig, time, soft, blotch, stops: [{ from, to, sat, val, width }] }]
 * </pre>
 * {@code from}/{@code to} are hues in degrees, {@code sat}/{@code val} how much more colour and how much lighter (1 = the same),
 * {@code width} how far either side of {@code from} the stop reaches. Each set has a button in {@code triggers}. The shader and
 * the solver already read all this; here are the edits (each is meant to run inside ONE undo step) and the colours of pictures.
 * Pure Java: the phone hands pictures in as ARGB pixel arrays.
 */
public final class Tone {
    private Tone() {
    }

    public static final int MAX_STOPS = 8;
    private static final String[] NAMES = {"red", "orange", "yellow", "lime", "green", "teal", "cyan", "sky", "blue", "violet", "magenta", "pink"};

    private static double clamp(double v, double a, double b) {
        return v < a ? a : v > b ? b : v;
    }

    private static double wrap(double h) {
        return ((h % 360) + 360) % 360;
    }

    /** {hue 0..360, saturation 0..1, value 0..1} of an ARGB colour. */
    public static double[] hsv(int argb) {
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), d = mx - mn;
        double h = 0;
        if (d > 0) {
            if (mx == r) h = ((g - b) / (double) d) % 6;
            else if (mx == g) h = (b - r) / (double) d + 2;
            else h = (r - g) / (double) d + 4;
            h *= 60;
            if (h < 0) h += 360;
        }
        return new double[]{h, mx == 0 ? 0 : d / (double) mx, mx / 255.0};
    }

    /** The pilot's names for a hue, for the Becomes slider. */
    public static String hueName(double h) {
        return NAMES[(int) Math.round(wrap(h) / 30) % 12];
    }

    private static double hdist(double a, double b) {
        double d = Math.abs(a - b) % 360;
        return d > 180 ? 360 - d : d;
    }

    // ── edits ────────────────────────────────────────────────────────────────────────────────────

    public static JSONObject find(JSONObject doc, String id) {
        JSONArray ps = doc.optJSONArray("palettes");
        for (int i = 0; ps != null && i < ps.length(); i++) {
            JSONObject p = ps.optJSONObject(i);
            if (p != null && p.optString("id").equals(id)) return p;
        }
        return null;
    }

    private static String fresh(JSONArray list, String prefix, Random rnd) {
        while (true) {
            String id = prefix + Integer.toString(rnd.nextInt(1 << 24), 36);
            boolean used = false;
            for (int i = 0; list != null && i < list.length(); i++) if (id.equals(list.optJSONObject(i).optString("id"))) used = true;
            if (!used) return id;
        }
    }

    /** Adds a set and its button ("Add by hand": no stops; "From a picture": the found ones). */
    public static JSONObject add(JSONObject doc, String name, JSONArray stops, Random rnd) throws JSONException {
        if (!doc.has("triggers")) doc.put("triggers", new JSONArray());
        if (!doc.has("palettes")) doc.put("palettes", new JSONArray());
        JSONObject t = new JSONObject().put("id", fresh(doc.getJSONArray("triggers"), "t", rnd)).put("name", name);
        JSONObject p = new JSONObject().put("id", fresh(doc.getJSONArray("palettes"), "c", rnd)).put("name", name).put("trig", t.getString("id"))
                .put("time", 0.9).put("soft", 0.22).put("blotch", 0.12).put("stops", stops == null ? new JSONArray() : stops);
        doc.getJSONArray("triggers").put(t);
        doc.getJSONArray("palettes").put(p);
        return p;
    }

    /** Takes the set and its button away (an Undo brings both back). */
    public static void remove(JSONObject doc, String id) throws JSONException {
        JSONObject p = find(doc, id);
        if (p == null) return;
        doc.put("palettes", without(doc.optJSONArray("palettes"), id));
        doc.put("triggers", without(doc.optJSONArray("triggers"), p.optString("trig")));
    }

    private static JSONArray without(JSONArray a, String id) throws JSONException {
        JSONArray o = new JSONArray();
        for (int i = 0; a != null && i < a.length(); i++) if (!id.equals(a.optJSONObject(i).optString("id"))) o.put(a.get(i));
        return o;
    }

    /** The set and its button carry one name. */
    public static void rename(JSONObject doc, String id, String name) throws JSONException {
        JSONObject p = find(doc, id);
        if (p == null) return;
        p.put("name", name);
        JSONArray ts = doc.optJSONArray("triggers");
        for (int i = 0; ts != null && i < ts.length(); i++) if (ts.optJSONObject(i).optString("id").equals(p.optString("trig"))) ts.optJSONObject(i).put("name", name);
    }

    /** "Another colour" / "Pick on the picture": a colour of this hue joins, and turns to the opposite until told otherwise. False when the set is full. */
    public static boolean addStop(JSONObject p, double hue) throws JSONException {
        JSONArray ss = p.optJSONArray("stops");
        if (ss == null) p.put("stops", ss = new JSONArray());
        if (ss.length() >= MAX_STOPS) return false;
        ss.put(new JSONObject().put("from", (int) Math.round(wrap(hue))).put("to", (int) Math.round(wrap(hue + 180))).put("sat", 1).put("val", 1).put("width", 30));
        return true;
    }

    public static void removeStop(JSONObject p, int index) {
        JSONArray ss = p.optJSONArray("stops");
        if (ss != null && index >= 0 && index < ss.length()) ss.remove(index);
    }

    /** One number of one colour, held to the pilot's slider range: from/to wrap round the wheel, width 8..90, sat 0.3..2, val 0.5..1.6. */
    public static void setStop(JSONObject stop, String key, double v) throws JSONException {
        switch (key) {
            case "from":
            case "to":
                stop.put(key, (int) Math.round(wrap(v)));
                break;
            case "width":
                stop.put(key, (int) Math.round(clamp(v, 8, 90)));
                break;
            case "sat":
                stop.put(key, Math.round(clamp(v, 0.3, 2.0) * 100) / 100.0);
                break;
            case "val":
                stop.put(key, Math.round(clamp(v, 0.5, 1.6) * 100) / 100.0);
                break;
            default:
                throw new JSONException("unknown colour setting " + key);
        }
    }

    /** How it arrives: "time" 0.1..4 s, "soft" 0.02..1, "blotch" 0..0.4. */
    public static void setTiming(JSONObject p, String key, double v) throws JSONException {
        switch (key) {
            case "time":
                p.put(key, Math.round(clamp(v, 0.1, 4) * 10) / 10.0);
                break;
            case "soft":
                p.put(key, Math.round(clamp(v, 0.02, 1) * 100) / 100.0);
                break;
            case "blotch":
                p.put(key, Math.round(clamp(v, 0, 0.4) * 100) / 100.0);
                break;
            default:
                throw new JSONException("unknown timing " + key);
        }
    }

    /** Which way the change crosses the character, degrees in steps of 15 (the set's own default is 25). */
    public static void setSweep(JSONObject doc, double deg) throws JSONException {
        JSONObject s = doc.optJSONObject("settings");
        if (s == null) doc.put("settings", s = new JSONObject());
        s.put("toneDir", (int) (Math.round(clamp(deg, 0, 345) / 15) * 15));
    }

    /** On a part's card: "Keeps its own colours". */
    public static void keepsColours(JSONObject node, boolean on) throws JSONException {
        if (on) node.put("noTone", true);
        else node.remove("noTone");
    }

    // ── the colours of pictures ──────────────────────────────────────────────────────────────────

    private static final class Hist {
        final double[] n = new double[72], s = new double[72], v = new double[72];
        double all;

        void add(int[] px, int step) {
            for (int i = 0; i < px.length; i += step) {
                int c = px[i];
                if (((c >>> 24) & 255) < 128) continue;
                double[] q = hsv(c);
                if (q[1] < 0.16 || q[2] < 0.14) continue;                      // greys and blacks are not a colour to change
                if (q[1] < 0.2 && q[2] > 0.9) continue;                        // a near-white background
                double w = q[1] * q[2];
                int bn = (int) Math.floor(q[0] / 5) % 72;
                n[bn] += w;
                s[bn] += q[1] * w;
                v[bn] += q[2] * w;
                all += w;
            }
        }
    }

    private static List<double[]> peaks(Hist H) {
        double[] sm = new double[72], K = {1, 2, 3, 2, 1};
        for (int i = 0; i < 72; i++) for (int k = -2; k <= 2; k++) sm[i] += H.n[(i + k + 72) % 72] * K[k + 2];
        List<double[]> list = new ArrayList<>();
        for (int i = 0; i < 72; i++) {
            if (sm[i] <= 0 || sm[i] < sm[(i + 71) % 72] || sm[i] <= sm[(i + 1) % 72]) continue;
            double m = 0, s = 0, v = 0, hx = 0, hy = 0;
            for (int k = -3; k <= 3; k++) {
                int j = (i + k + 72) % 72;
                double w = H.n[j];
                m += w;
                s += H.s[j];
                v += H.v[j];
                hx += Math.cos((j * 5 + 2.5) * Math.PI / 180) * w;
                hy += Math.sin((j * 5 + 2.5) * Math.PI / 180) * w;
            }
            if (m > H.all * 0.004) list.add(new double[]{(Math.atan2(hy, hx) * 180 / Math.PI + 360) % 360, m, s / m, v / m});
        }
        list.sort((a, b) -> Double.compare(b[1], a[1]));
        List<double[]> keep = new ArrayList<>();
        for (double[] p : list) {
            boolean near = false;
            for (double[] q : keep) if (hdist(q[0], p[0]) < 24) near = true;
            if (keep.size() < 6 && !near) keep.add(p);
        }
        return keep;
    }

    /** The main colours of some pictures together, biggest first: each {hue, weight, saturation, value}. Sampled every 2nd pixel. */
    public static List<double[]> peaks(List<int[]> pictures) {
        Hist h = new Hist();
        for (int[] px : pictures) h.add(px, 2);
        return peaks(h);
    }

    /**
     * "From a picture": the main colours of the art and of the picture are found, biggest first, and paired off (the pilot's way
     * where the two cannot be laid over each other). A colour that would stay as it is needs no stop. At most eight stops.
     */
    public static JSONArray fromPictures(List<int[]> art, int[] picture) throws JSONException {
        List<double[]> A = peaks(art), B = peaks(java.util.Collections.singletonList(picture));
        JSONArray stops = new JSONArray();
        for (int idx = 0; idx < A.size() && idx < B.size(); idx++) {
            double[] pk = A.get(idx), to = B.get(idx);
            double sat = to[2] / Math.max(0.05, pk[2]), val = to[3] / Math.max(0.05, pk[3]), near = 90;
            for (double[] q : A) if (q != pk) near = Math.min(near, hdist(q[0], pk[0]));
            if (hdist(to[0], pk[0]) < 6 && Math.abs(sat - 1) < 0.12 && Math.abs(val - 1) < 0.12) continue;
            stops.put(new JSONObject().put("from", (int) Math.round(pk[0])).put("to", (int) Math.round(to[0]))
                    .put("sat", Math.round(clamp(sat, 0.6, 1.7) * 100) / 100.0).put("val", Math.round(clamp(val, 0.7, 1.4) * 100) / 100.0)
                    .put("width", (int) Math.round(clamp(near, 14, 60))));
        }
        while (stops.length() > MAX_STOPS) stops.remove(stops.length() - 1);
        return stops;
    }
}
