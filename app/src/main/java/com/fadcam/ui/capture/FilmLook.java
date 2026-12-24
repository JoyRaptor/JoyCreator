package com.fadcam.ui.capture;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.CameraType;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.BothPreview;
import com.fadcam.media.CameraSizes;

/**
 * The picture on the camera page: always what the next take would film. One camera comes from the recorder's own idle
 * picture, two from {@link BothPreview}. When a choice changes what is filmed the camera is let go and opened anew;
 * while the page is hidden no camera is held. Main thread only.
 */
final class FilmLook implements CaptureCamera.Listener {

    enum State {
        /** The camera has been asked for. */
        OPENING,
        LIVE,
        /** Asked for, and no picture came: something else has it. Asked again every so often. */
        BUSY,
        TAKE, NOT_ALLOWED
    }

    interface Host {
        void onLook(@NonNull State state);
        /** Two cameras were asked of a phone that runs one at a time; the choice is one camera again. */
        void onNotAtOnce();
    }

    private static final String TAG = "FilmLook";
    private static final long LET_GO_MS = 350L, LET_GO_AT_MOST_MS = 2500L, PATIENCE_MS = 6000L, AGAIN_MS = 4000L,
            STILL_MS = 3000L;
    /** A page has the camera: the room under it leaves it alone. */
    private static boolean open;
    /** The tests cannot take the permission away: the phone would end them too. */
    private static boolean deniedForTest;

    static boolean open() {
        return open;
    }

    private final Context c;
    private final Host host;
    /** The stamp is what is looked at: its speed, compass, noise and weather run too. */
    private final boolean senses;
    private final SharedPreferencesManager prefs;
    private final CaptureCamera camera = new CaptureCamera(this);
    private final BothPreview both;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Picture big = new Picture(), second = new Picture();
    private boolean shown, lettingGo;
    /** What the running camera was asked for; null when none was. */
    @Nullable private String asked;
    private int frames;
    private long lastFrame;
    @NonNull private State state = State.OPENING;

    FilmLook(@NonNull Context c, @NonNull TextureView picture, @NonNull TextureView secondPicture, boolean senses, @NonNull Host host) {
        this.c = c;
        this.senses = senses;
        this.host = host;
        prefs = SharedPreferencesManager.getInstance(c);
        both = new BothPreview(c, this::refused);
        big.on(picture);
        second.on(secondPicture);
    }

    /** The page comes and goes; the camera with it. */
    void show(boolean on) {
        if (shown == on) return;
        shown = on;
        if (on) {
            open = true;
            camera.register(c);
            camera.query(c);
            if (CaptureCamera.serviceRunning(c)) letGo();   // the room's own picture has the camera
            sync();
            main.postDelayed(watch, 1000L);
            return;
        }
        main.removeCallbacksAndMessages(null);
        lettingGo = false;
        boolean one = asked != null && !both.running();
        asked = null;
        if (one && !camera.live()) camera.stopPreview(c);
        camera.unregister(c);
        both.stop(() -> open = shown);
    }

    @NonNull State state() {
        return state;
    }

    boolean take() {
        return camera.live();
    }

    /** A choice was made: a new picture if it changes what the camera is asked for. */
    void sync() {
        if (!shown) return;
        if (camera.live()) {
            asked = null;
            set(State.TAKE);
            return;
        }
        if (deniedForTest || ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            set(State.NOT_ALLOWED);
            return;
        }
        if (lettingGo) return;
        String want = key();
        if (asked != null) {
            if (!asked.equals(want)) letGo();
            return;
        }
        boolean two = twoFiles(prefs);
        if (big.surface == null || two && second.surface == null) return;       // it calls again when it is there
        asked = want;
        frames = 0;
        FLog.i(TAG, "ask " + want);
        if (prefs.getCameraSelection().isDual()) {
            if (two) second.size(BothPreview.secondSize(c, prefs));
            both.start(big.surface, two ? second.surface : null);
        } else {
            camera.startPreview(c, big.surface, big.w, big.h, senses, !senses);
        }
        set(State.OPENING);
        main.removeCallbacks(tooLong);
        main.postDelayed(tooLong, PATIENCE_MS);
    }

    static boolean twoFiles(@NonNull SharedPreferencesManager p) {
        return p.getCameraSelection().isDual() && p.isDualTwoFiles();
    }

    /** The zoom moves in the running picture; two cameras are asked anew. */
    void zoom(float ratio) {
        prefs.setSpecificZoomRatio(CaptureCamera.big(c), ratio);
        if (state == State.LIVE && !both.running()) camera.zoom(c, ratio);
    }

    /** Everything the camera has to be opened anew for. */
    @NonNull
    private String key() {
        CameraType t = prefs.getCameraSelection();
        Size s = CameraSizes.film(c, prefs, CameraSizes.id(c, prefs, CaptureCamera.big(c)));
        return t + " " + CaptureCamera.big(c) + " " + prefs.getSelectedBackCameraId() + "/" + prefs.getSelectedPhysicalCameraId()
                + " " + s + " " + prefs.getVideoOrientation() + " " + prefs.getSpecificVideoFrameRate(CaptureCamera.big(c))
                + (t.isDual() ? " " + prefs.isDualTwoFiles() + prefs.getDualCameraConfig()
                        + prefs.getSpecificZoomRatio(CaptureCamera.big(c)) : "")
                + (senses ? " " + prefs.isLocalisationEnabled() + prefs.isSpeedEnabled() + prefs.isAltitudeEnabled() + prefs.isAccuracyEnabled()
                        + prefs.isCompassEnabled() + prefs.isNoiseEnabled() + prefs.isWeatherEnabled() : "");
    }

    private void letGo() {
        lettingGo = true;
        asked = null;
        main.removeCallbacks(tooLong);
        if (state == State.LIVE || state == State.BUSY) set(State.OPENING);
        if (both.running()) {
            both.stop(this::gone);
            return;
        }
        camera.stopPreview(c);
        main.removeCallbacks(gone);
        main.postDelayed(gone, CaptureCamera.serviceRunning(c) ? LET_GO_AT_MOST_MS : 0L);
    }

    private final Runnable gone = this::gone;

    private void gone() {
        main.removeCallbacks(gone);
        if (!lettingGo) return;
        lettingGo = false;
        sync();
    }

    private final Runnable tooLong = () -> {
        if (state == State.LIVE || asked == null) return;
        FLog.w(TAG, "no picture");
        set(State.BUSY);
        main.postDelayed(this::again, AGAIN_MS);
    };

    /** The picture stands still: something else took the camera. */
    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (state == State.LIVE && SystemClock.uptimeMillis() - lastFrame > STILL_MS) {
                FLog.w(TAG, "the picture stopped");
                set(State.BUSY);
                main.postDelayed(FilmLook.this::again, AGAIN_MS);
            }
            main.postDelayed(this, 1000L);
        }
    };

    private void again() {
        if (shown && state == State.BUSY && !camera.live()) letGo();
    }

    private void refused(boolean notAtOnce) {
        asked = null;
        if (!shown) return;
        if (!notAtOnce) {
            set(State.BUSY);
            main.postDelayed(this::again, AGAIN_MS);
            return;
        }
        CaptureCamera.choose(c, CaptureCamera.big(c));
        host.onNotAtOnce();
        main.postDelayed(this::sync, LET_GO_MS);
    }

    @Override public void onCameraChanged() {
        if (!shown) return;
        if (lettingGo && !camera.previewOnly && !camera.live()) {
            main.removeCallbacks(gone);
            main.postDelayed(gone, LET_GO_MS);
        }
        if (camera.live()) lettingGo = false;
        boolean over = state == State.TAKE && !camera.live();
        if (over) letGo();
        else sync();
    }

    private void set(@NonNull State s) {
        if (s == state && s != State.OPENING) return;
        state = s;
        host.onLook(s);
    }

    /** One place a camera draws in. */
    private final class Picture implements TextureView.SurfaceTextureListener {
        @Nullable Surface surface;
        private SurfaceTexture texture;
        int w, h;

        void on(TextureView v) {
            v.setSurfaceTextureListener(this);
            if (v.isAvailable()) onSurfaceTextureAvailable(v.getSurfaceTexture(), v.getWidth(), v.getHeight());
        }

        /** A camera that draws here by itself is told its size this way. */
        void size(Size s) {
            if (texture != null) texture.setDefaultBufferSize(s.getWidth(), s.getHeight());
        }

        @Override public void onSurfaceTextureAvailable(@NonNull SurfaceTexture t, int width, int height) {
            if (surface != null) surface.release();
            texture = t;
            surface = new Surface(t);
            w = width;
            h = height;
            if (asked != null) letGo();         // the running camera still draws into the one that went
            else sync();
        }

        @Override public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture t, int width, int height) {
            w = width;
            h = height;
            if (this == second) {
                if (asked != null) size(BothPreview.secondSize(c, prefs));
            } else if (asked != null && !both.running()) {
                camera.surface(c, surface, width, height, false);
            }
        }

        @Override public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture t) {
            if (surface != null) surface.release();
            surface = null;
            texture = null;
            return true;
        }

        @Override public void onSurfaceTextureUpdated(@NonNull SurfaceTexture t) {
            if (this == big) lastFrame = SystemClock.uptimeMillis();
            // The first may still be the old picture on its way out.
            if (this == big && asked != null && ++frames >= 3 && !camera.live()) {
                main.removeCallbacks(tooLong);
                set(State.LIVE);
            }
        }
    }
}
