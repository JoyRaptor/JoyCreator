package com.fadcam.fadrec.services;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Size;
import android.view.Surface;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.RecordingGeometry;
import com.fadcam.fadrec.ScreenRecordingState;
import com.fadcam.fadrec.ScreenStamp;
import com.fadcam.fadrec.encoding.ScreenFilm;
import com.fadcam.media.FilmWatch;
import com.fadcam.media.PhoneCare;
import com.fadcam.media.RecorderSays;
import com.fadcam.media.TakePlace;
import com.fadcam.services.EmptyTake;
import com.fadcam.ui.faditor.model.WaveformStyle;
import com.fadcam.ui.library.LibraryArrivals;
import com.fadcam.utils.RecordingRoom;
import com.fadcam.utils.RecordingRoomWatch;
import com.fadcam.vislab.studio.RecorderLook;
import com.fadcam.visualizer.LiveVisualizer;

/**
 * A take of the screen, from the tap to the whole file, and the next one when it stays ready. What was filmed is never given
 * up: a folder that goes away, a file that takes no more or a picture that stops only means that the take goes on in another
 * file.
 *
 * <p>Everything happens on one thread of its own, in the order it was asked for.</p>
 */
final class ScreenSession implements ScreenWork {

    private enum State { NEW, OPENING, FILMING, RESTING, FINISHING, READY, OVER }

    /** The words for a take that cannot begin. */
    private static final class CannotFilm extends Exception {
        final int words;

        CannotFilm(int words, @Nullable Throwable why) {
            super(why);
            this.words = words;
        }
    }

    private static final String TAG = "ScreenSession";
    private static final long OVER_AT_MOST_MS = 6000, TO_CLOSE_MS = 1000, SOUND_BITS = 192_000, REAL_FILM = 60;

    private final ScreenRecordingService service;
    private final SharedPreferencesManager prefs;
    private final ScreenNotice notice;
    private final HandlerThread thread = new HandlerThread("ScreenSession");
    private final Handler h, main = new Handler(Looper.getMainLooper());
    private final ScreenYes yes;
    private final RecordingRoomWatch room;
    private final FilmWatch watch;
    private final PhoneCare care = new PhoneCare();

    private volatile State state = State.NEW;
    /** The service is going: nothing stays ready. */
    private volatile boolean leaves;
    private boolean stopAsked;      // on the main thread

    /** Also read on the files' thread, which asks for the next file. */
    @Nullable private volatile ScreenFilm film;
    @Nullable private WebcamFilm webcam;
    @Nullable private EmptyTake empty;
    /** The file it began with, and the one it is in now. */
    @Nullable private TakePlace first;
    @Nullable private volatile TakePlace place;
    /** The last piece of the take that is safe already, when it had to begin again. */
    @Nullable private TakePlace kept;
    @Nullable private PowerManager.WakeLock awake;
    @Nullable private Surface page;
    private int pageW = -1, pageH = -1;
    private boolean silent, again, filmedBefore, told;
    private long startedAt, restingSince;

    ScreenSession(@NonNull ScreenRecordingService service) {
        this.service = service;
        prefs = SharedPreferencesManager.getInstance(service);
        notice = new ScreenNotice(service);
        thread.start();
        h = new Handler(thread.getLooper());
        yes = new ScreenYes(service, h, this::takenBack);
        room = new RecordingRoomWatch(h, this::free, this::stopFor);
        watch = new FilmWatch(h);
    }

    // ---- what is asked for

    @Override public void command(@NonNull Intent i) {
        String what = String.valueOf(i.getAction());
        if (Constants.INTENT_ACTION_START_SCREEN_RECORDING.equals(what)) {
            begin(i);
            return;
        }
        if (Constants.INTENT_ACTION_STOP_SCREEN_RECORDING.equals(what)) stopAsked = state != State.READY;
        h.post(() -> {
            if (state != State.OVER) obey(what, i);
        });
    }

    @Override public boolean leaving() { return stopAsked || state == State.FINISHING || state == State.OVER; }

    private void obey(String what, Intent i) {
        switch (what) {
            case Constants.INTENT_ACTION_STOP_SCREEN_RECORDING: end(null); break;
            case Constants.INTENT_ACTION_PAUSE_SCREEN_RECORDING: rest(); break;
            case Constants.INTENT_ACTION_RESUME_SCREEN_RECORDING: goOn(); break;
            case Constants.INTENT_ACTION_SET_SCREEN_RECORDING_MUTE: {
                boolean on = i.getBooleanExtra(Constants.EXTRA_SCREEN_RECORDING_MUTED, false);
                if (film != null) film.setAudioMuted(on);
                service.muted(on);
                break;
            }
            case Constants.INTENT_ACTION_QUERY_SCREEN_RECORDING_STATE: service.tellState(); break;
            case Constants.INTENT_ACTION_CHANGE_SCREEN_PREVIEW_SURFACE:
                page(i);
                if (film != null) film.setPreviewSurface(page, pageW, pageH);
                break;
            case ScreenRecordingService.ACTION_END_READY:       // a take that runs goes on; the setting is asked when it ends
                if (state == State.READY) leave();
                break;
            default: FLog.w(TAG, "nobody knows how to " + what);
        }
    }

    private void page(Intent i) {
        if (!i.hasExtra("SURFACE")) return;
        page = i.getParcelableExtra("SURFACE");
        pageW = i.getIntExtra("SURFACE_WIDTH", -1);
        pageH = i.getIntExtra("SURFACE_HEIGHT", -1);
        service.shown(page != null && page.isValid());
    }

    // ---- the beginning

    private void begin(Intent asked) {
        if (state != State.NEW && state != State.READY) {
            FLog.w(TAG, "it films already");
            return;
        }
        state = State.OPENING;
        stopAsked = false;
        boolean runs = notice.begin();      // before Android is asked for the screen
        h.post(() -> open(asked, runs));
    }

    private void open(Intent asked, boolean runs) {
        if (state != State.OPENING) return;
        if (!runs || yes.get(asked) == null) {
            end(runs ? R.string.screen_rec_permission_required : R.string.record_did_not_start);
            return;
        }
        silent = asked.getBooleanExtra(Constants.EXTRA_SCREEN_RECORDING_FORCE_NO_AUDIO, false);
        page(asked);
        again = filmedBefore = told = false;
        soundMissing = null;
        kept = null;
        PowerManager p = service.getSystemService(PowerManager.class);
        if (p != null) {
            awake = p.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JoyCreator:ScreenSession");
            awake.acquire();        // let go of when the take ends, however long it is
        }
        // Muted is for the take it was pressed in: kept from one to the next, every later film came out silent.
        prefs.setScreenRecordingMuted(false);
        String source = source();
        if (source != null && !mayHear()) {
            if (!silent) RecorderSays.warn(service, R.string.mic_not_allowed);
            prefs.setScreenRecordingMuted(true);
        }
        try {
            film(yes.wake());
        } catch (CannotFilm e) {
            FLog.e(TAG, "the take cannot begin", e);
            end(e.words);
            return;
        }
        care.start(service, () -> h.post(() -> end(null)));
        service.tell(new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_STARTED)
                .putExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, startedAt));
        service.tellState();
    }

    @Nullable private String source() {
        String s = prefs.getScreenRecordingAudioSource();
        return Constants.AUDIO_SOURCE_MIC.equals(s) || Constants.AUDIO_SOURCE_INTERNAL.equals(s) ? s : null;
    }

    private boolean mayHear() {
        return ContextCompat.checkSelfPermission(service, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /** Films, into a new file. @param display the screen as the take before had it */
    private void film(@Nullable VirtualDisplay display) throws CannotFilm {
        ScreenFilm f = null;
        TakePlace to = null;
        try {
            MediaProjection screen = yes.get(new Intent());
            if (screen == null) throw new CannotFilm(R.string.record_did_not_start, null);
            WindowManager m = service.getSystemService(WindowManager.class);
            DisplayMetrics now = new DisplayMetrics();
            m.getDefaultDisplay().getRealMetrics(now);
            // The screen as it is held right now; the film follows its turns by itself.
            Size chosen = prefs.getScreenRecordingResolution();
            int longer = Math.max(chosen.getWidth(), chosen.getHeight()), shorter = Math.min(chosen.getWidth(), chosen.getHeight());
            boolean wide = now.widthPixels > now.heightPixels;
            int[] size = RecordingGeometry.recordingSize(wide ? longer : shorter, wide ? shorter : longer, RecordingGeometry.AUTO);
            int fps = prefs.getScreenRecordingFrameRate(), bits = prefs.getScreenRecordingBitrate();
            if (bits <= 0) bits = RecordingGeometry.autoBitrate(size[0], size[1], fps);

            to = first = TakePlace.screen(service, 0, null);
            place = to;
            if (to == null) throw new CannotFilm(R.string.record_did_not_start, null);
            if (!RecordingRoom.enoughToStart(to.free(), RecordingRoom.bytesPerSecond(bits, SOUND_BITS))) {
                throw new CannotFilm(again ? R.string.record_stopped_low_space : R.string.record_no_room_to_start, null);
            }
            empty = new EmptyTake();
            empty.made(service, to.file, to.uri);
            String source = silent || !mayHear() ? null : source();
            if (source != null) notice.hears(again && filmedBefore ? startedAt : SystemClock.elapsedRealtime());

            ScreenFilm.Plan plan = new ScreenFilm.Plan(service, screen)
                    .picture(size[0], size[1], now.densityDpi, prefs.isScreenFilmFill(), fps, bits)
                    .sound(source).display(display).stamp(() -> ScreenStamp.words(service, prefs)).into(to.path(), to.descriptor());
            if (prefs.isVideoSplittingEnabled()) plan.files(prefs.getVideoSplitSizeMb() * 1024L * 1024L, this::nextFile);
            f = film = ScreenFilm.make(plan);
            f.setAudioMuted(prefs.isScreenRecordingMuted());
            look(f);
            f.setPreviewSurface(page, pageW, pageH);
            f.setWriteFailureListener(room::writeFailed);
            f.startRecording();
            began(f, to, source != null);
        } catch (Exception e) {
            film = null;
            if (f != null) quietly("the film that did not begin", f::release);
            else if (display != null) display.release();
            if (to != null) to.giveUp(service);
            if (empty != null) empty.removeIfEmpty(service);
            throw e instanceof CannotFilm ? (CannotFilm) e : new CannotFilm(R.string.record_did_not_start, e);
        }
    }

    private void began(ScreenFilm f, TakePlace to, boolean hears) {
        if (!again || !filmedBefore) startedAt = SystemClock.elapsedRealtime();     // else its clock goes on
        state = State.FILMING;
        room.start();
        // A still screen may give no pictures at all: only where it is drawn again is that a fault, once it has filmed.
        watch.start(again ? FilmWatch.AGAIN_S : FilmWatch.FIRST_S, f::picturesWritten,
                () -> state == State.FILMING && (f.picturesWritten() == 0 || f.drawsStillScreens()), () -> noPicture(f));
        webcamSilent = false;
        webcam = WebcamFilm.begin(service, f, to, hears, room::writeFailed, () -> h.post(this::webcamClosed));
        keepTime();
        service.now(ScreenRecordingState.IN_PROGRESS);
        notice.show(ScreenRecordingState.IN_PROGRESS, startedAt);
        FLog.i(TAG, "the screen is filmed into " + to.name);
    }

    /** A look that moves with the sound, drawn into the film. It never keeps a take from beginning. */
    private void look(ScreenFilm f) {
        try {
            if (!prefs.sharedPreferences.getBoolean(Constants.PREF_FADREC_LIVE_VIZ, false)) return;
            String chosen = prefs.sharedPreferences.getString(Constants.PREF_FADREC_LIVE_VIZ_STYLE, null);
            String vislab = RecorderLook.lookIdOf(chosen);
            if (vislab != null) {
                RecorderLook look = new RecorderLook(service, vislab, Constants.DEFAULT_AUDIO_SAMPLING_RATE);
                f.setLiveVisualizer(look, look::onPcm);
                return;
            }
            WaveformStyle style = LiveVisualizer.resolveArmedStyle(service, chosen);
            if (style == null) return;
            LiveVisualizer look = new LiveVisualizer(style, Constants.DEFAULT_AUDIO_SAMPLING_RATE);
            f.setLiveVisualizer(look, look::onPcm);
        } catch (RuntimeException e) {
            FLog.w(TAG, "the film goes without its look", e);
        }
    }

    // ---- during it

    private void rest() {
        if (state != State.FILMING || film == null) {
            FLog.w(TAG, "nothing to pause");
            return;
        }
        film.pauseRecording();
        state = State.RESTING;
        restingSince = SystemClock.elapsedRealtime();
        changed(ScreenRecordingState.PAUSED, Constants.BROADCAST_ON_SCREEN_RECORDING_PAUSED);
    }

    private void goOn() {
        if (state != State.RESTING || film == null) {
            FLog.w(TAG, "nothing to go on with");
            return;
        }
        film.resumeRecording();
        state = State.FILMING;
        startedAt += Math.max(0, SystemClock.elapsedRealtime() - restingSince);
        keepTime();
        changed(ScreenRecordingState.IN_PROGRESS, Constants.BROADCAST_ON_SCREEN_RECORDING_RESUMED);
    }

    private void changed(ScreenRecordingState now, String told) {
        service.now(now);
        notice.show(now, startedAt);
        service.tell(new Intent(told));
        service.tellState();
    }

    private boolean live() { return state == State.FILMING || state == State.RESTING; }

    /** So a page that comes later shows the right time. */
    private void keepTime() { prefs.sharedPreferences.edit().putLong("screen_recording_start_time", startedAt).apply(); }

    private long free() {
        TakePlace p = place;
        return p == null ? -1 : p.free();
    }

    /** On the files' thread, when the one before is whole. */
    private void nextFile(int number) {
        ScreenFilm f = film;
        TakePlace before = place, next = TakePlace.screen(service, number, before);
        if (before != null) before.close();
        if (f == null || next == null) return;      // the film says that it cannot go on
        place = next;
        f.setNextOutputPath(next.path(), next.descriptor());
        WebcamFilm w = webcam;
        if (w != null) w.goOnBeside(next);
    }

    /** The webcam's film lost its sound; and what "Saved" says of sound that is missing. */
    private boolean webcamSilent;
    @Nullable private String soundMissing;

    private void webcamClosed() {
        WebcamFilm w = webcam;
        webcam = null;
        if (w == null) return;
        w.finish();
        webcamSilent |= w.lostItsSound();
    }

    /** It has run for a while and no picture reached the film, or none any more: it is started again, once. */
    private void noPicture(ScreenFilm watched) {
        if (state != State.FILMING || film != watched) return;
        boolean filmed = watched.picturesWritten() > 0;
        if (again && !filmed) {
            told = true;
            RecorderSays.warn(service, filmedBefore ? R.string.record_picture_gone : R.string.record_did_not_start);
            end(null);
            return;
        }
        RecorderSays.warn(service, filmed ? R.string.record_picture_stopped : R.string.record_starting_again);
        beginAgain(filmed);
    }

    private void stopFor(int words) {
        ScreenFilm f = film;
        if (!live() || f == null) return;
        long free = free();
        boolean full = free >= 0 && RecordingRoom.mustStop(free - RecordingRoom.STOP_MARGIN_BYTES);
        // The file takes no more though there is room (its card is out, or it is as big as the card allows): on in another.
        if (words == R.string.record_stopped_write_problem && !full && state == State.FILMING && f.picturesWritten() >= REAL_FILM) {
            RecorderSays.warn(service, R.string.record_new_file);
            beginAgain(true);
            return;
        }
        told = true;
        RecorderSays.warn(service, words);
        end(null);
    }

    /** Puts away what there is of the take, and goes on filming in another file. */
    private void beginAgain(boolean filmed) {
        ScreenFilm f = film;
        if (f == null) return;
        again = true;
        filmedBefore |= filmed;
        VirtualDisplay display = f.giveUpDisplay();
        TakePlace was = first;
        if (putAway() && was != null) {
            kept = was;
            isKept(true, was);
        }
        try {
            film(display);
            service.tell(new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_STARTED)
                    .putExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, startedAt));
            service.tellState();
        } catch (CannotFilm e) {
            FLog.e(TAG, "the take cannot go on", e);
            told = true;
            RecorderSays.warn(service, filmedBefore ? R.string.record_picture_gone : R.string.record_did_not_start);
            end(null);
        }
    }

    /** Finishes the film that runs. True when there is something in it. */
    private boolean putAway() {
        room.cancel();
        watch.cancel();
        WebcamFilm w = webcam;
        if (w != null) w.askToEnd();        // first: it listens along with the other. Waited for only when the screen's film is whole.
        ScreenFilm f = film;
        // Still its film while it ends: a next file that the storage has not opened yet is asked for until the last moment,
        // and what was filmed since the cut goes into it.
        long sofar = f == null ? -1 : f.picturesWritten();
        if (f != null) quietly("the film", f::stopRecording);
        final boolean pictures = f == null || Math.max(sofar, f.picturesWritten()) != 0;
        film = null;
        TakePlace p = place, b = first;
        if (p != null) p.close();
        if (b != null) b.close();
        webcamClosed();
        EmptyTake e = empty;
        empty = null;
        // A file that got sound and not one picture is no take: it goes, and the person has been told.
        boolean whole = f != null && b != null && !(e != null && e.removeIfEmpty(service, pictures));
        if (whole) soundMissing = RecorderSays.missing(service, f.soundTally(), webcamSilent);
        return whole;
    }

    // ---- the end

    private void takenBack() {
        if (live()) end(null);
        else if (state == State.READY) leave();
    }

    /** @param why it never began; null for a take that is over */
    private void end(@Nullable Integer why) {
        if (state != State.OPENING && !live()) return;
        boolean began = live();
        state = State.FINISHING;
        try {
            finish(why, began);
        } catch (RuntimeException e) {
            service.broke("the take", e);
            broken(began);
        }
    }

    /** Ending it broke. What was filmed is closed if it was not yet, and everybody is told that nothing records. */
    private void broken(boolean began) {
        room.cancel();
        watch.cancel();
        quietly("the webcam's film", this::webcamClosed);
        ScreenFilm f = film;
        film = null;
        if (f != null) quietly("the film", f::stopRecording);
        TakePlace p = place, b = first;
        place = first = kept = null;
        if (p != null) quietly("its file", p::close);
        if (b != null) quietly("its first file", b::close);
        service.now(ScreenRecordingState.NONE);
        prefs.sharedPreferences.edit().remove("screen_recording_start_time").apply();
        if (awake != null && awake.isHeld()) awake.release();
        awake = null;
        if (began) service.tell(new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_STOPPED));
        service.tellState();
        if (began && b != null) quietly("telling of the film", () -> isKept(true, b));
        if (state != State.READY) leave();
    }

    private void finish(@Nullable Integer why, boolean began) {
        if (began) {        // its film may take a moment to be whole; the time stands still from here on
            service.now(ScreenRecordingState.STOPPING);
            notice.show(ScreenRecordingState.STOPPING, startedAt);
            service.tellState();
        }
        care.stop();
        ScreenRecordingService.mayBreak("take");
        // Set aside before the film is finished, which would close it.
        VirtualDisplay stays = null;
        if (began && !leaves && yes.there() && film != null && MediaProjectionHelper.stayReady(service)) {
            try {
                stays = film.giveUpDisplay();
            } catch (RuntimeException e) {      // then it does not stay ready; the film is closed all the same
                service.broke("handing over the screen", e);
            }
        }
        boolean filmed = putAway() && began;
        TakePlace was = filmed ? first : kept;
        kept = null;
        first = null;
        place = null;
        if (why != null) RecorderSays.warn(service, why);
        else if (began && was == null && !told) RecorderSays.warn(service, R.string.record_stopped_nothing_kept);

        service.now(ScreenRecordingState.NONE);
        service.shown(false);
        page = null;
        prefs.sharedPreferences.edit().remove("screen_recording_start_time").apply();
        if (awake != null && awake.isHeld()) awake.release();
        awake = null;
        if (began) service.tell(new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_STOPPED));
        service.tellState();
        if (was != null) {
            if (filmed) isKept(true, was);
            notice.saved(soundMissing);
            LibraryArrivals.recorded(service, was.file != null ? was.path() : String.valueOf(was.uri),
                    service.getString(R.string.library_recording_saved));
        } else if (began) {
            isKept(false, null);
        }
        if (stays != null && yes.there() && !leaves) {
            yes.rest(stays);
            notice.ready();
            state = State.READY;
            main.post(() -> {
                stopAsked = false;
                service.done(this, true);
            });
            return;
        }
        if (stays != null) stays.release();
        leave();
    }

    /** Nothing is filmed and nothing stays. */
    private void leave() {
        state = State.OVER;
        yes.end();
        if (!service.waits()) ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE);
        thread.quitSafely();
        main.post(() -> service.done(this, false));
    }

    @Override public void over() {
        leaves = true;
        if (!thread.isAlive()) return;
        ScreenFilm f = film;
        if (f != null) f.hurry();       // the film is closed in the time there is; only sound that still waits can miss it
        WebcamFilm w = webcam;
        if (w != null) w.endBy(SystemClock.elapsedRealtime() + OVER_AT_MOST_MS - TO_CLOSE_MS);      // it gets what the screen's film leaves
        h.postAtFrontOfQueue(() -> {
            end(null);
            if (state != State.OVER) leave();
        });
        try {
            thread.join(OVER_AT_MOST_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void quietly(String what, Runnable does) {
        try {
            does.run();
        } catch (RuntimeException e) {
            FLog.e(TAG, what + " did not end well", e);
        }
    }

    private void isKept(boolean well, @Nullable TakePlace where) {
        Intent i = new Intent(Constants.ACTION_RECORDING_COMPLETE).putExtra(Constants.EXTRA_RECORDING_SUCCESS, well);
        if (where != null) i.putExtra(Constants.EXTRA_RECORDING_URI_STRING, where.link().toString());
        service.sendBroadcast(i.setPackage(service.getPackageName()));
    }
}
