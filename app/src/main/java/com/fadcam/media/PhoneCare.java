package com.fadcam.media;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;

/**
 * Looks after the phone during a take: says once when it gets so hot, or its battery so empty, that Android may end the take
 * by itself (film is on the disk every two seconds, so what is there stays), and has the file finished when the phone is
 * switched off. It never stops a take for heat or battery: that is the person's own choice.
 */
public final class PhoneCare {
    private static final String TAG = "PhoneCare";
    static final int LOW_PERCENT = 5;

    @Nullable private Context app;
    @Nullable private BroadcastReceiver ears;
    @Nullable private Object heat;
    private boolean hotTold, lowTold;

    public synchronized void start(@NonNull Context c, @NonNull Runnable finish) {
        stop();
        app = c.getApplicationContext();
        hotTold = lowTold = false;
        ears = new BroadcastReceiver() {
            @Override public void onReceive(Context x, Intent i) {
                if (Intent.ACTION_SHUTDOWN.equals(i.getAction())) {
                    FLog.w(TAG, "the phone is being switched off: finishing the take");
                    finish.run();
                } else {
                    battery(i);
                }
            }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_SHUTDOWN);
        try {
            androidx.core.content.ContextCompat.registerReceiver(app, ears, f,
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);   // both come from Android itself
        } catch (RuntimeException e) {
            ears = null;
            FLog.w(TAG, "the battery is not watched", e);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) heat = Heat.watch(app, this);
    }

    public synchronized void stop() {
        Context c = app;
        if (c == null) return;
        try {
            if (ears != null) c.unregisterReceiver(ears);
        } catch (RuntimeException e) {
            FLog.w(TAG, "was not listening", e);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && heat != null) Heat.leave(c, heat);
        ears = null;
        heat = null;
        app = null;
    }

    private synchronized void battery(Intent i) {
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), of = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        boolean plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        if (app == null || lowTold || plugged || level < 0 || of <= 0 || level * 100 / of > LOW_PERCENT) return;
        lowTold = true;
        RecorderSays.warn(app, R.string.record_battery_low);
    }

    private synchronized void hot(int status) {
        if (app == null || hotTold || status < 3) return;       // THERMAL_STATUS_SEVERE
        hotTold = true;
        RecorderSays.warn(app, R.string.record_phone_hot);
    }

    /** Android 10 and later only. */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private static final class Heat {
        @Nullable static Object watch(Context c, PhoneCare care) {
            PowerManager p = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            if (p == null) return null;
            PowerManager.OnThermalStatusChangedListener l = care::hot;
            try {
                p.addThermalStatusListener(l);
                return l;
            } catch (RuntimeException e) {
                return null;
            }
        }

        static void leave(Context c, Object l) {
            PowerManager p = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            try {
                if (p != null) p.removeThermalStatusListener((PowerManager.OnThermalStatusChangedListener) l);
            } catch (RuntimeException e) {
                FLog.w(TAG, "was not watching the heat", e);
            }
        }
    }
}
