package com.fadcam.ui.window;

import android.app.Activity;
import android.app.Application;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * NO PALE STRIP UNDER A CARD. A window that fills the screen and does not say it looks after the phone's own bars gets
 * them painted by the phone, in the phone's colour: black on a stock Android, near white (242) on the Note 9, across the
 * bottom of a black app. A theme cannot say it for a pop-up ({@code windowDrawsSystemBarBackgrounds} is ignored on a
 * floating window), so every pop-up that fills the screen calls {@link #clear}: the bars go clear and what is behind the
 * card, already dimmed, carries on to the edge. Screens made with an old Android theme are caught by {@link #install}.
 */
public final class DarkBars {

    private DarkBars() { }

    /** Clear bars with light marks on them. Call once the window has its content. */
    public static void clear(@Nullable Window w) {
        if (w == null) return;
        w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION | WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);   // or Android lays its own veil there
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(w, w.getDecorView());
        bars.setAppearanceLightNavigationBars(false);
        bars.setAppearanceLightStatusBars(false);
    }

    /** Any screen of ours whose theme leaves the bars to the phone (the see-through ones that only ask something). */
    public static void install(@NonNull Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(@NonNull Activity a) {
                Window w = a.getWindow();
                if (w == null || w.peekDecorView() == null) return;
                if ((w.getAttributes().flags & WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS) == 0) clear(w);
            }
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
            @Override public void onActivityResumed(@NonNull Activity a) { }
            @Override public void onActivityPaused(@NonNull Activity a) { }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }
}
