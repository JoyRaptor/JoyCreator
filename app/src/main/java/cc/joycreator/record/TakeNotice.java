package cc.joycreator.record;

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

/**
 * The notification of a film of one camera, in the words and the dress the person chose. Android lets a take run on
 * without the app in front only while it shows.
 */
final class TakeNotice {
    private static final String TAG = "TakeNotice";
    private static final String CHANNEL = "RecordingServiceChannel";     // one for all the camera's takes
    private static final int ID = 1;
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    private final Service service;
    private final SharedPreferencesManager prefs;

    TakeNotice(@NonNull Service service) {
        this.service = service;
        prefs = SharedPreferencesManager.getInstance(service);
    }

    /** False when Android will not have it: then nothing may be filmed. */
    boolean begin() {
        try {
            channel();
            Notification n = make(false);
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
            FLog.e(TAG, "Android does not let the take run", e);
            return false;
        }
    }

    void resting(boolean rests) {
        try {
            NotificationManager m = service.getSystemService(NotificationManager.class);
            if (m != null) m.notify(ID, make(rests));
        } catch (RuntimeException e) {
            FLog.w(TAG, "it keeps its old words", e);
        }
    }

    void end() {
        try {
            service.stopForeground(true);
        } catch (RuntimeException e) {
            FLog.w(TAG, "it stays a moment longer", e);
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
        c.setDescription(service.getString(R.string.notification_channel_description));
        c.setSound(null, null);
        c.enableVibration(false);
        m.createNotificationChannel(c);
    }

    private Notification make(boolean rests) {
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
                .setContentIntent(PendingIntent.getActivity(service, 0, tap, FLAGS))
                .setOngoing(true).setSilent(true).setPriority(NotificationCompat.PRIORITY_LOW);
        if (rests) button(b, R.drawable.play_button_rounded, R.string.button_resume, 1021, Constants.INTENT_ACTION_RESUME_RECORDING);
        if (!prefs.isNotificationStopButtonHidden()) {
            button(b, R.drawable.stop_rounded, R.string.button_stop, 1020, Constants.INTENT_ACTION_STOP_RECORDING);
        }
        return b.build();
    }

    private void button(NotificationCompat.Builder b, int icon, int words, int number, String action) {
        Intent i = new Intent(service, service.getClass()).setAction(action);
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
