package com.fadcam.dualcam.service;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.MeteringRectangle;
import android.os.Build;
import android.os.Handler;
import android.util.Range;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.media.CameraSizes;
import com.fadcam.media.FocusSpot;
import com.fadcam.services.ZoomClamp;

import java.util.ArrayList;
import java.util.List;

/**
 * The two cameras of a take: opened one after the other, each drawing where it is told, and let go of together. One of them
 * is the big picture; zoom, light and focus are its. When the phone gives only one, or takes one away, the other films on.
 *
 * <p>Everything happens on the handler's thread, what the cameras say too.</p>
 */
@SuppressLint("MissingPermission")  // the take looks first; a refusal lands in the catch
public final class TwoCameras {

    public interface Host {
        /** Those that will film are open: say where they draw, with {@link #show}. */
        void opened();
        /** The first pictures are on their way. */
        void filming();
        /** Nothing can be filmed. @param words why */
        void failed(int words);
        /** The second camera cannot draw into a file of its own too; it goes on without. */
        void noFileOfItsOwn();
        /** One went during the take; {@link #left} says how many still film. */
        void lost(boolean big);
    }

    private static final String TAG = "TwoCameras";
    /** Phones whose cameras share their parts open the second one more surely a moment later. */
    private static final long SECOND_AFTER_MS = 300;
    private static final long OPEN_AT_MOST_MS = 12_000, FOCUS_HOLDS_MS = 4000;

    /** Tests only: the second camera answers as on a phone that cannot run two at once. */
    static volatile boolean secondRefusesForTest;

    private final Context context;
    private final CameraManager cameras;
    private final Handler h;
    private final Host host;
    @Nullable private Cam big, small, lit;
    private boolean secondAsked, shown, running, over;
    @Nullable private String turns;

    public TwoCameras(@NonNull Context c, @NonNull Handler h, @NonNull Host host) {
        context = c;
        this.h = h;
        this.host = host;
        cameras = c.getSystemService(CameraManager.class);
    }

    /** @param small null when this phone has only one */
    public void open(@NonNull String big, @Nullable String small) {
        this.big = new Cam(big);
        this.small = small == null ? null : new Cam(small);
        h.postDelayed(tooLate, OPEN_AT_MOST_MS);
        try {
            cameras.openCamera(big, this.big, h);
        } catch (Exception e) {
            FLog.e(TAG, "camera " + big + " does not open", e);
            fail(R.string.camera_would_not_open);
        }
    }

    private final Runnable tooLate = () -> fail(R.string.camera_would_not_open);

    private void openSecond() {
        if (over || small == null) return;
        secondAsked = true;
        if (secondRefusesForTest) {
            refused(small);
            return;
        }
        try {
            cameras.openCamera(small.id, small, h);
        } catch (Exception e) {
            FLog.w(TAG, "the second camera does not open", e);
            goes(small);
        }
    }

    /**
     * The phone will not open the second camera beside the first: the first films, and the second has a turn every few
     * seconds for the small picture ({@link #turnsId}).
     */
    private void refused(@NonNull Cam cam) {
        if (over || cam != small || cam.gone) return;
        cam.gone = true;
        cam.close();
        turns = cam.id;
        small = null;
        allOpen();
    }

    private void allOpen() {
        h.removeCallbacks(tooLate);     // what they draw into may be long in coming
        host.opened();
    }

    private void fail(int words) {
        if (over || running) return;
        close();
        host.failed(words);
    }

    public boolean both() { return big != null && small != null; }

    public int left() { return (big == null ? 0 : 1) + (small == null ? 0 : 1); }

    @Nullable public String bigId() { return big == null ? null : big.id; }

    @Nullable String smallId() { return small == null ? null : small.id; }

    /** The camera that only gets a turn now and then, because this phone runs one at a time; null on every other phone. */
    @Nullable String turnsId() { return turns; }

    /** @param file the second camera's own film, beside its picture in the corner */
    public void show(@NonNull Surface forBig, @Nullable Surface forSmall, @Nullable Surface file) {
        if (over || big == null) return;
        shown = true;
        h.postDelayed(tooLate, OPEN_AT_MOST_MS);
        big.film(List.of(forBig), false);
        if (small != null && forSmall != null) small.film(file == null ? List.of(forSmall) : List.of(forSmall, file), file != null);
    }

    /** Those still there all draw. */
    private void look() {
        if (over || running || big == null || !big.films || small != null && !small.films) return;
        running = true;
        h.removeCallbacks(tooLate);
        host.filming();
    }

    /** A camera is gone, by whoever's hand. */
    private void goes(@Nullable Cam cam) {
        if (cam == null || cam.gone) return;
        cam.gone = true;
        cam.close();
        if (over || cam != big && cam != small) return;
        if (cam == lit) lit = null;
        boolean wasBig = cam == big;
        if (!running && wasBig) {
            // A phone that runs one camera at a time drops the first when the second opens.
            fail(secondAsked && small != null ? R.string.dual_not_at_once : R.string.camera_would_not_open);
            return;
        }
        if (wasBig) big = small;
        small = null;
        if (running) {
            host.lost(wasBig);
        } else if (!shown) {
            allOpen();
        } else {
            host.lost(false);
            look();
        }
    }

    /** As if Android had taken it. */
    public void lose(boolean bigOne) { goes(bigOne ? big : small); }

    public void close() {
        over = true;
        h.removeCallbacks(tooLate);
        if (big != null) big.close();
        if (small != null) small.close();
    }

    // ---- what the person changes during a take

    /** The small one gets the big picture. */
    void swap() {
        Cam c = big;
        big = small;
        small = c;
    }

    public void zoom(float ratio) {
        if (big == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;
        Range<Float> can = big.about(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
        big.set(CaptureRequest.CONTROL_ZOOM_RATIO, can == null ? ratio : ZoomClamp.clamp(ratio, can.getLower(), can.getUpper()));
    }

    public void light(int steps) {
        if (big == null) return;
        Range<Integer> can = big.about(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
        big.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, can == null ? steps : can.clamp(steps));
    }

    public void holdLight(boolean on) {
        if (big != null) big.set(CaptureRequest.CONTROL_AE_LOCK, on);
    }

    public void focusMode(int mode) {
        if (big == null || !big.canFocus(mode)) return;
        if (big.before != null) big.before = mode;      // once it has looked where it was asked to
        else big.set(CaptureRequest.CONTROL_AF_MODE, mode);
    }

    /** Sharp, and rightly lit, where the page was tapped; a little later as before. */
    public void focus(float x, float y, int page, boolean mirror) {
        Cam cam = big;
        if (cam == null || cam.ask == null || cam.session == null || !cam.canFocus(CameraMetadata.CONTROL_AF_MODE_AUTO)) return;
        Rect all = cam.about(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        Integer turn = cam.about(CameraCharacteristics.SENSOR_ORIENTATION);
        if (all == null) return;
        float[] at = FocusSpot.of(x, y, turn == null ? 0 : turn, page, cam.front(), cam.front() && mirror);
        int half = Math.max(10, Math.min(all.width(), all.height()) / 20);
        // In the array's own numbers, which begin at 0.
        int cx = Math.max(half, Math.min(all.width() - half - 1, (int) (at[0] * all.width())));
        int cy = Math.max(half, Math.min(all.height() - half - 1, (int) (at[1] * all.height())));
        MeteringRectangle[] here = {new MeteringRectangle(cx - half, cy - half, 2 * half, 2 * half, MeteringRectangle.METERING_WEIGHT_MAX - 1)};
        if (cam.before == null) cam.before = cam.ask.get(CaptureRequest.CONTROL_AF_MODE);
        if (cam.many(CameraCharacteristics.CONTROL_MAX_REGIONS_AF)) cam.ask.set(CaptureRequest.CONTROL_AF_REGIONS, here);
        if (cam.many(CameraCharacteristics.CONTROL_MAX_REGIONS_AE)) cam.ask.set(CaptureRequest.CONTROL_AE_REGIONS, here);
        cam.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO);
        try {
            cam.ask.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START);
            cam.session.capture(cam.ask.build(), null, h);
        } catch (Exception e) {
            FLog.w(TAG, "it does not focus there", e);
        } finally {
            cam.ask.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE);
        }
        h.removeCallbacks(cam.asBefore);
        h.postDelayed(cam.asBefore, FOCUS_HOLDS_MS);
    }

    /** Whichever of the two has a lamp. @return whether it is lit now */
    public boolean torch() {
        Cam was = lit;
        lit = null;
        if (was != null) {
            was.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF);
            return false;
        }
        Cam cam = big != null && big.lamp() ? big : small != null && small.lamp() ? small : null;
        if (cam != null && cam.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH)) lit = cam;
        return lit != null;
    }

    // ---- one camera

    private final class Cam extends CameraDevice.StateCallback {
        final String id;
        @Nullable private CameraCharacteristics about;
        @Nullable CameraDevice device;
        @Nullable CameraCaptureSession session;
        @Nullable CaptureRequest.Builder ask;
        @Nullable Integer before;
        boolean gone, films;

        Cam(String id) {
            this.id = id;
            try {
                about = CameraSizes.about(context, id);
            } catch (Exception e) {
                FLog.w(TAG, "camera " + id + " says nothing about itself", e);
            }
        }

        // ---- what it can

        @Nullable <T> T about(CameraCharacteristics.Key<T> what) { return about == null ? null : about.get(what); }

        boolean front() {
            Integer way = about(CameraCharacteristics.LENS_FACING);
            return way != null && way == CameraCharacteristics.LENS_FACING_FRONT;
        }

        boolean lamp() { return Boolean.TRUE.equals(about(CameraCharacteristics.FLASH_INFO_AVAILABLE)); }

        boolean many(CameraCharacteristics.Key<Integer> regions) {
            Integer n = about(regions);
            return n != null && n > 0;
        }

        boolean canFocus(int mode) {
            int[] all = about(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            if (all != null) for (int m : all) if (m == mode) return true;
            return false;
        }

        // ---- opening

        @Override public void onOpened(@NonNull CameraDevice camera) {
            if (over || gone) {
                camera.close();
                return;
            }
            device = camera;
            if (this == big && small != null) h.postDelayed(TwoCameras.this::openSecond, SECOND_AFTER_MS);
            else allOpen();
        }

        @Override public void onDisconnected(@NonNull CameraDevice camera) {
            FLog.w(TAG, "camera " + id + " was taken away");
            device = camera;
            goes(this);
        }

        @Override public void onError(@NonNull CameraDevice camera, int error) {
            FLog.w(TAG, "camera " + id + " stopped with error " + error);
            device = camera;
            if (this == small && !running && !shown && !over) refused(this);
            else goes(this);
        }

        // ---- filming

        void film(List<Surface> into, boolean fileToo) {
            if (over || gone || device == null) return;
            try {
                CaptureRequest.Builder a = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
                for (Surface s : into) a.addTarget(s);
                if (canFocus(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
                    a.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
                }
                a.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON);
                device.createCaptureSession(new ArrayList<>(into), new CameraCaptureSession.StateCallback() {
                    @Override public void onConfigured(@NonNull CameraCaptureSession s) {
                        if (over || gone) return;
                        session = s;
                        ask = a;
                        if (!again()) {
                            goes(Cam.this);
                            return;
                        }
                        films = true;
                        look();
                    }

                    @Override public void onConfigureFailed(@NonNull CameraCaptureSession s) {
                        if (over || gone) return;
                        if (!fileToo) {
                            goes(Cam.this);
                            return;
                        }
                        host.noFileOfItsOwn();
                        film(into.subList(0, 1), false);
                    }
                }, h);
            } catch (Exception e) {
                FLog.e(TAG, "camera " + id + " cannot draw there", e);
                goes(this);
            }
        }

        <T> boolean set(CaptureRequest.Key<T> what, T to) {
            if (ask == null) return false;
            ask.set(what, to);
            return again();
        }

        private boolean again() {
            if (session == null || ask == null || over || gone) return false;
            try {
                session.setRepeatingRequest(ask.build(), null, h);
                return true;
            } catch (Exception e) {
                FLog.w(TAG, "camera " + id + " does not do that", e);
                return false;
            }
        }

        /** The focus finds its own way again. */
        final Runnable asBefore = () -> {
            Integer mode = before;
            before = null;
            if (ask == null || mode == null) return;
            ask.set(CaptureRequest.CONTROL_AF_REGIONS, null);
            ask.set(CaptureRequest.CONTROL_AE_REGIONS, null);
            set(CaptureRequest.CONTROL_AF_MODE, mode);
        };

        void close() {
            films = false;
            h.removeCallbacks(asBefore);
            CameraCaptureSession s = session;
            CameraDevice d = device;
            session = null;
            device = null;
            try {
                if (s != null) s.close();
            } catch (Exception e) {
                FLog.w(TAG, "camera " + id + " did not end well", e);
            }
            try {
                if (d != null) d.close();
            } catch (Exception e) {
                FLog.w(TAG, "camera " + id + " did not close well", e);
            }
        }
    }
}
