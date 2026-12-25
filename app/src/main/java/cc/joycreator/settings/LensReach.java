package cc.joycreator.settings;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.util.Range;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** What the phone says of its lenses: how far they zoom and how wide they see. A lens that says nothing is an ordinary one. */
public final class LensReach {

    private static final float USUAL_MOST = 5f;
    /** Millimetres; below this a phone's lens sees wide. */
    private static final float WIDE_MM = 8f;

    private LensReach() { }

    @Nullable private static <T> T ask(Context c, @Nullable String lens, CameraCharacteristics.Key<T> what) {
        CameraManager all = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
        if (all == null || lens == null) return null;
        try {
            return all.getCameraCharacteristics(lens).get(what);
        } catch (CameraAccessException | RuntimeException e) {       // away, or not a lens of this phone
            return null;
        }
    }

    public static float most(@NonNull Context c, @Nullable String lens) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return USUAL_MOST;
        Range<Float> r = ask(c, lens, CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
        return r != null ? r.getUpper() : USUAL_MOST;
    }

    public static boolean wide(@NonNull Context c, @Nullable String lens) {
        float[] mm = ask(c, lens, CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        return mm != null && mm.length > 0 && mm[0] <= WIDE_MM;
    }

    /** The first camera that faces the person, or null. */
    @Nullable public static String front(@NonNull Context c) {
        CameraManager all = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
        if (all == null) return null;
        try {
            for (String lens : all.getCameraIdList()) {
                Integer faces = ask(c, lens, CameraCharacteristics.LENS_FACING);
                if (faces != null && faces == CameraCharacteristics.LENS_FACING_FRONT) return lens;
            }
        } catch (CameraAccessException | RuntimeException ignored) { }
        return null;
    }
}
