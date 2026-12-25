package cc.joycreator.light;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.text.format.DateFormat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;

import java.util.Date;

/** Keeps the {@link Torch} going once the app is left, with a notification that puts it out. */
public final class TorchService extends Service {

    private static final String TAG = "TorchService", CHANNEL = "torch_active_channel";
    private static final int NOTE = 1002;

    /** Running with its notification up; never stopped before that, which would close the app. */
    @Nullable private static TorchService live;
    private int last;

    /** Its notification was tapped. */
    public static final class Out extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { Torch.of(c).off(); }
    }

    /** Called at every change: runs while the light is ours, and says how long it will be. */
    static void keep(@NonNull Context c, @NonNull Torch t) {
        NotificationManager notes = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        if (!t.isOurs()) {
            if (live != null) live.leave(); else notes.cancel(NOTE);      // (one on its way up sees it for itself)
            return;
        }
        // From Android 14 a service of this kind may only run with the camera permission; the light itself needs none.
        if (live == null && (Build.VERSION.SDK_INT < 34 || ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)) {
            try {
                ContextCompat.startForegroundService(c, new Intent(c, TorchService.class));
                return;
            } catch (RuntimeException e) {
                FLog.w(TAG, "the light is on without its service: " + e);
            }
        }
        try {
            notes.notify(NOTE, note(c));
        } catch (RuntimeException e) {
            FLog.w(TAG, "no notification: " + e);
        }
    }

    @Override
    public int onStartCommand(@Nullable Intent in, int flags, int id) {
        last = id;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) startForeground(NOTE, note(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
            else startForeground(NOTE, note(this));
            live = this;
        } catch (RuntimeException e) {
            FLog.w(TAG, "not allowed to stay: " + e);
        }
        Torch t = Torch.of(this);
        if (in != null && Constants.INTENT_ACTION_TOGGLE_TORCH.equals(in.getAction())) t.toggle();
        if (!t.isOurs()) leave();
        return START_NOT_STICKY;            // the light went out with the app: nothing to go on with
    }

    private void leave() {
        live = null;
        stopForeground(true);
        stopSelf(last);
    }

    @Override
    public void onDestroy() {
        if (live == this) live = null;
        super.onDestroy();
    }

    private static Notification note(Context c) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, c.getString(R.string.mini_app_torch_title), NotificationManager.IMPORTANCE_LOW);
            ch.setDescription(c.getString(R.string.torch_notification_channel_desc));
            ch.setSound(null, null);
            ch.enableVibration(false);
            NotificationManager notes = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
            notes.createNotificationChannel(ch);
            notes.deleteNotificationChannel("TorchServiceChannel");         // the second one there used to be
        }
        long left = Torch.of(c).leftMs();
        String words = left == 0 ? c.getString(R.string.torch_notification_text)
                : c.getString(R.string.torch_note_until, DateFormat.getTimeFormat(c).format(new Date(System.currentTimeMillis() + left)));
        return new NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_flashlight_on)
                .setContentTitle(c.getString(R.string.torch_notification_title))
                .setContentText(words)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(PendingIntent.getBroadcast(c, 0, new Intent(c, Out.class),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .build();
    }

    @Nullable @Override public IBinder onBind(Intent i) { return null; }
}
