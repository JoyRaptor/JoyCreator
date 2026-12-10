package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The firsts Joybot shows off for (BOT5-d, owner's pick B6 of 12-10): your first drawing, first export and first project.
 * Each key counts once, ever. Reaching one marks it done and leaves it waiting until a Joybot is on screen to show off
 * ({@link JoybotShowOff}). Pure Java over a two-call store, so the PC checks it.
 */
public final class JoybotMilestones {
    private JoybotMilestones() {}

    public static final String FIRST_DRAWING = "first-drawing", FIRST_EXPORT = "first-export", FIRST_PROJECT = "first-project";

    /** Where it is remembered (SharedPreferences on the phone). Absent keys read as null. */
    public interface Store {
        @Nullable String get(@NonNull String key);
        void put(@NonNull String key, @Nullable String value);
    }

    static final String DONE = "done.", PENDING = "pending";

    /** Reached {@code key}: true the first time ever (it now waits to be shown off), false after that. */
    public static boolean reach(@NonNull Store s, @NonNull String key) {
        String k = clean(key);
        if (k.isEmpty() || s.get(DONE + k) != null) return false;
        s.put(DONE + k, "1");
        String p = s.get(PENDING);
        s.put(PENDING, p == null || p.isEmpty() ? k : p + "," + k);
        return true;
    }

    /** The oldest milestone waiting to be shown off, taken off the list; null when none waits. */
    @Nullable
    public static String take(@NonNull Store s) {
        String p = s.get(PENDING);
        if (p == null || p.isEmpty()) return null;
        int c = p.indexOf(',');
        s.put(PENDING, c < 0 ? null : p.substring(c + 1));
        return c < 0 ? p : p.substring(0, c);
    }

    /** Put {@code key} back at the front of the waiting list (taken, but he could not show off just then). */
    public static void putBack(@NonNull Store s, @NonNull String key) {
        String p = s.get(PENDING), k = clean(key);
        if (k.isEmpty()) return;
        s.put(PENDING, p == null || p.isEmpty() ? k : k + "," + p);
    }

    /** Take {@code key} off the waiting list (it was shown off as it happened). */
    public static void shown(@NonNull Store s, @NonNull String key) {
        String p = s.get(PENDING), k = clean(key);
        if (p == null || p.isEmpty()) return;
        StringBuilder b = new StringBuilder();
        for (String x : p.split(",")) {
            if (x.isEmpty() || x.equals(k)) continue;
            if (b.length() > 0) b.append(',');
            b.append(x);
        }
        s.put(PENDING, b.length() == 0 ? null : b.toString());
    }

    /** Keys are words with dashes: no commas, no spaces. */
    @NonNull
    static String clean(@NonNull String key) {
        return key.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9._-]", "-");
    }
}
