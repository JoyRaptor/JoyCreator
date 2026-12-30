package com.fadcam.ui.faditor.export;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.service.notification.StatusBarNotification;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.fadcam.FLog;
import com.fadcam.R;

import java.io.File;

/**
 * What an export says in the phone's notices: one quiet line that stays while it runs, with Cancel on it, and one that is
 * seen when it is over. The running one is also how the rest of the app knows that an export is going on, because the
 * export has a process of its own and shares no memory with the editor; so it is up exactly while one runs.
 */
final class ExportNotices {

    static final int RUNNING = 3001;
    private static final int OVER = 3002;
    private static final String QUIET = "faditor_export_channel";
    /**
     * A channel's loudness cannot be raised once a phone has it, and the first one was made quiet: a failure told there
     * went unseen for 28 minutes. So the endings have a channel of their own.
     */
    private static final String SEEN = "faditor_export_alerts";

    @NonNull private final Service service;
    @Nullable private final NotificationManager manager;

    ExportNotices(@NonNull Service service) {
        this.service = service;
        manager = (NotificationManager) service.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        addChannel(QUIET, NotificationManager.IMPORTANCE_LOW, false);
        addChannel(SEEN, NotificationManager.IMPORTANCE_DEFAULT, true);
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private void addChannel(@NonNull String id, int importance, boolean dot) {
        NotificationChannel c = new NotificationChannel(id, service.getString(R.string.faditor_export_notif_channel), importance);
        c.setDescription(service.getString(R.string.faditor_export_notif_channel_desc));
        c.setShowBadge(dot);
        manager.createNotificationChannel(c);
    }

    /** Whether an export runs now; asked from any process. */
    static boolean runningShown(@NonNull Context context) {
        try {
            NotificationManager m = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (m == null) return false;
            for (StatusBarNotification n : m.getActiveNotifications()) if (n.getId() == RUNNING) return true;
        } catch (Exception e) {
            FLog.w("ExportNotices", "could not ask which notices are up", e);
        }
        return false;
    }

    /** @param unknown how far it is cannot be said yet: the bar moves without a length */
    @NonNull
    Notification running(@NonNull String line, int percent, boolean unknown, @NonNull PendingIntent tap) {
        Intent cancel = new Intent(service, ExportService.class).setAction(ExportService.ACTION_CANCEL_EXPORT);
        return new NotificationCompat.Builder(service, QUIET)
                .setSmallIcon(R.drawable.ic_export_video)
                .setContentTitle(service.getString(R.string.faditor_export_notif_title))
                .setContentText(line)
                .setProgress(100, percent, unknown)
                .setOngoing(true)
                .setSilent(true)
                .setContentIntent(tap)
                .addAction(0, service.getString(R.string.faditor_cancel), PendingIntent.getService(service, 0, cancel,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    void showRunning(@NonNull String line, int percent, boolean unknown, @NonNull PendingIntent tap) {
        if (manager != null) manager.notify(RUNNING, running(line, percent, unknown, tap));
    }

    void takeRunningAway() {
        if (manager != null) manager.cancel(RUNNING);
    }

    /** It is made. @param leftInApp it could not be copied into the folder the person chose, and is safe in the app's own */
    void showMade(@Nullable String path, boolean soundOnly, boolean leftInApp, @NonNull PendingIntent tap) {
        String file = path == null ? "" : new File(path).getName();
        if (leftInApp) {
            showOver(service.getString(R.string.faditor_export_copy_failed_title),
                    service.getString(R.string.faditor_export_copy_failed_summary, file), tap);
            return;
        }
        String where = service.getString(soundOnly ? R.string.faditor_export_complete_summary_audio
                : R.string.faditor_export_complete_summary);
        showOver(service.getString(R.string.faditor_export_complete_title), path == null ? where : file + " • " + where, tap);
    }

    /** It is not made, and why. */
    void showFailed(@Nullable String why, @NonNull PendingIntent tap) {
        showOver(service.getString(R.string.faditor_export_notif_error_title), why != null ? why
                : service.getString(R.string.faditor_export_error, "something went wrong. Try again"), tap);
    }

    private void showOver(@NonNull String title, @NonNull String text, @NonNull PendingIntent tap) {
        if (manager == null) return;
        manager.notify(OVER, new NotificationCompat.Builder(service, SEEN)
                .setSmallIcon(R.drawable.ic_export_video)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(tap)
                .build());
    }
}
