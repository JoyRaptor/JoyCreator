package com.fadcam.ui.faditor.markers;

import android.content.Context;

/** The colour the next bookmark gets: whichever was dropped last. A palette index, 0..3. */
public final class MarkColour {
    private static final String PREFS = "studio_marks";
    private static final String KEY = "last_colour";
    /** Green: what a drop from the ruler always used before this was remembered. */
    private static final int FIRST = 1;

    private MarkColour() { }

    public static int last(Context context) {
        int c = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, FIRST);
        return c >= 0 && c <= 3 ? c : FIRST;
    }

    public static void remember(Context context, int colour) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, colour).apply();
    }
}
