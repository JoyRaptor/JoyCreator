package com.fadcam.utils.camera;

import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.util.Range;
import android.util.Size;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.util.ArrayList;
import java.util.List;

import cc.joycreator.film.QuickSize;

/** What a camera says of filming many frames a second. */
public final class HighSpeedCaptureHelper {
    private static final String TAG = "HighSpeedCaptureHelper";

    private HighSpeedCaptureHelper() { }

    public static boolean isHighSpeedSupported(@NonNull CameraCharacteristics about, int rate) { return !quickEnough(about, rate).isEmpty(); }

    /** The size to film in at this rate: the one asked for, else the nearest, with 0 the largest; null when no size is quick enough. */
    @Nullable public static Size getBestHighSpeedSize(@NonNull CameraCharacteristics about, int rate, int width, int height) {
        List<Size> sizes = quickEnough(about, rate);
        List<int[]> plain = new ArrayList<>();
        for (Size s : sizes) plain.add(new int[]{s.getWidth(), s.getHeight()});
        int at = QuickSize.pick(plain, width, height);
        return at < 0 ? null : sizes.get(at);
    }

    private static List<Size> quickEnough(CameraCharacteristics about, int rate) {
        List<Size> out = new ArrayList<>();
        try {
            StreamConfigurationMap map = about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] all = map == null ? null : map.getHighSpeedVideoSizes();
            if (all == null) return out;
            for (Size s : all) {
                for (Range<Integer> r : map.getHighSpeedVideoFpsRangesFor(s)) {
                    if (r.getUpper() < rate) continue;
                    out.add(s);
                    break;
                }
            }
        } catch (RuntimeException e) {          // some cameras list a size and then deny it
            FLog.e(TAG, "The camera did not say its high speed sizes", e);
        }
        return out;
    }

    /** A request that holds every frame to its time, for a film (null) or another template; null when the camera refuses. */
    @Nullable public static CaptureRequest.Builder configureHighSpeedRequestBuilder(@NonNull CameraDevice camera, @Nullable Integer template, int rate,
                                                                                    @NonNull CameraCharacteristics about) {
        try {
            CaptureRequest.Builder b = camera.createCaptureRequest(template == null ? CameraDevice.TEMPLATE_RECORD : template);
            if (about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) != null) b.set(CaptureRequest.SENSOR_FRAME_DURATION, 1_000_000_000L / rate);
            return b;
        } catch (CameraAccessException | RuntimeException e) {
            FLog.e(TAG, "The camera refused a high speed request", e);
            return null;
        }
    }
}
