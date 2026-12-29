package com.fadcam.utils;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;

import androidx.annotation.NonNull;

/** Watches, and phones that need a lighter hand. A phone that will not say counts as an ordinary one. */
public final class RuntimeCompat {

    private RuntimeCompat() { }

    public static boolean isWatchDevice(@NonNull Context c) {
        try {
            return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The watch's pages: also for a small round watch that does not call itself one, where the phone's pages do not fit. */
    public static boolean shouldUseWatchUi(@NonNull Context c) {
        if (isWatchDevice(c)) return true;
        Configuration now = c.getResources().getConfiguration();
        return (now.uiMode & Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_WATCH || now.isScreenRound()
                && (within(now.smallestScreenWidthDp, 280) || within(now.screenWidthDp, 300) || within(now.screenHeightDp, 320));
    }

    /** Android writes 0 for a size it does not know. */
    private static boolean within(int dp, int most) { return dp > 0 && dp <= most; }

    public static boolean isLowRamDevice(@NonNull Context c) {
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            return am != null && am.isLowRamDevice();
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static boolean shouldUseSafeMediaProbe(@NonNull Context c) { return needsCare(c); }

    public static boolean shouldUseSafeMotionAnalysis(@NonNull Context c) { return needsCare(c); }

    private static boolean needsCare(Context c) { return Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q || isWatchDevice(c) || isLowRamDevice(c); }
}
