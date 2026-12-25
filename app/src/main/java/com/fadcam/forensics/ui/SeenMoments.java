package com.fadcam.forensics.ui;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;

/**
 * Which of Detect's moments were already looked at. Everything found before the gallery first kept count is seen, so
 * nobody comes back to a wall of dots.
 */
final class SeenMoments {

    private static final String SINCE = "since";

    private final SharedPreferences prefs;
    private long since;

    SeenMoments(@NonNull Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("detect_seen", Context.MODE_PRIVATE);
        since = prefs.getLong(SINCE, -1L);
        if (since < 0) allSeen();
    }

    boolean isNew(@NonNull ForensicsSnapshotWithMedia r) {
        return r.eventUid != null && !r.eventUid.isEmpty() && r.capturedEpochMs > since && !prefs.contains(r.eventUid);
    }

    void seen(@Nullable String moment) {
        if (moment != null && !moment.isEmpty()) prefs.edit().putBoolean(moment, true).apply();
    }

    void allSeen() {
        since = System.currentTimeMillis();
        prefs.edit().clear().putLong(SINCE, since).apply();
    }
}
