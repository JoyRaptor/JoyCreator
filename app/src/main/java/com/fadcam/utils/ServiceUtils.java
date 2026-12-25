package com.fadcam.utils;

import android.app.ActivityManager;
import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.FLog;

import java.util.List;

/** Whether one of the app's own services is at work: Android still tells an app about its own. */
public final class ServiceUtils {

    private ServiceUtils() { }

    public static boolean isServiceRunning(@NonNull Context c, @NonNull Class<?> service) {
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningServiceInfo> all = am == null ? null : am.getRunningServices(Integer.MAX_VALUE);
            if (all != null) {
                for (ActivityManager.RunningServiceInfo s : all) if (service.getName().equals(s.service.getClassName())) return true;
            }
        } catch (RuntimeException e) {
            FLog.w("ServiceUtils", "Android did not say which services run", e);
        }
        return false;
    }
}
