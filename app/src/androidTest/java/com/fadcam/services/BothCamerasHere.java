package com.fadcam.services;

import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Does this phone really give pictures from two cameras at the same time? The cloud emulator lists its two cameras as a
 * pair that runs together and opens both, and then neither gives a picture. A test of filming with both cameras can
 * show nothing there, and must say so instead of failing: it needs a real phone.
 */
final class BothCamerasHere {
    private BothCamerasHere() { }

    private static Boolean known;
    static String seen = "";

    /** Asked once for each run of the tests: both cameras open, six seconds, pictures counted from each. */
    static synchronized boolean givePictures(@NonNull Context c) {
        if (known != null) return known;
        HandlerThread thread = new HandlerThread("BothCamerasHere");
        thread.start();
        Handler h = new Handler(thread.getLooper());
        AtomicInteger[] count = {new AtomicInteger(), new AtomicInteger()};
        CameraDevice[] open = new CameraDevice[2];
        ImageReader[] readers = new ImageReader[2];
        try {
            CameraManager m = c.getSystemService(CameraManager.class);
            String[] ids = m.getCameraIdList();
            if (ids.length < 2) {
                seen = "only " + ids.length + " camera(s)";
                return known = false;
            }
            for (int i = 0; i < 2; i++) {
                int n = i;
                readers[n] = ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 2);
                readers[n].setOnImageAvailableListener(r -> {
                    try (Image image = r.acquireLatestImage()) {
                        if (image != null) count[n].incrementAndGet();
                    } catch (RuntimeException ignored) { }
                }, h);
                m.openCamera(ids[n], new CameraDevice.StateCallback() {
                    @Override public void onOpened(@NonNull CameraDevice d) {
                        open[n] = d;
                        try {
                            CaptureRequest.Builder ask = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                            ask.addTarget(readers[n].getSurface());
                            d.createCaptureSession(Collections.singletonList(readers[n].getSurface()), new CameraCaptureSession.StateCallback() {
                                @Override public void onConfigured(@NonNull CameraCaptureSession s) {
                                    try {
                                        s.setRepeatingRequest(ask.build(), null, h);
                                    } catch (Exception ignored) { }
                                }

                                @Override public void onConfigureFailed(@NonNull CameraCaptureSession s) { }
                            }, h);
                        } catch (Exception ignored) { }
                    }

                    @Override public void onDisconnected(@NonNull CameraDevice d) { d.close(); }

                    @Override public void onError(@NonNull CameraDevice d, int error) { d.close(); }
                }, h);
            }
            SystemClock.sleep(6000);
            seen = count[0].get() + " and " + count[1].get() + " pictures in six seconds with both cameras open";
            return known = count[0].get() >= 5 && count[1].get() >= 5;
        } catch (Exception e) {
            seen = "the cameras could not be asked: " + e;
            return known = false;
        } finally {
            for (CameraDevice d : open) if (d != null) d.close();
            SystemClock.sleep(1500);        // the cameras are free again before a take asks for them
            for (ImageReader r : readers) if (r != null) r.close();
            thread.quitSafely();
        }
    }
}