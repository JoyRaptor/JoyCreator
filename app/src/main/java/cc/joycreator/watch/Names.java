package cc.joycreator.watch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.tasks.components.containers.Category;
import com.google.mediapipe.tasks.components.containers.Detection;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Finds people, animals, vehicles and things in a picture, on this device alone. */
public final class Names implements AutoCloseable {
    private static final String TAG = "Names", MODEL = "models/efficientdet_lite1.tflite";
    /** Less sure, or smaller (a share of the picture), or more than so many are not told. */
    private static final float SURE = 0.2f, SMALL = 0.003f;
    private static final int MOST = 40;
    /** The whole picture as the camera gives it: halved first, it was surely seen less often (28 looks for 30; Note 9). */
    private static final int LONGEST = 1920;

    private final ObjectDetector finder;
    private long complained;

    public Names(@NonNull Context c) {
        ObjectDetector made = null;
        // The finder is ARM code. A PC-type processor (a Chromebook, an emulator) only translates it, and the translator can end
        // the whole app at the first look, a running take with it. Without names, movement alone is watched.
        if (Build.SUPPORTED_ABIS.length > 0 && Build.SUPPORTED_ABIS[0].startsWith("x86")) {
            FLog.w(TAG, "this processor only translates the finder: people and things are not told apart");
        } else {
            try {
                made = ObjectDetector.createFromOptions(c, ObjectDetector.ObjectDetectorOptions.builder()
                        .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
                        .setRunningMode(RunningMode.IMAGE).setScoreThreshold(SURE).setMaxResults(MOST).build());
            } catch (Throwable t) {
                FLog.e(TAG, "no names on this phone", t);
            }
        }
        finder = made;
    }

    /** This phone can tell people and things apart. */
    public boolean works() {
        return finder != null;
    }

    @NonNull public List<Thing> in(@NonNull CameraPicture picture) {
        return finder == null ? Collections.emptyList() : in(picture.bitmap(LONGEST));
    }

    @NonNull public List<Thing> in(@NonNull Bitmap picture) {
        if (finder == null) return Collections.emptyList();
        List<Thing> out = new ArrayList<>();
        try {
            float w = picture.getWidth(), h = picture.getHeight();
            for (Detection d : finder.detect(new BitmapImageBuilder(picture).build()).detections()) {
                Category best = null;
                for (Category c : d.categories()) if (best == null || c.score() > best.score()) best = c;
                if (best == null || best.score() < SURE) continue;
                RectF box = d.boundingBox();
                float l = share(box.left / w), t = share(box.top / h), r = share(box.right / w), b = share(box.bottom / h);
                if (r - l > SMALL && b - t > SMALL) out.add(new Thing(name(best), best.score(), (l + r) / 2, (t + b) / 2, r - l, b - t));
            }
        } catch (Throwable t) {                          // one look without names is no reason to end a take
            long now = SystemClock.elapsedRealtime();
            if (complained == 0 || now - complained > 5000) {
                complained = now;
                FLog.w(TAG, "a look without names", t);
            }
        }
        return out;
    }

    private static String name(Category c) {
        String name = c.categoryName() == null ? "" : c.categoryName().trim();
        if (name.isEmpty()) name = c.displayName() == null ? "" : c.displayName().trim();
        return name.isEmpty() ? "object" : name.toLowerCase(Locale.US);
    }

    private static float share(float v) {
        return Math.max(0, Math.min(1, v));
    }

    @Override public void close() {
        if (finder != null) finder.close();
    }
}
