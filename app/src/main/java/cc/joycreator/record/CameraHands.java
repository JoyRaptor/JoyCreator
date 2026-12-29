package cc.joycreator.record;

import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CaptureRequest;
import android.hardware.display.DisplayManager;
import android.view.Display;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.service.TwoCameras;
import com.fadcam.opengl.CameraFilm;

/**
 * What the person changes on a camera that is open, in a take or in the picture before one: light, focus, zoom, lamp,
 * mirror. Each is remembered for the next time, and the pages that show it are told.
 */
final class CameraHands {
    private CameraHands() { }

    /** @return false when this is not one of them */
    static boolean obey(@NonNull Context c, @NonNull String what, @NonNull Intent i, @Nullable TwoCameras cam,
            @Nullable CameraFilm film, @NonNull CameraType type) {
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(c);
        switch (what) {
            case Constants.INTENT_ACTION_SET_EXPOSURE_COMPENSATION: {
                if (!i.hasExtra(Constants.EXTRA_EXPOSURE_COMPENSATION)) return true;
                int steps = i.getIntExtra(Constants.EXTRA_EXPOSURE_COMPENSATION, 0);
                prefs.setSavedExposureCompensation(steps);
                if (cam != null) cam.light(steps);
                LocalBroadcastManager.getInstance(c).sendBroadcast(new Intent(Constants.BROADCAST_ON_EXPOSURE_CHANGED)
                        .putExtra(Constants.EXTRA_BROADCAST_EXPOSURE_COMPENSATION, steps));
                return true;
            }
            case Constants.INTENT_ACTION_TOGGLE_AE_LOCK: {
                boolean hold = i.getBooleanExtra(Constants.EXTRA_AE_LOCK, false);
                prefs.setSavedAeLock(hold);
                if (cam != null) cam.holdLight(hold);
                return true;
            }
            case Constants.INTENT_ACTION_SET_AF_MODE: {
                if (!i.hasExtra(Constants.EXTRA_AF_MODE)) return true;
                int mode = i.getIntExtra(Constants.EXTRA_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
                prefs.setSavedAfMode(mode);
                if (cam != null) cam.focusMode(mode);
                return true;
            }
            case Constants.INTENT_ACTION_TAP_TO_FOCUS:
                if (cam != null && i.hasExtra(Constants.EXTRA_FOCUS_X) && i.hasExtra(Constants.EXTRA_FOCUS_Y)) {
                    cam.focus(i.getFloatExtra(Constants.EXTRA_FOCUS_X, 0.5f), i.getFloatExtra(Constants.EXTRA_FOCUS_Y, 0.5f),
                            turned(c), prefs.isFrontVideoMirrorEnabled());
                }
                return true;
            case Constants.INTENT_ACTION_SET_ZOOM_RATIO: {
                if (!i.hasExtra(Constants.EXTRA_ZOOM_RATIO)) return true;
                float ratio = i.getFloatExtra(Constants.EXTRA_ZOOM_RATIO, 1f);
                if (cam != null) cam.zoom(ratio);
                prefs.setSpecificZoomRatio(type, ratio);
                LocalBroadcastManager.getInstance(c).sendBroadcast(new Intent(Constants.BROADCAST_ON_ZOOM_CHANGED)
                        .putExtra(Constants.EXTRA_BROADCAST_ZOOM_RATIO, ratio)
                        .putExtra(Constants.EXTRA_BROADCAST_PAN_X, prefs.getSpecificPanX(type))
                        .putExtra(Constants.EXTRA_BROADCAST_PAN_Y, prefs.getSpecificPanY(type)));
                return true;
            }
            case Constants.INTENT_ACTION_SET_FRONT_VIDEO_MIRROR: {
                boolean on = i.getBooleanExtra(Constants.EXTRA_FRONT_VIDEO_MIRROR_ENABLED, prefs.isFrontVideoMirrorEnabled());
                prefs.setFrontVideoMirrorEnabled(on);
                if (film != null) film.setFrontVideoMirrorEnabled(on);
                LocalBroadcastManager.getInstance(c).sendBroadcast(
                        new Intent(Constants.BROADCAST_ON_MIRROR_CHANGED).putExtra(Constants.EXTRA_MIRROR_ENABLED, on));
                return true;
            }
            case Constants.INTENT_ACTION_TOGGLE_RECORDING_TORCH: {
                if (cam == null) return true;
                boolean on = cam.torch();
                prefs.sharedPreferences.edit().putBoolean(Constants.PREF_TORCH_STATE, on).apply();
                c.sendBroadcast(new Intent(Constants.BROADCAST_ON_TORCH_STATE_CHANGED)
                        .putExtra(Constants.INTENT_EXTRA_TORCH_STATE, on).setPackage(c.getPackageName()));
                return true;
            }
            default: return false;
        }
    }

    /** The picture begins as the person last had it, from a shortcut too. */
    static void asSaved(@NonNull Context c, @Nullable TwoCameras cam, @NonNull CameraType type) {
        if (cam == null) return;
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(c);
        float zoom = prefs.getSpecificZoomRatio(type);
        if (Math.abs(zoom - 1f) > 0.01f) cam.zoom(zoom);
        int steps = prefs.getSavedExposureCompensation();
        if (steps != 0) cam.light(steps);
        if (prefs.isAeLockedSaved()) cam.holdLight(true);
        if (prefs.getSavedAfMode() == CaptureRequest.CONTROL_AF_MODE_OFF) cam.focusMode(CaptureRequest.CONTROL_AF_MODE_OFF);
    }

    /** How far the page is turned from upright. */
    private static int turned(Context c) {
        DisplayManager m = c.getSystemService(DisplayManager.class);
        Display d = m == null ? null : m.getDisplay(Display.DEFAULT_DISPLAY);
        return d == null ? 0 : d.getRotation() * 90;
    }
}
