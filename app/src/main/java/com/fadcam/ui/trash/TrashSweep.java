package com.fadcam.ui.trash;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.JoyTrashBridge;
import com.fadcam.utils.TrashManager;
import com.fadcam.FLog;

/**
 * REB-TRASH (12-09): the Trash rule ("delete after N days") only ran when someone opened a Trash
 * screen, classic or Recently deleted, so someone who never opened it never saw anything expire.
 * This applies the SAME rule, through the same two calls the screens make
 * ({@code TrashSource.load}), in the background when the app starts, at most every {@link #EVERY}.
 * It deletes nothing the screens would not delete on their next open.
 */
public final class TrashSweep {

    private static final String TAG = "TrashSweep";
    private static final String PREFS = "trash_sweep";
    private static final String KEY_LAST = "last_ms";
    /** At most this often. */
    static final long EVERY = 6L * 60 * 60 * 1000;

    private TrashSweep() {}

    /** True when a sweep last run at {@code lastMs} (0 = never) is due at {@code nowMs}. */
    static boolean due(long lastMs, long nowMs) {
        return lastMs <= 0 || nowMs < lastMs || nowMs - lastMs >= EVERY;
    }

    /** Called once from the Application; returns at once, the work runs on the folder's IO thread. */
    public static void onAppStart(@NonNull Context context) {
        final Context app = context.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            try {
                SharedPreferences sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                long now = System.currentTimeMillis();
                if (!due(sp.getLong(KEY_LAST, 0), now)) return;
                int minutes = TrashPolicy.minutes(app);
                int gone = TrashManager.autoDeleteExpiredItems(app, minutes)
                        + JoyTrashBridge.autoDelete(app, minutes);
                sp.edit().putLong(KEY_LAST, now).apply();
                if (gone > 0) FLog.i(TAG, "Trash rule removed " + gone + " expired item(s) at app start");
            } catch (Exception e) {
                FLog.w(TAG, "app-start Trash sweep failed", e);
            }
        });
    }
}
