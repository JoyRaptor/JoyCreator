package cc.joycreator.avatar.emu;

import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.media3.common.Player;
import androidx.media3.transformer.ExportResult;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.compositor.AudioClipPreviewPlayer;
import com.fadcam.ui.faditor.export.ExportManager;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;

import org.junit.Test;
import org.junit.runner.RunWith;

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

/**
 * STATE: the sound under transitions (STU-transfade), in the film, in the sound alone, in the sound pass of a long film and in
 * the preview. Both clips are heard for the whole blend, one going down as the other comes up. What the second clip's start
 * should be is taken from the same film without transitions, so its level, volume line, echo, speed and trim are all in it.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkBlendTest {
    private static final double A = 1900, B = 2500, C = 3100, TICK = 6000, AT = 0.3, HUM = SoundWalkRig.HUM, HUM_AT = SoundWalkRig.HUM_AT;
    private static final int RATE = 44100;

    // ── the films ────────────────────────────────────────────────────────────────

    /** The rig's silent film with a pitch of its own; {@code ticks} = a tick of 20 ms every 300 ms, from 150 ms on. */
    private static File heard(SoundWalkRig w, String name, double hz, boolean ticks) throws Exception {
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

    private static Clip clip(File f, long in, long out, float speed) {
        Clip c = new Clip(Uri.fromFile(f), 8000);
        c.setOutPointMs(out);
        c.setInPointMs(in);
        c.setSpeedMultiplier(speed);
        return c;
    }

    private static Clip picture(SoundWalkRig w) throws Exception {
        Clip c = new Clip(SolidColourFile.ensure(w.app, Color.RED, 0f), 4000);
        c.setImageClip(true);
        return c;
    }

    /** The rig's project with these clips for its film, hum from 5 to 6.5 s, and a blend of 1 s at every cut or none. */
    private static FaditorProject project(SoundWalkRig w, boolean blends, Clip... clips) throws Exception { return project(w, blends ? 1000 : 0, clips); }

    private static FaditorProject project(SoundWalkRig w, long blendMs, Clip... clips) throws Exception {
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

    /** One plain clip; one trimmed, turned down, with a volume line and an echo; one trimmed, faster, with ticks to tell the time by. */
    private static FaditorProject rich(SoundWalkRig w, File a, File b, File c, boolean blends) throws Exception {
        Clip two = clip(b, 1000, 5000, 1f);
        two.setVolumeLevel(0.6f);
        two.addOrUpdateVolumeKeyframe(0, 0.5f);
        two.addOrUpdateVolumeKeyframe(4000, 1f);
        two.getOrCreateAudioFx().add(AudioFxTypes.ECHO);
        return project(w, blends, clip(a, 0, 4000, 1f), two, clip(c, 1000, 5500, 1.5f));
    }

    private interface Way { void go(ExportManager m, ExportManager.ExportListener l); }

    private static SoundWalkRig.Film made(SoundWalkRig w, String name, Way way) throws Exception {
        HandlerThread thread = new HandlerThread("blend-export");
        thread.start();
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<Exception> bad = new AtomicReference<>();
        ExportManager.ExportListener l = new ExportManager.ExportListener() {
            @Override public void onExportStarted(@NonNull String outputPath) { }
            @Override public void onExportProgress(float progress) { }
            @Override public void onExportProgressDetailed(float pr, int ii, int ic, long b, long e) { }
            @Override public void onExportFinalizing() { }
            @Override public void onChunkPhase(@NonNull String phase) { }
            @Override public void onExportCompleted(@NonNull String outputPath, @NonNull ExportResult result) { path.set(outputPath); done.countDown(); }
            @Override public void onExportError(@NonNull Exception e) { bad.set(e); done.countDown(); }
        };
        try {
            new Handler(thread.getLooper()).post(() -> {
                ExportManager m = new ExportManager(w.app, SharedPreferencesManager.getInstance(w.app));
                m.setExportListener(l);
                way.go(m, l);
            });
            if (!done.await(400, TimeUnit.SECONDS)) throw new AssertionError(name + ": the export did not finish in time");
        } finally {
            thread.quitSafely();
        }
        if (bad.get() != null) throw bad.get();
        SoundWalkRig.Film f = new SoundWalkRig.Film(Emu.exportedFile(w.app, path.get(), "blend-" + name), false);
        w.say("INFO  " + w.walk + ": " + name + " is " + f);
        return f;
    }

    private static SoundWalkRig.Film film(SoundWalkRig w, String name, FaditorProject p) throws Exception {
        return made(w, name + ".mp4", (m, l) -> m.export(p));
    }

    private static SoundWalkRig.Film sound(SoundWalkRig w, String name, FaditorProject p, boolean gaps) throws Exception {
        File to = new File(w.app.getCacheDir(), "TEST_blend_" + name + ".m4a");
        return made(w, name + ".m4a", (m, l) -> {
            try {
                java.lang.reflect.Field f = ExportManager.class.getDeclaredField("silenceAsGaps");
                f.setAccessible(true);
                f.setBoolean(m, gaps);
            } catch (ReflectiveOperationException e) {
                l.onExportError(e);
                return;
            }
            m.exportAudioOnly(p, to.getPath(), l);
        });
    }

    /** How loud a pitch is in so many ms around a moment. */
    private static double in(SoundWalkRig.Film f, double second, double hz, int ms) {
        int n = f.rate * ms / 1000, from = (int) Math.round(second * f.rate) - n / 2;
        if (from < 0 || from + n > f.left.length) return 0;
        double re = 0, im = 0, all = 0;
        for (int i = 0; i < n; i++) {
            double w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / n), p = 2 * Math.PI * hz * i / f.rate;
            re += w * f.left[from + i] * Math.cos(p);
            im += w * f.left[from + i] * Math.sin(p);
            all += w;
        }
        return 2 * Math.hypot(re, im) / all;
    }

    /** Where the tick near a moment is loudest, in s, and how loud. */
    private static double[] tick(SoundWalkRig.Film f, double near) {
        double best = -1, at = 0;
        for (double s = near - 0.06; s < near + 0.06; s += 0.002) {
            double v = in(f, s, TICK, 16);
            if (v > best) { best = v; at = s; }
        }
        return new double[]{at, best};
    }

    /** Hum's first and last moment, to 5 ms. */
    private static double[] hum(SoundWalkRig.Film f) {
        double from = -1, to = -1;
        for (double s = 4.5; s < 7; s += 0.005) if (in(f, s, HUM, 30) > HUM_AT / 2) { if (from < 0) from = s; to = s; }
        return new double[]{from, to};
    }

    /** A pitch at some moments of the film against the film without transitions {@code later} s further on, times {@code part}. */
    private static void against(SoundWalkRig w, String what, SoundWalkRig.Film f, SoundWalkRig.Film plain, double hz, double later,
                                double[] at, double[] part) {
        against(w, what, f, plain, hz, later, at, part, SoundWalkRig.LEVEL_TOLERANCE);
    }

    private static void against(SoundWalkRig w, String what, SoundWalkRig.Film f, SoundWalkRig.Film plain, double hz, double later,
                                double[] at, double[] part, double tolerance) {
        StringBuilder s = new StringBuilder();
        boolean ok = true;
        for (int i = 0; i < at.length; i++) {
            double got = f.at(at[i], hz) / AT, want = plain.at(at[i] + later, hz) / AT * part[i];
            boolean near = Math.abs(got - want) <= tolerance;
            ok &= near;
            s.append(String.format(Locale.US, " %.2f s: %.2f (should be %.2f)%s;", at[i], got, want, near ? "" : " <--"));
        }
        w.check(ok, what + ":" + s);
    }

    /** All that must hold of a film with the two blends, however it was made. */
    private static void look(SoundWalkRig w, String how, SoundWalkRig.Film f, SoundWalkRig.Film plain) {
        w.check(Math.abs(f.lengthMs - 9000) <= SoundWalkRig.LENGTH_TOLERANCE_MS, how + ": 9 s long: " + f.lengthMs + " ms");
        against(w, how + ": the first clip, to the end of its blend", f, plain, A, 0, new double[]{0.5, 2.8, 3.25, 3.5, 3.75, 4.2},
                new double[]{1, 1, 0.75, 0.5, 0.25, 0});
        against(w, how + ": the second clip's start, its level, line and echo in it", f, plain, B, 1, new double[]{2.8, 3.25, 3.5, 3.75},
                new double[]{0, 0.25, 0.5, 0.75});
        // A film's picture is cut where the next blend begins (6 s), and its sound with it: the echo starts over there, before the
        // mend too (0.58 at 6.25 s, 0.75 at 6.5 s, 0.85 at 6.75 s). The sound alone has no cut there.
        boolean cut = f.pictures > 0;
        against(w, how + ": the second clip on, and down under the next blend", f, plain, B, 1, new double[]{4.9, 5.8, 6.75, 7.2},
                new double[]{1, 1, 0.25, 0});
        w.level(f, how + ": and at the start of that blend" + (cut ? ", its echo started over" : ""), B, AT, new double[]{6.25, 6.5},
                cut ? new double[]{0.58 * 0.75, 0.75 * 0.5} : new double[]{0.83 * 0.75, 0.86 * 0.5});
        against(w, how + ": the third clip, 1.5 times as fast", f, plain, C, 2, new double[]{5.8, 6.25, 6.5, 6.75, 7.2, 8, 8.7},
                new double[]{0, 0.25, 0.5, 0.75, 1, 1, 1}, 0.12);   // a sound made faster wavers by a tenth round its ticks, before the mend too
        w.say(String.format(Locale.US, "INFO  %s: the echo starts over where the second clip's own piece begins (4 s): %.2f, %.2f, %.2f, %.2f at 4.1, 4.2, 4.3, 4.5 s;"
                        + " without a cut %.2f, %.2f, %.2f, %.2f", how, f.at(4.1, B) / AT, f.at(4.2, B) / AT, f.at(4.3, B) / AT, f.at(4.5, B) / AT,
                plain.at(5.1, B) / AT, plain.at(5.2, B) / AT, plain.at(5.3, B) / AT, plain.at(5.5, B) / AT));
        // the ticks of the third clip: each once, where it was
        StringBuilder s = new StringBuilder();
        boolean ok = true;
        for (int k = 3; 150 + k * 300 < 5400; k++) {
            double at = 6 + (150 + k * 300 + 10 - 1000) / 1500.0;
            if (at < 6.25) continue;
            double[] here = tick(f, at), there = tick(plain, at + 2);
            double off = (here[0] - (there[0] - 2)) * 1000, up = Math.min(1, at - 6), between = in(f, at + 0.1, TICK, 16);
            boolean near = Math.abs(off) <= 10 && here[1] > 0.6 * up * there[1] && here[1] < 1.5 * up * there[1] + 0.01 && between < 0.25 * there[1];
            ok &= near;
            s.append(String.format(Locale.US, " %.2f s: %+.0f ms, %.2f of %.2f, between %.2f%s;", at, off, here[1] / there[1], up, between / there[1], near ? "" : " <--"));
        }
        w.check(ok, how + ": the third clip's ticks, once each and in their place, through the end of the blend (7 s):" + s);
        // A sound made faster is put together anew in each piece, so its wave may turn at the seam: a pitch reads low there with
        // nothing missing. A hole or a doubling is told by loudness, 6 ms at a time, whatever the pitch.
        seam(w, how + ": the third clip, faster", f, 6.95, 7.026, 0.55, 1.45);
        double[] here = hum(f), there = hum(plain);
        w.check(Math.abs(here[0] - there[0]) < 0.02 && Math.abs(here[1] - there[1]) < 0.02, String.format(Locale.US,
                "%s: hum stays where it is: %.3f to %.3f s, without transitions %.3f to %.3f s", how, here[0], here[1], there[0], there[1]));
    }

    /** How loud 6 ms are, all pitches together, 1 being the clip's own tone at full. */
    private static double loud(SoundWalkRig.Film f, double second) {
        int n = f.rate * 6 / 1000, from = (int) Math.round(second * f.rate) - n / 2;
        double all = 0;
        for (int i = 0; i < n; i++) all += f.left[from + i] * f.left[from + i];
        return Math.sqrt(2 * all / n) / AT;
    }

    private static void seam(SoundWalkRig w, String what, SoundWalkRig.Film f, double from, double to, double low, double high) {
        StringBuilder s = new StringBuilder();
        double least = 9, most = 0;
        for (double at = from; at < to; at += 0.003) {
            double v = loud(f, at);
            least = Math.min(least, v);
            most = Math.max(most, v);
            s.append(String.format(Locale.US, " %.2f", v));
        }
        w.check(least > low && most < high, String.format(Locale.US, "%s: no hole and no doubling where its own piece begins, %.2f to %.2f s:%s", what, from, to, s));
    }

    private static void same(SoundWalkRig w, String what, SoundWalkRig.Film one, SoundWalkRig.Film two) {
        double most = 0, at = 0;
        for (double s = 0.3; s < 8.7; s += 0.1) for (double hz : new double[]{A, B, C}) {
            if (hz == B && s > 5.9 && s < 7.1 || hz == C && Math.abs(s - 7) < 0.13) continue;   // the echo's cut and the turn in the wave, see look()
            double d = Math.abs(one.at(s, hz) - two.at(s, hz)) / AT;
            if (d > most) { most = d; at = s; }
        }
        w.check(most <= 0.1, String.format(Locale.US, "%s: furthest apart by %.3f, at %.1f s", what, most, at));
    }

    @Test public void films() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-films");
        w.project();   // makes the silent film
        File silent = new File(w.app.getFilesDir(), "TEST_walk_film.mp4"), a = heard(w, "a", A, false), b = heard(w, "b", B, false), c = heard(w, "c", C, true);
        SoundWalkRig.Film[] of = new SoundWalkRig.Film[4];
        w.step("without transitions", () -> {
            of[0] = film(w, "plain", rich(w, a, b, c, false));
            w.level(of[0], "the first clip, then nothing of it", A, AT, new double[]{0.5, 2, 3.8, 4.2, 6}, new double[]{1, 1, 1, 0, 0});
            w.level(of[0], "the third clip where it lies", C, AT, new double[]{4, 7.8, 8.2, 9.5, 10.7}, new double[]{0, 0, 1, 1, 1});
        });
        w.step("two transitions, one after the other", () -> {
            of[1] = film(w, "blends", rich(w, a, b, c, true));
            look(w, "film", of[1], of[0]);
        });
        w.step("the sound alone", () -> {
            // read back, an M4A lies 20 ms later than a film's sound: against one of its own kind
            SoundWalkRig.Film plain = sound(w, "plain-sound", rich(w, a, b, c, false), false);
            of[2] = sound(w, "sound", rich(w, a, b, c, true), false);
            look(w, "sound alone", of[2], plain);
            same(w, "the sound alone and the film's", of[2], of[1]);
            // A film of over 5 minutes gets its sound by this pass too, with its silences written as gaps. Its parts are joined by
            // FFmpeg, whose ARM code cannot run on the cloud's emulator: the pass alone is made here.
            of[3] = sound(w, "long", rich(w, a, b, c, true), true);
            look(w, "a long film's sound pass", of[3], plain);
            same(w, "a long film's sound pass and the film's", of[3], of[1]);
        });
        w.step("a picture first, a film without sound last", () -> {
            SoundWalkRig.Film f = film(w, "mute", project(w, true, picture(w), clip(a, 1000, 5000, 1f), clip(silent, 0, 4000, 1f)));
            w.check(Math.abs(f.lengthMs - 10_000) <= SoundWalkRig.LENGTH_TOLERANCE_MS, "10 s long: " + f.lengthMs + " ms");
            w.level(f, "comes up under the picture's blend, stays at full to the end of the other", A, AT,
                    new double[]{2.8, 3.25, 3.5, 3.75, 4.2, 5.8, 6.25, 6.5, 6.75, 7.2}, new double[]{0, 0.25, 0.5, 0.75, 1, 1, 1, 1, 1, 0});
            seam(w, "a plain clip", f, 3.95, 4.05, 0.85, 1.15);
            StringBuilder s = new StringBuilder();
            double least = 9;
            for (double at = 3.95; at < 4.05; at += 0.005) {
                double v = in(f, at, A, 30) / AT;
                least = Math.min(least, v);
                s.append(String.format(Locale.US, " %.2f", v));
            }
            w.check(least > 0.85, "a plain clip's wave runs on unbroken there:" + s);
        });
        w.end();
    }

    // ── the preview ──────────────────────────────────────────────────────────────

    private static final class Ear {
        final SoundWalkRig.Tape tape;
        Ear(SoundWalkRig.Tape t) { tape = t; }
    }

    /** What the second clip's start was played as; the app calls that sound "blend". */
    private final List<Ear> ears = new CopyOnWriteArrayList<>();
    /** {playhead s, the film's own player's volume, 1 when the second clip's start plays, where in its file it is then, s}. */
    private final List<double[]> seen = new ArrayList<>();

    private void listen() {
        AudioClipPreviewPlayer.debugTail = (clip, clock) -> {
            SoundWalkRig.Tape t = new SoundWalkRig.Tape(clip.getOffsetMs(), clock);
            if ("blend".equals(clip.getLabel())) ears.add(new Ear(t));
            return t;
        };
    }

    private static Player first(SoundWalkRig w) throws Exception { return (Player) SoundWalkRig.get(SoundWalkRig.get(w.a, "playerManager"), "player"); }

    private static Player headPlayer(SoundWalkRig w) {
        try {
            Object p = SoundWalkRig.get(SoundWalkRig.get(w.a, "blendHead"), "player");
            return p == null ? null : (Player) SoundWalkRig.get(p, "player");
        } catch (Exception | Error none) {
            return null;
        }
    }

    /** From {@code from} by the Play button to {@code to}; stopped there by the same button, clicked from here: a finger comes late on a slow emulator. */
    private void play(SoundWalkRig w, double from, double to) throws Exception {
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
                seen.add(new double[]{head, film == null ? -1 : film.getVolume(), on ? 1 : 0, where});
                if (head >= to) w.a.findViewById(R.id.btn_play_pause).performClick();
                return head;
            });
            SystemClock.sleep(25);
        }
        w.check(at >= to - 0.1, "the preview played from " + from + " to " + to + " s: it got to " + at);
    }

    /** The loudest any of its players gave a moment. */
    private double second(double at, double hz) {
        double most = 0;
        for (Ear e : ears) {
            double v = e.tape.at(at, hz, false);
            if (!Double.isNaN(v)) most = Math.max(most, v);
        }
        return most / AT;
    }

    /**
     * Right wherever it was played, and played at two of these moments or more. The cloud's emulator does not play
     * at full speed and keeps nothing in step, see {@link #inStep}: the sound falls behind and jumps on. That it plays without a break is for a phone to show.
     */
    private void secondIs(SoundWalkRig w, String what, double hz, double[] at, double[] want) {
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
        w.check(ok && played >= 2, what + ":" + s);
    }

    /** The film's own player: at full outside the blend (3 to 7 s), {@code down} as the blend goes on, else at full in it too. */
    private void firstIs(SoundWalkRig w, String what, boolean down) {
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
    private void inPlace(SoundWalkRig w, double end, boolean told) {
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
    private void silentNow(SoundWalkRig w, String when) throws Exception {
        long before = SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs());
        boolean plays = false;
        for (int i = 0; i < 12; i++) {
            plays |= SoundWalkRig.ui(() -> { Player p = headPlayer(w); return p != null && (p.isPlaying() || p.getPlayWhenReady()); });
            Emu.sleep(200);
        }
        long after = SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs());
        w.check(!plays && before == after, when + ": the second clip's sound does not go on by itself (" + plays + "), the playhead rests at " + before + ", " + after);
    }

    @Test public void preview() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-preview");
        w.project();
        File a = heard(w, "a", A, false), b = heard(w, "b", B, false);
        listen();
        try {
            // A blend of 4 s: this emulator needs up to a second from a player's start to its sound, a blend of 1 s was over by then.
            w.open(project(w, 4000, clip(a, 0, 7000, 1f), clip(b, 1000, 8000, 1f)));
            w.step("played through the blend", () -> {
                play(w, 1, 8.5);
                w.shot("played");
                secondIs(w, "the second clip comes up under the blend", B, new double[]{4, 4.4, 4.8, 5.2, 5.6, 6, 6.4}, new double[]{0.25, 0.35, 0.45, 0.55, 0.65, 0.75, 0.85});
                firstIs(w, "the first goes down, and the film's own player is at full after it", true);
                inPlace(w, 6.95, true);
                boolean late = false;
                for (double[] x : seen) late |= x[0] > 7.3 && x[2] > 0;
                w.check(!late, "the second clip's start is not played on past the blend");
                silentNow(w, "after it");
            });
            w.step("play pressed in the middle of the blend", () -> {
                play(w, 4, 8);
                secondIs(w, "the second clip from there on", B, new double[]{4.8, 5, 5.2, 5.6, 6, 6.4, 6.6}, new double[]{0.45, 0.5, 0.55, 0.65, 0.75, 0.85, 0.9});
                inPlace(w, 6.95, true);
            });
            w.step("the second clip muted", () -> {
                w.pickClip(1);
                w.tap(R.id.tool_mute);
                w.tap(R.id.volume_drawer_icon);
                w.tap(R.id.volume_drawer_close);
                w.check(SoundWalkRig.ui(() -> w.timeline().getClip(1).isAudioMuted()), "muted");
                play(w, 2, 6.5);
                w.check(second(5, B) < 0.02, "it is not heard: " + second(5, B));
                firstIs(w, "the first stays at full through the blend", false);
            });
        } finally {
            SoundWalkRig.listenOff();
            w.end();
        }
    }

    /** The same film at another height. */
    private static File sized(SoundWalkRig w, File film, String name, int height) throws Exception {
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

    private static boolean emulator() { return android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.HARDWARE.contains("goldfish"); }

    private static String ms(double v) { return Double.isNaN(v) ? "-" : String.format(Locale.US, "%+.0f", v); }

    /**
     * How far from the playhead, at the same moment: the picture drawn of the first film, the picture drawn of the second, the second
     * clip's sound, and a sound of a lane that starts inside the blend (at 5 s), which the app plays by other code. Judged on a phone
     * only. On the cloud's emulator (01-01) the playhead itself went at half its speed, the second film never played
     * live, and all of them were up to half a second and more apart, the lane's sound (864 ms) as far as the second clip's (810 ms).
     */
    private void inStep(SoundWalkRig w, String what, File a, File b, Transition.Type type) throws Exception {
        FaditorProject p = project(w, 0, clip(a, 0, 7000, 1f), clip(b, 1000, 8000, 1f));
        p.getTimeline().addTransition(new Transition(type, 4000, 0));
        p.getTimeline().getAudioClips().get(0).setOffsetMs(5000);
        w.open(p);
        w.goTo(1);
        Emu.sleep(1500);
        java.util.concurrent.atomic.AtomicLong drawn = new java.util.concurrent.atomic.AtomicLong(-1);
        Player[] tapped = new Player[1];
        StringBuilder s = new StringBuilder();
        List<Double> sounds = new ArrayList<>(), apart = new ArrayList<>();
        w.tap(R.id.btn_play_pause);
        long end = SystemClock.uptimeMillis() + 60_000, began = SystemClock.uptimeMillis();
        double at = 0;
        while (SystemClock.uptimeMillis() < end && at < 7.5) {
            at = SoundWalkRig.ui(() -> {
                double head = w.strip().getPlayheadPositionMs();
                androidx.media3.exoplayer.ExoPlayer film = (androidx.media3.exoplayer.ExoPlayer) SoundWalkRig.get(SoundWalkRig.get(w.a, "playerManager"), "player");
                androidx.media3.exoplayer.ExoPlayer next = (androidx.media3.exoplayer.ExoPlayer) SoundWalkRig.get(w.a, "glTransitionNextPlayer");
                if (next != null && next != tapped[0]) {
                    tapped[0] = next;
                    drawn.set(-1);
                    next.setVideoFrameMetadataListener((us, releaseNs, format, media) -> drawn.set(us / 1000));
                }
                if (head > 2900 && head < 7000) {
                    com.fadcam.ui.faditor.player.DrawnFrame tap = com.fadcam.ui.faditor.player.DrawnFrame.peek(film);
                    long one = tap == null ? -1 : tap.positionMs(film);
                    Player second = headPlayer(w);
                    double sound = second != null && second.isPlaying() ? ((AudioClipPreviewPlayer) SoundWalkRig.get(SoundWalkRig.get(w.a, "blendHead"),
                            "player")).getCurrentPosition() - 1000 - (head - 3000) : Double.NaN;
                    double picture = next != null && drawn.get() >= 0 ? drawn.get() - 1000 - (head - 3000) : Double.NaN, lane = Double.NaN;
                    List<?> lanes = (List<?>) SoundWalkRig.get(w.a, "audioPlayers");
                    if (!lanes.isEmpty() && lanes.get(0) != null && ((com.fadcam.ui.faditor.audio.live.LanePlayer) lanes.get(0)).isPlaying())
                        lane = ((com.fadcam.ui.faditor.audio.live.LanePlayer) lanes.get(0)).getCurrentPosition() - (head - 5000);
                    if (!Double.isNaN(sound)) sounds.add(sound);
                    if (!Double.isNaN(sound) && !Double.isNaN(picture)) apart.add(sound - picture);
                    s.append(String.format(Locale.US, " %.2f s (clock %d): %s/%s/%s/%s;", head / 1000, SystemClock.uptimeMillis() - began,
                            one < 0 ? "-" : ms(one - head), ms(picture), ms(sound), ms(lane)));
                }
                if (head >= 7500) w.a.findViewById(R.id.btn_play_pause).performClick();
                return head / 1000;
            });
            SystemClock.sleep(60);
        }
        w.say("INFO  " + w.walk + ": " + what + ", ms from the playhead: first picture/second picture/second sound/lane's sound:" + s);
        w.check(!sounds.isEmpty(), what + ": the second clip's sound played");
        if (!emulator()) {
            double off = 0, from = 0;
            for (double d : sounds) off = Math.max(off, Math.abs(d));
            for (double d : apart) from = Math.max(from, Math.abs(d));
            w.check(off <= 300, what + ": the second clip's sound stays within 300 ms of the playhead: " + Math.round(off));
            if (type != Transition.Type.CROSS_DISSOLVE) w.check(!apart.isEmpty() && from <= 300,
                    what + ": and of its own moving picture, " + apart.size() + " looks: " + Math.round(from));
        }
        SoundWalkRig.ui(() -> { w.a.finish(); return null; });   // its players go before the next one opens
        Emu.sleep(3000);
    }

    @Test public void inStep() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-step");
        w.project();
        File a = heard(w, "a", A, false), b = heard(w, "b", B, false);
        File as = sized(w, a, "TEST_blend_a_small.mp4", 180), bs = sized(w, b, "TEST_blend_b_small.mp4", 180);
        try {
            w.step("dissolve, 640x360", () -> inStep(w, "dissolve, 640x360", a, b, Transition.Type.CROSS_DISSOLVE));
            w.step("dissolve, 320x180", () -> inStep(w, "dissolve, 320x180", as, bs, Transition.Type.CROSS_DISSOLVE));
            w.step("wipe, 640x360", () -> inStep(w, "wipe, 640x360", a, b, Transition.Type.WIPE_LEFT));
            w.step("wipe, 320x180", () -> inStep(w, "wipe, 320x180", as, bs, Transition.Type.WIPE_LEFT));
            if (!emulator()) {
                File al = sized(w, a, "TEST_blend_a_large.mp4", 1080), bl = sized(w, b, "TEST_blend_b_large.mp4", 1080);
                w.step("dissolve, 1920x1080", () -> inStep(w, "dissolve, 1920x1080", al, bl, Transition.Type.CROSS_DISSOLVE));
                w.step("wipe, 1920x1080", () -> inStep(w, "wipe, 1920x1080", al, bl, Transition.Type.WIPE_LEFT));
            }
        } finally {
            w.end();
        }
    }

    /** A blend of 6 s from 1.5 s on, so that a slow machine has time for the second sound before the pause and after it. */
    @Test public void previewPaused() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-preview-paused");
        w.project();
        File a = heard(w, "a", A, false), b = heard(w, "b", B, false);
        listen();
        try {
            w.open(project(w, 6000, clip(a, 0, 7500, 1f), clip(b, 0, 8000, 1f)));
            w.step("paused in the middle of the blend, then on", () -> {
                play(w, 0.5, 4);
                Emu.sleep(600);
                w.shot("paused");
                secondIs(w, "it was heard", B, new double[]{2.4, 2.7, 3, 3.3, 3.6, 3.9}, new double[]{0.15, 0.2, 0.25, 0.3, 0.35, 0.4});
                silentNow(w, "paused");
                double at = SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs()) / 1000.0;
                w.check(at > 1.6 && at < 5, "paused inside the blend: " + at);
                w.check(!SoundWalkRig.ui(() -> first(w).isPlaying() || first(w).getPlayWhenReady()), "the first clip's sound rests too");
                StringBuilder on = new StringBuilder();
                boolean[] firstOn = new boolean[1];
                w.tap(R.id.btn_play_pause);
                long end = SystemClock.uptimeMillis() + 30_000;
                for (double head = at; head < 7.7 && SystemClock.uptimeMillis() < end; SystemClock.sleep(40)) head = SoundWalkRig.ui(() -> {
                    double now = w.strip().getPlayheadPositionMs() / 1000.0;
                    Player p = headPlayer(w);
                    if (now < 7.4) {
                        firstOn[0] |= first(w).isPlaying() && first(w).getVolume() > 0.02f;
                        on.append(String.format(Locale.US, " %.2f s: first %s, second %s;", now, first(w).isPlaying(), p == null ? "none" : p.isPlaying()));
                    }
                    return now;
                });
                w.check(SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs() >= 7700), "it plays on");
                w.check(firstOn[0], "the first goes on inside the blend:" + on);
                // later than any sound before the pause
                secondIs(w, "the second goes on inside the blend", B, new double[]{5.1, 5.4, 5.7, 6, 6.3, 6.6, 6.9, 7.2}, new double[]{0.6, 0.65, 0.7, 0.75, 0.8, 0.85, 0.9, 0.95});
                w.tap(R.id.btn_play_pause);
                silentNow(w, "played out of it");
            });
        } finally {
            SoundWalkRig.listenOff();
            w.end();
        }
    }

    /** Three clips, blends of 3 s at 2 and 6 s: the third clip's sound can be made ready only 1 s before its blend. */
    @Test public void previewTwoInARow() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-preview-two");
        w.project();
        File a = heard(w, "a", A, false), b = heard(w, "b", B, false), c = heard(w, "c", C, false);
        listen();
        try {
            w.open(project(w, 3000, clip(a, 0, 5000, 1f), clip(b, 1000, 8000, 1f), clip(c, 1000, 7000, 1f)));
            w.step("played through both blends", () -> {
                play(w, 0.5, 10);
                secondIs(w, "the second clip comes up under the first blend", B, new double[]{2.9, 3.2, 3.5, 3.8, 4.1, 4.4, 4.7},
                        new double[]{0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9});
                secondIs(w, "the third clip comes up under the second", C, new double[]{6.9, 7.2, 7.5, 7.8, 8.1, 8.4, 8.7},
                        new double[]{0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9});
                StringBuilder s = new StringBuilder();
                boolean ok = true;
                int one = 0, two = 0;
                for (double[] x : seen) {
                    boolean in1 = x[0] > 2.1 && x[0] < 4.95, in2 = x[0] > 6.1 && x[0] < 8.95;
                    if (!in1 && !in2 && !(x[0] < 1.9 || x[0] > 5.3 && x[0] < 5.9 || x[0] > 9.3)) continue;
                    double want = in1 ? (5 - x[0]) / 3 : in2 ? (9 - x[0]) / 3 : 1;
                    if (in1 && x[2] > 0) one++;
                    if (in2 && x[2] > 0) two++;
                    // a second sound that is not ready yet leaves the first at full, and then it slides down
                    boolean near = Math.abs(x[1] - want) <= 0.15 || (in1 || in2) && x[2] == 0 && x[1] >= want && x[1] <= 1.02;
                    ok &= near;
                    if (!near) s.append(String.format(Locale.US, " %.2f s: %.2f (should be %.2f);", x[0], x[1], want));
                }
                w.check(ok && one > 2 && two > 2, "the clip before goes down in each, at full between and after, " + one + " and " + two + " looks:" + s);
                silentNow(w, "after both");
            });
        } finally {
            SoundWalkRig.listenOff();
            w.end();
        }
    }

    /** {@code film} over and over, its samples copied: some minutes of 1080p without the hour it takes to make them here. */
    private static File again(SoundWalkRig w, File film, String name, int times, boolean pieces) throws Exception {
        File to = new File(w.app.getFilesDir(), name);
        com.fadcam.media.FragmentedMp4MuxerWrapper raw = pieces ? new com.fadcam.media.FragmentedMp4MuxerWrapper(to.getPath()) : null;
        android.media.MediaMuxer flat = pieces ? null : new android.media.MediaMuxer(to.getPath(), android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        android.media.MediaExtractor x = new android.media.MediaExtractor();
        x.setDataSource(film.getPath());
        int[] as = new int[x.getTrackCount()];
        for (int i = 0; i < as.length; i++) {
            as[i] = pieces ? raw.addTrack(x.getTrackFormat(i)) : flat.addTrack(x.getTrackFormat(i));
            x.selectTrack(i);
        }
        if (pieces) raw.start(); else flat.start();
        ByteBuffer b = ByteBuffer.allocate(4 << 20);
        android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo();
        for (int k = 0; k < times; k++) {
            x.seekTo(0, android.media.MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            for (int n; (n = x.readSampleData(b, 0)) >= 0; x.advance()) {
                info.set(0, n, k * 8_200_000L + Math.max(0, x.getSampleTime()),
                        (x.getSampleFlags() & android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                b.position(0).limit(n);
                if (pieces) raw.writeSampleData(as[x.getSampleTrackIndex()], b, info); else flat.writeSampleData(as[x.getSampleTrackIndex()], b, info);
                b.clear();
            }
        }
        x.release();
        if (pieces) { raw.stop(); raw.release(); } else { flat.stop(); flat.release(); }
        return to;
    }

    /**
     * The longest the main thread was held while the film plays towards a cut with a transition of 1 s at 9 s (all is made ready from 6 s
     * on), and the longest wait between two of the screen's pictures. Only measured: run on the app before the mend too, and set beside it.
     */
    private void held(SoundWalkRig w, String what, File film, int times) throws Exception {
        w.open(project(w, true, new Clip("one", Uri.fromFile(film), 0, 10_000, 328_000), new Clip("two", Uri.fromFile(film), 200_000, 210_000, 328_000)));
        for (int i = 1; i <= times; i++) heldOnce(w, what + ", time " + i);
        SoundWalkRig.ui(() -> { w.a.finish(); return null; });
        Emu.sleep(3000);
    }

    private void heldOnce(SoundWalkRig w, String what) throws Exception {
        w.goTo(4);   // further from the cut than 3 s: what was made ready is let go
        Emu.sleep(2500);
        List<String> held = new CopyOnWriteArrayList<>();
        long[] began = new long[1], frame = new long[2];
        boolean[] on = {true};
        com.fadcam.ui.faditor.timeline.EditorTimelineView strip = w.strip();
        android.view.Choreographer.FrameCallback[] next = new android.view.Choreographer.FrameCallback[1];
        w.tap(R.id.btn_play_pause);
        w.check(SoundWalkRig.until(30_000, () -> w.strip().getPlayheadPositionMs() > 5500), what + ": it plays");
        SoundWalkRig.ui(() -> {
            next[0] = ns -> {
                if (frame[0] > 0) frame[1] = Math.max(frame[1], ns - frame[0]);
                frame[0] = ns;
                if (on[0]) android.view.Choreographer.getInstance().postFrameCallback(next[0]);
            };
            android.view.Choreographer.getInstance().postFrameCallback(next[0]);
            android.os.Looper.getMainLooper().setMessageLogging(line -> {
                if (line.startsWith(">")) { began[0] = System.nanoTime(); return; }
                long ms = (System.nanoTime() - began[0]) / 1_000_000;
                if (began[0] > 0 && ms >= 16) held.add(String.format(Locale.US, "%05d ms at %.2f s", ms, strip.getPlayheadPositionMs() / 1000.0));
            });
            return null;
        });
        boolean through = SoundWalkRig.until(60_000, () -> w.strip().getPlayheadPositionMs() > 8900);
        SoundWalkRig.ui(() -> {
            android.os.Looper.getMainLooper().setMessageLogging(null);
            on[0] = false;
            w.a.findViewById(R.id.btn_play_pause).performClick();
            return null;
        });
        List<String> most = new ArrayList<>(held);
        java.util.Collections.sort(most, java.util.Collections.reverseOrder());
        w.say("INFO  " + w.walk + ": " + what + ", before the blend: the main thread held 16 ms or more " + held.size() + " times, longest "
                + most.subList(0, Math.min(6, most.size())) + "; longest between two pictures " + frame[1] / 1_000_000 + " ms");
        w.check(through, what + ": it came to the blend");
    }

    /** One play towards the cut, 5.5 to 8.9 s. {holds of 16 ms or more, longest of them in ms, real ms for half a second of film, ms to make the player}. */
    private double[] turn(SoundWalkRig w, String what, boolean on) throws Exception {
        SoundWalkRig.ui(() -> { w.timeline().getClip(1).setAudioMuted(!on); return null; });
        w.goTo(4);
        Emu.sleep(2500);
        com.fadcam.ui.faditor.timeline.EditorTimelineView strip = w.strip();
        List<String> held = new ArrayList<>();
        long[] began = new long[1];
        String[] who = {""};
        double[] got = new double[4], from = new double[2], to = new double[2];   // {head ms, clock ms}
        boolean[] run = {true}, made = new boolean[1];
        android.view.Choreographer.FrameCallback[] next = new android.view.Choreographer.FrameCallback[1];
        SoundWalkRig.ui(() -> {
            next[0] = ns -> {
                double head = strip.getPlayheadPositionMs();
                if (head >= 5500 && from[1] == 0) { from[0] = head; from[1] = SystemClock.uptimeMillis(); }
                if (head >= 8900 && to[1] == 0) { to[0] = head; to[1] = SystemClock.uptimeMillis(); }
                if (run[0]) android.view.Choreographer.getInstance().postFrameCallback(next[0]);
            };
            android.view.Choreographer.getInstance().postFrameCallback(next[0]);
            android.os.Looper.getMainLooper().setMessageLogging(line -> {
                if (line.startsWith(">")) { began[0] = System.nanoTime(); who[0] = line; return; }
                if (began[0] == 0) return;
                double ms = (System.nanoTime() - began[0]) / 1e6;
                if (who[0].contains("BlendHeadSound")) { made[0] = true; got[3] = Math.max(got[3], ms); return; }
                if (from[1] == 0 || to[1] != 0 || ms < 16) return;
                got[0]++;
                got[1] = Math.max(got[1], ms);
                held.add(String.format(Locale.US, "%04.0f ms at %.2f s %s", ms, strip.getPlayheadPositionMs() / 1000.0,
                        who[0].replaceFirst("^>+ Dispatching to ", "").replaceAll("\\{[0-9a-f]+\\}|@[0-9a-f]+", "")));
            });
            return null;
        });
        w.tap(R.id.btn_play_pause);
        boolean through = SoundWalkRig.until(60_000, () -> to[1] != 0);
        SoundWalkRig.ui(() -> {
            android.os.Looper.getMainLooper().setMessageLogging(null);
            run[0] = false;
            w.a.findViewById(R.id.btn_play_pause).performClick();
            return null;
        });
        w.check(through, what + ": it came to the cut");
        w.check(made[0] == on, what + ": a second sound was made: " + made[0]);
        got[2] = (to[1] - from[1]) / (to[0] - from[0]) * 500;
        java.util.Collections.sort(held, java.util.Collections.reverseOrder());
        w.say(String.format(Locale.US, "TURN  %s: %.0f holds, longest %.0f ms, half a second of film took %.0f ms, the player made in %.0f ms; %s",
                what, got[0], got[1], got[2], got[3], held.subList(0, Math.min(3, held.size()))));
        return got;
    }

    /** With the second sound and without it (the second clip muted: then nothing of it is made), by turns in one process. */
    @Test public void turnAbout() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-turn");
        w.project();
        File a = heard(w, "a", A, false), film = again(w, sized(w, a, "TEST_blend_a_large.mp4", 1080), "TEST_blend_long.mp4", 40, false);
        try {
            w.open(project(w, true, new Clip("one", Uri.fromFile(film), 0, 10_000, 328_000), new Clip("two", Uri.fromFile(film), 200_000, 210_000, 328_000)));
            w.step("by turns", () -> {
                turn(w, "first play, not counted", false);
                double[][] sum = new double[2][4];
                for (int i = 0; i < 12; i++) {
                    int on = i % 4 == 0 || i % 4 == 3 ? 1 : 0;   // on off off on: what gets slower or faster meanwhile falls on both
                    double[] g = turn(w, (on == 1 ? "ON " : "OFF") + " " + (i + 1), on == 1);
                    sum[on][0] += g[0];
                    sum[on][1] = Math.max(sum[on][1], g[1]);
                    sum[on][2] += g[2] / 6;
                    sum[on][3] = Math.max(sum[on][3], g[3]);
                }
                w.say(String.format(Locale.US, "TURN  all: ON %.0f holds, longest %.0f ms, half a second in %.0f ms, player at most %.0f ms; OFF %.0f holds, longest %.0f ms, half a second in %.0f ms",
                        sum[1][0], sum[1][1], sum[1][2], sum[1][3], sum[0][0], sum[0][1], sum[0][2]));
                w.check(sum[1][0] <= sum[0][0] * 1.25, "no more than a quarter more held moments");
                w.check(sum[1][1] <= sum[0][1], "no longest hold beyond the other side's");
            });
        } finally {
            w.end();
            film.delete();
        }
    }

    @Test public void hitch() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-hitch");
        w.project();
        File a = heard(w, "a", A, false), large = sized(w, a, "TEST_blend_a_large.mp4", 1080);
        File flat = again(w, large, "TEST_blend_long.mp4", 40, false), raw = again(w, large, "TEST_blend_raw.mp4", 40, true);
        w.say("INFO  " + w.walk + ": films of " + 40 * 8.2 + " s, " + flat.length() / 1024 + " and " + raw.length() / 1024 + " KB");
        try {
            w.step("one file", () -> held(w, "a 1080p film of 5 minutes", flat, 3));
            // Last and once: some 80 s after it is opened the app makes it flat with FFmpeg, whose ARM code breaks off the cloud's emulator.
            w.step("in pieces", () -> held(w, "the same in pieces", raw, 1));
        } finally {
            w.end();
            flat.delete();
            raw.delete();
        }
    }

    @Test public void previewFromAPicture() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-preview-picture");
        w.project();
        File b = heard(w, "b", B, false);
        listen();
        try {
            w.open(project(w, true, picture(w), clip(b, 1000, 6000, 1f)));
            w.step("played from a picture into a film", () -> {
                play(w, 1, 5);
                secondIs(w, "the film comes up under the blend", B, new double[]{3.25, 3.5, 3.75}, new double[]{0.25, 0.5, 0.75});
                inPlace(w, 3.95, false);   // one film alone: that the emulator can carry
                silentNow(w, "after it");
            });
        } finally {
            SoundWalkRig.listenOff();
            w.end();
        }
    }
}
