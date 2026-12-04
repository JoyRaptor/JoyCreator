package cc.joycreator.avatar.file;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * A stream of copies (PARITY row 20), from the pilot's al-cards.js: one drawing (or loop) sent out as several copies, each at a
 * different moment of the same short life: hover rings, bubbles, sparks, steam. Stored on the part as
 * <pre>  emit: { on, n, life, dx, dy, s0, s1, fade, spin, sway }</pre>
 * The solver ({@code Frame.stream}) already draws it; these are the edits, each meant to run inside ONE undo step, and the ranges
 * the sliders hold to. Pure Java.
 */
public final class Stream {
    private Stream() {
    }

    /** {min, max, step, start} per knob, as the pilot's sliders. s0, s1 and fade are fractions (the slider shows percent). */
    private static double[] range(String key) {
        switch (key) {
            case "n": return new double[]{1, 16, 1, 4};
            case "life": return new double[]{0.3, 6, 0.1, 1.4};
            case "dx": return new double[]{-300, 300, 5, 0};
            case "dy": return new double[]{-300, 300, 5, -60};
            case "s0": return new double[]{0.1, 3, 0.05, 0.6};
            case "s1": return new double[]{0.1, 3, 0.05, 1.3};
            case "fade": return new double[]{0.02, 1, 0.01, 0.4};
            case "spin": return new double[]{-360, 360, 15, 0};
            case "sway": return new double[]{0, 40, 1, 0};
            default: throw new IllegalArgumentException("not a stream knob: " + key);
        }
    }

    public static double min(String key) {
        return range(key)[0];
    }

    public static double max(String key) {
        return range(key)[1];
    }

    public static double step(String key) {
        return range(key)[2];
    }

    public static boolean isOn(JSONObject node) {
        JSONObject e = node.optJSONObject("emit");
        return e != null && e.optBoolean("on", true);
    }

    /** Start a stream (the pilot's starting values), or bring an earlier one back as it was left. */
    public static void turnOn(JSONObject node) throws JSONException {
        JSONObject e = node.optJSONObject("emit");
        if (e != null) {
            e.put("on", true);
            return;
        }
        e = new JSONObject();
        for (String k : new String[]{"n", "life", "dx", "dy", "s0", "s1", "fade"}) e.put(k, range(k)[3]);
        node.put("emit", e);
    }

    /** Stop it; the knobs stay for next time. */
    public static void turnOff(JSONObject node) throws JSONException {
        JSONObject e = node.optJSONObject("emit");
        if (e != null) e.put("on", false);
    }

    /** One knob, held to its range and step. */
    public static void set(JSONObject node, String key, double v) throws JSONException {
        double[] r = range(key);
        JSONObject e = node.optJSONObject("emit");
        if (e == null) throw new IllegalStateException("no stream on this part");
        double s = Math.round(v / r[2]) * r[2];
        s = Math.round(s * 1000) / 1000.0;
        e.put(key, Math.max(r[0], Math.min(r[1], s)));
    }

    public static double get(JSONObject node, String key) {
        double[] r = range(key);
        JSONObject e = node.optJSONObject("emit");
        return e == null ? r[3] : e.optDouble(key, r[3]);
    }

    public static String driftWords(double dy) {
        return dy < 0 ? "up " + Math.round(-dy) : dy > 0 ? "down " + Math.round(dy) : "stays";
    }

    public static String sideWords(double dx) {
        return dx < 0 ? "left " + Math.round(-dx) : dx > 0 ? "right " + Math.round(dx) : "stays";
    }

    public static String swayWords(double px) {
        return px > 0 ? Math.round(px) + " px" : "no";
    }

    /** Only a set that plays its drawings as a loop can start each copy on the first frame. */
    public static boolean canLoopOnce(JSONObject node) {
        JSONObject p = node.optJSONObject("pick");
        return "set".equals(node.optString("type")) && p != null && "cycle".equals(p.optString("by"));
    }

    public static boolean loopOnce(JSONObject node) {
        JSONObject p = node.optJSONObject("pick");
        return p != null && p.optBoolean("life");
    }

    public static void setLoopOnce(JSONObject node, boolean on) throws JSONException {
        JSONObject p = node.optJSONObject("pick");
        if (p == null) return;
        if (on) p.put("life", true);
        else p.remove("life");
    }
}
