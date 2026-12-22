package com.fadcam.fadrec.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.view.ContextThemeWrapper;

import com.fadcam.R;

/** The floating recorder's question boxes: the app's own pop-ups, but floating over whatever app is in front. */
final class OverlayBox {

    private OverlayBox() { }

    /** The app's theme, dark whatever the phone is set to: half of it followed a light phone, so words vanished into their box. */
    @NonNull
    static Context theme(@NonNull Context c) {
        ContextThemeWrapper t = new ContextThemeWrapper(c, R.style.Base_Theme_FadCam);
        Configuration dark = new Configuration();
        dark.fontScale = 0f;        // 0 = as it was; a new Configuration says 1
        dark.uiMode = Configuration.UI_MODE_NIGHT_YES
                | (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK);
        t.applyOverrideConfiguration(dark);
        return t;
    }

    static void floating(@Nullable Window w) {
        if (w == null) return;
        w.setType(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_SYSTEM_ALERT);
    }
}
