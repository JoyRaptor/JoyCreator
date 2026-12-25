package com.fadcam.services;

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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;

import cc.joycreator.torch.Lamp;

/**
 * Keeps the app alive while the torch burns, with a notification that puts it out, and answers the remote's
 * {@link Constants#INTENT_ACTION_TOGGLE_TORCH}. The torch itself is {@link Lamp}; this ends when it goes out.
 */
public class TorchService extends Service {

    private static final String TAG = "TorchService", CHANNEL = "TorchServiceChannel";
    private static final int NOTE = 1002;

    /** When the notification says it goes out; 0: it does not say. */
    private long until;

    private final Runnable changed = () -> {
        if (!lamp().burning()) stopSelf();
        else if (Math.abs(goesOut() - until) > 1500) show();
    };

    private long goesOut() {
        long left = lamp().burning() ? lamp().left() : 0;
        return left == 0 ? 0 : System.currentTimeMillis() + left;
    }

    /** The torch was lit. From behind another app Android may refuse; the torch burns all the same. */
    public static void hold(@NonNull Context c) {
        try {
            c.startService(new Intent(c, TorchService.class));
        } catch (IllegalStateException | SecurityException e) {
            FLog.w(TAG, "the torch burns without its notification: " + e.getMessage());
        }
    }

    private Lamp lamp() { return Lamp.of(this); }

    @Override public void onCreate() {
        super.onCreate();
        lamp().listen(changed);
    }

    @Override public int onStartCommand(@Nullable Intent intent, int flags, int id) {
        show();
        if (intent != null && Constants.INTENT_ACTION_TOGGLE_TORCH.equals(intent.getAction())) {
            lamp().toggle(() -> {
                if (lamp().filming()) stopSelf();         // the recorder does it
            });
        } else if (!lamp().burning()) stopSelf();
        return START_NOT_STICKY;
    }

    private void show() {
        NotificationManager all = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, getString(R.string.torch_notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(getString(R.string.torch_notification_channel_desc));
            all.createNotificationChannel(channel);
        }
        PendingIntent out = PendingIntent.getService(this, 0,
                new Intent(this, TorchService.class).setAction(Constants.INTENT_ACTION_TOGGLE_TORCH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        until = goesOut();
        NotificationCompat.Builder says = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_flashlight_on)
                .setContentTitle(getString(R.string.torch_notification_title))
                .setContentText(getString(R.string.torch_notification_text))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .setContentIntent(out);
        if (until > 0) says.setWhen(until).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true);
        Notification note = says.build();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) startForeground(NOTE, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
            else startForeground(NOTE, note);
        } catch (IllegalStateException | SecurityException e) {      // the camera was never allowed: the torch does not need it
            FLog.w(TAG, "a plain notification: " + e.getMessage());
            all.notify(NOTE, note);
        }
    }

    @Override public void onDestroy() {
        lamp().leave(changed);
        if (!lamp().burning()) getSystemService(NotificationManager.class).cancel(NOTE);
        super.onDestroy();
    }

    @Nullable @Override public IBinder onBind(Intent intent) { return null; }
}
