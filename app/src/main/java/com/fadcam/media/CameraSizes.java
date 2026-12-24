package com.fadcam.media;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.util.Size;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.CameraType;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a camera of this phone can film, asked of the camera itself. The recorder, the live picture and the settings page
 * all come here, so a size on the page is a size in the file.
 */
public final class CameraSizes {
    private static final String TAG = "CameraSizes";
    private static final Map<String, List<int[]>> SIZES = new ConcurrentHashMap<>();

    private CameraSizes() {}

    /** Every size this camera draws moving pictures in; empty when it does not say. */
    @NonNull
    public static List<int[]> offered(@NonNull Context c, @Nullable String cameraId) {
        if (cameraId == null) return new ArrayList<>();
        List<int[]> known = SIZES.get(cameraId);
        if (known != null) return known;
        List<int[]> out = new ArrayList<>();
        try {
            StreamConfigurationMap map = about(c, cameraId).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes = map == null ? null : map.getOutputSizes(SurfaceTexture.class);
            if (sizes != null) for (Size s : sizes) out.add(new int[]{s.getWidth(), s.getHeight()});
            if (!out.isEmpty()) SIZES.put(cameraId, out);
        } catch (Exception e) {
            FLog.w(TAG, "offered " + cameraId + ": " + e.getMessage());
        }
        return out;
    }

    /** What is filmed with this camera now: the chosen size, or the nearest one the camera really has. */
    @NonNull
    public static Size film(@NonNull Context c, @NonNull SharedPreferencesManager prefs, @Nullable String cameraId) {
        Size want = prefs.getCameraResolution();
        return fit(c, cameraId, want.getWidth(), want.getHeight());
    }

    /**
     * What the camera draws for a page that shows what the film leaves out: its whole picture, no finer than a screen needs.
     * The film's own size when the camera has nothing bigger, or the film is all of it.
     */
    @NonNull
    public static Size all(@NonNull Context c, @Nullable String cameraId, @NonNull Size film) {
        int[] s = sensor(c, cameraId);
        if (s[0] <= 0 || s[1] <= 0 || FilmShape.whole(s[0], s[1], film.getWidth(), film.getHeight())) return film;
        int side = Math.min(1080, Math.min(film.getWidth(), film.getHeight()));
        Size z = fit(c, cameraId, Math.round(side * (s[0] / (float) s[1])), side);
        return FilmShape.whole(s[0], s[1], z.getWidth(), z.getHeight()) ? z : film;
    }

    /** This size, or the nearest one this camera has. */
    @NonNull
    public static Size fit(@NonNull Context c, @Nullable String cameraId, int w, int h) {
        int[] s = FilmShape.fit(offered(c, cameraId), w, h);
        return new Size(s[0], s[1]);
    }

    /** The camera behind a choice: the chosen back lens, or the first front camera. */
    @Nullable
    public static String id(@NonNull Context c, @NonNull SharedPreferencesManager prefs, @NonNull CameraType camera) {
        if (camera != CameraType.FRONT) return prefs.getSelectedBackCameraId();
        try {
            CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            for (String id : cm.getCameraIdList()) {
                Integer facing = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) return id;
            }
        } catch (Exception e) {
            FLog.w(TAG, "id: " + e.getMessage());
        }
        return null;
    }

    /** {width, height} of the camera's whole picture; zeros when it does not say. */
    @NonNull
    public static int[] sensor(@NonNull Context c, @Nullable String cameraId) {
        try {
            if (cameraId != null) {
                Rect r = about(c, cameraId).get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
                if (r != null) return new int[]{r.width(), r.height()};
            }
        } catch (Exception e) {
            FLog.w(TAG, "sensor " + cameraId + ": " + e.getMessage());
        }
        return new int[]{0, 0};
    }

    @NonNull
    public static CameraCharacteristics about(@NonNull Context c, @NonNull String cameraId) throws Exception {
        return ((CameraManager) c.getSystemService(Context.CAMERA_SERVICE)).getCameraCharacteristics(cameraId);
    }
}
