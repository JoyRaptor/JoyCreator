package com.fadcam.fadrec.services;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.fadrec.ScreenRecordingState;

/** The screen recorder's notifications: a take that runs or rests, staying ready for the next one, and a film that is saved. */
final class ScreenNotice {
    private static final String TAG = "ScreenNotice", CHANNEL = "ScreenRecordingChannel";
    private static final int ID = 2, SAVED = 3;
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    private final Service service;

    ScreenNotice(@NonNull Service service) { this.service = service; }

    /** Android hands over the screen only to a service that shows this. False when it will not have it. */
    boolean begin() {
        channel();
        return front(film(ScreenRecordingState.IN_PROGRESS, SystemClock.elapsedRealtime()), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
    }

    /** Before the microphone is opened: without it Android hands a take that runs with the app away only silence. */
    void hears(long startedAt) {
        if (ContextCompat.checkSelfPermission(service, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        front(film(ScreenRecordingState.IN_PROGRESS, startedAt),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION | ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
    }

    /** A Start waits: the last film is saved still, or the phone is locked. */
    void waiting() { front(film(ScreenRecordingState.STOPPING, 0L), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION); }

    void ready() { front(readyWords(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION); }

    private boolean front(Notification n, int uses) {
        try {
            ServiceCompat.startForeground(service, ID, n, uses);
            return true;
        } catch (RuntimeException e) {
            FLog.e(TAG, "Android does not let it run so", e);
            return false;
        }
    }

    void show(@NonNull ScreenRecordingState state, long startedAt) { show(ID, film(state, startedAt)); }

    /** @param missing what is to be said of sound that is not in it, or null */
    void saved(@androidx.annotation.Nullable String missing) {
        Intent there = new Intent(service, MainActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("navigate_to_tab", 1);
        NotificationCompat.Builder b = plain(R.string.screen_recording_saved, R.string.screen_recording_tap_to_view);
        if (missing != null) b.setContentText(missing).setStyle(new NotificationCompat.BigTextStyle().bigText(missing));
        show(SAVED, b.setContentIntent(PendingIntent.getActivity(service, 0, there, FLAGS))
                .setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_STATUS).build());
    }

    private void show(int id, Notification n) {
        try {
            NotificationManager m = service.getSystemService(NotificationManager.class);
            if (m != null) m.notify(id, n);
        } catch (RuntimeException e) {
            FLog.w(TAG, "it keeps its old words", e);
        }
    }

    private void channel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager m = service.getSystemService(NotificationManager.class);
        if (m == null) return;
        String name = service.getString(R.string.screen_recording_title);
        NotificationChannel c = new NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_LOW);
        c.setDescription(name);
        c.setShowBadge(false);
        m.createNotificationChannel(c);
    }

    /** @param startedAt when the film would have begun had it never paused ({@code elapsedRealtime}); Android counts from it */
    @NonNull Notification film(@NonNull ScreenRecordingState state, long startedAt) {
        if (state == ScreenRecordingState.STOPPING) {       // nothing to press, and no time that runs on
            return plain(R.string.screen_recording_notif_title, R.string.sound_still_saving)
                    .setContentIntent(PendingIntent.getActivity(service, 0, new Intent(service, MainActivity.class), FLAGS))
                    .setOngoing(true).setSilent(true).setShowWhen(false).build();
        }
        boolean rests = state == ScreenRecordingState.PAUSED;
        NotificationCompat.Builder b = plain(R.string.screen_recording_notif_title,
                rests ? R.string.notification_video_recording_paused_description : R.string.notification_video_recording_progress_description)
                .setContentIntent(PendingIntent.getActivity(service, 0, new Intent(service, MainActivity.class), FLAGS))
                .setOngoing(true).setSilent(true)
                .addAction(R.drawable.ic_notification_stop, service.getString(R.string.notification_action_stop),
                        ask(0, Constants.INTENT_ACTION_STOP_SCREEN_RECORDING));
        if (rests) {
            return b.setShowWhen(false).addAction(R.drawable.ic_notification_play, service.getString(R.string.button_resume),
                    ask(1, Constants.INTENT_ACTION_RESUME_SCREEN_RECORDING)).build();
        }
        return b.setShowWhen(true).setUsesChronometer(true)
                .setWhen(System.currentTimeMillis() - (SystemClock.elapsedRealtime() - startedAt))
                .addAction(R.drawable.ic_notification_pause, service.getString(R.string.button_pause),
                        ask(1, Constants.INTENT_ACTION_PAUSE_SCREEN_RECORDING)).build();
    }

    private Notification readyWords() {
        return plain(R.string.screen_ready_title, R.string.screen_ready_text)
                .setContentIntent(PendingIntent.getActivity(service, 0, new Intent(service, MainActivity.class), FLAGS))
                .setOngoing(true).setSilent(true).setShowWhen(false)
                .addAction(R.drawable.ic_notification_stop, service.getString(R.string.screen_ready_off),
                        ask(2, ScreenRecordingService.ACTION_END_READY)).build();
    }

    private NotificationCompat.Builder plain(int title, int words) {
        return new NotificationCompat.Builder(service, CHANNEL).setContentTitle(service.getString(title))
                .setContentText(service.getString(words)).setSmallIcon(R.drawable.screen_recorder)
                .setPriority(NotificationCompat.PRIORITY_LOW);
    }

    private PendingIntent ask(int number, String what) {
        return PendingIntent.getService(service, number, new Intent(service, ScreenRecordingService.class).setAction(what), FLAGS);
    }
}
