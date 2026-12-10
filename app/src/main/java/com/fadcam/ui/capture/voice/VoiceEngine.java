package com.fadcam.ui.capture.voice;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;
import com.fadcam.joyfolder.ReadableNames;
import com.fadcam.ui.faditor.audio.PcmBlocks;
import com.fadcam.ui.faditor.audio.VoiceoverRecorder;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The voice recorder's engine, one per app process, so a recording outlives the screen showing it
 * (leaving the room, the screen turning off: {@link VoiceRecordService} keeps the app alive while
 * it records). Wraps Studio's {@link VoiceoverRecorder}: each stretch between record and pause or
 * stop is one WAV part, moved into the recording's own folder and appended to a
 * {@link VoiceRecording}, which is saved as {@link VoiceParts#JSON} after every change.
 *
 * <p>Where: {@code getFilesDir()/voice/<Voice recording date time>/}; after each stop the folder
 * is copied into the person's Joy Creator folder when one is chosen ({@link VoiceFolderCopy}).
 * Main thread only, except {@link #setPcmSink}'s listener, which hears the recorder's thread.</p>
 */
public final class VoiceEngine {
    /** Told on the main thread whenever the state, the take or the bookmarks change. */
    public interface Listener {
        void onVoiceChanged();
    }

    public static final int STOPPED = 0, RECORDING = 1, PAUSED = 2;

    private static final String TAG = "VoiceEngine";
    private static final String PREFS = "voice_recorder", PREF_OPEN = "open_dir";
    private static VoiceEngine instance;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService disk = Executors.newSingleThreadExecutor();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final VoiceoverRecorder recorder = new VoiceoverRecorder();
    private final VoiceElapsed elapsed = new VoiceElapsed();
    /** Step 6 arms this from a bookmark behind a warning; until then every press appends. */
    private final OverwriteGuard guard = new OverwriteGuard();
    private OverwriteGuard.Decision pending = OverwriteGuard.Decision.APPEND;
    @Nullable private volatile PcmBlocks.PcmListener sink;
    private int state = STOPPED;
    @Nullable private VoiceStore store;
    @Nullable private VoiceRecording recording;

    @NonNull
    public static VoiceEngine get(@NonNull Context c) {
        if (instance == null) instance = new VoiceEngine(c.getApplicationContext());
        return instance;
    }

    private VoiceEngine(Context app) {
        this.app = app;
        recorder.setPcmListener((samples, count, rate) -> {
            PcmBlocks.PcmListener s = sink;
            if (s != null) s.onPcm(samples, count, rate);
        });
        reopenLast();
    }

    public static boolean hasMic(@NonNull Context c) {
        return ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    // ------------------------------------------------------------------ reading

    public int state() { return state; }

    public boolean isRecording() { return state == RECORDING; }

    public boolean isPaused() { return state == PAUSED; }

    /** Recording or paused: a session is open. */
    public boolean isActive() { return state != STOPPED; }

    /** The recording being made or last made; null before the first press. */
    @Nullable
    public VoiceRecording recording() { return recording; }

    @NonNull
    public VoiceBookmarks bookmarks() { return recording == null ? VoiceBookmarks.EMPTY : recording.bookmarks(); }

    /** Its folder, for the saved view (step 5) to resolve part files; null before the first press. */
    @Nullable
    public VoiceStore store() { return store; }

    public boolean canUndo() { return recording != null && recording.canUndo(); }

    /** Length of the part being recorded now. */
    public long liveMs() { return state == RECORDING ? recorder.getDurationMs() : 0; }

    /** The whole take, including the part being recorded. */
    public long takeMs() { return (recording == null ? 0 : recording.lengthMs()) + liveMs(); }

    /** Recorded this session (since the press after the last stop), pauses not counted. */
    public long sessionMs() { return elapsed.elapsed(liveMs()); }

    /** Loudness of the newest sound, 0..1. */
    public float level() { return recorder.getLevel(); }

    // ------------------------------------------------------------------ listening

    public void addListener(@NonNull Listener l) { if (!listeners.contains(l)) listeners.add(l); }

    public void removeListener(@NonNull Listener l) { listeners.remove(l); }

    /** The visualizer: hears every block of samples on the recorder's thread. Null stops it. */
    public void setPcmSink(@Nullable PcmBlocks.PcmListener l) { sink = l; }

    // ------------------------------------------------------------------ doing

    /** Record, or carry on after a pause. Appends to the end. False when the microphone would not start. */
    public boolean record() {
        if (state == RECORDING) return true;
        if (!hasMic(app)) return false;
        if (recording == null && !openNew()) return false;
        pending = guard.recordPress(SystemClock.uptimeMillis());
        if (!recorder.start(app, 0)) return false;
        if (state == STOPPED) elapsed.begin();
        state = RECORDING;
        VoiceRecordService.start(app);
        changed();
        return true;
    }

    /** Pause: the part so far is kept; record again carries on. */
    public void pause() {
        if (state != RECORDING) return;
        endPart();
        state = PAUSED;
        VoiceRecordService.finish();
        changed();
    }

    /** Stop and save. The take stays open: the next record press appends to it. */
    public void stop() {
        if (state == STOPPED) return;
        if (state == RECORDING) endPart();
        state = STOPPED;
        guard.otherAction();
        VoiceRecordService.finish();
        saveAndCopy(true);
        changed();
    }

    /** Saves this one and lets the next press start a fresh recording. */
    public void newRecording() {
        stop();
        recording = null;
        store = null;
        prefs().edit().remove(PREF_OPEN).apply();
        changed();
    }

    /** Drops a bookmark now; returns its id (or the one it merged into), -1 when there is no recording. */
    public long dropBookmark() {
        if (recording == null) return -1;
        guard.otherAction();
        long id = recording.drop(takeMs());
        saveAndCopy(false);
        changed();
        return id;
    }

    /** Drops a bookmark at a place in the take (the saved view, while playing back); id as {@link #dropBookmark}. */
    public long dropBookmarkAt(long atMs) {
        if (recording == null || state != STOPPED) return -1;
        guard.otherAction();
        long id = recording.drop(Math.min(Math.max(0, atMs), recording.lengthMs()));
        saveAndCopy(false);
        changed();
        return id;
    }

    /**
     * Opens a saved recording (its folder under {@code files/voice}) for the saved view; the next
     * record press appends to it. False while recording, or when its save cannot be read.
     */
    public boolean open(@NonNull File dir) {
        if (state != STOPPED) return false;
        VoiceStore s = new VoiceStore(dir);
        try {
            VoiceState st = s.load();
            store = s;
            recording = new VoiceRecording(st);
        } catch (IOException e) {
            FLog.e(TAG, "could not open " + dir, e);
            return false;
        }
        prefs().edit().putString(PREF_OPEN, dir.getAbsolutePath()).apply();
        changed();
        return true;
    }

    public void rename(long id, @NonNull String name) {
        if (recording != null && recording.rename(id, name)) { saveAndCopy(false); changed(); }
    }

    public void remove(long id) {
        if (recording != null && recording.remove(id)) { saveAndCopy(false); changed(); }
    }

    /** Takes back exactly one step. */
    public boolean undo() {
        if (recording == null || !recording.undo()) return false;
        saveAndCopy(false);
        changed();
        return true;
    }

    // ------------------------------------------------------------------ parts and files

    private void endPart() {
        File f = recorder.stop();
        if (f == null || store == null || recording == null) return;   // under 100 ms: the recorder dropped it
        long ms = VoiceParts.wavMs(f.length(), VoiceoverRecorder.sampleRate());
        String name;
        try {
            name = store.adopt(f);
        } catch (IOException e) {
            FLog.e(TAG, "could not move the part into its folder; it stays where it was recorded", e);
            name = f.getAbsolutePath();   // VoiceStore.resolve takes an absolute path as it is
        }
        if (recording.record(pending, name, ms)) elapsed.partEnded(ms);
        pending = OverwriteGuard.Decision.APPEND;
        saveAndCopy(false);
    }

    private boolean openNew() {
        File base = new File(app.getFilesDir(), "voice");
        String name = ReadableNames.recording("Voice recording", System.currentTimeMillis(), TimeZone.getDefault(), "");
        File dir = VoiceStore.freshDir(base, name);
        if (!dir.mkdirs()) {
            FLog.e(TAG, "could not make " + dir);
            return false;
        }
        store = new VoiceStore(dir);
        recording = new VoiceRecording();
        prefs().edit().putString(PREF_OPEN, dir.getAbsolutePath()).apply();
        return true;
    }

    /** After the app restarts: the last recording is open again, so record appends to it. */
    private void reopenLast() {
        String path = prefs().getString(PREF_OPEN, null);
        if (path == null) return;
        VoiceStore s = new VoiceStore(new File(path));
        try {
            VoiceState st = s.load();
            store = s;
            recording = new VoiceRecording(st);
        } catch (IOException e) {
            // never write over a save we could not read: the next press starts a new recording
            FLog.e(TAG, "last recording unreadable, starting fresh", e);
            prefs().edit().remove(PREF_OPEN).apply();
        }
    }

    private void saveAndCopy(boolean copyToJoyFolder) {
        final VoiceStore s = store;
        final VoiceRecording r = recording;
        if (s == null || r == null) return;
        final VoiceState st = r.state();
        final boolean copy = copyToJoyFolder || state == STOPPED;
        disk.execute(() -> {
            try {
                s.save(st);
            } catch (IOException e) {
                FLog.e(TAG, "save failed", e);
                return;
            }
            if (copy) VoiceFolderCopy.mirrorNow(app, s.dir());
        });
    }

    private SharedPreferences prefs() { return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    private void changed() {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post(this::changed); return; }
        for (Listener l : listeners) l.onVoiceChanged();
    }
}
