package com.fadcam.ui.player.edit;

import android.content.Context;
import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.FLog;
import com.fadcam.ui.faditor.avatar.MediaPipeTrackingSource;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.core.Delegate;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;

/**
 * PTK-12 / PTK-13: where the eyes are in every frame of a video file, for Lock on my eyes and Crop follows the face.
 * FFmpeg decodes small RGBA frames into a pipe; the Avatar room's MediaPipe face model (VIDEO mode, one face) reads
 * each, up to 30 a second, and the two iris centres become a {@link FacePath.Sample} in picture pixels.
 */
final class FaceTracker {
    private static final String TAG = "FaceTracker";
    /** Analysis frames are this wide: a face across a room is still big enough to find. */
    static final int W = 480;

    private FaceTracker() {}

    /**
     * @param times every frame's time (display order); one sample per analysed frame
     * @return the samples (eyes null where no face was found)
     */
    @NonNull
    static List<FacePath.Sample> track(@NonNull Context app, @NonNull String input, @NonNull MediaFacts f,
                                       @NonNull double[] times, @Nullable IntConsumer percent) throws Exception {
        return scan(app, input, f, times, percent, 1, false, (t, r) -> new FacePath.Sample(t, eyes(r, f.width, f.height)), s -> s.eyes != null);
    }

    /**
     * A quick look at the key frames alone (a phone films one a second), so a long clip with nobody in it says so in
     * seconds. Not for Blur faces: a face there for half a second must still be found.
     *
     * @return true only when there were enough key frames to be sure and none had a face
     */
    static boolean nobody(@NonNull Context app, @NonNull String input, @NonNull MediaFacts f) throws Exception {
        List<Boolean> keys = scan(app, input, f, new double[0], null, 1, true, (t, r) -> eyes(r, f.width, f.height) != null, b -> b);
        return !keys.contains(true) && keys.size() * 2.5 >= f.seconds();
    }

    /** PTK-18: every face's box in every analysed frame (up to {@link FaceBlur#MAX_FACES} at once). */
    @NonNull
    static List<FaceBlur.Frame> boxes(@NonNull Context app, @NonNull String input, @NonNull MediaFacts f,
                                      @NonNull double[] times, @Nullable IntConsumer percent) throws Exception {
        return scan(app, input, f, times, percent, FaceBlur.MAX_FACES, false,
                (t, r) -> new FaceBlur.Frame(t, boxes(r, f.width, f.height)), s -> !s.boxes.isEmpty());
    }

    /** One analysed frame: its time and what the model saw (null when it could not read the frame). */
    private interface Look<T> { T of(double t, @Nullable FaceLandmarkerResult r); }

    /** @param quick only the key frames, and only until the first one with a face */
    private static <T> List<T> scan(Context app, String input, MediaFacts f, double[] times, @Nullable IntConsumer percent,
                                    int faces, boolean quick, Look<T> look, java.util.function.Predicate<T> found) throws Exception {
        int aw = W, ah = Math.max(2, (int) Math.round(W * (double) f.height / f.width) & ~1);
        int every = !quick && f.fps > 33 ? (int) Math.round(f.fps / 30.0) : 1;     // up to 30 looks a second
        FaceLandmarker lm = landmarker(app, faces);
        if (lm == null) throw new IllegalStateException("the face model didn't load");
        String pipe = FFmpegKitConfig.registerNewFFmpegPipe(app);
        CountDownLatch decoded = new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean open = new java.util.concurrent.atomic.AtomicBoolean();
        List<T> out = new ArrayList<>();
        try {
            FFmpegSession dec = FFmpegKit.executeWithArgumentsAsync(new String[]{"-nostdin", "-y", "-hide_banner",
                    "-v", "error", "-skip_frame", quick ? "nokey" : "default", "-i", input, "-map", "0:v:0", "-vf", "scale=" + aw + ":" + ah + ",format=rgba",
                    "-fps_mode", "passthrough", "-f", "rawvideo", pipe}, s -> {
                // It died before it opened the pipe: open it, so the reader below isn't left waiting. Never once the
                // reader has it: with the reader gone, opening it would wait for ever.
                if (!ReturnCode.isSuccess(s.getReturnCode()) && !open.get()) {
                    try { new FileOutputStream(pipe).close(); } catch (Exception ignored) { }
                }
                decoded.countDown();
            });
            QuickEditRunner.mayStop(dec);
            Bitmap bmp = Bitmap.createBitmap(aw, ah, Bitmap.Config.ARGB_8888);
            byte[] buf = new byte[aw * ah * 4];
            long lastStamp = -1;
            int i = 0, seen = 0;
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(pipe), buf.length * 2))) {
                open.set(true);
                while (true) {
                    try { in.readFully(buf); } catch (EOFException e) { break; }
                    double t = i < times.length ? times[i] : (times.length > 0 ? times[times.length - 1] : 0) + (i - times.length + 1) / f.fps;
                    if (i % every == 0 && !(quick && seen > 0)) {
                        bmp.copyPixelsFromBuffer(ByteBuffer.wrap(buf));
                        long stamp = Math.max(lastStamp + 1, Math.round(t * 1000));
                        lastStamp = stamp;
                        FaceLandmarkerResult r = null;
                        try {
                            r = lm.detectForVideo(new BitmapImageBuilder(bmp).build(), stamp);
                        } catch (RuntimeException e) {
                            // one bad frame never sinks the read
                        }
                        T one = look.of(t, r);
                        if (found.test(one) && ++seen == 1 && quick) FFmpegKit.cancel(dec.getSessionId());
                        out.add(one);
                    }
                    i++;
                    if (percent != null && i % 15 == 0 && times.length > 0) percent.accept(Math.min(100, i * 100 / times.length));
                }
            }
            bmp.recycle();
            decoded.await(2, TimeUnit.MINUTES);
            if (dec.getReturnCode() != null && !ReturnCode.isSuccess(dec.getReturnCode()) && out.isEmpty())
                throw new IllegalStateException("couldn't read the picture");
            FLog.i(TAG, "looked at " + out.size() + " of " + i + " frames, a face in " + seen);
            return out;
        } finally {
            FFmpegKitConfig.closeFFmpegPipe(pipe);
            lm.close();
        }
    }

    /** Each face's box {x0, y0, x1, y1} (forehead to chin, ear to ear) in picture pixels. */
    @NonNull
    static List<double[]> boxes(@Nullable FaceLandmarkerResult r, int w, int h) {
        List<double[]> out = new ArrayList<>();
        if (r == null) return out;
        for (List<NormalizedLandmark> p : r.faceLandmarks()) {
            double x0 = 1e9, y0 = 1e9, x1 = -1e9, y1 = -1e9;
            for (NormalizedLandmark q : p) {
                x0 = Math.min(x0, q.x()); x1 = Math.max(x1, q.x());
                y0 = Math.min(y0, q.y()); y1 = Math.max(y1, q.y());
            }
            if (x1 > x0 && y1 > y0) out.add(new double[]{x0 * w, y0 * h, x1 * w, y1 * h});
        }
        return out;
    }

    /** The two iris centres (or the eye corners' middles on a model without irises), left one first, in picture pixels. */
    @Nullable
    static double[] eyes(@Nullable FaceLandmarkerResult r, int w, int h) {
        if (r == null || r.faceLandmarks().isEmpty()) return null;
        List<NormalizedLandmark> p = r.faceLandmarks().get(0);
        double ax, ay, bx, by;
        if (p.size() >= 478) {
            ax = p.get(468).x(); ay = p.get(468).y();
            bx = p.get(473).x(); by = p.get(473).y();
        } else if (p.size() >= 468) {
            ax = (p.get(33).x() + p.get(133).x()) / 2; ay = (p.get(33).y() + p.get(133).y()) / 2;
            bx = (p.get(362).x() + p.get(263).x()) / 2; by = (p.get(362).y() + p.get(263).y()) / 2;
        } else return null;
        if (ax > bx) { double tx = ax, ty = ay; ax = bx; ay = by; bx = tx; by = ty; }
        return new double[]{ax * w, ay * h, bx * w, by * h};
    }

    @Nullable
    private static FaceLandmarker landmarker(Context app, int faces) {
        try {
            BaseOptions base = BaseOptions.builder()
                    .setModelAssetPath(MediaPipeTrackingSource.MODEL_ASSET)
                    .setDelegate(Delegate.CPU)
                    .build();
            return FaceLandmarker.createFromOptions(app, FaceLandmarker.FaceLandmarkerOptions.builder()
                    .setBaseOptions(base)
                    .setRunningMode(RunningMode.VIDEO)
                    .setNumFaces(faces)
                    .build());
        } catch (RuntimeException | LinkageError e) {   // SH1-b: a missing MediaPipe library (UnsatisfiedLinkError) is no crash
            FLog.w(TAG, "face model: " + e);
            return null;
        }
    }
}
