package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The round shape, per layer (PARITY row 21; the pilot's al-cards.js {@code roundSection} and "On the round shape"):
 * a body can turn like a ball (Turns, Nods, turn right round), and any part inside a round shape is Stays put, Painted on
 * or Sticks out, with lies flat, stands off, keeps its shape and on the back. Plain data; the room wraps each call in one undo step.
 * Settings that only apply to one mode are dropped when the mode changes, so a stale value never steers the solver.
 */
public final class RoundShape {
    private RoundShape() {
    }

    // ── a body that turns like a ball ────────────────────────────────────────────────────────────

    /** The part's own switched-on ball, or null. */
    public static JSONObject own(JSONObject n) {
        JSONObject b = n.optJSONObject("ball");
        return b != null && b.optBoolean("on", true) ? b : null;
    }

    /**
     * Turns the part into a round thing: reuses its old ball, or fits one to {@code bounds} [x0, y0, x1, y1]
     * (Turns 50, Nods 30: a body turns less than a head). False when there is nothing to fit.
     */
    public static boolean makeOwn(JSONObject n, double[] bounds) throws JSONException {
        JSONObject b = n.optJSONObject("ball");
        if (b != null) {
            b.put("on", true);
            return true;
        }
        if (bounds == null) return false;
        n.put("ball", new JSONObject().put("cx", (bounds[0] + bounds[2]) / 2).put("cy", (bounds[1] + bounds[3]) / 2)
                .put("rx", Math.max(8, (bounds[2] - bounds[0]) / 2)).put("ry", Math.max(8, (bounds[3] - bounds[1]) / 2))
                .put("yaw", 50).put("pitch", 30));
        return true;
    }

    /** Switches the ball off or on; the ball is kept so a later "on" finds it again. */
    public static void setOwnOn(JSONObject n, boolean on) throws JSONException {
        JSONObject b = n.optJSONObject("ball");
        if (b != null) b.put("on", on);
    }

    /** "It can be turned right round": adds the Turn right round slider in Perform. */
    public static void setSpin(JSONObject n, boolean on) throws JSONException {
        JSONObject b = n.optJSONObject("ball");
        if (b == null) return;
        if (on) b.put("spin", true);
        else b.remove("spin");
    }

    // ── a part inside a round shape ──────────────────────────────────────────────────────────────

    /** The nearest round shape above this part (switched on), or null: only then does the card show "On the round shape". */
    public static JSONObject hostBall(JSONObject root, String id) {
        JSONObject p = PartOps.parentOf(root, id);
        while (p != null) {
            JSONObject b = own(p);
            if (b != null) return b;
            p = PartOps.parentOf(root, p.optString("id"));
        }
        return null;
    }

    /** "" Stays put, "on" Painted on, "out" Sticks out. */
    public static String wrap(JSONObject n) {
        String w = n.optString("wrap", "");
        return "on".equals(w) || "out".equals(w) ? w : "";
    }

    public static void setWrap(JSONObject n, String mode) throws JSONException {
        if (!"on".equals(mode) && !"out".equals(mode)) {
            n.remove("wrap");
            n.remove("flat");
            n.remove("keep");
            n.remove("lift");
            n.remove("back");
            return;
        }
        n.put("wrap", mode);
        if (!"out".equals(mode)) n.remove("flat");
        if (!"on".equals(mode)) n.remove("keep");
    }

    /** It lies flat against the head: only a part that sticks out. */
    public static void setFlat(JSONObject n, boolean on) throws JSONException {
        if (on && "out".equals(wrap(n))) n.put("flat", true);
        else n.remove("flat");
    }

    /** Stands off the surface, 0..50 percent. */
    public static void setLift(JSONObject n, int percent) throws JSONException {
        if (percent <= 0 || wrap(n).isEmpty()) n.remove("lift");
        else n.put("lift", Math.min(50, percent) / 100.0);
    }

    public static int lift(JSONObject n) {
        return (int) Math.round(n.optDouble("lift", 0) * 100);
    }

    /** Keeps its shape, 0..100 percent (a sticker .. never squashes): only a part that is painted on. Default 60. */
    public static void setKeep(JSONObject n, int percent) throws JSONException {
        if ("on".equals(wrap(n))) n.put("keep", Math.max(0, Math.min(100, percent)) / 100.0);
    }

    public static int keep(JSONObject n) {
        return (int) Math.round(n.optDouble("keep", 0.6) * 100);
    }

    /** It is on the back: comes into view when the character is turned right round. */
    public static void setBack(JSONObject n, boolean on) throws JSONException {
        if (on && !wrap(n).isEmpty()) n.put("back", true);
        else n.remove("back");
    }
}
