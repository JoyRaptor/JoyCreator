package com.fadcam.forensics.ui;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.fadcam.SharedPreferencesManager;

/** How Detect's wall looks, as the person set it in Detect's menu. */
final class WallLook {

    /** Library cards; only pictures, close together; or paper prints on a string. */
    enum Look { CARDS, PICTURES, PINBOARD }

    static final int MOST_ACROSS = 5;

    // These three are older than this class: whoever had chosen the pinboard keeps it.
    private static final String PINBOARD = "forensics_pinboard_look", CLIP = "forensics_gallery_clip_style", TAPE = "forensics_gallery_tape_style";
    private static final String LOOK = "detect_wall_look", ACROSS = "detect_wall_across", BY_MONTH = "detect_wall_by_month";

    Look look = Look.CARDS;
    int across = 2;
    boolean byMonth, covered, redClip, wholeTape;

    @NonNull static WallLook read(@NonNull Context c) {
        SharedPreferencesManager all = SharedPreferencesManager.getInstance(c);
        SharedPreferences p = all.sharedPreferences;
        WallLook w = new WallLook();
        String look = p.getString(LOOK, p.getBoolean(PINBOARD, false) ? Look.PINBOARD.name() : "");
        for (Look l : Look.values()) if (l.name().equals(look)) w.look = l;
        w.across = Math.max(1, Math.min(MOST_ACROSS, p.getInt(ACROSS, 2)));
        w.byMonth = p.getBoolean(BY_MONTH, false);
        w.covered = all.isLabHideThumbnailsEnabled();
        w.redClip = "red".equals(p.getString(CLIP, ""));
        w.wholeTape = "classic".equals(p.getString(TAPE, ""));
        return w;
    }

    void keep(@NonNull Context c) {
        SharedPreferencesManager all = SharedPreferencesManager.getInstance(c);
        all.sharedPreferences.edit().putString(LOOK, look.name()).putBoolean(PINBOARD, look == Look.PINBOARD)
                .putInt(ACROSS, across).putBoolean(BY_MONTH, byMonth)
                .putString(CLIP, redClip ? "red" : "black").putString(TAPE, wholeTape ? "classic" : "torn").apply();
        all.setLabHideThumbnailsEnabled(covered);
    }

    /** Cards across on a wall this wide. */
    int across(int widthDp) {
        return onAWall(across, widthDp);
    }

    /** What a choice of {@code n} comes to: just that on any phone held upright, more on a wide window. The menu names it so. */
    static int onAWall(int n, int widthDp) {
        return widthDp < 600 ? n : Math.max(n, Math.round(n * widthDp / 411f));
    }
}
