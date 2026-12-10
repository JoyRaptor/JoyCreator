package com.fadcam.ui.capture;

import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.util.SizeF;

import androidx.annotation.NonNull;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.ui.capture.LensRule.Lens;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Reads the phone's lenses from camera2 the way Video settings lists back cameras (VideoSettingsFragment
 * detectAvailableBackCameras: every id in getCameraIdList, facing, first focal length), adding the sensor size for a
 * fair comparison and leaving out depth-only sensors. Returns the row already arranged by {@link LensRule}.
 */
public final class LensList {

    private static final String TAG = "LensList";

    private LensList() {}

    @NonNull
    public static List<Lens> read(@NonNull Context c) {
        List<Lens> raw = new ArrayList<>();
        try {
            CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return Collections.emptyList();
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                if (facing == null) continue;
                int f;
                if (facing == CameraCharacteristics.LENS_FACING_BACK) f = LensRule.FACING_BACK;
                else if (facing == CameraCharacteristics.LENS_FACING_FRONT) f = LensRule.FACING_FRONT;
                else continue;                                   // external cameras are not in this row
                if (!canFilm(ch)) continue;
                float[] focals = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                float focal = focals != null && focals.length > 0 ? focals[0] : 0f;
                SizeF s = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
                float diag = s != null ? (float) Math.hypot(s.getWidth(), s.getHeight()) : 0f;
                raw.add(new Lens(id, f, focal, diag));
            }
        } catch (Exception e) {
            FLog.w(TAG, "read: " + e.getMessage());
        }
        return LensRule.arrange(raw, Constants.DEFAULT_BACK_CAMERA_ID);
    }

    /** A depth-only sensor reports no BACKWARD_COMPATIBLE capability and cannot give a picture. */
    private static boolean canFilm(@NonNull CameraCharacteristics ch) {
        int[] caps = ch.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
        if (caps == null) return true;
        for (int cap : caps) {
            if (cap == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE) return true;
        }
        return false;
    }
}
