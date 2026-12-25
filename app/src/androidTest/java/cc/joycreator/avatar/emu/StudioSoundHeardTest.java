package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.media3.common.C;

import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.transformer.ExportResult;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.audio.live.LiveLanesSetting;
import com.fadcam.ui.faditor.compositor.AudioClipPreviewPlayer;
import com.fadcam.ui.faditor.compositor.PreviewStreamClock;
import com.fadcam.ui.faditor.export.ExportManager;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.AudioCrossfade;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Studio's sound, heard. A cross-fade pill between two lanes with a tone each: how loud each tone is, second by second, in
 * what the editor's lanes play and in the exported film. Then Align by clap and Find beats by their own buttons, their one
 * Undo each, and the beats still there when the project is opened again. TEST projects and sounds made here only.
 */
@RunWith(AndroidJUnit4.class)
public class StudioSoundHeardTest extends EdgeChecks {
    private static final int RATE = 44100;
    private static final double LOW = 440, HIGH = 1900;

    private interface Wave { double at(double s); }

    private final List<File> files = new ArrayList<>();
    private final List<String> made = new ArrayList<>();
    private ProjectStorage st;

    @Test
    public void heard() throws Exception {
        out = Emu.dir("studio-sound-heard");
        half();
        st = new ProjectStorage(app);
        String was = LiveLanesSetting.mode(app);
        try {
            step("a cross-fade", this::crossfade);
            step("align by clap", this::align);
            step("beat marks", this::beats);
        } finally {
            LiveLanesSetting.setMode(app, was);
            AudioClipPreviewPlayer.debugTail = null;
            for (String id : made) st.delete(id);
            for (File f : files) f.delete();
        }
        Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals("checks that failed (see the FAIL lines)", 0, fails);
    }

    // ---- the pill ----------------------------------------------------------------------------------

    private void crossfade() throws Exception {
        FaditorProject p = project("fade", 9);
        AudioClip up = sound(p, "low", 8, 0, "audio", s -> 0.4 * Math.sin(2 * Math.PI * LOW * s));
        AudioClip down = sound(p, "high", 7, 1000, "audio-2", s -> 0.4 * Math.sin(2 * Math.PI * HIGH * s));
        AudioCrossfade x = new AudioCrossfade("audio-2", 3000, 5000);
        x.setToLaneAbove(false);
        p.getTimeline().addAudioCrossfade(x);
        String id = keep(p);

        double[][] film = listen(export(st.load(id)));
        Map<String, Tape> tapes = new ConcurrentHashMap<>();
        LiveLanesSetting.setMode(app, "off");   // a player for each sound, each with its tape
        AudioClipPreviewPlayer.debugTail = (clip, clock) -> {
            Tape t = new Tape(clip.getOffsetMs(), clock);   // a player made anew has a tape of its own
            tapes.put(clip.getId(), t);
            return t;
        };
        FaditorEditorActivity a = editor(id);
        shot("fade");
        ui(() -> a.findViewById(R.id.btn_play_pause).performClick());
        until(60_000, () -> tapes.size() == 2 && tapes.values().stream().allMatch(t -> t.endMs() > 7000));
        ui(() -> a.findViewById(R.id.btn_play_pause).performClick());
        AudioClipPreviewPlayer.debugTail = null;
        Tape low = tapes.get(up.getId()), high = tapes.get(down.getId());
        check(low != null && high != null, "both sounds play in the preview");

        double[] at = {1.5, 3.5, 4.0, 4.5, 6.5}, wantLow = {1, 0.75, 0.5, 0.25, 0}, wantHigh = {0, 0.25, 0.5, 0.75, 1};
        double fullLow = tone(film[0], (int) film[1][0], 1.5, LOW), fullHigh = tone(film[0], (int) film[1][0], 6.5, HIGH);
        check(fullLow > 0.1 && fullHigh > 0.1, String.format(Locale.US, "both tones are in the film (%.3f, %.3f)", fullLow, fullHigh));
        for (int i = 0; i < at.length; i++) {
            double fl = tone(film[0], (int) film[1][0], at[i], LOW) / fullLow, fh = tone(film[0], (int) film[1][0], at[i], HIGH) / fullHigh;
            check(near(fl, wantLow[i]) && near(fh, wantHigh[i]), String.format(Locale.US, "film at %.1f s: above %.2f, below %.2f (wanted %.2f, %.2f)", at[i], fl, fh, wantLow[i], wantHigh[i]));
            if (low == null || high == null) continue;
            double pl = low.at(at[i], LOW) / 0.4, ph = high.at(at[i], HIGH) / 0.4;
            check(near(pl, wantLow[i]) && near(ph, wantHigh[i]), String.format(Locale.US, "preview at %.1f s: above %.2f, below %.2f (wanted %.2f, %.2f)", at[i], pl, ph, wantLow[i], wantHigh[i]));
        }
        ui(() -> { a.finish(); return null; });
    }

    private static boolean near(double got, double want) { return Math.abs(got - want) < 0.07; }

    /** What one lane's player put out. */
    private static final class Tape extends BaseAudioProcessor {
        private final long offsetMs;
        private final PreviewStreamClock clock;
        private final ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        private long startUs = -1;
        private int rate, channels;

        Tape(long offsetMs, PreviewStreamClock clock) {
            this.offsetMs = offsetMs;
            this.clock = clock;
        }

        @Override protected AudioFormat onConfigure(AudioFormat in) {
            rate = in.sampleRate;
            channels = in.channelCount;
            return in.encoding == C.ENCODING_PCM_16BIT ? in : AudioFormat.NOT_SET;
        }

        @Override public void queueInput(ByteBuffer in) {
            int n = in.remaining();
            if (n == 0) return;
            byte[] x = new byte[n];
            in.get(x);
            replaceOutputBuffer(n).put(x).flip();
            synchronized (this) {
                if (startUs < 0) startUs = Math.max(0, clock.nextInputClipUs());
                pcm.write(x, 0, n);
            }
        }

        /** Played from a new place: the tape begins there. */
        @Override protected void onFlush() {
            if (clock.carriesOn()) return;   // a speed nudge is no break
            synchronized (this) {
                pcm.reset();
                startUs = -1;
            }
        }

        synchronized long endMs() { return rate == 0 || startUs < 0 ? 0 : offsetMs + startUs / 1000 + pcm.size() / 2L / channels * 1000 / rate; }

        synchronized double at(double second, double hz) {
            ByteBuffer b = ByteBuffer.wrap(pcm.toByteArray()).order(ByteOrder.nativeOrder());
            double[] x = new double[pcm.size() / 2 / channels];
            for (int i = 0; i < x.length; i++) x[i] = b.getShort(i * 2 * channels) / 32768.0;
            return tone(x, rate, second - offsetMs / 1000.0 - startUs / 1e6, hz);
        }
    }

    /** How strong a tone is in the fifth of a second around {@code second}. */
    private static double tone(double[] x, int rate, double second, double hz) {
        int n = rate / 5, from = (int) (second * rate) - n / 2;
        if (from < 0 || from + n > x.length) return Double.NaN;
        double re = 0, im = 0;
        for (int i = 0; i < n; i++) {
            double w = 1 - Math.cos(2 * Math.PI * i / n);
            re += x[from + i] * w * Math.cos(2 * Math.PI * hz * i / rate);
            im += x[from + i] * w * Math.sin(2 * Math.PI * hz * i / rate);
        }
        return 2 * Math.hypot(re, im) / n;
    }

    // ---- the buttons -------------------------------------------------------------------------------

    private void align() throws Exception {
        Random noise = new Random(3);
        double[] room = new double[1000];
        for (int i = 0; i < room.length; i++) room[i] = noise.nextDouble() * 0.15;
        Wave moment = s -> (s >= 6 && s < 6.05 ? 0.9 : room[(int) (s * 50) % room.length]) * Math.sin(s * 2 * Math.PI * 500);
        FaditorProject p = project("clap", 20);
        // The microphone was started 1.3 s after the phone, so it belongs 1.3 s later on the timeline.
        AudioClip phone = sound(p, "phone", 14, 1000, "audio", moment), mic = sound(p, "mic", 14, 1000, "audio-2", s -> moment.at(s + 1.3));
        String id = keep(p);
        FaditorEditorActivity a = editor(id);
        Timeline t = timeline(a);
        check(press(a, "showAlignClipsSheet", R.string.studio_ui_align, () -> of(t, mic).getOffsetMs() != 1000), "Align moves a sound");
        long at = of(t, mic).getOffsetMs();
        check(Math.abs(at - 2300) <= 30 && of(t, phone).getOffsetMs() == 1000, "the one that started 1.3 s later is set 1.3 s later: " + at);
        shot("aligned");
        ui(() -> call(a, "performUndo"));
        check(of(t, mic).getOffsetMs() == 1000, "one Undo puts it back: " + of(t, mic).getOffsetMs());
        ui(() -> call(a, "performRedo"));
        check(of(t, mic).getOffsetMs() == at, "and Redo sets it again: " + of(t, mic).getOffsetMs());
        ui(() -> { a.finish(); return null; });
    }

    private void beats() throws Exception {
        FaditorProject p = project("beats", 16);
        sound(p, "clicks", 16, 0, "audio", s -> {
            double x = s % 0.5;
            return x < 0.03 ? 0.9 * Math.sin(x * 2 * Math.PI * 900) * (1 - x / 0.03) : 0;
        });
        String id = keep(p);
        FaditorEditorActivity a = editor(id);
        Timeline t = timeline(a);
        check(press(a, "showBeatDetectionSheet", R.string.studio_ui_find_beats, () -> t.getBeatMarks().length > 0), "Find beats finds some");
        long[] found = t.getBeatMarks();
        shot("beats");
        ui(() -> call(a, "performUndo"));
        check(t.getBeatMarks().length == 0, "one Undo takes them away: " + t.getBeatMarks().length);
        ui(() -> call(a, "performRedo"));
        check(java.util.Arrays.equals(found, t.getBeatMarks()), "Redo brings them back: " + t.getBeatMarks().length);
        ui(() -> call(a, "saveProjectNow"));
        check(until(30_000, () -> java.util.Arrays.equals(found, st.load(id).getTimeline().getBeatMarks())), "they are saved with the project");
        ui(() -> { a.finish(); return null; });
        FaditorEditorActivity b = editor(id);
        check(java.util.Arrays.equals(found, (long[]) ui(() -> call(get(b, "editorTimeline"), "getBeatMarkers"))), "and on the timeline when it is opened again");
        shot("beats-again");
        ui(() -> { b.finish(); return null; });
    }

    /** Opens the sheet and presses its button, again while the waveforms are still being read. */
    private boolean press(FaditorEditorActivity a, String sheet, int button, java.util.function.BooleanSupplier done) throws Exception {
        for (int i = 0; i < 8; i++) {
            ui(() -> call(a, sheet));
            Emu.sleep(1000);
            Emu.clickText("=" + a.getString(button), 15_000);
            if (until(5000, done)) return true;
        }
        return false;
    }

    // ---- making things -----------------------------------------------------------------------------

    private FaditorEditorActivity editor(String id) throws Exception {
        FaditorEditorActivity a = open(FaditorEditorActivity.class, new Intent().putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id));
        check(until(60_000, () -> {
            try { return ui(() -> get(a, "project") != null && get(a, "editorTimeline") != null); } catch (Exception e) { return false; }
        }), "the editor has the project");
        Emu.sleep(4000);
        return a;
    }

    private static Timeline timeline(FaditorEditorActivity a) throws Exception { return ((FaditorProject) get(a, "project")).getTimeline(); }

    private static AudioClip of(Timeline t, AudioClip c) {
        for (AudioClip x : t.getAudioClips()) if (x.getId().equals(c.getId())) return x;
        throw new IllegalStateException("the sound is gone");
    }

    /** A TEST project with a silent picture this long. */
    private FaditorProject project(String name, int seconds) {
        FaditorProject p = new FaditorProject("TEST sound heard " + name);
        Clip film = new Clip(SolidColourFile.ensure(app, 0xFF2F6FDF, 0f), seconds * 1000L);
        film.setSourceDurationMs(3_600_000L);
        film.setImageClip(true);
        film.setAudioMuted(true);
        p.getTimeline().addClip(film);
        return p;
    }

    private String keep(FaditorProject p) {
        Assert.assertTrue(st.save(p));
        made.add(p.getId());
        return p.getId();
    }

    private AudioClip sound(FaditorProject p, String name, int seconds, long at, String lane, Wave w) throws Exception {
        File f = new File(app.getFilesDir(), "TEST-heard-" + name + ".wav");
        files.add(f);
        int n = seconds * RATE;
        ByteBuffer o = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        o.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(n * 2);
        for (int i = 0; i < n; i++) o.putShort((short) (Math.max(-1, Math.min(1, w.at(i / (double) RATE))) * 32000));
        try (FileOutputStream d = new FileOutputStream(f)) { d.write(o.array()); }
        AudioClip c = new AudioClip(Uri.fromFile(f), seconds * 1000L);
        c.setLabel("TEST " + name);
        c.setOffsetMs(at);
        c.setLayerId(lane);
        p.getTimeline().addAudioClip(c, false);
        return c;
    }

    // ---- the film ----------------------------------------------------------------------------------

    private File export(FaditorProject p) throws Exception {
        File f = new File(app.getCacheDir(), "TEST_heard.m4a");
        files.add(f);
        f.delete();
        HandlerThread thread = new HandlerThread("heard-export");
        thread.start();
        CountDownLatch done = new CountDownLatch(1);
        String[] path = new String[1];
        Exception[] bad = new Exception[1];
        ExportManager.ExportListener l = new ExportManager.ExportListener() {
            @Override public void onExportStarted(@NonNull String outputPath) { }
            @Override public void onExportProgress(float progress) { }
            @Override public void onExportProgressDetailed(float pr, int ii, int ic, long b, long e) { }
            @Override public void onExportFinalizing() { }
            @Override public void onChunkPhase(@NonNull String phase) { }
            @Override public void onExportCompleted(@NonNull String outputPath, @NonNull ExportResult result) { path[0] = outputPath; done.countDown(); }
            @Override public void onExportError(@NonNull Exception e) { bad[0] = e; done.countDown(); }
        };
        try {
            new Handler(thread.getLooper()).post(() -> {
                ExportManager m = new ExportManager(app, SharedPreferencesManager.getInstance(app));
                m.setExportListener(l);
                m.exportAudioOnly(p, f.getAbsolutePath(), l);
            });
            if (!done.await(240, TimeUnit.SECONDS)) throw new Exception("the export never finished");
        } finally {
            thread.quitSafely();
        }
        if (bad[0] != null) throw bad[0];
        return new File(path[0].startsWith("file://") ? Uri.parse(path[0]).getPath() : path[0]);
    }

    /** The sound of a film: its first channel, and {rate}. */
    private static double[][] listen(File f) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        ex.setDataSource(f.getAbsolutePath());
        MediaFormat fmt = null;
        for (int i = 0; i < ex.getTrackCount() && fmt == null; i++) {
            if (!String.valueOf(ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)).startsWith("audio/")) continue;
            fmt = ex.getTrackFormat(i);
            ex.selectTrack(i);
        }
        if (fmt == null) throw new Exception("the film has no sound");
        MediaCodec dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
        dec.configure(fmt, null, null, 0);
        dec.start();
        int rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT), n = 0;
        double[] x = new double[rate * 60];
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        for (boolean end = false; ; ) {
            int in = end ? -1 : dec.dequeueInputBuffer(10_000);
            if (in >= 0) {
                int size = ex.readSampleData(dec.getInputBuffer(in), 0);
                end = size < 0;
                dec.queueInputBuffer(in, 0, Math.max(0, size), end ? 0 : ex.getSampleTime(), end ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                if (!end) ex.advance();
            }
            int o = dec.dequeueOutputBuffer(info, 10_000);
            if (o < 0) continue;
            ByteBuffer b = dec.getOutputBuffer(o).order(ByteOrder.nativeOrder());
            for (int i = 0; i < info.size / 2 / ch && n < x.length; i++) x[n++] = b.getShort(info.offset + i * 2 * ch) / 32768.0;
            dec.releaseOutputBuffer(o, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
        }
        dec.stop();
        dec.release();
        ex.release();
        return new double[][]{java.util.Arrays.copyOf(x, n), {rate}};
    }
}
