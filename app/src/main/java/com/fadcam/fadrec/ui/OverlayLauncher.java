package com.fadcam.fadrec.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

/**
 * Starts and stops the floating screen-recording overlay ({@link AnnotationService}) from anywhere: the classic
 * Capture home's Menu switch and the Lobby's Capture room both go through here, so the permission explainer, the
 * saved on/off setting and the service start are one code path.
 */
public final class OverlayLauncher {
    private static final String TAG = "OverlayLauncher";

    /** What a tap on an overlay toggle does. */
    public enum Step { ASK_PERMISSION, START, STOP }

    private OverlayLauncher() { }

    /** The decision behind a toggle: a running overlay is put away; otherwise it starts once the permission is held. */
    @NonNull
    public static Step decide(boolean canDrawOverlays, boolean running) {
        if (running) return Step.STOP;
        return canDrawOverlays ? Step.START : Step.ASK_PERMISSION;
    }

    public static boolean isRunning() { return AnnotationService.isRunning; }

    public static boolean canDraw(@NonNull Context c) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(c);
    }

    /**
     * One tap on a toggle: stop, start, or explain and ask for the overlay permission (the caller's launcher then
     * calls {@link #onPermissionResult} when the person comes back from Android's page).
     */
    @NonNull
    public static Step toggle(@NonNull Context c, @Nullable ActivityResultLauncher<Intent> permissionLauncher) {
        Step step = decide(canDraw(c), isRunning());
        switch (step) {
            case STOP: stop(c); break;
            case START: start(c); break;
            default: explainThenAsk(c, permissionLauncher); break;
        }
        return step;
    }

    /** Back from Android's overlay page: start if it was allowed, else say it is needed. True when started. */
    public static boolean onPermissionResult(@NonNull Context c) {
        if (canDraw(c)) {
            start(c);
            return true;
        }
        com.fadcam.Utils.showQuickToast(c, R.string.floating_controls_permission_needed);
        return false;
    }

    /** Saves the overlay as on and starts its service. */
    public static void start(@NonNull Context c) { start(c, null); }

    /** The same with its menu open, or the menu of the one that is up already. */
    public static void startWithMenu(@NonNull Context c) { start(c, AnnotationService.ACTION_OPEN_MENU); }

    private static void start(@NonNull Context c, @Nullable String action) {
        SharedPreferencesManager.getInstance(c).setFloatingControlsEnabled(true);
        try {
            Intent intent = new Intent(c, AnnotationService.class).setAction(action);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                c.startForegroundService(intent);
            } else {
                c.startService(intent);
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error starting annotation service", e);
        }
    }

    /** Saves the overlay as off and stops its service. */
    public static void stop(@NonNull Context c) {
        SharedPreferencesManager.getInstance(c).setFloatingControlsEnabled(false);
        try {
            c.stopService(new Intent(c, AnnotationService.class));
        } catch (Exception e) {
            FLog.e(TAG, "Error stopping annotation service", e);
        }
    }

    @NonNull
    public static Intent permissionIntent(@NonNull Context c) {
        return new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + c.getPackageName()));
    }

    /** The PERMISSION explainer, then Android's "Display over other apps" page for this app. */
    public static void explainThenAsk(@NonNull Context c, @Nullable ActivityResultLauncher<Intent> launcher) {
        com.fadcam.ui.faditor.StudioDialog.builder(c).kind(com.fadcam.ui.dialogkit.DialogKind.PERMISSION)
                .setTitle(R.string.floating_controls_permission_title)
                .setMessage(R.string.floating_controls_permission_message)
                .setPositiveButton(R.string.floating_controls_permission_grant, (dialog, which) -> openPermissionPage(c, launcher))
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> dialog.dismiss())
                .setCancelable(true)
                .create()
                .show();
    }

    private static void openPermissionPage(@NonNull Context c, @Nullable ActivityResultLauncher<Intent> launcher) {
        try {
            if (launcher != null) {
                launcher.launch(permissionIntent(c));
            } else {
                c.startActivity(permissionIntent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        } catch (Exception e) {
            FLog.e(TAG, "Error requesting overlay permission: " + e.getMessage(), e);
            try {
                c.startActivity(permissionIntent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e2) {
                FLog.e(TAG, "Fallback also failed: " + e2.getMessage(), e2);
                com.fadcam.Utils.showQuickToast(c, R.string.floating_controls_permission_needed);
            }
        }
    }
}
