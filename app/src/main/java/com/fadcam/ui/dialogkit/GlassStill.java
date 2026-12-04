package com.fadcam.ui.dialogkit;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.BooleanSupplier;

/**
 * A quarter-size still of the app's screen, for a kit card's frosted glass (UI-DIALOGS §K). PixelCopy reads the
 * window as the screen shows it, video and GL surfaces included, which a software redraw cannot. The card stays
 * solid until the still lands, and stays solid if it never does: never a see-through card without blur.
 */
final class GlassStill {

    private GlassStill() { }

    private static final int SHRINK = 4;

    static void capture(@Nullable Activity a, @NonNull JoyDialogCard card, @NonNull BooleanSupplier stillWanted) {
        if (Build.VERSION.SDK_INT < 31 || a == null || a.getWindow() == null) return;
        View decor = a.getWindow().getDecorView();
        int w = decor.getWidth(), h = decor.getHeight();
        if (w <= 0 || h <= 0) return;
        try {
            Bitmap still = Bitmap.createBitmap(Math.max(1, w / SHRINK), Math.max(1, h / SHRINK), Bitmap.Config.ARGB_8888);
            int[] at = new int[2];
            decor.getLocationOnScreen(at);
            PixelCopy.request(a.getWindow(), still, result -> {
                if (result == PixelCopy.SUCCESS && stillWanted.getAsBoolean()) card.setBehind(still, SHRINK, at[0], at[1]);
            }, new Handler(Looper.getMainLooper()));
        } catch (RuntimeException | OutOfMemoryError ignored) {
            // The solid card stays.
        }
    }
}
