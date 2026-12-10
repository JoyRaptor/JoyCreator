package com.fadcam.ui.capture;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.SharedPreferencesManager;

/**
 * Which screen tab 0 shows: Joy Creator's own Capture screen (the default since REB-CAM step 2, 12-10) or the
 * classic camera home, kept selectable in Settings &gt; Video player while the new one proves itself (keep the old
 * behaviour selectable). The classic path keeps its screen-recording twin (FadRecHomeFragment).
 */
public final class CaptureChoice {

    public static final String KEY = "capture_use_classic";

    private CaptureChoice() {}

    public static boolean classic(@NonNull Context c) {
        return SharedPreferencesManager.getInstance(c).sharedPreferences.getBoolean(KEY, false);
    }

    public static void setClassic(@NonNull Context c, boolean on) {
        SharedPreferencesManager.getInstance(c).sharedPreferences.edit().putBoolean(KEY, on).apply();
    }
}
