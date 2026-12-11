package com.fadcam.ui.capture;

import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.util.SizeF;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.capture.LensRule.Lens;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reads the phone's lenses from camera2 the way Video settings lists back cameras (VideoSettingsFragment
 * detectAvailableBackCameras: every id in getCameraIdList, facing, first focal length), adding the sensor size for a
 * fair comparison and leaving out depth-only sensors. On API 28+ it also lists the physical sub-cameras of each
 * logical back camera, marked PHYSICAL_ONLY when only reachable through it. Returns the row arranged by {@link LensRule}.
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
            String[] ids = cm.getCameraIdList();
            Set<String> listed = new HashSet<>(Arrays.asList(ids));
            Set<String> seen = new HashSet<>();
            Set<String> failed = SharedPreferencesManager.getInstance(c).getFailedPhysicalCameraIds();
            for (String id : ids) {
                CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                if (facing == null) continue;
                int f;
                if (facing == CameraCharacteristics.LENS_FACING_BACK) f = LensRule.FACING_BACK;
                else if (facing == CameraCharacteristics.LENS_FACING_FRONT) f = LensRule.FACING_FRONT;
                else continue;                                   // external cameras are not in this row
                if (!canFilm(ch)) continue;
                raw.add(lens(id, f, ch, LensRule.Reach.DIRECT));
                seen.add(id);
                if (f == LensRule.FACING_BACK && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    addPhysical(cm, id, ch, listed, seen, failed, raw);
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "read: " + e.getMessage());
        }
        return LensRule.arrange(raw, Constants.DEFAULT_BACK_CAMERA_ID);
    }

    /**
     * The physical sub-cameras of a logical back multi-camera that are not listed by their own id (PHYSICAL_ONLY):
     * the recorder opens the logical camera {@code logicalId} and routes its outputs to them (FR1-lens2, LensOpen);
     * one this phone refused before is marked failed and stays dimmed. One the phone also lists directly is
     * left to that DIRECT entry ({@link LensRule#reachOf}); LensRule.arrange drops twins of the same field.
     */
    @RequiresApi(api = Build.VERSION_CODES.P)
    private static void addPhysical(@NonNull CameraManager cm, @NonNull String logicalId,
                                    @NonNull CameraCharacteristics logical, @NonNull Set<String> listed,
                                    @NonNull Set<String> seen, @NonNull Set<String> failed, @NonNull List<Lens> raw) {
        if (!has(logical, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)) return;
        Set<String> physical = logical.getPhysicalCameraIds();
        if (physical == null) return;
        for (String pid : physical) {
            if (pid == null || seen.contains(pid)) continue;
            if (LensRule.reachOf(pid, listed) == LensRule.Reach.DIRECT) continue;   // listed in its own right
            try {
                CameraCharacteristics pch = cm.getCameraCharacteristics(pid);
                if (!canFilm(pch)) continue;
                Lens d =lens(pid, LensRule.FACING_BACK, pch, LensRule.Reach.PHYSICAL_ONLY);
                raw.add(new Lens(pid, LensRule.FACING_BACK, d.focalMm, d.sensorDiagMm, logicalId, failed.contains(pid)));
                seen.add(pid);
            } catch (Exception e) {
                FLog.w(TAG, "physical " + pid + ": " + e.getMessage());
            }
        }
    }

    @NonNull
    private static Lens lens(@NonNull String id, int facing, @NonNull CameraCharacteristics ch, LensRule.Reach reach) {
        float[] focals = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        float focal = focals != null && focals.length > 0 ? focals[0] : 0f;
        SizeF s = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        float diag = s != null ? (float) Math.hypot(s.getWidth(), s.getHeight()) : 0f;
        return new Lens(id, facing, focal, diag, reach);
    }

    private static boolean has(@NonNull CameraCharacteristics ch, int capability) {
        int[] caps = ch.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
        if (caps == null) return false;
        for (int cap : caps) if (cap == capability) return true;
        return false;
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
