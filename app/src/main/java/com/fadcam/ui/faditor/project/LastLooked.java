package com.fadcam.ui.faditor.project;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * When a project was last left without a change (STU-opensaves). Its file and its time stay as they are then, but the lists go
 * by what was last in hand, looked at or worked on. Kept apart from the project and on this phone only, like {@code LastPlayhead}:
 * it is where you were, not part of the work.
 */
final class LastLooked {
    private LastLooked() { }

    private static final String PREFS = "studio_last_looked";

    private static SharedPreferences notes(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static void put(@NonNull Context c, @NonNull String projectId, long at) {
        SharedPreferences p = notes(c);
        if (p != null) p.edit().putLong(projectId, at).apply();
    }

    static long get(@NonNull Context c, @NonNull String projectId) {
        SharedPreferences p = notes(c);
        return p == null ? 0 : p.getLong(projectId, 0);
    }

    static void forget(@NonNull Context c, @NonNull String projectId) {
        SharedPreferences p = notes(c);
        if (p != null && p.contains(projectId)) p.edit().remove(projectId).apply();
    }
}