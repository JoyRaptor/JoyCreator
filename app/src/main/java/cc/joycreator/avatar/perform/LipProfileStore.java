package cc.joycreator.avatar.perform;

import android.content.Context;

/** Where the person's lip calibration is kept: the app's own settings (it is about a voice, not a character). */
public final class LipProfileStore {
    private static final String FILE = "avatar_lip", KEY = "profile";

    private LipProfileStore() {}

    /** The saved profile, or null when none was made (or the saved text is not a profile): the standard lips. */
    public static LipProfile load(Context c) {
        return LipProfile.fromJson(c.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null));
    }

    public static void save(Context c, LipProfile p) {
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, p.toJson()).apply();
    }

    /** Back to the standard lips. */
    public static void clear(Context c) {
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove(KEY).apply();
    }
}
