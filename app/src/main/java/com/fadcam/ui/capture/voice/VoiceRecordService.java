package com.fadcam.ui.capture.voice;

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
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;
import com.fadcam.R;

/**
 * Keeps the app alive as a microphone service while the voice recorder records, so the screen
 * turning off or leaving the room never cuts a recording. It holds no recorder itself:
 * {@link VoiceEngine} does. The notification's Stop saves, as the room's Stop does.
 *
 * <p>It always goes foreground before deciding to end, so a quick record-then-pause never trips
 * Android's "started but never went foreground" crash.</p>
 */
public final class VoiceRecordService extends Service {
    private static final String TAG = "VoiceRecordService";
    private static final String ACTION_STOP = "com.fadcam.voice.STOP";
    private static final String CHANNEL = "voice_recorder";
    private static final int NOTIFICATION_ID = 7461;
    @Nullable private static VoiceRecordService running;

    static void start(Context c) {
        try {
            ContextCompat.startForegroundService(c, new Intent(c, VoiceRecordService.class));
        } catch (RuntimeException e) {
            // Android refused (rare: started from behind). The recording still runs while the room is open.
            FLog.w(TAG, "could not start the recording service", e);
        }
    }

    /** The engine stopped or paused: leave the foreground. A start still on its way ends itself. */
    static void finish() {
        VoiceRecordService s = running;
        if (s != null) s.end();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            VoiceEngine.get(this).stop();   // saves, then calls finish()
            end();
            return START_NOT_STICKY;
        }
        goForeground();
        if (!VoiceEngine.get(this).isRecording()) end();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (running == this) running = null;
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void end() {
        stopForeground(Service.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void goForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, getString(R.string.voice_notif_channel),
                    NotificationManager.IMPORTANCE_LOW));
        }
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, VoiceRecordService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
                .setContentTitle(getString(R.string.voice_notif_title))
                .setContentText(getString(R.string.voice_notif_text))
                .setSmallIcon(R.drawable.ic_waveform_bars)
                .setOngoing(true)
                .addAction(0, getString(R.string.voice_stop), stop);
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (open != null) {
            b.setContentIntent(PendingIntent.getActivity(this, 1, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
                return;
            } catch (RuntimeException e) {
                FLog.w(TAG, "microphone service type refused", e);
            }
        }
        try {
            startForeground(NOTIFICATION_ID, n);
        } catch (RuntimeException e) {
            FLog.e(TAG, "could not go foreground; recording continues only while the room is open", e);
            stopSelf();
        }
    }
}
