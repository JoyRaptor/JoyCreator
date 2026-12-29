package cc.joycreator.record;

import android.app.Service;
import android.content.Intent;
import android.hardware.camera2.CameraCharacteristics;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Size;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.service.TwoCameras;
import com.fadcam.media.CameraSizes;
import com.fadcam.opengl.CameraFilm;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.utils.PhotoStorageHelper;

import cc.joycreator.stamp.Stamp;

/**
 * The picture before a take: the camera is open and the page shows what it sees, as the film would have it, and nothing is
 * kept. A camera that is taken away is asked for again and again while the page waits.
 *
 * <p>Everything happens on one thread of its own, in the order it was asked for.</p>
 */
final class OneCameraLook implements TwoCameras.Host {
    private static final String TAG = "OneCameraLook";
    private static final long OVER_AT_MOST_MS = 4000, AGAIN_MS = 2000;

    private final Service service;
    private final SharedPreferencesManager prefs;
    private final HandlerThread thread = new HandlerThread("OneCameraLook");
    private final Handler h, main = new Handler(Looper.getMainLooper());

    private volatile boolean over;
    @Nullable private TwoCameras cameras;
    @Nullable private String id;
    private CameraType type = CameraType.BACK;
    @Nullable private CameraFilm film;
    @Nullable private Stamp stamp;
    @Nullable private Surface page;
    private boolean all, senses, shows;

    OneCameraLook(@NonNull Service service) {
        this.service = service;
        prefs = SharedPreferencesManager.getInstance(service);
        thread.start();
        h = new Handler(thread.getLooper());
    }

    /** @param i says where the page draws, and how much of the stamp and of the camera's picture it wants */
    void begin(@NonNull Intent i) {
        Surface s = i.getParcelableExtra("SURFACE");
        boolean wide = i.getBooleanExtra(RecordingService.EXTRA_SHOW_ALL, false), more = i.getBooleanExtra(RecordingService.EXTRA_STAMP_SENSES, false);
        h.post(() -> {
            page = s;
            all = wide;
            senses = more;
            open();
        });
    }

    void command(@NonNull Intent i) {
        String what = String.valueOf(i.getAction());
        h.post(() -> {
            if (!over) obey(what, i);
        });
    }

    private void obey(String what, Intent i) {
        CameraFilm f = film;
        switch (what) {
            case Constants.INTENT_ACTION_START_PREVIEW_ONLY:    // asked for again: the page has a new place to draw in
            case Constants.INTENT_ACTION_CHANGE_SURFACE: page(i); break;
            case "ACTION_APP_BACKGROUND":
                if (f != null) f.releasePreviewResources();
                break;
            case "ACTION_APP_FOREGROUND": {
                Surface s = page;
                if (f != null && s != null && s.isValid()) f.setPreviewSurface(s);
                if (cameras == null) open();
                break;
            }
            case Constants.INTENT_ACTION_SWITCH_CAMERA: other(i); break;
            case Constants.INTENT_ACTION_CAPTURE_PHOTO: photo(); break;
            default:
                if (!CameraHands.obey(service, what, i, shows ? cameras : null, f, type)) FLog.w(TAG, "nobody knows how to " + what);
        }
    }

    private void open() {
        if (over || cameras != null) return;
        type = prefs.getCameraSelection();
        id = CameraSizes.id(service, prefs, type);
        if (id == null) {
            FLog.w(TAG, "this phone has no such camera");
            return;
        }
        (cameras = new TwoCameras(service, h, this)).open(id, null);
    }

    @Override public void opened() {
        TwoCameras c = cameras;
        if (over || c == null || id == null) return;
        try {
            CameraFilm f = film;
            if (f == null) {
                Size size = CameraSizes.film(service, prefs, id);
                Integer turn = CameraSizes.about(service, id).get(CameraCharacteristics.SENSOR_ORIENTATION);
                Stamp words = stamp = new Stamp(service);
                if (senses) main.post(words::wake);     // the plain picture needs no microphone
                f = film = CameraFilm.make(new CameraFilm.Plan(service, words)
                        .picture(size.getWidth(), size.getHeight(), prefs.getSpecificVideoFrameRate(type), prefs.getVideoCodec(),
                                prefs.getVideoOrientation(), turn == null ? 0 : turn)
                        .page(page));
                f.prepareSurfaces();
                Size draws = all ? CameraSizes.all(service, id, size) : size;
                f.setShowAll(all);
                f.setCameraSize(draws.getWidth(), draws.getHeight());
                f.startPreviewOnlyRendering();
                f.updateWatermark();
            }
            Surface into = f.getCameraInputSurface();
            if (into == null) throw new IllegalStateException("there is nothing to draw into");
            c.show(into, null, null);
        } catch (Exception e) {
            FLog.e(TAG, "the picture cannot be shown", e);
            wait(c);
        }
    }

    @Override public void filming() {
        shows = true;
        CameraHands.asSaved(service, cameras, type);
    }

    @Override public void failed(int words) { wait(cameras); }

    @Override public void lost(boolean big) { wait(cameras); }

    @Override public void noFileOfItsOwn() { }

    /** The camera is not there now: it is asked for again a little later, for as long as the page looks. */
    private void wait(@Nullable TwoCameras c) {
        shows = false;
        if (c != null && c == cameras) cameras = null;
        if (c != null) c.close();
        h.removeCallbacks(again);
        if (!over) h.postDelayed(again, AGAIN_MS);
    }

    private final Runnable again = this::open;

    private void page(Intent i) {
        if (!i.hasExtra("SURFACE")) return;
        Surface s = page = i.getParcelableExtra("SURFACE");
        CameraFilm f = film;
        if (f == null) return;
        boolean whole = i.getBooleanExtra("IS_FULLSCREEN_TRANSITION", false);
        if (s != null && s.isValid()) f.setPreviewSurfaceImmediate(s);
        else if (!whole) f.setPreviewSurface(null);
    }

    /** The other camera: what shows this one is put away and made anew, since the other's picture lies differently. */
    private void other(Intent i) {
        CameraType from = type, to;
        try {
            to = CameraType.valueOf(String.valueOf(i.getStringExtra(Constants.INTENT_EXTRA_CAMERA_TYPE_SWITCH)));
        } catch (IllegalArgumentException e) {
            CameraSession.switched(service, null, null, "Invalid camera type");
            return;
        }
        if (to == from) return;
        if (to.isDual()) {
            CameraSession.switched(service, null, to, "Dual camera is not supported in preview-only mode");
            return;
        }
        prefs.sharedPreferences.edit().putString(Constants.PREF_CAMERA_SELECTION, to.toString()).apply();
        away();
        open();
        CameraSession.switched(service, from, to, null);
    }

    private void photo() {
        CameraFilm f = film;
        if (!shows || f == null) {
            say(R.string.photo_capture_preview_unavailable);
            return;
        }
        PhotoStorageHelper.ShotSource from = type == CameraType.FRONT ? PhotoStorageHelper.ShotSource.SELFIE : PhotoStorageHelper.ShotSource.BACK;
        f.capturePhotoFrame(seen -> {
            if (seen == null) {
                say(R.string.photo_capture_failed);
                return;
            }
            new Thread(() -> {
                android.net.Uri kept = PhotoStorageHelper.saveJpegBitmap(service.getApplicationContext(), seen, false, from);
                seen.recycle();
                if (kept != null) {
                    service.sendBroadcast(new Intent(Constants.ACTION_RECORDING_COMPLETE).putExtra(Constants.EXTRA_RECORDING_SUCCESS, true)
                            .putExtra(Constants.EXTRA_RECORDING_URI_STRING, kept.toString()).setPackage(service.getPackageName()));
                }
                say(kept == null ? R.string.photo_capture_failed : R.string.photo_capture_saved);
            }, "OneCameraPhoto").start();
        });
    }

    private void say(int words) {
        main.post(() -> {
            try {
                JoyToast.makeText(service.getApplicationContext(), words, JoyToast.LENGTH_LONG).show();
            } catch (RuntimeException e) {
                FLog.w(TAG, "could not be shown", e);
            }
        });
    }

    /** Camera, drawing and stamp are let go of. */
    private void away() {
        shows = false;
        h.removeCallbacks(again);
        TwoCameras c = cameras;
        cameras = null;
        CameraFilm f = film;
        film = null;
        try {
            if (f != null) f.stopPreviewOnlyRendering();
        } catch (RuntimeException e) {
            FLog.w(TAG, "the drawing did not stop well", e);
        }
        try {
            if (c != null) c.close();
        } catch (RuntimeException e) {
            FLog.w(TAG, "the camera did not close well", e);
        }
        try {
            if (f != null) f.stopRecording();
        } catch (RuntimeException e) {
            FLog.w(TAG, "the drawing was not put away well", e);
        }
        Stamp words = stamp;
        stamp = null;
        if (words != null) main.post(words::stop);
    }

    /** Waits until the camera is free: a take may open it the next moment. */
    void over() {
        if (over && !thread.isAlive()) return;
        h.postAtFrontOfQueue(() -> {
            over = true;
            away();
            thread.quitSafely();
        });
        try {
            thread.join(OVER_AT_MOST_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
