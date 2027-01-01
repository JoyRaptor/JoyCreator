package com.fadcam.ui.faditor.audio;

import android.app.ActivityManager;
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
import android.os.PowerManager;
import android.os.SystemClock;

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
 *
 * <p>With the screen off the phone itself goes to sleep, service or not, so a wake lock is held too: renewed while the
 * clean-up moves on, let go when the last one ends and when none has moved for {@link #awakeMs}. Android 15 lets such a
 * service run six hours in a day: then the service goes, the clean-up is kept and the person is told (see
 * {@link #timeIsUp}).</p>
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
    /** Starts asked of Android that onStartCommand has not answered yet. Stopped before it answers, Android closes the app. */
    private static final AtomicInteger UNANSWERED = new AtomicInteger();

    private static final int TIME_UP_ID = 4472;
    /** Android's time for this service is used up; it may start again once the app is in front. */
    private static volatile boolean timeUp;
    /** The tests' say on whether the app is in front; null = ask Android. */
    private static volatile Boolean frontForTests;

    /** The phone may sleep again when no clean-up has moved for this long. */
    private static volatile long awakeMs = 15 * 60_000L;
    private static final Object AWAKE = new Object();
    private static PowerManager.WakeLock awake;
    private static long renewedAt;
    private static float lastFraction;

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
        if (!mayRun(context)) return;
        stayAwake(context, -1);
        send(context, ACTION_UPDATE, 0);
    }

    /** Whole-percent progress of the running clean-up (the notification updates once a percent). */
    static void progress(Context context, float fraction) {
        if (RUNNING.get() <= 0) return;
        if (!timeUp) stayAwake(context, fraction);
        int pct = Math.max(0, Math.min(100, (int) (fraction * 100)));
        if (pct == lastPercent) return;
        lastPercent = pct;
        if (timeUp) {
            if (!mayRun(context)) return;
            stayAwake(context, fraction);
        }
        send(context, ACTION_UPDATE, pct);
    }

    /** A clean-up ended (finished, failed or cancelled): the service goes when none is left. */
    static void end(Context context) {
        if (RUNNING.decrementAndGet() > 0) return;
        RUNNING.set(0);
        maySleep();
        if (timeUp) takeTimeUpAway(context);
        stop(context);
    }

    private static void stop(Context context) {
        if (UNANSWERED.get() > 0) return;   // onStartCommand answers first, then stops itself
        try {
            context.stopService(new Intent(context, VoiceCleanService.class));
        } catch (RuntimeException e) {
            FLog.w(TAG, "stop failed: " + e);
        }
    }

    /** Holds the phone awake for {@link #awakeMs} from now, if the clean-up has moved ({@code fraction} -1: one starts). */
    private static void stayAwake(Context context, float fraction) {
        synchronized (AWAKE) {
            long now = SystemClock.elapsedRealtime();
            if (fraction >= 0 && (fraction == lastFraction || awake != null && awake.isHeld() && now - renewedAt < awakeMs / 30)) return;
            lastFraction = fraction;
            renewedAt = now;
            try {
                if (awake == null) {
                    PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
                    if (pm == null) return;
                    awake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JoyCreator:voiceClean");
                    awake.setReferenceCounted(false);
                }
                awake.acquire(awakeMs);
            } catch (RuntimeException e) {
                FLog.w(TAG, "could not keep the phone awake: " + e);
            }
        }
    }

    private static void maySleep() {
        synchronized (AWAKE) {
            try {
                if (awake != null && awake.isHeld()) awake.release();
            } catch (RuntimeException e) {
                FLog.w(TAG, "wake lock: " + e);
            }
        }
    }

    /** False while Android's time is used up and the app is not in front: started then, Android would close the app. */
    private static boolean mayRun(Context context) {
        if (!timeUp) return true;
        Boolean front = frontForTests;
        if (front == null) {
            ActivityManager.RunningAppProcessInfo me = new ActivityManager.RunningAppProcessInfo();
            ActivityManager.getMyMemoryState(me);
            front = me.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
        }
        if (!front) return false;
        takeTimeUpAway(context);
        return true;
    }

    private static void takeTimeUpAway(Context context) {
        timeUp = false;
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(TIME_UP_ID);
    }

    /**
     * Android's time for this service is used up: it must go at once, or Android closes the app. The clean-up is not
     * cancelled: it goes on as far as the phone lets it, and is looked after again once the app is in front.
     */
    private static void timeIsUp(Context context) {
        timeUp = true;
        maySleep();
        stop(context);
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || RUNNING.get() <= 0) return;
        String say = context.getString(R.string.voice_clean_time_up);
        NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notification)
                .setContentTitle(context.getString(R.string.voice_clean_channel))
                .setContentText(say)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(say))
                .setAutoCancel(true);
        Intent open = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        if (open != null) b.setContentIntent(PendingIntent.getActivity(context, 2, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        nm.notify(TIME_UP_ID, b.build());
    }

    /** Android 15 and later, after six hours in a day. */
    @Override public void onTimeout(int startId, int fgsType) {
        FLog.w(TAG, "Android's time limit reached: the clean-up goes on without the service");
        stopForeground(STOP_FOREGROUND_REMOVE);
        timeIsUp(this);
        stopSelf(startId);
    }

    private static void send(Context context, String action, int percent) {
        Intent i = new Intent(context, VoiceCleanService.class).setAction(action).putExtra(EXTRA_PERCENT, percent);
        UNANSWERED.incrementAndGet();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i);
            else context.startService(i);
        } catch (RuntimeException e) {
            UNANSWERED.decrementAndGet();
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
        if (intent != null && ACTION_UPDATE.equals(intent.getAction())) UNANSWERED.decrementAndGet();
        if (RUNNING.get() <= 0 || timeUp) stopSelf(startId);   // not when another start is still on its way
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
