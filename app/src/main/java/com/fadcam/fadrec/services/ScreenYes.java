package com.fadcam.fadrec.services;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.fadrec.MediaProjectionHelper;

/**
 * The person's yes to Android's "start recording?", for as long as it lasts. Between two takes it can rest with nothing to
 * draw on ("Stay ready to record"): from Android 14 on that is the only way not to be asked again. All on one thread.
 */
final class ScreenYes {
    private static final String TAG = "ScreenYes";

    private final Context context;
    private final Handler h;
    private final Runnable takenBack;
    @Nullable private MediaProjection screen;
    @Nullable private VirtualDisplay resting;
    @Nullable private MediaProjection.Callback ears;

    /** @param takenBack Android or the person ended it */
    ScreenYes(@NonNull Context context, @NonNull Handler h, @NonNull Runnable takenBack) {
        this.context = context;
        this.h = h;
        this.takenBack = takenBack;
    }

    /** The one that is there, or the one that came with {@code asked}; null when there is none. */
    @Nullable MediaProjection get(@NonNull Intent asked) {
        if (screen != null) return screen;
        int answer = asked.getIntExtra("resultCode", Activity.RESULT_CANCELED);
        Intent yes = asked.getParcelableExtra("permissionData");
        MediaProjectionManager m = context.getSystemService(MediaProjectionManager.class);
        MediaProjection s = null;
        try {
            if (answer == Activity.RESULT_OK && m != null) s = m.getMediaProjection(answer, yes == null ? asked : yes);
            if (s != null) {
                final MediaProjection mine = s;
                ears = new MediaProjection.Callback() {
                    @Override public void onStop() {
                        if (screen != mine) return;
                        FLog.i(TAG, "taken back");
                        lose();
                        takenBack.run();
                    }
                };
                s.registerCallback(ears, h);
            }
        } catch (RuntimeException e) {
            FLog.e(TAG, "Android does not hand over the screen", e);
            s = null;
        }
        if (s == null) MediaProjectionHelper.clearGrant();
        return screen = s;
    }

    boolean there() { return screen != null; }

    /** The next take goes on with {@code display}. */
    void rest(@NonNull VirtualDisplay display) {
        resting = display;
        MediaProjectionHelper.setReady(true);
    }

    /** What the last take left, for the one that begins. */
    @Nullable VirtualDisplay wake() {
        MediaProjectionHelper.setReady(false);
        VirtualDisplay d = resting;
        resting = null;
        return d;
    }

    private void lose() {
        VirtualDisplay d = wake();
        if (d != null) d.release();
        MediaProjectionHelper.clearGrant();
        screen = null;
        ears = null;
    }

    /** Ours to end, and no withdrawal: up to Android 13 the same yes serves the next take too. */
    void end() {
        VirtualDisplay d = wake();
        if (d != null) d.release();
        MediaProjection s = screen;
        MediaProjection.Callback e = ears;
        screen = null;
        ears = null;
        if (s == null) return;
        try {
            if (e != null) s.unregisterCallback(e);
            s.stop();
        } catch (RuntimeException x) {
            FLog.w(TAG, "it did not end well", x);
        }
    }
}
