package com.fadcam.ui.faditor.audio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.compositor.PreviewMuteGate;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * One take of Studio's voice-over, from the microphone's button to the clip: the {@link VoiceoverRecorder}, the loudspeaker
 * kept silent for as long as it runs, the headphones being pulled out, how far the film started after the voice, and the
 * {@link TakeNote} that brings the take back should the app be killed. Main thread, but for the notes.
 */
public final class VoiceTake {
    private static final String TAG = "VoiceTake";
    /** Less than this free and a take is not begun: it would end after a moment, and the project could not be saved. */
    private static final long ROOM_TO_BEGIN = 30L << 20;
    private static final long LOOK_EVERY_MS = 16, SHORTEST_MS = 100;

    /** What the take needs from the editor. */
    public interface Host {
        /** Where the film is, on the timeline. */
        long filmMs();
        /** The loudspeaker is to be silent, or no longer: every volume is set anew. */
        void hushChanged();
        void headphonesOut();
        /** The recorder gave up; {@link #stop} still gives what was said until then. */
        void ended(@NonNull VoiceoverRecorder.End why);
    }

    /** What came of it: the sound, and where it goes on the timeline ({@code inMs}: how much of its start to leave out). */
    public static final class Said {
        @NonNull public final File wav;
        public final long ms, offsetMs, inMs;

        Said(File wav, long startMs, long apartMs) {
            this.wav = wav;
            ms = Math.max(1, VoiceWav.ms(wav, VoiceoverRecorder.sampleRate()));
            long[] at = TakeClock.place(wav, VoiceoverRecorder.sampleRate(), startMs, apartMs);
            offsetMs = at[0];
            inMs = at[1];
        }
    }

    /** Notes are written and read one after the other, off the main thread. */
    private static final ExecutorService NOTES = Executors.newSingleThreadExecutor(r -> new Thread(r, "voice-take-notes"));
    /** The file being recorded now: no project may take it for one that was left behind. */
    @Nullable private static volatile File running;

    private final Context context;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final VoiceoverRecorder recorder = new VoiceoverRecorder();
    private final BroadcastReceiver headphones = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (!recording() || PreviewMuteGate.hushed()) return;
            hush(true);
            host.headphonesOut();
        }
    };
    private boolean listening;
    private String projectId = "";
    @Nullable private File wav;
    private TakeClock clock = new TakeClock(0);

    public VoiceTake(@NonNull Context context, @NonNull Host host) {
        this.context = context;
        this.host = host;
    }

    public static boolean hasRoom(@NonNull Context context) { return context.getFilesDir().getUsableSpace() >= ROOM_TO_BEGIN; }

    /** Opens the microphone. The film is silent from here on, unless there are headphones to hear it with. */
    public boolean start(@NonNull String projectId) {
        this.projectId = projectId;
        hush(!VoiceoverRecorder.shouldKeepPlaybackAudible(context));
        recorder.setEndListener(why -> main.post(() -> { if (recording()) host.ended(why); }));
        if (!recorder.start(context, host.filmMs())) {
            hush(false);
            return false;
        }
        wav = running = recorder.getFile();
        ContextCompat.registerReceiver(context, headphones, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED);
        listening = true;
        rolling();
        return true;
    }

    /** The film was set going (or stands still, having nothing to play): the take belongs to where it is now. */
    public void rolling() {
        if (wav == null) return;
        clock = new TakeClock(host.filmMs());
        note();
        main.removeCallbacks(listen);
        main.post(listen);
    }

    private final Runnable listen = new Runnable() {
        @Override public void run() {
            if (!recording()) return;
            if (clock.heard(recorder.getHeardMs(), host.filmMs())) {
                FLog.d(TAG, "The film came " + clock.apartMs() + " ms after the voice");
                note();
            } else {
                main.postDelayed(this, LOOK_EVERY_MS);
            }
        }
    };

    private void note() {
        final File f = wav;
        final String id = projectId;
        final long start = clock.startMs(), apart = clock.apartMs();
        NOTES.execute(() -> {
            try {
                TakeNote.write(f, id, start, apart);
            } catch (IOException e) {
                FLog.w(TAG, "No note beside the take", e);
            }
        });
    }

    public boolean recording() { return recorder.isRecording(); }

    public long recordedMs() { return recorder.getDurationMs(); }

    public float level() { return recorder.getLevel(); }

    /** Closes the microphone; null when next to nothing was said. The film may sound again. */
    @Nullable
    public Said stop() {
        main.removeCallbacks(listen);
        if (listening) context.unregisterReceiver(headphones);
        listening = false;
        final File was = wav, f = recorder.stop();
        wav = running = null;
        hush(false);
        if (f == null) {
            if (was != null) NOTES.execute(() -> TakeNote.clear(was));
            return null;
        }
        return new Said(f, clock.startMs(), clock.apartMs());
    }

    private void hush(boolean on) {
        if (PreviewMuteGate.hushed() == on) return;
        PreviewMuteGate.hush(on);
        host.hushChanged();
    }

    /** After a save was asked for: once {@code saved} on the disk speaks of the take its note may go, and not before. */
    public static void saved(@NonNull File wav, @NonNull File saved, @NonNull Runnable waitForDisk) {
        NOTES.execute(() -> {
            waitForDisk.run();
            if (TakeNote.isIn(saved, wav)) TakeNote.clear(wav);
        });
    }

    /** The takes this project never got (the app was killed while somebody was talking), oldest first; on the main thread. */
    public static void leftBehind(@NonNull Context context, @NonNull String projectId, @NonNull File saved, @NonNull Consumer<List<Said>> to) {
        final File dir = new File(context.getFilesDir(), "faditor_audio");
        NOTES.execute(() -> {
            List<Said> out = new ArrayList<>();
            for (TakeNote t : TakeNote.left(dir, projectId)) {
                if (t.wav.equals(running)) continue;
                if (VoiceWav.ms(t.wav, VoiceoverRecorder.sampleRate()) < SHORTEST_MS || TakeNote.isIn(saved, t.wav)) {
                    TakeNote.clear(t.wav);
                    continue;
                }
                try {
                    VoiceWav.mend(t.wav, VoiceoverRecorder.sampleRate());
                } catch (IOException e) {
                    FLog.w(TAG, "The head keeps no length", e);
                }
                out.add(new Said(t.wav, t.startMs, t.apartMs));
            }
            if (!out.isEmpty()) new Handler(Looper.getMainLooper()).post(() -> to.accept(out));
        });
    }
}
