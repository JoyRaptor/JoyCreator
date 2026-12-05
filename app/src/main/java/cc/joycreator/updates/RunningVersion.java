package cc.joycreator.updates;

import android.content.Context;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;

import com.fadcam.FLog;

/** The version name the package manager reports for this install; empty when it reports none. */
final class RunningVersion {

    private static final String TAG = "RunningVersion";

    private RunningVersion() { }

    @NonNull
    static String of(@NonNull Context c) {
        try {
            String name = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            return name == null ? "" : name;
        } catch (PackageManager.NameNotFoundException e) {
            FLog.w(TAG, "No package information", e);
            return "";
        }
    }
}
