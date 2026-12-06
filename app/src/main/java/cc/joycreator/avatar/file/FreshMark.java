package cc.joycreator.avatar.file;

import android.content.Context;

import org.json.JSONObject;

/**
 * Whether a character in the folder has never been changed, so the room shows the pilot's faint "fresh" save dot when it opens
 * (al-app.js: a demo character that was never edited is 'fresh', not 'saved'). Checklist item 8.
 *
 * Two ways a file says so: the room saved it before any edit (Export writes the character to work from) and marked it with
 * {@code "fresh": true}; or it is a built-in character (its {@code "demo"} names one) whose drawing, stances and settings are still
 * those it ships with, which covers copies an older Export wrote without the mark.
 */
public final class FreshMark {
    public static final String KEY = "fresh";

    /** The parts of a character an edit can change; the save time, uid and the mark itself are left out. */
    private static final String[] CONTENT = {"name", "w", "h", "root", "poses", "triggers", "settings", "palettes", "pictures"};

    private FreshMark() {
    }

    /** Puts the mark on (or takes it off) the character about to be saved. */
    public static void set(org.json.JSONObject json, boolean fresh) {
        try {
            if (fresh) json.put(KEY, true);
            else json.remove(KEY);
        } catch (org.json.JSONException ignored) {
            // (a constant key and a boolean: cannot fail)
        }
    }

    /** True when {@code doc}, read from the folder, has never been changed. Reads the built-in copy, so call it off the main thread. */
    public static boolean of(Context c, CharacterDoc doc) {
        if (doc == null) return false;
        if (doc.json.optBoolean(KEY, false)) return true;
        String demo = doc.json.optString("demo", "");
        String asset = "topps".equals(demo) ? CharacterAssets.TOPPS : "pip".equals(demo) ? CharacterAssets.PIP : null;
        if (asset == null) return false;
        try {
            return sameContent(CharacterAssets.load(c, asset).json, doc.json);
        } catch (Exception e) {
            return false;
        }
    }

    /** Same drawing, stances, buttons, settings and colour sets (key order kept by the reader, so the texts compare). */
    static boolean sameContent(JSONObject shipped, JSONObject file) {
        for (String k : CONTENT) {
            Object a = shipped.opt(k), b = file.opt(k);
            if (a == null && b == null) continue;
            if (a == null || b == null || !a.toString().equals(b.toString())) return false;
        }
        return true;
    }
}
