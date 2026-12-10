package com.fadcam.ui.faditor.roomsend;

import android.content.Context;

import androidx.annotation.NonNull;

/**
 * Where each project's playhead was when Studio last left it (FX1-c, owner's pick C4 12-10: a title sent from TextLab
 * lands "at its playhead"). Studio writes it on pause; a send reads it. Kept apart from the project file on purpose: it
 * is where you were, not part of the work, so it never marks a project changed.
 */
public final class LastPlayhead {
    private LastPlayhead() { }

    private static final String PREFS = "studio_last_playhead";

    public static void put(@NonNull Context c, @NonNull String projectId, long ms) {
        c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(projectId, Math.max(0L, ms)).apply();
    }

    /** The saved playhead, or 0 when Studio never left this project open. */
    public static long get(@NonNull Context c, @NonNull String projectId) {
        return Math.max(0L, c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(projectId, 0L));
    }
}
