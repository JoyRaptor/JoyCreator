package com.fadcam.ui.faditor.audio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.fadcam.FLog;
import com.fadcam.R;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Keeps the app alive while a voice clean-up bakes (VOX-1g, owner's Note 20, 12-21), with a progress notification
 * and a Cancel button. It runs no work itself: the bake stays on VoiceCleanBake's worker; this only holds the process
 * in the foreground until the last running clean-up ends.
 *
 * <p>Why: the owner left the app during a 15-minute clean-up of a 54-minute clip. A background app is the first thing
 * the phone frees, and the system storage provider that serves files picked through the folder picker is ranked by
 * the apps using it. Ranked as a background app, that provider was killed under memory pressure, and Android killed
 * us with it ("depends on provider ExternalStorageProvider in dying proc", four times that day). In the foreground,
 * both stay up, and the work goes on with the screen locked.</p>
 */
public final class VoiceCleanService extends Service {
    private static final String TAG = "VoiceCleanService";
    private static final String CHANNEL_ID = "voice_clean_channel";
    private static final int NOTIFICATION_ID = 4471;
    static final String ACTION_CANCEL = "com.fadcam.VOICE_CLEAN_CANCEL";
    private static final String ACTION_UPDATE = "com.fadcam.VOICE_CLEAN_UPDATE";
    private static final String EXTRA_PERCENT = "percent";

    private static final AtomicInteger RUNNING = new AtomicInteger();
    private static volatile int lastPercent = -1;

    static boolean isRunning() { return RUNNING.get() > 0; }

    /** Called once at app start: every voice clean-up the bake cache runs goes through this service. */
    public static void install(Context context) {
        final Context app = context.getApplicationContext();
        BakedAudioCache.setVoiceCleanHooks(new BakedAudioCache.VoiceCleanHooks() {
            @Override public void begin() { VoiceCleanService.begin(app); }
            @Override public void progress(float fraction) { VoiceCleanService.progress(app, fraction); }
            @Override public void end() { VoiceCleanService.end(app); }
            @Override public boolean running() { return isRunning(); }
        });
    }

    /** A clean-up starts: bring the app to the foreground (one service for any number of them). */
    static void begin(Context context) {
        RUNNING.incrementAndGet();
        lastPercent = -1;
        send(context, ACTION_UPDATE, 0);
    }

    /** Whole-percent progress of the running clean-up (the notification updates once a percent). */
    static void progress(Context context, float fraction) {
        int pct = Math.max(0, Math.min(100, (int) (fraction * 100)));
        if (pct == lastPercent || RUNNING.get() <= 0) return;
        lastPercent = pct;
        send(context, ACTION_UPDATE, pct);
    }

    /** A clean-up ended (finished, failed or cancelled): the service goes when none is left. */
    static void end(Context context) {
        if (RUNNING.decrementAndGet() > 0) return;
        RUNNING.set(0);
        try {
            context.stopService(new Intent(context, VoiceCleanService.class));
        } catch (RuntimeException e) {
            FLog.w(TAG, "stop failed: " + e);
        }
    }

    private static void send(Context context, String action, int percent) {
        Intent i = new Intent(context, VoiceCleanService.class).setAction(action).putExtra(EXTRA_PERCENT, percent);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i);
            else context.startService(i);
        } catch (RuntimeException e) {
            // Refused (started from the background on Android 12+): the clean-up still runs, unprotected.
            FLog.w(TAG, "could not come to the foreground: " + e);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        int pct = intent != null ? intent.getIntExtra(EXTRA_PERCENT, 0) : 0;
        // startForeground first, on every start: Android kills an app whose startForegroundService() is not answered.
        Notification n = notification(pct);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(NOTIFICATION_ID, n);
        } catch (RuntimeException e) {
            FLog.w(TAG, "startForeground refused: " + e);
        }
        if (intent != null && ACTION_CANCEL.equals(intent.getAction())) {
            FLog.i(TAG, "Cancel tapped");
            VoiceCleanBake.cancelAll();
        }
        if (RUNNING.get() <= 0) stopSelf();
        return START_NOT_STICKY;
    }

    private Notification notification(int pct) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                    getString(R.string.voice_clean_channel), NotificationManager.IMPORTANCE_LOW));
        }
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent cancel = PendingIntent.getService(this, 1,
                new Intent(this, VoiceCleanService.class).setAction(ACTION_CANCEL), piFlags);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notification)
                .setContentTitle(String.format(Locale.getDefault(), getString(R.string.voice_clean_progress), pct))
                .setProgress(100, pct, false)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(0, getString(R.string.voice_clean_cancel), cancel)
                .build();
    }

    @Nullable @Override public IBinder onBind(Intent intent) { return null; }
}
