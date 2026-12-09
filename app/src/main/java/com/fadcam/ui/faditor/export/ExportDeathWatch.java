package com.fadcam.ui.faditor.export;

import android.app.ActivityManager;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

import java.util.List;

/**
 * STU-1n: notices when the {@code :export} process dies mid-export and says so, the way a normal
 * failure does: it writes the failure into the export's result ledger (so an editor that comes
 * back later announces it) and sends {@link ExportService#ACTION_EXPORT_ERROR}. Every screen that
 * follows an export (editor, Library, lobby hairline, live pill) already handles that broadcast,
 * so they all drop "Exporting" and the editor offers Retry ({@link ExportFailureCause#PROCESS_DIED}).
 *
 * <p>Runs in the main process only, installed once from the Application. It looks every
 * {@link #LOOK_MS} while an export is running and does nothing otherwise.</p>
 */
public final class ExportDeathWatch {

    static final long LOOK_MS = 3000L;

    private final Application app;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExportDeathCheck check = new ExportDeathCheck();
    @Nullable private String projectId;

    private final Runnable look = this::look;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i != null ? i.getAction() : null;
            if (a == null) return;
            if (ExportService.ACTION_EXPORT_STARTED.equals(a) || ExportService.ACTION_EXPORT_PROGRESS.equals(a)) {
                String id = i.getStringExtra(ExportService.EXTRA_PROJECT_ID);
                if (id != null) projectId = id;
                if (!check.armed()) {
                    check.arm();
                    ui.removeCallbacks(look);
                    ui.postDelayed(look, LOOK_MS);
                } else {
                    check.arm(); // fresh progress: start counting misses again
                }
            } else {
                check.disarm();
                ui.removeCallbacks(look);
            }
        }
    };

    private ExportDeathWatch(@NonNull Application app) {
        this.app = app;
    }

    /** Start watching. Call once from {@code Application.onCreate}; a no-op outside the main process. */
    public static void install(@NonNull Application app) {
        try {
            if (!app.getPackageName().equals(processName(app, android.os.Process.myPid()))) return;
            ExportDeathWatch w = new ExportDeathWatch(app);
            IntentFilter f = new IntentFilter();
            f.addAction(ExportService.ACTION_EXPORT_STARTED);
            f.addAction(ExportService.ACTION_EXPORT_PROGRESS);
            f.addAction(ExportService.ACTION_EXPORT_COMPLETED);
            f.addAction(ExportService.ACTION_EXPORT_ERROR);
            f.addAction(ExportService.ACTION_EXPORT_CANCELLED);
            ContextCompat.registerReceiver(app, w.receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED);
        } catch (Exception ignored) {
            // No watch is better than a crash at launch.
        }
    }

    private void look() {
        boolean alive = exportProcessAlive();
        boolean notice = ExportService.isRunning(app);
        if (check.look(alive, notice)) {
            announce();
        } else if (check.armed()) {
            ui.postDelayed(look, LOOK_MS);
        }
    }

    private void announce() {
        String msg = app.getString(R.string.faditor_export_process_died);
        ExportService.writeTerminalResult(app, "error", null, msg, ExportFailureCause.PROCESS_DIED_CLASS);
        Intent b = new Intent(ExportService.ACTION_EXPORT_ERROR);
        b.setPackage(app.getPackageName());
        b.putExtra(ExportService.EXTRA_ERROR_MESSAGE, msg);
        b.putExtra(ExportService.EXTRA_ERROR_CLASS, ExportFailureCause.PROCESS_DIED_CLASS);
        if (projectId != null) b.putExtra(ExportService.EXTRA_PROJECT_ID, projectId);
        app.sendBroadcast(b);
    }

    private boolean exportProcessAlive() {
        String want = app.getPackageName() + ":export";
        List<ActivityManager.RunningAppProcessInfo> ps = runningProcesses(app);
        if (ps == null) return true; // cannot tell: never call it dead on a guess
        for (ActivityManager.RunningAppProcessInfo p : ps) {
            if (want.equals(p.processName)) return true;
        }
        return false;
    }

    @Nullable
    private static String processName(@NonNull Context c, int pid) {
        List<ActivityManager.RunningAppProcessInfo> ps = runningProcesses(c);
        if (ps == null) return null;
        for (ActivityManager.RunningAppProcessInfo p : ps) if (p.pid == pid) return p.processName;
        return null;
    }

    @Nullable
    private static List<ActivityManager.RunningAppProcessInfo> runningProcesses(@NonNull Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        return am != null ? am.getRunningAppProcesses() : null;
    }
}
