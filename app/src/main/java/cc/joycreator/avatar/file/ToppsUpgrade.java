package cc.joycreator.avatar.file;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;

/**
 * TOPPS-1 (owner 12-18, "it only has that broken avatar version of Topps"): the app shipped Topps as the pilot had him on 11-19,
 * before the owner's own repair in the pilot (11-20/21: the all-fours stance with the shoulders and arms no longer behind the head,
 * the joints' turning points, the four-legged walk). The repaired Topps ships now. A copy of the OLD Topps that the room wrote into
 * the person's folder, and that was never changed, opens as the repaired one (the owner's rule: update a copy never edited); a copy
 * that was changed opens exactly as it was, and the built-in Topps stays beside it on every shelf. The file itself is not rewritten
 * here: the next save of that copy writes the repaired Topps with the person's changes.
 *
 * <p>The old Topps is known without shipping him twice: his pictures are the very same text as the new file's (same art), and
 * {@link #PREVIOUS} holds his three parts that differ ({@code root}, {@code settings}, {@code poses}).</p>
 *
 * <p>Pure Java (tools/jvm-harness/ToppsUpgradeTest).</p>
 */
public final class ToppsUpgrade {
    /** The old Topps's parts that differ from the shipped one (assets/avatar/). */
    public static final String PREVIOUS = "avatar/topps.previous.json";

    /** What a change to the character touches (as FreshMark): name, size, drawing, stances, buttons, settings, colours, pictures. */
    static final String[] CONTENT = {"name", "w", "h", "root", "poses", "triggers", "settings", "palettes", "pictures"};

    private ToppsUpgrade() {}

    /** The old Topps: the shipped one with the previous file's parts put back. */
    public static JSONObject previous(JSONObject shipped, JSONObject previousParts) throws JSONException {
        JSONObject old = Js.copy(shipped);
        for (Iterator<String> it = previousParts.keys(); it.hasNext(); ) {
            String k = it.next();
            if (isContent(k)) old.put(k, previousParts.get(k));
        }
        return old;
    }

    /** True when {@code file} is Topps as the old app shipped him, never changed (or marked fresh: the room saved him untouched). */
    public static boolean isOldUnchanged(JSONObject shipped, JSONObject previousParts, JSONObject file) throws JSONException {
        if (file == null || !"topps".equals(file.optString("demo", ""))) return false;
        if (sameContent(shipped, file)) return false;                     // already the shipped Topps
        if (file.optBoolean("fresh", false)) return true;               // FreshMark.KEY: saved by the room before any change
        return sameContent(previous(shipped, previousParts), file);
    }

    /**
     * The file with the shipped Topps's drawing, stances and settings in place of the old ones; everything else the file holds
     * (its uid, its save time, a take, the fresh mark) is kept.
     */
    public static JSONObject upgrade(JSONObject shipped, JSONObject file) throws JSONException {
        JSONObject out = Js.copy(file);
        for (String k : CONTENT) {
            if (shipped.has(k)) out.put(k, shipped.get(k));
            else out.remove(k);
        }
        if (shipped.has("pilot")) out.put("pilot", shipped.get("pilot"));
        return out;
    }

    /** Same drawing, stances, buttons, settings, colour sets and pictures, whatever the key order or number spelling. */
    static boolean sameContent(JSONObject a, JSONObject b) {
        for (String k : CONTENT) {
            Object x = a.opt(k), y = b.opt(k);
            if (x == null && y == null) continue;
            if (x == null || y == null || !Js.canonical(x).equals(Js.canonical(y))) return false;
        }
        return true;
    }

    private static boolean isContent(String k) {
        for (String c : CONTENT) if (c.equals(k)) return true;
        return false;
    }
}
