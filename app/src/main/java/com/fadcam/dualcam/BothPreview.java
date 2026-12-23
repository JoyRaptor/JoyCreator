package com.fadcam.dualcam;

import android.annotation.SuppressLint;
import android.content.Context;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Size;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.CameraType;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.media.CameraSizes;
import com.fadcam.opengl.GLRecordingPipeline;
import com.fadcam.watermark.WatermarkManager;

import java.io.File;
import java.util.Collections;

/**
 * Both cameras, live, before a take: the same drawing the recorder of two films with, and no film. One picture is drawn
 * as it will be saved, the small one in its corner; for two files each camera has a picture of its own. Everything runs
 * on a thread of its own; the cameras are let go of in {@link #stop}.
 */
public final class BothPreview {

    public interface Host {
        /** On the main thread. {@code notAtOnce}: this phone gives one camera at a time. */
        void onRefused(boolean notAtOnce);
    }

    private static final String TAG = "BothPreview";
    private static final long SECOND_AFTER_MS = 300L;

    private final Context app;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    @Nullable private Run run;

    public BothPreview(@NonNull Context c, @NonNull Host host) {
        app = c.getApplicationContext();
        this.host = host;
    }

    /** The size the second camera's own file has now, for a picture of the same shape. */
    @NonNull
    public static Size secondSize(@NonNull Context c, @NonNull SharedPreferencesManager p) {
        DualCameraCapability can = new DualCameraCapability(c);
        boolean front = p.isDualFrontMain();
        Size film = CameraSizes.film(c, p, front ? can.getConcurrentFrontCameraId() : can.getConcurrentBackCameraId());
        int[] s = SecondCameraPlan.pickSize(CameraSizes.offered(c,
                front ? can.getConcurrentBackCameraId() : can.getConcurrentFrontCameraId()), film.getWidth(), film.getHeight());
        return s == null ? film : new Size(s[0], s[1]);
    }

    /** @param second the second camera's own picture when two files are saved; null for one film with both in it. */
    public void start(@NonNull Surface big, @Nullable Surface second) {
        if (run != null) return;
        run = new Run(big, second);
        run.begin();
    }

    public boolean running() {
        return run != null;
    }

    /** Lets go of both cameras; {@code done} on the main thread when they are free. */
    public void stop(@Nullable Runnable done) {
        Run r = run;
        run = null;
        if (r != null) r.end(done);
        else if (done != null) main.post(done);
    }

    /** One time through, so an answer from the last one can never touch the next. */
    @SuppressLint("MissingPermission")  // the page asks before it starts us; a refusal lands in the catch
    private final class Run {
        private final Surface big, second;
        private final HandlerThread thread = new HandlerThread("BothPreview");
        private Handler h;
        private CameraManager cameras;
        private CameraDevice first, other;
        private GLRecordingPipeline pipeline;
        private WatermarkManager words;
        private volatile boolean over;
        private boolean secondAsked;

        Run(Surface big, @Nullable Surface second) {
            this.big = big;
            this.second = second;
        }

        void begin() {
            thread.start();
            h = new Handler(thread.getLooper());
            h.post(this::open);
        }

        private void open() {
            try {
                cameras = (CameraManager) app.getSystemService(Context.CAMERA_SERVICE);
                SharedPreferencesManager p = SharedPreferencesManager.getInstance(app);
                DualCameraCapability can = new DualCameraCapability(app);
                if (!can.isSupported()) {
                    refuse(true);
                    return;
                }
                boolean front = p.isDualFrontMain();
                String mainId = front ? can.getConcurrentFrontCameraId() : can.getConcurrentBackCameraId();
                String otherId = front ? can.getConcurrentBackCameraId() : can.getConcurrentFrontCameraId();
                Size film = CameraSizes.film(app, p, mainId);
                Integer turn = CameraSizes.about(app, mainId).get(CameraCharacteristics.SENSOR_ORIENTATION);
                words = new WatermarkManager(app, p);
                main.post(() -> {
                    if (!over) words.initialize(null);
                });
                String scratch = new File(app.getCacheDir(), "preview_gl_temp_both.mp4").getAbsolutePath();
                int fps = p.getSpecificVideoFrameRate(front ? CameraType.FRONT : CameraType.BACK);
                int sensor = turn == null ? 0 : turn;
                pipeline = second == null
                        ? new GLRecordingPipeline(app, words, film.getWidth(), film.getHeight(), fps, scratch,
                                Long.MAX_VALUE, 1, null, big, p.getVideoOrientation(), sensor, p.getVideoCodec(),
                                null, null, p.getDualCameraConfig())
                        : new GLRecordingPipeline(app, words, film.getWidth(), film.getHeight(), fps, scratch,
                                Long.MAX_VALUE, 1, null, big, p.getVideoOrientation(), sensor, p.getVideoCodec(),
                                null, null);
                pipeline.prepareSurfaces();
                if (second == null) {
                    Size small = CameraSizes.fit(app, otherId, film.getWidth(), film.getHeight());
                    pipeline.setSecondCameraSize(small.getWidth(), small.getHeight());
                }
                pipeline.startPreviewOnlyRendering();
                pipeline.updateWatermark();
                float zoom = p.getSpecificZoomRatio(front ? CameraType.FRONT : CameraType.BACK);
                cameras.openCamera(mainId, new Opened(true, pipeline.getCameraInputSurface(), zoom, () -> {
                    h.postDelayed(() -> openSecond(otherId), SECOND_AFTER_MS);
                }), h);
            } catch (Exception e) {
                FLog.w(TAG, "both: " + e);
                refuse(false);
            }
        }

        private void openSecond(String id) {
            if (over || first == null) return;
            secondAsked = true;
            try {
                Surface to = second != null ? second : pipeline.getSecondaryCameraInputSurface();
                cameras.openCamera(id, new Opened(false, to, 1f, () -> { }), h);
            } catch (Exception e) {
                FLog.w(TAG, "second: " + e);
                refuse(true);
            }
        }

        private final class Opened extends CameraDevice.StateCallback {
            private final boolean isFirst;
            private final Surface to;
            private final float zoom;
            private final Runnable then;

            Opened(boolean isFirst, Surface to, float zoom, Runnable then) {
                this.isFirst = isFirst;
                this.to = to;
                this.zoom = zoom;
                this.then = then;
            }

            @Override public void onOpened(@NonNull CameraDevice camera) {
                if (over) {
                    camera.close();
                    return;
                }
                if (isFirst) first = camera; else other = camera;
                try {
                    CaptureRequest.Builder ask = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
                    ask.addTarget(to);
                    ask.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
                    ask.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                    if (isFirst && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Math.abs(zoom - 1f) > 0.01f) {
                        ask.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom);
                    }
                    camera.createCaptureSession(Collections.singletonList(to), new CameraCaptureSession.StateCallback() {
                        @Override public void onConfigured(@NonNull CameraCaptureSession session) {
                            if (over) return;
                            try {
                                session.setRepeatingRequest(ask.build(), null, h);
                                then.run();
                            } catch (Exception e) {
                                FLog.w(TAG, "stream: " + e);
                                refuse(!isFirst);
                            }
                        }

                        @Override public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                            refuse(!isFirst);
                        }
                    }, h);
                } catch (Exception e) {
                    FLog.w(TAG, "session: " + e);
                    refuse(!isFirst);
                }
            }

            /** A phone that runs one camera at a time drops the first when the second opens. */
            @Override public void onDisconnected(@NonNull CameraDevice camera) {
                camera.close();
                refuse(secondAsked);
            }

            @Override public void onError(@NonNull CameraDevice camera, int error) {
                FLog.w(TAG, "camera " + camera.getId() + " error " + error);
                camera.close();
                refuse(!isFirst || secondAsked);
            }
        }

        private void refuse(boolean notAtOnce) {
            if (over) return;
            main.post(() -> {
                if (over || run != this) return;
                stop(() -> host.onRefused(notAtOnce));
            });
        }

        void end(@Nullable Runnable done) {
            over = true;
            h.post(() -> {
                close(first);
                close(other);
                first = other = null;
                if (pipeline != null) {
                    try {
                        pipeline.stopPreviewOnlyRendering();
                        pipeline.stopRecording();
                    } catch (Exception e) {
                        FLog.w(TAG, "drawing: " + e);
                    }
                }
                main.post(() -> {
                    if (words != null) words.destroy();
                    if (done != null) done.run();
                });
                thread.quitSafely();
            });
        }

        private void close(@Nullable CameraDevice d) {
            if (d == null) return;
            try {
                d.close();
            } catch (Exception e) {
                FLog.w(TAG, "close: " + e);
            }
        }
    }
}
