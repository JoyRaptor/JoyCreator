package com.fadcam.dualcam.service;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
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

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.DualCameraCapability;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.media.CameraSizes;
import com.fadcam.media.FilmWatch;
import com.fadcam.media.PhoneCare;
import com.fadcam.media.RecorderSays;
import com.fadcam.media.TakePlace;
import com.fadcam.opengl.CameraFilm;
import com.fadcam.services.EmptyTake;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.utils.PhotoStorageHelper;
import com.fadcam.utils.RecordingRoom;
import com.fadcam.utils.RecordingRoomWatch;
import com.fadcam.utils.RecordingStoragePaths;

import cc.joycreator.record.ByTurns;
import cc.joycreator.stamp.Stamp;

/**
 * One film of the front and the back camera together: from the tap to the whole file. What was filmed is never given up: with
 * one camera gone the other films on, and only when none is left does the take end.
 *
 * <p>Everything happens on one thread of its own, in the order it was asked for; the page never waits for a camera.</p>
 */
final class TwoCameraTake implements TwoTake, TwoCameras.Host {

    private enum State { NEW, OPENING, FILMING, RESTING, OVER }

    private static final String TAG = "TwoCameraTake";
    private static final long OVER_AT_MOST_MS = 6000, SAY_AFTER_MS = 1200, SOUND_BITS = 192_000, REAL_FILM = 60;

    private final DualCameraRecordingService service;
    private final SharedPreferencesManager prefs;
    private final TwoNotice notice;
    private final HandlerThread thread = new HandlerThread("TwoCameraTake");
    private final Handler h, main = new Handler(Looper.getMainLooper());
    private final RecordingRoomWatch room;
    private final FilmWatch watch;
    private final PhoneCare care = new PhoneCare();
    private final EmptyTake empty = new EmptyTake();
    private final TwoCameras cameras;

    private volatile State state = State.NEW;
    private DualCameraConfig look;
    @Nullable private CameraFilm film;
    @Nullable private SecondCameraFile second;
    /** On a phone that runs one camera at a time: the second one's turns for the small picture. */
    @Nullable private ByTurns turns;
    @Nullable private TakePlace place;
    @Nullable private Stamp stamp;
    @Nullable private PowerManager.WakeLock awake;
    private boolean swapped, told, stopAsked;
    private long startedAt, restingSince, rested;

    TwoCameraTake(@NonNull DualCameraRecordingService service) {
        this.service = service;
        prefs = SharedPreferencesManager.getInstance(service);
        notice = new TwoNotice(service);
        thread.start();
        h = new Handler(thread.getLooper());
        cameras = new TwoCameras(service, h, this);
        room = new RecordingRoomWatch(h, () -> place == null ? -1 : place.free(), this::stopFor);
        watch = new FilmWatch(h);
    }

    // ---- what is asked for

    @Override public void command(@NonNull Intent i) {
        String what = String.valueOf(i.getAction());
        if (Constants.INTENT_ACTION_START_DUAL_RECORDING.equals(what)) {
            begin();
            return;
        }
        if (Constants.INTENT_ACTION_STOP_DUAL_RECORDING.equals(what)) stopAsked = true;
        h.post(() -> {
            if (state != State.OVER) obey(what, i);
        });
    }

    @Override public boolean leaving() { return stopAsked || state == State.OVER; }

    private void obey(String what, Intent i) {
        switch (what) {
            case Constants.INTENT_ACTION_STOP_DUAL_RECORDING: end(null); break;
            case Constants.INTENT_ACTION_PAUSE_DUAL_RECORDING: rest(); break;
            case Constants.INTENT_ACTION_RESUME_DUAL_RECORDING: goOn(); break;
            case Constants.INTENT_ACTION_SWAP_DUAL_CAMERAS: swap(); break;
            case Constants.INTENT_ACTION_UPDATE_PIP_CONFIG:
                look = prefs.getDualCameraConfig();
                if (film != null) film.updateConfig(look);
                break;
            case Constants.INTENT_ACTION_CHANGE_SURFACE: page(i); break;
            case Constants.INTENT_ACTION_TOGGLE_RECORDING_TORCH: torch(); break;
            case Constants.INTENT_ACTION_SET_FRONT_VIDEO_MIRROR: mirror(i); break;
            case Constants.INTENT_ACTION_SET_EXPOSURE_COMPENSATION: {
                int steps = i.getIntExtra(Constants.EXTRA_EXPOSURE_COMPENSATION, 0);
                prefs.setSavedExposureCompensation(steps);
                cameras.light(steps);
                break;
            }
            case Constants.INTENT_ACTION_TOGGLE_AE_LOCK: {
                boolean hold = i.getBooleanExtra(Constants.EXTRA_AE_LOCK, false);
                prefs.setSavedAeLock(hold);
                cameras.holdLight(hold);
                break;
            }
            case Constants.INTENT_ACTION_SET_AF_MODE: {
                int mode = i.getIntExtra(Constants.EXTRA_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
                prefs.setSavedAfMode(mode);
                cameras.focusMode(mode);
                break;
            }
            case Constants.INTENT_ACTION_TAP_TO_FOCUS:
                cameras.focus(i.getFloatExtra(Constants.EXTRA_FOCUS_X, 0.5f), i.getFloatExtra(Constants.EXTRA_FOCUS_Y, 0.5f),
                        turned(), prefs.isFrontVideoMirrorEnabled());
                break;
            case Constants.INTENT_ACTION_SET_ZOOM_RATIO: cameras.zoom(i.getFloatExtra(Constants.EXTRA_ZOOM_RATIO, 1f)); break;
            case Constants.INTENT_ACTION_CAPTURE_PHOTO: photo(); break;
            default: FLog.w(TAG, "nobody knows how to " + what);
        }
    }

    // ---- the beginning

    private void begin() {
        if (state != State.NEW) return;
        state = State.OPENING;
        boolean may = TwoNotice.may(service, Manifest.permission.CAMERA), runs = notice.begin();
        h.post(() -> {
            if (!may) end(R.string.camera_permission_denied);
            else if (!runs) end(R.string.record_did_not_start);
            else open();
        });
    }

    private void open() {
        PowerManager p = service.getSystemService(PowerManager.class);
        if (p != null) {
            awake = p.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JoyCreator:TwoCameraTake");
            awake.acquire();        // let go of when the take ends, however long it is
        }
        look = prefs.getDualCameraConfig();
        boolean front = look.getPrimaryCamera() == DualCameraConfig.PrimaryCamera.FRONT;
        DualCameraCapability can = new DualCameraCapability(service);
        String one = can.getConcurrentFrontCameraId(), other = can.getConcurrentBackCameraId();
        if (one != null && other != null) {
            cameras.open(front ? one : other, front ? other : one);
            return;
        }
        String only = any();
        if (only == null) end(R.string.camera_would_not_open);
        else cameras.open(only, null);
    }

    /** A phone without a front or a back camera films with what it has. */
    @Nullable private String any() {
        try {
            CameraManager all = service.getSystemService(CameraManager.class);
            String first = null;
            for (String id : all.getCameraIdList()) {
                if (first == null) first = id;
                Integer way = CameraSizes.about(service, id).get(CameraCharacteristics.LENS_FACING);
                if (way != null && way == CameraCharacteristics.LENS_FACING_BACK) return id;
            }
            return first;
        } catch (Exception e) {
            FLog.e(TAG, "the cameras could not be asked", e);
            return null;
        }
    }

    @Override public void opened() {
        if (state != State.OPENING) return;
        try {
            boolean both = cameras.both();
            String byTurns = cameras.turnsId();
            boolean corner = both || byTurns != null;       // the film has a small picture in it
            CameraType kind = look.getPrimaryCamera() == DualCameraConfig.PrimaryCamera.FRONT ? CameraType.FRONT : CameraType.BACK;
            String big = cameras.bigId();
            if (big == null) throw new IllegalStateException("no camera is open");
            Size size = CameraSizes.film(service, prefs, big);
            Integer turn = CameraSizes.about(service, big).get(CameraCharacteristics.SENSOR_ORIENTATION);

            place = TakePlace.camera(service, RecordingStoragePaths.JoyKind.DUAL_CAMERA, RecordingStoragePaths.CameraSource.DUAL);
            if (place == null) {
                end(R.string.record_did_not_start);
                return;
            }
            if (!RecordingRoom.enoughToStart(place.free(), RecordingRoom.bytesPerSecond(prefs.getCurrentBitrate(), SOUND_BITS))) {
                end(R.string.record_no_room_to_start);
                return;
            }
            Stamp words = stamp = new Stamp(service);
            main.post(words::wake);
            CameraFilm f = film = CameraFilm.make(new CameraFilm.Plan(service, words)
                    .picture(size.getWidth(), size.getHeight(), prefs.getSpecificVideoFrameRate(kind), prefs.getVideoCodec(),
                            prefs.getVideoOrientation(), turn == null ? 0 : turn)
                    .into(place.path(), place.descriptor())
                    .both(corner ? look : null));     // one file, however long; the page comes later
            f.prepareSurfaces();
            Surface small = null;
            if (corner) {
                Size s = CameraSizes.fit(service, both ? cameras.smallId() : byTurns, size.getWidth(), size.getHeight());
                f.setSecondCameraSize(s.getWidth(), s.getHeight());
                small = f.getSecondaryCameraInputSurface();
            }
            if (prefs.isDualTwoFiles()) secondFile(f, both);
            if (!both && byTurns != null && small != null) turns = new ByTurns(service, h, byTurns, small);
            cameras.show(f.getCameraInputSurface(), both ? small : null, second == null ? null : second.surface());
        } catch (Exception e) {
            FLog.e(TAG, "the take cannot begin", e);
            end(R.string.record_did_not_start);
        }
    }

    private void secondFile(CameraFilm f, boolean both) {
        if (both) {
            second = SecondCameraFile.open(service, f.clockForSecondFile(), prefs, service.getSystemService(CameraManager.class),
                    cameras.smallId(), new Size(f.getVideoWidth(), f.getVideoHeight()), place.file, place.name, room::writeFailed);
        }
        if (second == null) say(R.string.dual_files_unavailable);
        else f.setSecondaryInRecording(false);
    }

    @Override public void noFileOfItsOwn() {
        if (second == null) return;
        second.discard();
        second = null;
        if (film != null) film.setSecondaryInRecording(true);
        say(R.string.dual_files_unavailable);
    }

    @Override public void filming() {
        CameraFilm f = film;
        if (state != State.OPENING || f == null || place == null) return;
        try {
            if (turns != null) RecorderSays.warn(service, R.string.dual_by_turns);
            else if (cameras.left() == 1) RecorderSays.warn(service, R.string.dual_only_one);
            asSaved();
            empty.made(service, place.file, place.uri);
            f.setWriteFailureListener(room::writeFailed);
            f.startRecording();
            if (second != null) second.start();
            if (turns != null) turns.start();
            state = State.FILMING;
            startedAt = SystemClock.elapsedRealtime();
            room.start();
            watch.start(FilmWatch.AGAIN_S, f::picturesWritten, () -> state == State.FILMING, this::noPicture);
            care.start(service, () -> h.post(() -> end(null)));
            prefs.setRecordingInProgress(true);
            keepTimes();
            tellTimes(Constants.BROADCAST_ON_DUAL_RECORDING_STARTED);
            notice.resting(false);      // now there is something to pause
            FLog.i(TAG, "two cameras film into " + place.name);
        } catch (Exception e) {
            FLog.e(TAG, "the take did not begin", e);
            end(R.string.record_did_not_start);
        }
    }

    /** The big picture begins as the person last had it, from a shortcut too. */
    private void asSaved() {
        float zoom = prefs.getSpecificZoomRatio(look.getPrimaryCamera() == DualCameraConfig.PrimaryCamera.FRONT ? CameraType.FRONT : CameraType.BACK);
        if (Math.abs(zoom - 1f) > 0.01f) cameras.zoom(zoom);
        int steps = prefs.getSavedExposureCompensation();
        if (steps != 0) cameras.light(steps);
        if (prefs.isAeLockedSaved()) cameras.holdLight(true);
        if (prefs.getSavedAfMode() == CaptureRequest.CONTROL_AF_MODE_OFF) cameras.focusMode(CaptureRequest.CONTROL_AF_MODE_OFF);
    }

    @Override public void failed(int words) { end(words); }

    // ---- during it

    private void rest() {
        if (state != State.FILMING || film == null) return;
        film.pauseRecording();
        if (second != null) second.pause();
        if (stamp != null) stamp.rest();
        state = State.RESTING;
        restingSince = SystemClock.elapsedRealtime();
        keepTimes();
        tellTimes(Constants.BROADCAST_ON_DUAL_RECORDING_PAUSED);
        notice.resting(true);
    }

    private void goOn() {
        if (state != State.RESTING || film == null) return;
        film.resumeRecording();
        if (second != null) second.resume();
        Stamp words = stamp;
        if (words != null) main.post(words::wake);
        state = State.FILMING;
        rested += Math.max(0, SystemClock.elapsedRealtime() - restingSince);
        restingSince = 0;
        keepTimes();
        tellTimes(Constants.BROADCAST_ON_DUAL_RECORDING_RESUMED);
        notice.resting(false);
    }

    private boolean live() { return state == State.FILMING || state == State.RESTING; }

    /** Which camera has the big picture. Both keep filming; only the drawing changes. */
    private void swap() {
        if (!live() || film == null || !cameras.both()) return;
        if (second != null) {       // each file would change its camera halfway
            say(R.string.dual_files_no_swap);
            return;
        }
        turnOver();
        cameras.swap();
        tell(new Intent(Constants.BROADCAST_ON_DUAL_CAMERAS_SWAPPED));
    }

    private void turnOver() {
        swapped = !swapped;
        look = new DualCameraConfig.Builder(look).primaryCamera(look.getPrimaryCamera() == DualCameraConfig.PrimaryCamera.BACK
                ? DualCameraConfig.PrimaryCamera.FRONT : DualCameraConfig.PrimaryCamera.BACK).build();
        prefs.saveDualCameraConfig(look);
        film.setCamerasSwapped(swapped);
    }

    @Override public void lost(boolean big) {
        CameraFilm f = film;
        if (state == State.OVER || f == null) return;
        if (cameras.left() == 0) {
            told = true;
            RecorderSays.warn(service, R.string.dual_camera_lost);
            end(null);
            return;
        }
        if (big) {
            swapped = !swapped;     // the choice for the next take stays as it is
            f.setCamerasSwapped(swapped);
        }
        f.onlyOneLeft();
        if (!big && second != null) {
            second.finish();
            second = null;
        }
        if (!live()) return;        // said when it begins
        // Both may be going, one after the other: then this is not what there is to say.
        h.postDelayed(() -> {
            if (live()) RecorderSays.warn(service, big ? R.string.dual_first_camera_lost : R.string.dual_second_camera_lost);
        }, SAY_AFTER_MS);
    }

    @Override public void cameraLost(boolean first) { h.post(() -> cameras.lose(first)); }

    private void page(Intent i) {
        Surface s = i.getParcelableExtra("SURFACE");
        if (film == null) return;
        if (s != null && s.isValid() && i.getBooleanExtra("IS_FULLSCREEN_TRANSITION", false)) film.setPreviewSurfaceImmediate(s);
        else film.setPreviewSurface(s);
    }

    private void torch() {
        if (!live()) return;
        boolean on = cameras.torch();
        prefs.sharedPreferences.edit().putBoolean(Constants.PREF_TORCH_STATE, on).apply();
        tell(new Intent(Constants.BROADCAST_ON_TORCH_STATE_CHANGED).putExtra(Constants.INTENT_EXTRA_TORCH_STATE, on));
    }

    private void mirror(Intent i) {
        boolean on = i.getBooleanExtra(Constants.EXTRA_FRONT_VIDEO_MIRROR_ENABLED, prefs.isFrontVideoMirrorEnabled());
        prefs.setFrontVideoMirrorEnabled(on);
        if (film != null) film.setFrontVideoMirrorEnabled(on);
        LocalBroadcastManager.getInstance(service).sendBroadcast(
                new Intent(Constants.BROADCAST_ON_MIRROR_CHANGED).putExtra(Constants.EXTRA_MIRROR_ENABLED, on));
    }

    /** How far the page is turned from upright. */
    private int turned() {
        DisplayManager m = service.getSystemService(DisplayManager.class);
        Display d = m == null ? null : m.getDisplay(Display.DEFAULT_DISPLAY);
        return d == null ? 0 : d.getRotation() * 90;
    }

    private void photo() {
        if (!live() || film == null) {
            say(R.string.photo_capture_preview_unavailable);
            return;
        }
        film.capturePhotoFrame(seen -> {
            if (seen == null) {
                say(R.string.photo_capture_failed);
                return;
            }
            new Thread(() -> {      // a slow card must not hold up the take
                android.net.Uri kept = PhotoStorageHelper.saveJpegBitmap(service.getApplicationContext(), seen, false, PhotoStorageHelper.ShotSource.BACK);
                seen.recycle();
                if (kept != null) isKept(true, kept);
                say(kept == null ? R.string.photo_capture_failed : R.string.photo_capture_saved);
            }, "TwoCameraPhoto").start();
        });
    }

    // ---- the end

    private void stopFor(int words) {
        if (!live()) return;
        CameraFilm f = film;
        long free = place == null ? -1 : place.free();
        boolean full = free >= 0 && RecordingRoom.mustStop(free - RecordingRoom.STOP_MARGIN_BYTES);
        // The file takes no more though there is room (its card is out, or it is as big as the card allows): this film is
        // put away whole, and the take goes on in another.
        if (words == R.string.record_stopped_write_problem && !full && !stopAsked && state == State.FILMING
                && f != null && f.picturesWritten() >= REAL_FILM) {
            told = true;
            RecorderSays.warn(service, R.string.record_new_file);
            main.post(() -> service.again(this));       // before it hears that this one is over
            end(null);
            return;
        }
        told = true;
        RecorderSays.warn(service, words);
        end(null);
    }

    /** It has run for a while and no picture reached the film. */
    private void noPicture() {
        if (state != State.FILMING || film == null) return;
        stopFor(film.picturesWritten() > 0 ? R.string.record_picture_gone : R.string.record_did_not_start);
    }

    /** @param why it never began; null for a take that is over */
    private void end(@Nullable Integer why) {
        if (state == State.OVER) return;
        boolean began = live();
        state = State.OVER;
        room.cancel();
        watch.cancel();
        care.stop();
        quietly("the second camera's turns", () -> {       // first: it draws into the film
            if (turns != null) turns.stop();
        });
        turns = null;
        // Counted before and after the film is put away: the old film part forgets its count, ours gets the last ones in.
        long sofar = film == null ? 1 : film.picturesWritten();
        if (began) empty.ended(service, (restingSince > 0 ? restingSince : SystemClock.elapsedRealtime()) - startedAt - rested);
        quietly("the film", () -> {
            if (film != null) film.stopRecording();
        });
        boolean pictures = film == null || Math.max(sofar, film.picturesWritten()) > 0;
        quietly("the cameras", cameras::close);
        quietly("the second film", () -> {
            if (second != null && began) second.finish();
            else if (second != null) second.discard();
        });
        second = null;
        Stamp words = stamp;
        if (words != null) main.post(words::stop);
        boolean kept = began;
        if (place != null) {
            place.close();
            if (!began) place.giveUp(service);
            else if (empty.removeIfEmpty(service)) kept = false;
            else if (!pictures && place.removeWithoutPictures(service)) {
                // Sound and not one picture (the cameras gave none): that is no film, and it must not lie among the takes.
                kept = false;
                FLog.w(TAG, "no picture reached the film; its file is not kept");
            }
        }
        if (why != null) RecorderSays.warn(service, why);
        else if (began && !kept && !told) RecorderSays.warn(service, R.string.record_stopped_nothing_kept);

        prefs.setRecordingInProgress(false);
        times().edit().remove(Constants.PREF_RECORDING_START_TIME).remove(Constants.PREF_RECORDING_PAUSE_STARTED_AT)
                .remove(Constants.PREF_RECORDING_ACCUMULATED_PAUSED_DURATION).apply();
        if (awake != null && awake.isHeld()) awake.release();
        if (began) isKept(kept, kept && place != null ? place.link() : null);
        if (why == null) tell(new Intent(Constants.BROADCAST_ON_DUAL_RECORDING_STOPPED));
        else tell(new Intent(Constants.BROADCAST_ON_DUAL_CAMERA_ERROR).putExtra("error_reason", service.getString(why)));
        FLog.i(TAG, "over" + (kept ? ", kept as " + place.name : ""));
        thread.quitSafely();
        main.post(() -> service.done(this));
    }

    private static void quietly(String what, Runnable does) {
        try {
            does.run();
        } catch (RuntimeException e) {
            FLog.e(TAG, what + " did not end well", e);
        }
    }

    @Override public void over() {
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

    private void tellTimes(String what) {
        tell(new Intent(what).putExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, startedAt)
                .putExtra(Constants.INTENT_EXTRA_RECORDING_PAUSE_STARTED_AT, restingSince)
                .putExtra(Constants.INTENT_EXTRA_RECORDING_ACCUMULATED_PAUSED_DURATION, rested));
    }

    private void isKept(boolean kept, @Nullable android.net.Uri where) {
        Intent i = new Intent(Constants.ACTION_RECORDING_COMPLETE).putExtra(Constants.EXTRA_RECORDING_SUCCESS, kept);
        if (where != null) i.putExtra(Constants.EXTRA_RECORDING_URI_STRING, where.toString());
        tell(i);
    }

    private android.content.SharedPreferences times() {
        return service.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** So a page that comes later shows the right time. */
    private void keepTimes() {
        times().edit().putLong(Constants.PREF_RECORDING_START_TIME, startedAt)
                .putLong(Constants.PREF_RECORDING_PAUSE_STARTED_AT, restingSince)
                .putLong(Constants.PREF_RECORDING_ACCUMULATED_PAUSED_DURATION, rested).apply();
    }
}
