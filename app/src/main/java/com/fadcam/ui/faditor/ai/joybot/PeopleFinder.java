package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.avatar.MediaPipeTrackingSource;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.ByteBufferExtractor;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.core.Delegate;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker;
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * The people in a photo (P110), found on the phone: the body model the avatar camera already uses also says which points of
 * the picture belong to each body. Nothing is sent anywhere. {@link PersonCut} does the rest.
 */
public final class PeopleFinder {
    private PeopleFinder() { }

    private static final int MOST = 6, SIDE = 512;

    /** The body model could not run on this phone. */
    public static final class Problem extends Exception {
        Problem(Throwable cause) { super(cause); }
    }

    /** Everyone found, from the left; empty when nobody is. Takes a second or so: not for the main thread. */
    @NonNull
    public static List<PersonCut.Person> find(@NonNull Context app, @NonNull Bitmap photo) throws Problem {
        float k = Math.min(1f, SIDE / (float) Math.max(photo.getWidth(), photo.getHeight()));
        int w = Math.max(1, Math.round(photo.getWidth() * k)), h = Math.max(1, Math.round(photo.getHeight() * k));
        List<PersonCut.Person> out = new ArrayList<>();
        try {
            PoseLandmarker.PoseLandmarkerOptions options = PoseLandmarker.PoseLandmarkerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath(MediaPipeTrackingSource.POSE_ASSET)
                            .setDelegate(Delegate.CPU).build())
                    .setRunningMode(RunningMode.IMAGE)
                    .setNumPoses(MOST)
                    .setMinPoseDetectionConfidence(0.4f)
                    .setOutputSegmentationMasks(true)
                    .build();
            PoseLandmarker model = PoseLandmarker.createFromOptions(app, options);
            try {
                for (int[] part : PersonCut.parts(photo.getWidth(), photo.getHeight())) {
                    PoseLandmarkerResult result = model.detect(new BitmapImageBuilder(looked(photo, part[0], part[1])).build());
                    if (!result.segmentationMasks().isPresent()) continue;
                    int x = Math.round(part[0] * k), pw = Math.max(1, Math.round(part[1] * k));
                    for (MPImage m : result.segmentationMasks().get()) {
                        out.add(PersonCut.placed(floats(m), m.getWidth(), m.getHeight(), x, pw, w, h));
                    }
                }
            } finally {
                model.close();
            }
        } catch (RuntimeException | LinkageError e) {   // SH1-b: a phone without the MediaPipe library must not crash
            com.fadcam.FLog.w("PeopleFinder", "the body model did not run", e);
            throw new Problem(e);
        }
        return PersonCut.fromTheLeft(out);
    }

    /** One part of the photo, at the size the body model works with. */
    private static Bitmap looked(Bitmap photo, int x, int pw) {
        float k = Math.min(1f, SIDE / (float) Math.max(pw, photo.getHeight()));
        Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(pw * k)), Math.max(1, Math.round(photo.getHeight() * k)),
                Bitmap.Config.ARGB_8888);
        new Canvas(b).drawBitmap(photo, new Rect(x, 0, x + pw, photo.getHeight()), new Rect(0, 0, b.getWidth(), b.getHeight()),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        return b;
    }

    private static float[] floats(MPImage m) {
        int w = m.getWidth(), h = m.getHeight();
        ByteBuffer bytes = ByteBufferExtractor.extract(m);
        bytes.order(ByteOrder.nativeOrder()).rewind();
        float[] mask = new float[w * h];
        if (bytes.remaining() >= mask.length * 4) {
            bytes.asFloatBuffer().get(mask);
        } else {
            for (int i = 0; i < mask.length; i++) mask[i] = (bytes.get(i) & 255) / 255f;
        }
        return mask;
    }
}
