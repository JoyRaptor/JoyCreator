package com.fadcam.utils;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;

import com.fadcam.FLog;

import java.util.Locale;

/** What phone this is, and whether it is on the internet. */
public final class DeviceHelper {
    private static final String TAG = "DeviceHelper";

    private DeviceHelper() { }

    public static boolean isSamsung() { return Build.MANUFACTURER.toLowerCase(Locale.ROOT).contains("samsung"); }

    /** For a log that is sent to us. */
    public static void logDeviceInfo() {
        FLog.d(TAG, "Device: " + Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + ", " + Build.PRODUCT + "), Android " + Build.VERSION.RELEASE
                + ", API " + Build.VERSION.SDK_INT);
    }

    public static boolean isInternetAvailable(Context c) {
        try {
            ConnectivityManager net = c == null ? null : (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo now = net == null ? null : net.getActiveNetworkInfo();
            return now != null && now.isConnected();
        } catch (RuntimeException e) {
            FLog.w(TAG, "The phone did not say whether it is online", e);
            return false;
        }
    }
}
