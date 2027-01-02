package cc.joycreator.avatar.emu;

import android.os.Handler;
import android.os.HandlerThread;

import androidx.annotation.NonNull;
import androidx.media3.transformer.ExportResult;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.export.ExportManager;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STATE: the sound under transitions (STU-transfade), in the film, in the sound alone and in the sound pass of a
 * long film. Both clips are heard for the whole blend, one going down as the other comes up. What the second clip's start
 * should be is taken from the same film without transitions, so its level, volume line, echo, speed and trim are all in it.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkBlendTest extends BlendWalk {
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
}
