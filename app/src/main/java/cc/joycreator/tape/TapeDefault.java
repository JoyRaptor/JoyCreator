package cc.joycreator.tape;

import android.content.Context;
import android.preference.PreferenceManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** The tape settings a new project starts with, as the person chose them, as text ({@link TapeLook}). No other project follows them. */
public final class TapeDefault {
    /** Begins as the other tape settings do, and is kept with them. */
    private static final String KEY = "wave_viz_new_projects";

    private TapeDefault() {}

    /** Null = nobody chose, or it cannot be read: a project is made all the same. */
    @Nullable
    public static String get(@NonNull Context c) {
        try {
            return PreferenceManager.getDefaultSharedPreferences(c).getString(KEY, null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static void set(@NonNull Context c, @NonNull String look) {
        PreferenceManager.getDefaultSharedPreferences(c).edit().putString(KEY, look).apply();
    }
}
