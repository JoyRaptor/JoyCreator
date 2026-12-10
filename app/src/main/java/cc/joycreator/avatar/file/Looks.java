package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Saved looks (AVA-j, the owner's decision of 12-10, "looks A"): the character as it is now, kept under a name in its own file and
 * put back with one tap. A look is {@code { id, name, hidden: [node ids], picks: { set id: drawing id }, on: [button ids], mood }} in
 * the character's {@code looks} list (AVA_FORMAT addition):
 * <ul>
 * <li>{@code hidden}: every layer hidden by its eye;</li>
 * <li>{@code picks}: which drawing each set with a usual look shows ({@code pick.by} "default"; a mouth, a turn or a viseme set is
 *     driven and left alone);</li>
 * <li>{@code on}: the buttons that are on (a stance, a colour set, an alternative look), and {@code mood}: the face's mood.</li>
 * </ul>
 * The layers and drawings are the file's and change in one named undo step ({@link #wear}); the buttons and the mood are the
 * performance's and are set live by the room ({@link #onButtons}, {@link #mood}).
 *
 * <p>Plain Java on the character's JSON: the room wraps each change in one named undo step.</p>
 */
public final class Looks {
    private Looks() {}

    public static JSONArray list(JSONObject doc) {
        JSONArray a = doc.optJSONArray("looks");
        return a == null ? new JSONArray() : a;
    }

    public static JSONObject find(JSONObject doc, String id) {
        JSONArray a = list(doc);
        for (int i = 0; i < a.length(); i++) {
            JSONObject l = a.optJSONObject(i);
            if (l != null && id.equals(l.optString("id"))) return l;
        }
        return null;
    }

    /** "Look 1", "Look 2", ...: the first not yet used by a look of this character. */
    public static String nextName(JSONObject doc, String base) {
        for (int n = 1; ; n++) {
            String name = base + " " + n;
            if (!named(doc, name)) return name;
        }
    }

    private static boolean named(JSONObject doc, String name) {
        JSONArray a = list(doc);
        for (int i = 0; i < a.length(); i++) {
            JSONObject l = a.optJSONObject(i);
            if (l != null && name.equalsIgnoreCase(l.optString("name"))) return true;
        }
        return false;
    }

    /** The character as it is now, as a look named {@code name} (not yet added). */
    public static JSONObject capture(JSONObject doc, String name, Collection<String> buttonsOn, String mood) throws JSONException {
        JSONArray hidden = new JSONArray();
        JSONObject picks = new JSONObject();
        JSONObject root = doc.optJSONObject("root");
        if (root != null) walk(root, hidden, picks, 0);
        JSONArray on = new JSONArray();
        Set<String> known = triggerIds(doc);
        if (buttonsOn != null) for (String b : buttonsOn) if (known.contains(b)) on.put(b);
        JSONObject l = new JSONObject().put("id", "look" + Integer.toString(new Random().nextInt(Integer.MAX_VALUE), 36)).put("name", name)
                .put("hidden", hidden).put("picks", picks).put("on", on);
        if (mood != null && !mood.isEmpty()) l.put("mood", mood);
        return l;
    }

    private static void walk(JSONObject n, JSONArray hidden, JSONObject picks, int depth) throws JSONException {
        if (depth > 40) return;
        String id = n.optString("id", "");
        if (n.optBoolean("hidden", false) && !id.isEmpty()) hidden.put(id);
        JSONObject pick = n.optJSONObject("pick");
        if (pick != null && usual(pick) && !pick.optString("rest", "").isEmpty() && !id.isEmpty()) picks.put(id, pick.optString("rest"));
        JSONArray kids = n.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) {
            JSONObject k = kids.optJSONObject(i);
            if (k != null) walk(k, hidden, picks, depth + 1);
        }
    }

    /** A set whose shown drawing is chosen by hand (its usual look), not driven by the mouth, the turn or a viseme. */
    private static boolean usual(JSONObject pick) {
        String by = pick.optString("by", "default");
        return by.isEmpty() || "default".equals(by);
    }

    private static Set<String> triggerIds(JSONObject doc) {
        Set<String> ids = new LinkedHashSet<>();
        JSONArray tr = doc.optJSONArray("triggers");
        for (int i = 0; tr != null && i < tr.length(); i++) {
            JSONObject t = tr.optJSONObject(i);
            if (t != null && !t.optString("id").isEmpty()) ids.add(t.optString("id"));
        }
        return ids;
    }

    /** Adds a captured look to the character's list (last). */
    public static void add(JSONObject doc, JSONObject look) throws JSONException {
        JSONArray a = doc.optJSONArray("looks");
        if (a == null) doc.put("looks", a = new JSONArray());
        a.put(look);
    }

    /** Takes a look off the list; false when it is not there. */
    public static boolean remove(JSONObject doc, String id) throws JSONException {
        JSONArray a = list(doc), kept = new JSONArray();
        boolean gone = false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject l = a.optJSONObject(i);
            if (l != null && id.equals(l.optString("id"))) gone = true;
            else kept.put(a.get(i));
        }
        if (!gone) return false;
        if (kept.length() == 0) doc.remove("looks");
        else doc.put("looks", kept);
        return true;
    }

    public static boolean rename(JSONObject doc, String id, String name) throws JSONException {
        JSONObject l = find(doc, id);
        if (l == null || name == null || name.trim().isEmpty()) return false;
        l.put("name", name.trim());
        return true;
    }

    /**
     * Puts the look's layers and drawings on the character: a layer is hidden exactly when the look hid it (a layer made since is
     * shown), each listed set shows its drawing again (one that is gone is skipped). The file's half of wearing a look.
     */
    public static void wear(JSONObject doc, JSONObject look) throws JSONException {
        Set<String> hide = new LinkedHashSet<>();
        JSONArray h = look.optJSONArray("hidden");
        for (int i = 0; h != null && i < h.length(); i++) hide.add(h.optString(i));
        JSONObject picks = look.optJSONObject("picks");
        JSONObject root = doc.optJSONObject("root");
        if (root != null) put(root, hide, picks == null ? new JSONObject() : picks, 0);
    }

    private static void put(JSONObject n, Set<String> hide, JSONObject picks, int depth) throws JSONException {
        if (depth > 40) return;
        String id = n.optString("id", "");
        if (depth > 0) {                                                      // (the root has no eye)
            if (hide.contains(id)) n.put("hidden", true);
            else n.remove("hidden");
        }
        String want = picks.optString(id, "");
        JSONObject pick = n.optJSONObject("pick");
        if (!want.isEmpty() && pick != null && usual(pick) && hasKid(n, want)) pick.put("rest", want);
        JSONArray kids = n.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) {
            JSONObject k = kids.optJSONObject(i);
            if (k != null) put(k, hide, picks, depth + 1);
        }
    }

    private static boolean hasKid(JSONObject set, String kidId) {
        JSONArray kids = set.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) {
            JSONObject k = kids.optJSONObject(i);
            if (k != null && kidId.equals(k.optString("id"))) return true;
        }
        return false;
    }

    /** The buttons the look has on, among the character's buttons now (one removed since is dropped). */
    public static List<String> onButtons(JSONObject doc, JSONObject look) {
        List<String> out = new ArrayList<>();
        Set<String> known = triggerIds(doc);
        JSONArray on = look.optJSONArray("on");
        for (int i = 0; on != null && i < on.length(); i++) if (known.contains(on.optString(i))) out.add(on.optString(i));
        return out;
    }

    /** The look's mood, or null when it keeps none. */
    public static String mood(JSONObject look) {
        String m = look.optString("mood", "");
        return m.isEmpty() ? null : m;
    }

    /** True when the character shows this look now (its layers, drawings, buttons and mood): its card is ringed. */
    public static boolean wearing(JSONObject doc, JSONObject look, Collection<String> buttonsOn, String mood) {
        try {
            JSONObject now = capture(doc, "", buttonsOn, mood);
            return sameSet(now.optJSONArray("hidden"), look.optJSONArray("hidden"))
                    && samePicks(now.optJSONObject("picks"), look.optJSONObject("picks"))
                    && sameSet(now.optJSONArray("on"), new JSONArray(onButtons(doc, look)))
                    && String.valueOf(mood(now)).equals(String.valueOf(mood(look)));
        } catch (JSONException e) {
            return false;
        }
    }

    private static boolean samePicks(JSONObject a, JSONObject b) {
        java.util.Map<String, String> x = new java.util.HashMap<>(), y = new java.util.HashMap<>();
        for (String k : Js.keys(a)) x.put(k, a.optString(k));
        for (String k : Js.keys(b)) y.put(k, b.optString(k));
        return x.equals(y);
    }

    private static boolean sameSet(JSONArray a, JSONArray b) {
        Set<String> x = new LinkedHashSet<>(), y = new LinkedHashSet<>();
        for (int i = 0; a != null && i < a.length(); i++) x.add(a.optString(i));
        for (int i = 0; b != null && i < b.length(); i++) y.add(b.optString(i));
        return x.equals(y);
    }

    // ── wearing as ONE undo step, the live half included ─────────────────────────────────────────────

    /** The performance's half of how the character looks: the buttons on and the mood. */
    public static final class Live {
        public final List<String> on;
        public final String mood;

        public Live(Collection<String> on, String mood) {
            this.on = new ArrayList<>(on == null ? java.util.Collections.<String>emptyList() : on);
            this.mood = mood;
        }
    }

    /**
     * Which wear step the file is at: {@code doc.wornLook = {look, step}} (AVA_FORMAT addition: the look worn last). Wearing writes a
     * new step token inside the same undo step as the layers and drawings, so Undo and Redo move the file between tokens and
     * {@link Ledger} puts the buttons and mood back with them.
     */
    public static String wornStep(JSONObject doc) {
        JSONObject w = doc.optJSONObject("wornLook");
        String s = w == null ? "" : w.optString("step", "");
        return s.isEmpty() ? null : s;
    }

    /** Wears the look's layers and drawings and marks the wear step (all inside the room's one undo step). */
    public static void wearStep(JSONObject doc, JSONObject look, String token) throws JSONException {
        wear(doc, look);
        doc.put("wornLook", new JSONObject().put("look", look.optString("id")).put("step", token));
    }

    /**
     * The live half of each wear step this session: the buttons and mood before it and after it. When the file's wear step changes
     * (an undo or a redo of a wear), {@link #changed} says which live state to put back, so one press of Undo takes a worn look off
     * whole: layers, drawings, buttons and mood.
     */
    public static final class Ledger {
        private final java.util.Map<String, Object[]> steps = new java.util.HashMap<>();   // token -> {previous token, before, after}
        private String seen;
        private int n;

        /** A new wear step from {@code prev} (the file's step before it); it becomes the one seen. Returns its token. */
        public String record(String prev, Live before, Live after) {
            String token = "w" + Long.toString(System.nanoTime(), 36) + (n++);
            steps.put(token, new Object[]{prev, before, after});
            seen = token;
            return token;
        }

        /** The wear step was refused: back to {@code prev}. */
        public void refused(String prev) {
            seen = prev;
        }

        /** The file is now at wear step {@code cur}: the live state to put back (an undo or a redo of a wear), or null. */
        public Live changed(String cur) {
            if (same(cur, seen)) return null;
            Live out = null;
            Object[] was = seen == null ? null : steps.get(seen);
            Object[] now = cur == null ? null : steps.get(cur);
            if (was != null && same(cur, (String) was[0])) out = (Live) was[1];          // the wear seen was undone
            else if (now != null && same((String) now[0], seen)) out = (Live) now[2];   // a wear was redone
            seen = cur;
            return out;
        }

        private static boolean same(String a, String b) {
            return a == null ? b == null : a.equals(b);
        }
    }
}
