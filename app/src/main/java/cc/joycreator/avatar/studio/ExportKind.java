package cc.joycreator.avatar.studio;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * What Export and Share make, in the switch's order, and the one made last. A video opens first, because that is what a friend can
 * watch; the editable copy, which only Joy Creator opens, is one tap away (12-23). Whatever was made last opens first next time,
 * for a character and a scene alike.
 */
public final class ExportKind {
    public static final int VIDEO = 0, FRAME = 1, FILE = 2;
    public static final String PREFS = "avatar_export", LAST = "last_kind";
    private static final String[] NAMES = {"video", "frame", "file"};       // (kept by name: the order may change)

    private ExportKind() {}

    public static int last(Context c) {
        String s = prefs(c).getString(LAST, NAMES[VIDEO]);
        for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(s)) return i;
        return VIDEO;
    }

    public static void made(Context c, int kind) {
        prefs(c).edit().putString(LAST, NAMES[kind]).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
