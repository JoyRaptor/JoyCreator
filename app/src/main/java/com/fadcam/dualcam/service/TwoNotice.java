package com.fadcam.dualcam.service;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

/** The notification of a film of two cameras: in the words and the dress the person chose, as with one camera. */
final class TwoNotice {
    private static final String TAG = "TwoNotice";
    private static final String CHANNEL = "RecordingServiceChannel";     // one for all the camera's takes
    private static final int ID = 12;
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    private final Service service;
    private final SharedPreferencesManager prefs;

    TwoNotice(@NonNull Service service) {
        this.service = service;
        prefs = SharedPreferencesManager.getInstance(service);
    }

    /** Android lets the take run on without the app in front only with this. False when it will not have it. */
    boolean begin() {
        channel();
        return show(false, false);
    }

    /** Always the same road, as the take's own notification: a plain change can be overtaken by an older one. */
    private boolean show(boolean films, boolean rests) {
        try {
            Notification n = make(films, rests);
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                service.startForeground(ID, n);
                return true;
            }
            int uses = 0;       // naming one that is not allowed ends the app
            if (may(service, Manifest.permission.CAMERA)) uses |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
            if (may(service, Manifest.permission.RECORD_AUDIO)) uses |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            if (uses == 0) return false;
            service.startForeground(ID, n, uses);
            return true;
        } catch (RuntimeException e) {
            FLog.e(TAG, "Android does not take the notification", e);
            return false;
        }
    }

    /** It films ({@code rests} false) or is paused. Before the first of these the cameras are still opening: nothing to pause yet. */
    void resting(boolean rests) {
        if (show(!rests, rests)) return;
        try {
            NotificationManager m = service.getSystemService(NotificationManager.class);
            if (m != null) m.notify(ID, make(!rests, rests));
        } catch (RuntimeException e) {
            FLog.w(TAG, "it keeps its old words", e);
        }
    }

    static boolean may(@NonNull Context c, @NonNull String what) {
        return ContextCompat.checkSelfPermission(c, what) == PackageManager.PERMISSION_GRANTED;
    }

    private void channel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager m = service.getSystemService(NotificationManager.class);
        if (m == null) return;
        String name = prefs.getNotificationChannelName();
        if (name == null) name = service.getString(R.string.notification_channel_recording, service.getString(R.string.app_name));
        NotificationChannel c = new NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_LOW);
        c.setSound(null, null);
        c.enableVibration(false);
        m.createNotificationChannel(c);
    }

    private Notification make(boolean films, boolean rests) {
        String dress = prefs.getNotificationPreset();
        boolean plain = SharedPreferencesManager.NOTIFICATION_PRESET_DEFAULT.equals(dress);
        // In another dress it must not lead here.
        Intent tap = plain ? new Intent(service, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP) : new Intent();
        NotificationCompat.Builder b = new NotificationCompat.Builder(service, CHANNEL)
                .setContentTitle(own(prefs.getNotificationTitle(), R.string.notification_video_recording))
                .setContentText(own(prefs.getNotificationText(rests), rests ? R.string.notification_video_recording_paused_description
                        : R.string.notification_video_recording_progress_description))
                .setSmallIcon(icon(dress))
                .setContentIntent(PendingIntent.getActivity(service, 2, tap, FLAGS))
                .setOngoing(true).setSilent(true).setPriority(NotificationCompat.PRIORITY_LOW);
        if (rests) button(b, R.drawable.play_button_rounded, R.string.button_resume, 2021, Constants.INTENT_ACTION_RESUME_DUAL_RECORDING);
        if (!prefs.isNotificationStopButtonHidden()) {      // hidden: no Pause either, by the same choice
            if (films) button(b, R.drawable.ic_notification_pause, R.string.button_pause, 2022, Constants.INTENT_ACTION_PAUSE_DUAL_RECORDING);
            button(b, R.drawable.stop_rounded, R.string.button_stop, 2020, Constants.INTENT_ACTION_STOP_DUAL_RECORDING);
        }
        return b.build();
    }

    private void button(NotificationCompat.Builder b, int icon, int words, int number, String action) {
        Intent i = new Intent(service, DualCameraRecordingService.class).setAction(action);
        b.addAction(icon, service.getString(words), PendingIntent.getService(service, number, i, FLAGS));
    }

    private String own(@Nullable String words, int ours) {
        return words == null || words.isEmpty() ? service.getString(ours) : words;
    }

    private static int icon(String dress) {
        if (SharedPreferencesManager.NOTIFICATION_PRESET_SYSTEM_UPDATE.equals(dress)
                || SharedPreferencesManager.NOTIFICATION_PRESET_DOWNLOADING.equals(dress)) return android.R.drawable.stat_sys_download;
        if (SharedPreferencesManager.NOTIFICATION_PRESET_SYNCING.equals(dress)) return android.R.drawable.stat_notify_sync;
        return R.drawable.ic_notification_icon;
    }
}
