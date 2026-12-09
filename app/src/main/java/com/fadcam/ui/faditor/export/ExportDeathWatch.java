package com.fadcam.ui.faditor.export;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;

import java.util.List;

/**
 * STU-1n (Note 9, 12-09): notices when the {@code :export} process dies without a word.
 *
 * <p>The export reports only by broadcast, so when its process was killed outright (the GL driver
 * aborted it inside glGetShaderInfoLog) the export screen sat at "Exporting... 33%" and the
 * Library's pill stayed up for good. This watch lives in the app's main process: while an export
 * is expected it asks Android every few seconds whether the {@code :export} process still exists
 * ({@link DeadExportRule} decides when an absence means dead; quiet but alive is never dead).
 * A death is then told the same way as any failure ({@link ExportService#reportDeadExport}), so
 * the editor offers Retry, the pill turns to "Export failed" and the hairline goes.</p>
 *
 * <p>Installed by every screen that listens to the export (the export sheet, the live strip);
 * armed by the export's own broadcasts and by the editor when it starts or returns to an export;
 * disarmed by completed, error and cancelled. Main thread only.</p>
 */
public final class ExportDeathWatch {

    private static final String TAG = "ExportDeathWatch";
    @Nullable private static ExportDeathWatch instance;

    private final Context app;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final DeadExportRule rule = new DeadExportRule();
    private final Runnable check = this::check;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i == null ? null : i.getAction();
            if (a == null) return;
            switch (a) {
                case ExportService.ACTION_EXPORT_STARTED:
                case ExportService.ACTION_EXPORT_PROGRESS:
                case ExportService.ACTION_EXPORT_FINALIZING:
                case ExportService.ACTION_EXPORT_QUEUED:
                    arm();
                    break;
                case ExportService.ACTION_EXPORT_COMPLETED:
                case ExportService.ACTION_EXPORT_ERROR:
                case ExportService.ACTION_EXPORT_CANCELLED:
                    stop();
                    break;
                default:
                    break;
            }
        }
    };

    private ExportDeathWatch(@NonNull Context app) {
        this.app = app;
    }

    /** Start listening (once per process). Safe to call from every screen that shows an export. */
    @NonNull
    public static synchronized ExportDeathWatch install(@NonNull Context c) {
        if (instance == null) {
            ExportDeathWatch w = new ExportDeathWatch(c.getApplicationContext());
            IntentFilter f = new IntentFilter();
            f.addAction(ExportService.ACTION_EXPORT_STARTED);
            f.addAction(ExportService.ACTION_EXPORT_PROGRESS);
            f.addAction(ExportService.ACTION_EXPORT_FINALIZING);
            f.addAction(ExportService.ACTION_EXPORT_QUEUED);
            f.addAction(ExportService.ACTION_EXPORT_COMPLETED);
            f.addAction(ExportService.ACTION_EXPORT_ERROR);
            f.addAction(ExportService.ACTION_EXPORT_CANCELLED);
            try {
                ContextCompat.registerReceiver(w.app, w.receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED);
            } catch (Exception e) {
                FLog.w(TAG, "export death watch not registered", e);
            }
            instance = w;
        }
        return instance;
    }

    /** An export was just asked for, or a screen came back to one that should be running. */
    public static void expect(@NonNull Context c) {
        install(c).arm();
    }

    /** The person pressed Stop: whatever happens to the process next is not a failure. */
    public static synchronized void disarm() {
        if (instance != null) instance.stop();
    }

    private void arm() {
        if (rule.isWatching()) return;
        rule.arm(SystemClock.elapsedRealtime());
        ui.removeCallbacks(check);
        ui.postDelayed(check, DeadExportRule.CHECK_EVERY_MS);
    }

    private void stop() {
        rule.disarm();
        ui.removeCallbacks(check);
    }

    private void check() {
        if (rule.check(SystemClock.elapsedRealtime(), exportProcessAlive())) {
            FLog.e(TAG, "The :export process is gone without reporting an end: telling the screens it failed");
            ExportService.reportDeadExport(app);
            return;
        }
        if (rule.isWatching()) ui.postDelayed(check, DeadExportRule.CHECK_EVERY_MS);
    }

    /** True/false when Android can say whether the {@code :export} process exists, else null. */
    @Nullable
    private Boolean exportProcessAlive() {
        try {
            ActivityManager am = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return null;
            List<ActivityManager.RunningAppProcessInfo> list = am.getRunningAppProcesses();
            if (list == null) return null;
            int me = android.os.Process.myPid();
            boolean sawSelf = false, sawExport = false;
            for (ActivityManager.RunningAppProcessInfo p : list) {
                if (p.pid == me) sawSelf = true;
                if (p.processName != null && p.processName.endsWith(":export")) sawExport = true;
            }
            // A list without this very process is not a list to trust.
            return sawSelf ? sawExport : null;
        } catch (Exception e) {
            return null;
        }
    }
}
