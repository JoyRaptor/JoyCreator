package cc.joycreator.avatar.emu;

import android.graphics.Color;
import android.net.Uri;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.media3.common.Player;
import androidx.media3.transformer.ExportResult;

import com.fadcam.R;
import com.fadcam.ui.faditor.compositor.AudioClipPreviewPlayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** What the walks of the sound under transitions (STU-transfade) share: their films, and the preview played and listened to. */
abstract class BlendWalk {
    static final double A = 1900, B = 2500, C = 3100, TICK = 6000, AT = 0.3, HUM = SoundWalkRig.HUM, HUM_AT = SoundWalkRig.HUM_AT;
    static final int RATE = 44100;

    /** The rig's silent film with a pitch of its own; {@code ticks} = a tick of 20 ms every 300 ms, from 150 ms on. */
    static File heard(SoundWalkRig w, String name, double hz, boolean ticks) throws Exception {
        int n = RATE * 8;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 4).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 2)
                .putInt(RATE).putInt(RATE * 4).putShort((short) 4).putShort((short) 16).put("data".getBytes()).putInt(n * 4);
        for (int i = 0; i < n; i++) {
            double x = AT * Math.sin(2 * Math.PI * hz * i / RATE), ms = i * 1000.0 / RATE;
            if (ticks && ms >= 150 && (ms - 150) % 300 < 20) x += AT * Math.sin(2 * Math.PI * TICK * i / RATE);
            short s = (short) Math.round(32767 * x);
            b.putShort(s).putShort(s);
        }
        File wav = new File(w.app.getFilesDir(), "TEST_blend_" + name + ".wav");
        try (FileOutputStream o = new FileOutputStream(wav)) { o.write(b.array()); }
        return w.heard(new File(w.app.getFilesDir(), "TEST_walk_film.mp4"), wav, "TEST_blend_" + name + ".mp4");
    }

    static Clip clip(File f, long in, long out, float speed) {
        Clip c = new Clip(Uri.fromFile(f), 8000);
        c.setOutPointMs(out);
        c.setInPointMs(in);
        c.setSpeedMultiplier(speed);
        return c;
    }

    static Clip picture(SoundWalkRig w) throws Exception {
        Clip c = new Clip(SolidColourFile.ensure(w.app, Color.RED, 0f), 4000);
        c.setImageClip(true);
        return c;
    }

    /** The rig's project with these clips for its film, hum from 5 to 6.5 s, and a blend of 1 s at every cut or none. */
    static FaditorProject project(SoundWalkRig w, boolean blends, Clip... clips) throws Exception { return project(w, blends ? 1000 : 0, clips); }

    static FaditorProject project(SoundWalkRig w, long blendMs, Clip... clips) throws Exception {
        FaditorProject p = new FaditorProject("TEST sound walk " + w.walk);
        Timeline t = p.getTimeline();
        for (Clip c : clips) t.addClip(c);
        AudioClip hum = new AudioClip(Uri.fromFile(w.tone("hum", HUM, HUM_AT, 10)), 10_000);
        hum.setOutPointMs(1500);
        hum.setLabel("hum");
        hum.setLayerId("audio-2");
        t.addAudioClip(hum, false);
        t.setClipsOverlapAtTransitions(true);
        if (blendMs > 0) for (int i = 0; i + 1 < clips.length; i++) t.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, blendMs, i));
        hum.setOffsetMs(5000);
        return p;
    }

    static final class Ear {
        final SoundWalkRig.Tape tape;
        Ear(SoundWalkRig.Tape t) { tape = t; }
    }

    /** What the second clip's start was played as; the app calls that sound "blend". */
    final List<Ear> ears = new CopyOnWriteArrayList<>();
    /** {playhead s, the film's own player's volume, 1 when the second clip's start plays, where in its file it is then, s, the clock, ms, 1 when the film's own player plays}. */
    final List<double[]> seen = new ArrayList<>();

    void listen() {
        AudioClipPreviewPlayer.debugTail = (clip, clock) -> {
            SoundWalkRig.Tape t = new SoundWalkRig.Tape(clip.getOffsetMs(), clock);
            if ("blend".equals(clip.getLabel())) ears.add(new Ear(t));
            return t;
        };
    }

    static Player first(SoundWalkRig w) throws Exception { return (Player) SoundWalkRig.get(SoundWalkRig.get(w.a, "playerManager"), "player"); }

    static Player headPlayer(SoundWalkRig w) {
        try {
            Object p = SoundWalkRig.get(SoundWalkRig.get(w.a, "blendHead"), "player");
            return p == null ? null : (Player) SoundWalkRig.get(p, "player");
        } catch (Exception | Error none) {
            return null;
        }
    }

    /** From {@code from} by the Play button to {@code to}; stopped there by the same button, clicked from here: a finger comes late on a slow emulator. */
    void play(SoundWalkRig w, double from, double to) throws Exception {
        w.goTo(from);
        Emu.sleep(1500);
        // made ready up to 3 s before the blend, so perhaps already here: its tape is kept, older ones are not
        if (SoundWalkRig.ui(() -> headPlayer(w)) == null) ears.clear();
        else while (ears.size() > 1) ears.remove(0);
        seen.clear();
        w.tap(R.id.btn_play_pause);
        long end = SystemClock.uptimeMillis() + 60_000;
        double at = 0;
        while (SystemClock.uptimeMillis() < end && at < to) {
            at = SoundWalkRig.ui(() -> {
                double head = w.strip().getPlayheadPositionMs() / 1000.0;
                Player film = (Player) SoundWalkRig.get(SoundWalkRig.get(w.a, "playerManager"), "player"), second = headPlayer(w);
                boolean on = second != null && second.isPlaying();
                double where = on ? ((AudioClipPreviewPlayer) SoundWalkRig.get(SoundWalkRig.get(w.a, "blendHead"), "player")).getCurrentPosition() / 1000.0 : 0;
                seen.add(new double[]{head, film == null ? -1 : film.getVolume(), on ? 1 : 0, where, SystemClock.uptimeMillis(), film != null && film.isPlaying() ? 1 : 0});
                if (head >= to) w.a.findViewById(R.id.btn_play_pause).performClick();
                return head;
            });
            SystemClock.sleep(25);
        }
        w.check(at >= to - 0.1, "the preview played from " + from + " to " + to + " s: it got to " + at);
    }

    /** The loudest any of its players gave a moment. */
    double second(double at, double hz) {
        double most = 0;
        for (Ear e : ears) {
            double v = e.tape.at(at, hz, false);
            if (!Double.isNaN(v)) most = Math.max(most, v);
        }
        return most / AT;
    }

    /**
     * Right wherever it was played, and played at five of seven moments, or at two where fewer or others are asked. The cloud's emulator does not play
     * at full speed and keeps nothing in step, see {@link SoundWalkBlendStepTest}: the sound falls behind and jumps on. That it plays without a break is for a phone to show.
     */
    void secondIs(SoundWalkRig w, String what, double hz, double[] at, double[] want) {
        StringBuilder s = new StringBuilder();
        boolean ok = true;
        int played = 0;
        for (int i = 0; i < at.length; i++) {
            boolean there = false;
            for (Ear e : ears) there |= !Double.isNaN(e.tape.at(at[i], hz, false));
            double got = second(at[i], hz);
            if (there) played++;
            ok &= !there || Math.abs(got - want[i]) <= SoundWalkRig.LEVEL_TOLERANCE;
            s.append(there ? String.format(Locale.US, " %.2f s: %.2f (should be %.2f);", at[i], got, want[i]) : String.format(Locale.US, " %.2f s: not played;", at[i]));
        }
        w.check(ok && played >= (at.length == 7 ? 5 : 2), what + ", at " + played + " of " + at.length + ":" + s);
    }

    /** The film's own player: at full outside the blend (3 to 7 s), {@code down} as the blend goes on, else at full in it too. */
    void firstIs(SoundWalkRig w, String what, boolean down) {
        StringBuilder s = new StringBuilder();
        boolean ok = true;
        int in = 0;
        double last = -1;
        for (double[] x : seen) {
            boolean blend = x[0] > 3.1 && x[0] < 6.95, clear = x[0] < 2.9 || x[0] > 7.3;
            if (!blend && !clear) continue;
            double want = blend && down ? (7 - x[0]) / 4 : 1;
            boolean near = Math.abs(x[1] - want) <= 0.13;   // set twenty times a second, read in between
            ok &= near;
            if (blend) in++;
            if (!near || x[0] - last > 0.2) { s.append(String.format(Locale.US, " %.2f s: %.2f (should be %.2f)%s;", x[0], x[1], want, near ? "" : " <--")); last = x[0]; }
        }
        w.check(ok && in > 2, what + ", " + in + " looks in the blend:" + s);
    }

    /** While it plays, the second clip's start is at the moment the playhead is at: the blend starts at 3 s, the clip 1 s into its file. */
    void inPlace(SoundWalkRig w, double end, boolean told) {
        StringBuilder s = new StringBuilder();
        double most = 0;
        int n = 0;
        for (double[] x : seen) if (x[2] > 0 && x[0] < end) {
            double off = x[3] - 1 - (x[0] - 3);
            most = Math.max(most, Math.abs(off));
            n++;
            s.append(String.format(Locale.US, " %.2f s: %+.0f ms;", x[0], off * 1000));
        }
        if (told) w.say("INFO  " + w.walk + ": the second clip against the playhead here, " + n + " looks:" + s);
        else w.check(n > 0 && most <= 0.3, "the second clip is where the playhead is, " + n + " looks:" + s);
    }
    /** What is heard where the blend ends and the second clip goes on from the film's own player: {@code in} s into its file at {@code from} s. */
    void handOver(SoundWalkRig w, double from, double end, double in) {
        double[] last = null, next = null;
        for (double[] x : seen) {
            if (x[2] > 0 && x[0] >= from && x[0] <= end + 0.05) last = x;
            if (next == null && x[0] >= end && x[2] == 0 && x[5] > 0) next = x;
        }
        if (last == null || next == null) { w.say("INFO  " + w.walk + ": where the blend ends: " + (last == null ? "no second sound" : "the film was not seen to go on")); return; }
        double goesOn = next[0] - from + in;
        w.say(String.format(Locale.US, "INFO  %s: where the blend ends (%.2f s): the second sound was last seen at %.2f s of its file, %+.0f ms from the playhead; the film goes on at %.2f s of it, %.0f ms later by the clock:"
                + " %.0f ms of the clip are %s", w.walk, end, last[3], (last[3] - in - (last[0] - from)) * 1000, goesOn, next[4] - last[4],
                Math.abs(goesOn - last[3]) * 1000, goesOn >= last[3] ? "left out at most" : "heard twice at most"));
    }

    void silentNow(SoundWalkRig w, String when) throws Exception {
        long before = SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs());
        boolean plays = false;
        for (int i = 0; i < 12; i++) {
            plays |= SoundWalkRig.ui(() -> { Player p = headPlayer(w); return p != null && (p.isPlaying() || p.getPlayWhenReady()); });
            Emu.sleep(200);
        }
        long after = SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs());
        w.check(!plays && before == after, when + ": the second clip's sound does not go on by itself (" + plays + "), the playhead rests at " + before + ", " + after);
    }

    /** The same film at another height. */
    static File sized(SoundWalkRig w, File film, String name, int height) throws Exception {
        File to = new File(w.app.getFilesDir(), name);
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> bad = new AtomicReference<>();
        SoundWalkRig.ui(() -> {
            androidx.media3.transformer.EditedMediaItem item = new androidx.media3.transformer.EditedMediaItem.Builder(
                    androidx.media3.common.MediaItem.fromUri(Uri.fromFile(film))).setEffects(new androidx.media3.transformer.Effects(
                    java.util.Collections.emptyList(), java.util.Collections.singletonList(androidx.media3.effect.Presentation.createForHeight(height)))).build();
            new androidx.media3.transformer.Transformer.Builder(w.app).addListener(new androidx.media3.transformer.Transformer.Listener() {
                @Override public void onCompleted(@NonNull androidx.media3.transformer.Composition c, @NonNull ExportResult r) { done.countDown(); }
                @Override public void onError(@NonNull androidx.media3.transformer.Composition c, @NonNull ExportResult r,
                                              @NonNull androidx.media3.transformer.ExportException e) { bad.set(e); done.countDown(); }
            }).build().start(item, to.getAbsolutePath());
            return null;
        });
        if (!done.await(180, TimeUnit.SECONDS)) throw new AssertionError("the film of another size was not made in time");
        if (bad.get() != null) throw bad.get();
        return to;
    }

    static boolean emulator() { return android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.HARDWARE.contains("goldfish"); }

    static String ms(double v) { return Double.isNaN(v) ? "-" : String.format(Locale.US, "%+.0f", v); }

    /** {@code film} over and over, its samples copied: some minutes of 1080p without the hour it takes to make them here. */
    static File again(SoundWalkRig w, File film, String name, int times) throws Exception {
        File to = new File(w.app.getFilesDir(), name);
        android.media.MediaMuxer flat = new android.media.MediaMuxer(to.getPath(), android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        android.media.MediaExtractor x = new android.media.MediaExtractor();
        x.setDataSource(film.getPath());
        int[] as = new int[x.getTrackCount()];
        for (int i = 0; i < as.length; i++) {
            as[i] = flat.addTrack(x.getTrackFormat(i));
            x.selectTrack(i);
        }
        flat.start();
        ByteBuffer b = ByteBuffer.allocate(4 << 20);
        android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo();
        for (int k = 0; k < times; k++) {
            x.seekTo(0, android.media.MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            for (int n; (n = x.readSampleData(b, 0)) >= 0; x.advance()) {
                info.set(0, n, k * 8_200_000L + Math.max(0, x.getSampleTime()),
                        (x.getSampleFlags() & android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                b.position(0).limit(n);
                flat.writeSampleData(as[x.getSampleTrackIndex()], b, info);
                b.clear();
            }
        }
        x.release();
        flat.stop();
        flat.release();
        return to;
    }
}
