package cc.joycreator.record;

import android.Manifest;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureRequest;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Size;
import android.view.Display;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.fadcam.ActiveRecordingStats;
import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.RecordingState;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.service.TwoCameras;
import com.fadcam.media.CameraSizes;
import com.fadcam.media.FilmWatch;
import com.fadcam.media.PhoneCare;
import com.fadcam.media.RecorderSays;
import com.fadcam.media.TakePlace;
import com.fadcam.opengl.CameraFilm;
import com.fadcam.services.EmptyTake;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.utils.PhotoStorageHelper;
import com.fadcam.utils.RecordingRoom;
import com.fadcam.utils.RecordingRoomWatch;
import com.fadcam.utils.RecordingStoragePaths;

import cc.joycreator.stamp.Stamp;

/**
 * One film of one camera: from the tap to the whole file, or files. What was filmed is never given up: when the camera is
 * taken away the take goes on, black and with its sound, until the camera is back or the person stops it.
 *
 * <p>Everything happens on one thread of its own, in the order it was asked for; the page never waits for the camera.</p>
 */
final class OneCameraTake implements TwoCameras.Host, CameraFilm.Files {

    /** Hears, on the main thread, that a take is over and everything of it is put away. */
    interface Home { void done(@NonNull OneCameraTake take); }

    private enum State { NEW, OPENING, FILMING, RESTING, OVER }

    private static final String TAG = "OneCameraTake";
    private static final long OVER_AT_MOST_MS = 6000, SOUND_BITS = 192_000, AGAIN_MS = 2000, BLACK_MS = 100;

    private final Service service;
    private final Home home;
    private final SharedPreferencesManager prefs;
    private final TakeNotice notice;
    private final HandlerThread thread = new HandlerThread("OneCameraTake");
    private final Handler h, main = new Handler(Looper.getMainLooper());
    private final RecordingRoomWatch room;
    private final FilmWatch watch;
    private final PhoneCare care = new PhoneCare();
    private final EmptyTake empty = new EmptyTake();

    private volatile State state = State.NEW;
    /** The camera is away in the middle of the take. */
    private volatile boolean away;
    @Nullable private TwoCameras cameras;
    @Nullable private String id;
    private CameraType type = CameraType.BACK;
    @Nullable private volatile CameraFilm film;
    @Nullable private volatile TakePlace place;
    @Nullable private Stamp stamp;
    @Nullable private PowerManager.WakeLock awake;
    @Nullable private Surface page;
    private boolean all, told, toldAway;
    private volatile boolean stopAsked;
    private volatile int files;
    private long startedAt, restingSince, rested;

    OneCameraTake(@NonNull Service service, @NonNull TakeNotice notice, @NonNull Home home) {
        this.service = service;
        this.notice = notice;
        this.home = home;
        prefs = SharedPreferencesManager.getInstance(service);
        thread.start();
        h = new Handler(thread.getLooper());
        room = new RecordingRoomWatch(h, () -> {
            TakePlace p = place;
            return p == null ? -1 : p.free();
        }, this::stopFor);
        watch = new FilmWatch(h);
    }

    // ---- what is asked for

    /** On the main thread, at once: Android wants the notice within seconds of the tap. */
    void begin(@NonNull Intent i) {
        if (state != State.NEW) return;
        state = State.OPENING;
        page = i.getParcelableExtra("SURFACE");
        all = i.getBooleanExtra(RecordingService.EXTRA_SHOW_ALL, false);
        boolean may = TakeNotice.may(service, Manifest.permission.CAMERA), runs = notice.begin();
        prefs.setRecordingInProgress(true);
        h.post(() -> {
            if (!may) end(R.string.camera_permission_denied);
            else if (!runs) end(R.string.record_did_not_start);
            else open();
        });
    }

    void command(@NonNull Intent i) {
        String what = String.valueOf(i.getAction());
        if (Constants.INTENT_ACTION_STOP_RECORDING.equals(what)) stopAsked = true;
        h.post(() -> {
            if (state != State.OVER) obey(what, i);
        });
    }

    /** It is over, or soon will be. */
    boolean leaving() { return stopAsked || state == State.OVER; }

    /** What the rest of the app calls it now. */
    @NonNull RecordingState called() {
        switch (state) {
            case OPENING: return RecordingState.STARTING;
            case FILMING: return away ? RecordingState.WAITING_FOR_CAMERA : RecordingState.IN_PROGRESS;
            case RESTING: return RecordingState.PAUSED;
            default: return RecordingState.NONE;
        }
    }

    /** The answer to a page that asks how things stand. */
    @NonNull Intent stands(@NonNull Intent to) {
        RecordingState now = called();
        if (now == RecordingState.IN_PROGRESS || now == RecordingState.PAUSED) to.putExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, startedAt);
        return to.putExtra(Constants.INTENT_EXTRA_RECORDING_STATE, now)
                .putExtra(Constants.INTENT_EXTRA_RECORDING_PAUSE_STARTED_AT, restingSince)
                .putExtra(Constants.INTENT_EXTRA_RECORDING_ACCUMULATED_PAUSED_DURATION, rested);
    }

    private void obey(String what, Intent i) {
        TwoCameras c = cameras;
        switch (what) {
            case Constants.INTENT_ACTION_STOP_RECORDING: end(null); break;
            case Constants.INTENT_ACTION_PAUSE_RECORDING: rest(); break;
            case Constants.INTENT_ACTION_RESUME_RECORDING:
                if (i.hasExtra("SURFACE")) page(i);
                goOn();
                break;
            case Constants.INTENT_ACTION_CHANGE_SURFACE: page(i); break;
            case "ACTION_APP_BACKGROUND": {     // nobody looks: the page's part of the drawing is let go
                CameraFilm f = film;
                if (f != null) f.releasePreviewResources();
                break;
            }
            case "ACTION_APP_FOREGROUND": {
                // A page whose picture outlived the trip gives no new surface, so it is handed back here.
                CameraFilm f = film;
                Surface s = page;
                if (f != null && s != null && s.isValid()) f.setPreviewSurface(s);
                break;
            }
            case Constants.INTENT_ACTION_TOGGLE_RECORDING_TORCH: torch(); break;
            case Constants.INTENT_ACTION_SET_FRONT_VIDEO_MIRROR: mirror(i); break;
            case Constants.INTENT_ACTION_SET_EXPOSURE_COMPENSATION: {
                if (!i.hasExtra(Constants.EXTRA_EXPOSURE_COMPENSATION)) break;
                int steps = i.getIntExtra(Constants.EXTRA_EXPOSURE_COMPENSATION, 0);
                prefs.setSavedExposureCompensation(steps);
                if (c != null) c.light(steps);
                LocalBroadcastManager.getInstance(service).sendBroadcast(new Intent(Constants.BROADCAST_ON_EXPOSURE_CHANGED)
                        .putExtra(Constants.EXTRA_BROADCAST_EXPOSURE_COMPENSATION, steps));
                break;
            }
            case Constants.INTENT_ACTION_TOGGLE_AE_LOCK: {
                boolean hold = i.getBooleanExtra(Constants.EXTRA_AE_LOCK, false);
                prefs.setSavedAeLock(hold);
                if (c != null) c.holdLight(hold);
                break;
            }
            case Constants.INTENT_ACTION_SET_AF_MODE: {
                if (!i.hasExtra(Constants.EXTRA_AF_MODE)) break;
                int mode = i.getIntExtra(Constants.EXTRA_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
                prefs.setSavedAfMode(mode);
                if (c != null) c.focusMode(mode);
                break;
            }
            case Constants.INTENT_ACTION_TAP_TO_FOCUS:
                if (c != null && i.hasExtra(Constants.EXTRA_FOCUS_X) && i.hasExtra(Constants.EXTRA_FOCUS_Y)) {
                    c.focus(i.getFloatExtra(Constants.EXTRA_FOCUS_X, 0.5f), i.getFloatExtra(Constants.EXTRA_FOCUS_Y, 0.5f),
                            turned(), prefs.isFrontVideoMirrorEnabled());
                }
                break;
            case Constants.INTENT_ACTION_SET_ZOOM_RATIO: zoom(i); break;
            case Constants.INTENT_ACTION_CAPTURE_PHOTO: photo(); break;
            default: FLog.w(TAG, "nobody knows how to " + what);
        }
    }

    // ---- the beginning

    private void open() {
        PowerManager p = service.getSystemService(PowerManager.class);
        if (p != null) {
            awake = p.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JoyCreator:OneCameraTake");
            awake.acquire();        // let go of when the take ends, however long it is
        }
        type = prefs.getCameraSelection();
        id = CameraSizes.id(service, prefs, type);
        if (id == null) {
            end(R.string.camera_would_not_open);
            return;
        }
        (cameras = new TwoCameras(service, h, this)).open(id, null);
    }

    @Override public void opened() {
        TwoCameras c = cameras;
        if (c == null) return;
        if (live()) {       // back after it was away
            CameraFilm f = film;
            Surface into = f == null ? null : f.getCameraInputSurface();
            if (into != null) c.show(into, null, null);
            return;
        }
        if (state != State.OPENING || id == null) return;
        try {
            boolean front = type == CameraType.FRONT;
            Size size = CameraSizes.film(service, prefs, id);
            Integer turn = CameraSizes.about(service, id).get(CameraCharacteristics.SENSOR_ORIENTATION);
            TakePlace to = place = next(0, null);
            if (to == null) {
                end(R.string.record_did_not_start);
                return;
            }
            if (!RecordingRoom.enoughToStart(to.free(), RecordingRoom.bytesPerSecond(prefs.getCurrentBitrate(), SOUND_BITS))) {
                end(R.string.record_no_room_to_start);
                return;
            }
            Stamp words = stamp = new Stamp(service);
            main.post(words::wake);
            Float north = null, east = null;
            android.location.Location here = prefs.isLocationEmbeddingEnabled() ? words.place.here() : null;
            if (here != null) {
                north = (float) here.getLatitude();
                east = (float) here.getLongitude();
            }
            CameraFilm.Plan plan = new CameraFilm.Plan(service, words)
                    .picture(size.getWidth(), size.getHeight(), prefs.getSpecificVideoFrameRate(type), prefs.getVideoCodec(),
                            prefs.getVideoOrientation(), turn == null ? 0 : turn)
                    .into(to.path(), to.descriptor()).place(north, east).page(page);
            if (prefs.isVideoSplittingEnabled()) plan.files(prefs.getVideoSplitSizeBytes(), 1, this);
            CameraFilm f = film = CameraFilm.make(plan);
            f.prepareSurfaces();
            if (all) f.setShowAll(true);
            Surface into = f.getCameraInputSurface();
            if (into == null) throw new IllegalStateException("the film has nothing to draw into");
            c.show(into, null, null);
            FLog.i(TAG, (front ? "the front" : "the back") + " camera is open");
        } catch (Exception e) {
            FLog.e(TAG, "the take cannot begin", e);
            end(R.string.record_did_not_start);
        }
    }

    /** @param number 0 for the first file of the take */
    @Nullable private TakePlace next(int number, @Nullable TakePlace before) {
        boolean front = type == CameraType.FRONT;
        return TakePlace.camera(service, front ? RecordingStoragePaths.JoyKind.FRONT_CAMERA : RecordingStoragePaths.JoyKind.CAMERA,
                front ? RecordingStoragePaths.CameraSource.FRONT : RecordingStoragePaths.CameraSource.BACK, number, before);
    }

    @Override public void noFileOfItsOwn() { }

    @Override public void filming() {
        CameraFilm f = film;
        TakePlace to = place;
        if (live()) {
            if (away) RecorderSays.tell(service, R.string.camera_is_back);
            away = false;
            toldAway = false;
            asSaved();
            return;
        }
        if (state != State.OPENING || f == null || to == null) return;
        try {
            asSaved();
            empty.made(service, to.file, to.uri);
            files = 1;
            ActiveRecordingStats.setActiveSegment(to.path(), to.uri == null ? null : to.uri.toString());
            f.setWriteFailureListener(room::writeFailed);
            f.startRecording();
            state = State.FILMING;
            startedAt = SystemClock.elapsedRealtime();
            room.start();
            watch.start(FilmWatch.AGAIN_S, f::picturesWritten, () -> state == State.FILMING && !away, this::noPicture);
            care.start(service, () -> h.post(() -> end(null)));
            keepTimes();
            tell(times(new Intent(Constants.BROADCAST_ON_RECORDING_STARTED)).putExtra(Constants.INTENT_EXTRA_RECORDING_STATE, called()));
            FLog.i(TAG, "the camera films into " + to.name);
        } catch (Exception e) {
            FLog.e(TAG, "the take did not begin", e);
            end(R.string.record_did_not_start);
        }
    }

    /** The picture begins as the person last had it, from a shortcut too. */
    private void asSaved() {
        TwoCameras c = cameras;
        if (c == null) return;
        float zoom = prefs.getSpecificZoomRatio(type);
        if (Math.abs(zoom - 1f) > 0.01f) c.zoom(zoom);
        int steps = prefs.getSavedExposureCompensation();
        if (steps != 0) c.light(steps);
        if (prefs.isAeLockedSaved()) c.holdLight(true);
        if (prefs.getSavedAfMode() == CaptureRequest.CONTROL_AF_MODE_OFF) c.focusMode(CaptureRequest.CONTROL_AF_MODE_OFF);
    }

    @Override public void failed(int words) {
        if (live()) wait(true);     // it was away, and is not back yet
        else end(words);
    }

    // ---- the files of a long take (on the film's own thread)

    @Override public void onSegmentRollover(int number) {
        CameraFilm f = film;
        TakePlace before = place, to = next(number, before);
        if (f == null || to == null) return;        // the film says it cannot go on, and the take ends with what it has
        if (before != null) before.close();
        place = to;
        files++;
        empty.made(service, to.file, to.uri);
        ActiveRecordingStats.rolloverToNewSegment(to.path(), to.uri == null ? null : to.uri.toString(), service);
        f.setNextOutput(to.path(), to.descriptor());
        FLog.i(TAG, "it goes on in " + to.name);
    }

    // ---- during it

    private boolean live() { return state == State.FILMING || state == State.RESTING; }

    private void rest() {
        CameraFilm f = film;
        if (state != State.FILMING || f == null) return;
        f.pauseRecording();
        if (stamp != null) stamp.rest();
        state = State.RESTING;
        restingSince = SystemClock.elapsedRealtime();
        keepTimes();
        tell(times(new Intent(Constants.BROADCAST_ON_RECORDING_PAUSED)));
        notice.resting(true);
    }

    private void goOn() {
        CameraFilm f = film;
        if (state != State.RESTING || f == null) return;
        f.resumeRecording();
        Stamp words = stamp;
        if (words != null) main.post(words::wake);
        state = State.FILMING;
        rested += Math.max(0, SystemClock.elapsedRealtime() - restingSince);
        restingSince = 0;
        keepTimes();
        tell(times(new Intent(Constants.BROADCAST_ON_RECORDING_RESUMED)));
        notice.resting(false);
        if (away) h.post(black);
    }

    /** The camera went during the take: the film goes on without it, and it is asked for again and again. */
    @Override public void lost(boolean big) {
        if (!live()) return;
        wait(false);
    }

    private void wait(boolean again) {
        TwoCameras c = cameras;
        cameras = null;
        if (c != null) c.close();
        if (!away) {
            away = true;
            h.post(black);
        }
        if (!toldAway && !again) {
            toldAway = true;
            RecorderSays.warn(service, R.string.camera_taken_goes_on);
        }
        h.removeCallbacks(back);
        h.postDelayed(back, AGAIN_MS);
    }

    private final Runnable back = this::askAgain;

    private void askAgain() {
        if (!live() || !away || id == null || cameras != null) return;
        (cameras = new TwoCameras(service, h, this)).open(id, null);
    }

    /** So that the film has pictures, and its sound a place, while there is no camera. */
    private final Runnable black = new Runnable() {
        @Override public void run() {
            CameraFilm f = film;
            if (!away || state != State.FILMING || f == null) return;
            try {
                f.renderBlackFrame();
            } catch (RuntimeException e) {
                FLog.w(TAG, "one black picture less", e);
            }
            h.postDelayed(this, BLACK_MS);
        }
    };

    private void page(Intent i) {
        if (!i.hasExtra("SURFACE")) return;
        Surface s = page = i.getParcelableExtra("SURFACE");
        CameraFilm f = film;
        if (f == null) return;
        boolean whole = i.getBooleanExtra("IS_FULLSCREEN_TRANSITION", false);
        if (s != null && s.isValid()) {
            if (whole) f.setPreviewSurfaceImmediate(s);
            else f.setPreviewSurface(s);
        } else if (!whole) {
            f.setPreviewSurface(null);      // on its way to the whole screen the old one stays until the new one is there
        }
    }

    private void torch() {
        TwoCameras c = cameras;
        if (!live() || c == null) return;
        boolean on = c.torch();
        prefs.sharedPreferences.edit().putBoolean(Constants.PREF_TORCH_STATE, on).apply();
        tell(new Intent(Constants.BROADCAST_ON_TORCH_STATE_CHANGED).putExtra(Constants.INTENT_EXTRA_TORCH_STATE, on));
    }

    private void mirror(Intent i) {
        boolean on = i.getBooleanExtra(Constants.EXTRA_FRONT_VIDEO_MIRROR_ENABLED, prefs.isFrontVideoMirrorEnabled());
        prefs.setFrontVideoMirrorEnabled(on);
        CameraFilm f = film;
        if (f != null) f.setFrontVideoMirrorEnabled(on);
        LocalBroadcastManager.getInstance(service).sendBroadcast(
                new Intent(Constants.BROADCAST_ON_MIRROR_CHANGED).putExtra(Constants.EXTRA_MIRROR_ENABLED, on));
    }

    private void zoom(Intent i) {
        if (!i.hasExtra(Constants.EXTRA_ZOOM_RATIO)) return;
        float ratio = i.getFloatExtra(Constants.EXTRA_ZOOM_RATIO, 1f);
        TwoCameras c = cameras;
        if (c != null) c.zoom(ratio);
        prefs.setSpecificZoomRatio(type, ratio);
        LocalBroadcastManager.getInstance(service).sendBroadcast(new Intent(Constants.BROADCAST_ON_ZOOM_CHANGED)
                .putExtra(Constants.EXTRA_BROADCAST_ZOOM_RATIO, ratio)
                .putExtra(Constants.EXTRA_BROADCAST_PAN_X, prefs.getSpecificPanX(type))
                .putExtra(Constants.EXTRA_BROADCAST_PAN_Y, prefs.getSpecificPanY(type)));
    }

    /** How far the page is turned from upright. */
    private int turned() {
        DisplayManager m = service.getSystemService(DisplayManager.class);
        Display d = m == null ? null : m.getDisplay(Display.DEFAULT_DISPLAY);
        return d == null ? 0 : d.getRotation() * 90;
    }

    private void photo() {
        CameraFilm f = film;
        if (!live() || f == null) {
            say(R.string.photo_capture_preview_unavailable);
            return;
        }
        PhotoStorageHelper.ShotSource from = type == CameraType.FRONT ? PhotoStorageHelper.ShotSource.SELFIE : PhotoStorageHelper.ShotSource.BACK;
        f.capturePhotoFrame(seen -> {
            if (seen == null) {
                say(R.string.photo_capture_failed);
                return;
            }
            new Thread(() -> {      // a slow card must not hold up the take
                android.net.Uri kept = PhotoStorageHelper.saveJpegBitmap(service.getApplicationContext(), seen, false, from);
                seen.recycle();
                if (kept != null) isKept(true, kept);
                say(kept == null ? R.string.photo_capture_failed : R.string.photo_capture_saved);
            }, "OneCameraPhoto").start();
        });
    }

    // ---- the end

    private void stopFor(int words) {
        if (!live()) return;
        told = true;
        RecorderSays.warn(service, words);
        end(null);
    }

    /** It has run for a while and no picture reached the film. */
    private void noPicture() {
        CameraFilm f = film;
        if (state != State.FILMING || away || f == null) return;
        stopFor(f.picturesWritten() > 0 ? R.string.record_picture_gone : R.string.record_did_not_start);
    }

    /** @param why it never began; null for a take that is over */
    private void end(@Nullable Integer why) {
        if (state == State.OVER) return;
        boolean began = live();
        state = State.OVER;
        h.removeCallbacks(back);
        h.removeCallbacks(black);
        room.cancel();
        watch.cancel();
        care.stop();
        CameraFilm f = film;
        long pictures = f == null ? 0 : f.picturesWritten();
        quietly("the film", () -> {
            if (f != null) f.stopRecording();
        });
        TwoCameras c = cameras;
        cameras = null;
        quietly("the camera", () -> {
            if (c != null) c.close();
        });
        Stamp words = stamp;
        if (words != null) main.post(words::stop);
        boolean kept = began;
        TakePlace to = place;
        if (to != null) {
            to.close();
            if (!began) to.giveUp(service);
            else if (empty.removeIfEmpty(service) && files <= 1) kept = false;
        }
        if (why != null) RecorderSays.warn(service, why);
        else if (began && !kept && !told) RecorderSays.warn(service, R.string.record_stopped_nothing_kept);

        prefs.setRecordingInProgress(false);
        ActiveRecordingStats.clearActiveSegment();
        ages().edit().remove(Constants.PREF_RECORDING_START_TIME).remove(Constants.PREF_RECORDING_PAUSE_STARTED_AT)
                .remove(Constants.PREF_RECORDING_ACCUMULATED_PAUSED_DURATION).apply();
        if (awake != null && awake.isHeld()) awake.release();
        tell(new Intent(Constants.BROADCAST_ON_RECORDING_STOPPED).putExtra(Constants.EXTRA_RECORDING_SUCCESS, began));
        if (began) isKept(kept, kept && to != null ? to.link() : null);
        FLog.i(TAG, "over after " + pictures + " pictures" + (kept && to != null ? ", kept as " + to.name : ""));
        thread.quitSafely();
        main.post(() -> home.done(this));
    }

    private static void quietly(String what, Runnable does) {
        try {
            does.run();
        } catch (RuntimeException e) {
            FLog.e(TAG, what + " did not end well", e);
        }
    }

    /** The service goes: whatever films is put away first. */
    void over() {
        if (state == State.OVER && !thread.isAlive()) return;
        h.postAtFrontOfQueue(() -> end(null));
        try {
            thread.join(OVER_AT_MOST_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---- telling the rest of the app

    private void say(int words) {
        main.post(() -> {
            try {
                JoyToast.makeText(service.getApplicationContext(), words, JoyToast.LENGTH_LONG).show();
            } catch (RuntimeException e) {
                FLog.w(TAG, "could not be shown", e);
            }
        });
    }

    private void tell(Intent i) { service.sendBroadcast(i.setPackage(service.getPackageName())); }

    private Intent times(Intent i) {
        return i.putExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, startedAt)
                .putExtra(Constants.INTENT_EXTRA_RECORDING_PAUSE_STARTED_AT, restingSince)
                .putExtra(Constants.INTENT_EXTRA_RECORDING_ACCUMULATED_PAUSED_DURATION, rested);
    }

    private void isKept(boolean kept, @Nullable android.net.Uri where) {
        Intent i = new Intent(Constants.ACTION_RECORDING_COMPLETE).putExtra(Constants.EXTRA_RECORDING_SUCCESS, kept);
        if (where != null) i.putExtra(Constants.EXTRA_RECORDING_URI_STRING, where.toString());
        tell(i);
    }

    private android.content.SharedPreferences ages() {
        return service.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** So a page that comes later shows the right time. */
    private void keepTimes() {
        ages().edit().putLong(Constants.PREF_RECORDING_START_TIME, startedAt)
                .putLong(Constants.PREF_RECORDING_PAUSE_STARTED_AT, restingSince)
                .putLong(Constants.PREF_RECORDING_ACCUMULATED_PAUSED_DURATION, rested).apply();
    }
}
