package com.fadcam.ui.livepage;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.utils.StorageInfoCache;

import java.util.function.LongConsumer;

/** How many bytes are free where films are saved. */
public final class FreeRoom {

    private FreeRoom() { }

    /** Tells what was last known at once, and what is true now as soon as it is measured. Main thread. */
    public static void ask(@NonNull Context c, @NonNull LongConsumer tell) {
        StorageInfoCache.StorageInfo known = StorageInfoCache.getCachedStorageInfo();
        if (known != null) tell.accept(known.availableBytes);
        Context app = c.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            StorageInfoCache.StorageInfo now = StorageInfoCache.calculateAndCacheStorageInfo(app, SharedPreferencesManager.getInstance(app));
            if (now != null) main.post(() -> tell.accept(now.availableBytes));
        }, "free-room").start();
    }
}
