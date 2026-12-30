package com.fadcam.dualcam;

import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Whether this phone may try to film with a front and a back camera at once, and with which two. A phone that has both may
 * try: many that never say they can, can. When the phone does say which cameras run together, a pair from that list is taken.
 */
public final class DualCameraCapability {

    private static final String TAG = "TwoCameras";

    private final Context app;
    @Nullable private SecondCameraPlan.Pair pair;
    @Nullable private String why;

    public DualCameraCapability(@NonNull Context c) { app = c.getApplicationContext(); }

    public boolean isSupported() { return pair() != null; }

    /** Why not, for the log; null when it can be tried. */
    @Nullable public String getUnsupportedReason() { return pair() == null ? why : null; }

    @Nullable public String getConcurrentFrontCameraId() {
        SecondCameraPlan.Pair p = pair();
        return p == null ? null : p.front();
    }

    @Nullable public String getConcurrentBackCameraId() {
        SecondCameraPlan.Pair p = pair();
        return p == null ? null : p.back();
    }

    /** The phone itself says these two run together; if not, it may still work. */
    public boolean isConcurrentApiConfirmed() {
        SecondCameraPlan.Pair p = pair();
        return p != null && p.sure();
    }

    /** Asked once; a "no" is asked again, for a camera that was only away for a moment. */
    @Nullable private synchronized SecondCameraPlan.Pair pair() {
        if (pair != null) return pair;
        List<String> fronts = new ArrayList<>(), backs = new ArrayList<>();
        Collection<? extends Collection<String>> together = List.of();
        try {
            CameraManager cameras = app.getSystemService(CameraManager.class);
            if (cameras == null) {
                why = "no camera service";
                return null;
            }
            for (String id : cameras.getCameraIdList()) {
                Integer way = facing(cameras, id);
                if (way == null) continue;
                if (way == CameraCharacteristics.LENS_FACING_FRONT) fronts.add(id);
                else if (way == CameraCharacteristics.LENS_FACING_BACK) backs.add(id);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) together = together(cameras);
        } catch (Exception e) {
            FLog.w(TAG, "the cameras could not be asked", e);
            why = "the cameras could not be asked: " + e.getMessage();
            return null;
        }
        pair = SecondCameraPlan.pair(fronts, backs, together);
        why = pair != null ? null : fronts.isEmpty() ? "no front camera" : "no back camera";
        FLog.i(TAG, pair != null ? "two cameras: " + pair : "one camera at a time: " + why);
        return pair;
    }

    @Nullable private static Integer facing(@NonNull CameraManager cameras, @NonNull String id) {
        try {
            return cameras.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
        } catch (Exception e) {
            FLog.w(TAG, "camera " + id + " does not say where it looks", e);
            return null;
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    @NonNull private static Collection<? extends Collection<String>> together(@NonNull CameraManager cameras) {
        try {
            return cameras.getConcurrentCameraIds();
        } catch (Exception e) {
            FLog.w(TAG, "the phone does not say which cameras run together", e);
            return List.of();
        }
    }
}
