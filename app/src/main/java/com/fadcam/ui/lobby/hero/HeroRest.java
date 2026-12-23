package com.fadcam.ui.lobby.hero;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.PowerManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** The phone's battery saver, for the examples in the lobby's box: they rest while it is on ({@link HeroDemo#moves}). */
public final class HeroRest {

    @Nullable private BroadcastReceiver watch;

    public static boolean batterySaver(@NonNull Context c) {
        PowerManager p = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return p != null && p.isPowerSaveMode();
    }

    /** Calls {@code changed} on the main thread when it is switched on or off, until {@link #unwatch}. */
    public void watch(@NonNull Context c, @NonNull Runnable changed) {
        if (watch != null) return;
        watch = new BroadcastReceiver() {
            @Override public void onReceive(Context x, Intent i) { changed.run(); }
        };
        androidx.core.content.ContextCompat.registerReceiver(c.getApplicationContext(), watch,
                new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    public void unwatch(@NonNull Context c) {
        if (watch == null) return;
        try { c.getApplicationContext().unregisterReceiver(watch); } catch (IllegalArgumentException ignored) { }
        watch = null;
    }
}
