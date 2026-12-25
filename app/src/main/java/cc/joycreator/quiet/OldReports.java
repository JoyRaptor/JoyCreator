package cc.joycreator.quiet;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.google.android.datatransport.runtime.TransportRuntime;

import java.io.File;

/**
 * Usage reports that an older version of the app still had waiting on the phone are deleted, once. The part that sent them
 * is taken out in the manifest (TransportBackendDiscovery), so nothing would ever collect them.
 */
public final class OldReports {
    private static final String PREFS = "old_reports", LEFT = "tries_left";

    private OldReports() {}

    /** Returns at once; a failure is quiet, and another start tries again ({@link StoredReports#TRIES} in all). */
    public static void onAppStart(@NonNull Context context) {
        Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                clear(app);
            } catch (RuntimeException | LinkageError quiet) {
                // the reports lie there unsent; nothing of the app needs them gone
            }
        }, "old-reports").start();
    }

    /** @return false when the library was up already: its store may be open, so this start leaves it alone */
    static boolean clear(@NonNull Context app) {
        SharedPreferences sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int left = sp.getInt(LEFT, StoredReports.TRIES);
        if (left <= 0) return true;
        // The library makes itself under this same lock, and opens its store only after: a detector started this moment
        // waits for the few file deletions here, and one started before is seen.
        synchronized (TransportRuntime.class) {
            if (up()) return false;
            StoredReports.clear(app.getDatabasePath(StoredReports.STORE).getParentFile(), left, File::delete,
                    n -> sp.edit().putInt(LEFT, n).commit());
            return true;
        }
    }

    private static boolean up() {
        try {
            TransportRuntime.getInstance();
            return true;
        } catch (IllegalStateException notYet) {
            return false;
        }
    }
}
