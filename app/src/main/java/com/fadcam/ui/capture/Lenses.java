package com.fadcam.ui.capture;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.services.RecordingService;
import com.fadcam.utils.ServiceStartPolicy;
import com.fadcam.utils.ServiceUtils;
import com.fadcam.ui.capture.LensRule.Lens;

import java.util.List;

/**
 * Switching lenses, shared by Capture and the Remote; nothing here knows either screen. It saves the choice the
 * recorder reads when it opens a camera (the back lens id, front or back) and, when the recorder already has the
 * camera, asks it to let go or flip. Restarting an idle preview needs the screen's own surface, so
 * {@link #switchTo} only says when the caller has to start its preview again.
 * The decision itself is pure and tested: {@link LensRule#step}.
 */
public final class Lenses {

    private static final String TAG = "Lenses";

    private Lenses() {}

    /** True when the recorder can open this lens today (it is not hidden behind a logical camera). */
    public static boolean canSwitch(@Nullable Lens lens) {
        return LensRule.canSwitch(lens);
    }

    /** Whether a take may move from one lens to the other: back to back never (the recorder refuses it). */
    public static boolean switchableDuringTake(@Nullable Lens from, @Nullable Lens to) {
        return LensRule.switchableDuringTake(from, to);
    }

    /** The lens the recorder will open next, from the saved choice; null when the row is empty or dual is chosen. */
    @Nullable
    public static Lens current(@NonNull Context c, @Nullable List<Lens> row) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        CameraType t = p.getCameraSelection();
        if (t == null || t.isDual()) return null;
        String id = LensRule.activeId(row, t == CameraType.FRONT, p.getSelectedBackCameraId());
        int i = LensRule.indexOf(row, id);
        return i >= 0 ? row.get(i) : null;
    }

    /**
     * Switch to {@code lens}, as Capture's lens row always has: the front lens (or a back lens from the front) flips
     * through the recorder when it has the camera, else saves the choice; a back lens from the back saves
     * SharedPreferencesManager.setSelectedBackCameraId and, while the idle preview runs, stops it.
     *
     * @param previewRunning the caller's idle preview is running (the recorder has the camera, no take)
     * @param takeRunning    a take is running; only a front/back flip goes ahead then
     * @return true when the idle preview was stopped and the caller has to start it again on the new lens
     *         (Capture: START_PREVIEW_ONLY with its surface).
     */
    public static boolean switchTo(@NonNull Context c, @NonNull Lens lens, boolean previewRunning, boolean takeRunning) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        CameraType now = p.getCameraSelection();
        if (now == null) return false;
        boolean recorderHasCamera = previewRunning || takeRunning;
        switch (LensRule.step(lens, now == CameraType.FRONT, now.isDual(), takeRunning, previewRunning)) {
            case FLIP_FRONT:
                flip(c, CameraType.FRONT, recorderHasCamera);
                return false;
            case SAVE_FLIP_BACK:
                p.setSelectedBackCameraId(lens.id);
                flip(c, CameraType.BACK, recorderHasCamera);      // the recorder opens the saved back lens
                return false;
            case SAVE:
                p.setSelectedBackCameraId(lens.id);
                return false;
            case SAVE_RESTART:
                p.setSelectedBackCameraId(lens.id);
                stopPreview(c);
                return true;
            case NONE:
            default:
                return false;
        }
    }

    /** Front or back: live through the recorder when it has the camera, else the saved choice. */
    public static void flip(@NonNull Context c, @NonNull CameraType next, boolean recorderHasCamera) {
        if (recorderHasCamera) {
            Intent i = new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_SWITCH_CAMERA);
            i.putExtra(Constants.INTENT_EXTRA_CAMERA_TYPE_SWITCH, next.toString());
            try {
                c.startService(i);
            } catch (Exception e) {
                FLog.w(TAG, "flip: " + e.getMessage());
            }
        } else {
            SharedPreferencesManager.getInstance(c).sharedPreferences.edit()
                    .putString(Constants.PREF_CAMERA_SELECTION, next.toString()).apply();
        }
    }

    /** Let go of the idle preview's camera, the same intent Capture sends; only when the recorder runs. */
    private static void stopPreview(@NonNull Context c) {
        if (!ServiceUtils.isServiceRunning(c, RecordingService.class)) return;
        try {
            ServiceStartPolicy.startRecordingAction(c,
                    new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_PREVIEW_ONLY));
        } catch (Exception e) {
            FLog.w(TAG, "stop preview: " + e.getMessage());
        }
    }
}
