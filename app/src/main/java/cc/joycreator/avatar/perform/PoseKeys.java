package cc.joycreator.avatar.perform;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Pose keys (AVA-j, the owner's decision of 12-10, "keys B"): poses dropped ON TOP of a take, the diamonds of the take card. A key
 * holds one of the character's poses from a moment of the take for a while, then the performance carries on. The take's lanes are
 * never written: a key is a layer over them, kept in the take as {@code keys} (AVA_FORMAT B4 addition):
 * <pre>  "keys": [ { "t": 1.2, "hold": 1, "kind": "g", "id": "&lt;button id&gt;", "pose": "&lt;stance id&gt;", "melt": 0.6, "name": "Sitting" },
 *            { "t": 3.0, "hold": 1, "kind": "mood", "id": "Cheery", "name": "Cheery" } ]</pre>
 * A {@code g} key presses a button for its hold (a stance's button lets the other stances go: the key's pose wins over the performed
 * one); the stance melts in and back out on its own spring ({@code time}, {@code bounce}), as when its button is pressed by hand. The
 * empty button id is Standing: every stance let go. A {@code mood} key melts the lids and brows to the mood and back over
 * {@link #BLEND}. {@code pose} and {@code melt} let a player with no springs (Studio's {@code TakeClock}) ease the stance itself.
 *
 * <p>Plain Java, headless: the room's recorder, Studio's clock and the tests use the same code.</p>
 */
public final class PoseKeys {
    private PoseKeys() {}

    /** How long a dropped pose holds before the performance carries on, seconds. */
    public static final double HOLD = 1.0;
    /** How long a mood key takes to melt in and back out, seconds (the take's own hand-over, as {@code TakeRecorder.FADE}). */
    public static final double BLEND = 0.25;
    public static final String BUTTON = "g", MOOD = "mood";
    /** The button id of the Standing key: every stance let go. */
    public static final String STANDING = "";

    /** One pose dropped on the take. */
    public static final class Key {
        public double t, hold = HOLD, melt;
        public String kind = BUTTON, id = "", pose, name = "";

        public static Key button(String trigId, String poseId, double melt, String name) {
            Key k = new Key();
            k.kind = BUTTON;
            k.id = trigId == null ? STANDING : trigId;
            k.pose = poseId;
            k.melt = melt;
            k.name = name == null ? "" : name;
            return k;
        }

        public static Key mood(String mood) {
            Key k = new Key();
            k.kind = MOOD;
            k.id = mood;
            k.name = mood;
            return k;
        }

        public Key copy() {
            Key k = new Key();
            k.t = t;
            k.hold = hold;
            k.melt = melt;
            k.kind = kind;
            k.id = id;
            k.pose = pose;
            k.name = name;
            return k;
        }

        public JSONObject toJson() throws JSONException {
            JSONObject j = new JSONObject().put("t", round3(t)).put("hold", round3(hold)).put("kind", kind).put("id", id).put("name", name);
            if (pose != null && !pose.isEmpty()) j.put("pose", pose);
            if (melt > 0) j.put("melt", round3(melt));
            return j;
        }

        /** A key from the file, or null when it is damaged (no time, a time or hold that is not a number, an unknown kind). */
        public static Key fromJson(JSONObject j) {
            if (j == null) return null;
            double t = j.optDouble("t", Double.NaN), hold = j.optDouble("hold", HOLD);
            String kind = j.optString("kind", BUTTON);
            if (Double.isNaN(t) || Double.isInfinite(t) || t < 0 || Double.isNaN(hold) || Double.isInfinite(hold) || hold <= 0) return null;
            if (!BUTTON.equals(kind) && !MOOD.equals(kind)) return null;
            if (MOOD.equals(kind) && !Moods.TABLE.containsKey(j.optString("id"))) return null;
            Key k = new Key();
            k.t = t;
            k.hold = Math.min(hold, 120);                                // (a take's longest pass)
            k.kind = kind;
            k.id = j.optString("id", STANDING);
            String p = j.optString("pose", "");
            k.pose = p.isEmpty() ? null : p;
            double m = j.optDouble("melt", 0);
            k.melt = Double.isNaN(m) || m < 0 ? 0 : Math.min(m, 10);
            k.name = j.optString("name", "");
            return k;
        }

        boolean same(Key o) {
            return o != null && t == o.t && hold == o.hold && melt == o.melt && kind.equals(o.kind) && id.equals(o.id)
                    && (pose == null ? o.pose == null : pose.equals(o.pose)) && name.equals(o.name);
        }
    }

    private static double round3(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    /**
     * Puts {@code k} among the keys in time order (after any at the same time); returns where it went. Its times are kept to the
     * millisecond, as the file keeps them, so a take read back from the file is the same take ({@link Take#sameAs}).
     */
    public static int insert(List<Key> keys, Key k) {
        k.t = round3(k.t);
        k.hold = Math.max(0.001, round3(k.hold));
        k.melt = round3(k.melt);
        int i = 0;
        while (i < keys.size() && keys.get(i).t <= k.t) i++;
        keys.add(i, k);
        return i;
    }

    /** Takes the key at {@code index} away; false when there is none there. */
    public static boolean remove(List<Key> keys, int index) {
        if (index < 0 || index >= keys.size()) return false;
        keys.remove(index);
        return true;
    }

    public static JSONArray toJson(List<Key> keys) throws JSONException {
        JSONArray a = new JSONArray();
        for (Key k : keys) a.put(k.toJson());
        return a;
    }

    /** Reads the keys of a take into {@code into}, in time order; damaged ones are left out. */
    public static void read(JSONArray a, List<Key> into) {
        for (int i = 0; a != null && i < a.length(); i++) {
            Key k = Key.fromJson(a.optJSONObject(i));
            if (k != null) insert(into, k);
        }
    }

    public static boolean same(List<Key> a, List<Key> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!a.get(i).same(b.get(i))) return false;
        return true;
    }

    /** True while a key holds its pose at {@code s} seconds (its melting back out is the performance's again). */
    public static boolean holds(Key k, double s) {
        return s >= k.t && s < k.t + k.hold;
    }

    /**
     * How much of a key's pose shows at {@code s}: 0 before it, rising over {@code ramp} seconds, 1 through its hold, falling over
     * {@code ramp} after it (a smooth step each way, so nothing snaps).
     */
    public static double weight(Key k, double s, double ramp) {
        double u = s - k.t;
        if (u < 0) return 0;
        double r = Math.max(1e-3, ramp);
        double w = u < r ? u / r : u <= k.hold ? 1 : 1 - (u - k.hold) / r;
        w = Math.max(0, Math.min(1, w));
        return w * w * (3 - 2 * w);
    }

    /** The last key holding its pose at {@code s} (its index), or -1: what the take card lights. */
    public static int showing(List<Key> keys, double s) {
        int hit = -1;
        for (int i = 0; i < keys.size(); i++) if (holds(keys.get(i), s)) hit = i;
        return hit;
    }

    /**
     * Lays the keys over a frame's signals at {@code s} seconds into the take.
     *
     * @param out         the frame's signals (the take's lanes under the live hands): changed in place
     * @param stanceTrigs the buttons that belong to stances (a stance key lets the others go); may be empty
     * @param poseWeights true where nothing eases stances from their buttons (Studio's clock): a stance key writes its stance's level
     *                    ({@code pose:<id>}) itself, melting over the stance's own time
     */
    public static void apply(List<Key> keys, double s, Map<String, Object> out, Collection<String> stanceTrigs, boolean poseWeights) {
        if (keys == null || keys.isEmpty()) return;
        for (Key k : keys) {
            if (BUTTON.equals(k.kind)) {
                if (poseWeights && k.pose != null) {
                    double w = weight(k, s, k.melt > 0 ? k.melt : 0.6);
                    if (w > 0) {
                        Object had = out.get("pose:" + k.pose);
                        double base = had instanceof Number ? ((Number) had).doubleValue() : 0;
                        out.put("pose:" + k.pose, Math.max(base, w));
                    }
                }
                if (!holds(k, s)) continue;
                boolean stance = STANDING.equals(k.id) || (stanceTrigs != null && stanceTrigs.contains(k.id));
                if (stance && stanceTrigs != null) for (String other : stanceTrigs) if (!other.equals(k.id)) out.put("g:" + other, 0.0);
                if (!STANDING.equals(k.id)) out.put("g:" + k.id, 1.0);
            } else if (MOOD.equals(k.kind)) {
                double[] m = Moods.TABLE.get(k.id);
                double w = m == null ? 0 : weight(k, s, BLEND);
                if (w <= 0) continue;
                blend(out, "lidUp", m[0], w);
                blend(out, "lidTilt", m[1], w);
                blend(out, "lidLow", m[2], w);
                blend(out, "browL", m[3], w);
                blend(out, "browR", m[3], w);
            }
        }
    }

    private static void blend(Map<String, Object> out, String lane, double to, double w) {
        Object had = out.get(lane);
        double from = had instanceof Number ? ((Number) had).doubleValue() : 0;
        out.put(lane, from + (to - from) * w);
    }

    /** The keys of a take from {@code fromSec} on, moved to start there (Studio's split keeps the right half's keys in place). */
    public static void sliceFrom(List<Key> keys, double fromSec, List<Key> into) {
        for (Key k : keys) {
            if (k.t + k.hold <= fromSec) continue;
            Key c = k.copy();
            if (c.t < fromSec) {
                c.hold -= fromSec - c.t;
                c.t = 0;
            } else c.t -= fromSec;
            into.add(c);
        }
    }
}
