package cc.joycreator.avatar.emu;

import static cc.joycreator.avatar.emu.SoundWalkBunchPreviewTest.belong;
import static cc.joycreator.avatar.emu.SoundWalkBunchPreviewTest.cuts;
import static cc.joycreator.avatar.emu.SoundWalkBunchPreviewTest.off;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.zip.CRC32;

/**
 * STATE, STU-bunchcut: films whose recorder stamped their sound in bunches (before 2026-12-24: screen 8 pieces, cameras 32), cut at 40
 * places and exported. Each click against its place by the film without bunches, which comes first and has to be right by the clock.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkBunchFilmTest {
    private static final int END = SoundWalkHolesTest.SECONDS * 1000;

    private static List<SoundWalkBunchPreviewTest.Click> exported(SoundWalkRig w, SoundWalkHolesTest.Made m, float speed, long[][] parts) throws Exception {
        File to = new File(w.app.getCacheDir(), "TEST_bunch.m4a");
        File made = SoundWalkHolesTest.made(w, "sound.m4a", (x, l) -> x.exportAudioOnly(SoundWalkHolesTest.project(w, m, speed, parts), to.getPath(), l));
        SoundWalkRig.Film f = new SoundWalkRig.Film(made, false);
        CRC32 sum = new CRC32();
        for (double v : f.left) { int q = (int) Math.round(v * 32768); sum.update(q); sum.update(q >> 8); }
        w.say(String.format(Locale.US, "INFO  %s, %d parts, speed %.1f: %d ms, its sound's sum %08x", m.name, parts.length, speed, f.lengthMs, sum.getValue()));
        List<SoundWalkBunchPreviewTest.Click> l = new ArrayList<>();
        // in the film's own time, before its speed
        for (int[] c : SoundWalkHolesTest.every(f.left, f.rate)) l.add(new SoundWalkBunchPreviewTest.Click(c[0], c[1] * 1000.0 / f.rate * speed));
        again(w, m.name + ", " + parts.length + " parts, speed " + speed, f, made, speed, belong(parts), l);
        return l;
    }

    /**
     * A click that was not found is listened to once more at its place, and the exported sound is kept. At 1.5x a click lasts 20 ms, as
     * long as the listening: a seam of the speed change in it can make its pitch look like its neighbour's (01-01, normal film, 7 s).
     * So its pitch is read from four short pieces here. It counts only when it is loud there and has its own pitch.
     */
    private static void again(SoundWalkRig w, String who, SoundWalkRig.Film f, File made, float speed,
                              List<SoundWalkBunchPreviewTest.Click> belong, List<SoundWalkBunchPreviewTest.Click> l) throws Exception {
        double[] off = off(belong, l, 42);
        for (int i = 0; i < off.length; i++) {
            if (!Double.isNaN(off[i])) continue;
            SoundWalkBunchPreviewTest.Click lost = belong.get(i);
            int from = Math.max(0, (int) ((lost.ms + 42 - 60) / speed * f.rate / 1000)), to = Math.min(f.left.length, from + f.rate * 120 / 1000), at = -1;
            double loud = 0;
            for (int k = from; k < to; k++) {
                loud = Math.max(loud, Math.abs(f.left[k]));
                if (at < 0 && Math.abs(f.left[k]) >= 0.12) at = k;
            }
            int whole = at < 0 ? -1 : pitch(f, at, f.rate / 50, 1), pieces = at < 0 ? -1 : pitch(f, at, f.rate / 100, 4);
            w.say(String.format(Locale.US, "HEARD AGAIN  %s: the click of second %d at %.0f ms: loudest %.2f, begins at %.1f ms, its pitch is second %d's by 20 ms, %d's by short pieces",
                    who, lost.second, lost.ms / speed, loud, at < 0 ? -1 : at * 1000.0 / f.rate, whole, pieces));
            if (pieces == lost.second) l.add(new SoundWalkBunchPreviewTest.Click(pieces, at * 1000.0 / f.rate * speed));
            java.nio.file.Files.copy(made.toPath(), new File(w.out, who.replaceAll("[^a-z0-9]+", "-") + ".m4a").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Whose pitch is heard from {@code at}, in so many pieces {@code n} long, each a third of one later. */
    private static int pitch(SoundWalkRig.Film f, int at, int n, int pieces) {
        int best = -1;
        double most = 0;
        for (int s = 1; s < SoundWalkHolesTest.SECONDS; s++) {
            double sum = 0;
            for (int h = 0; h < pieces; h++) {
                double re = 0, im = 0;
                for (int k = 0; k < n && at + h * n / 3 + k < f.left.length; k++) {
                    double p = 2 * Math.PI * SoundWalkHolesTest.pitch(s) * k / f.rate, v = f.left[at + h * n / 3 + k];
                    re += v * Math.cos(p);
                    im += v * Math.sin(p);
                }
                sum += Math.hypot(re, im);
            }
            if (sum > most) { most = sum; best = s; }
        }
        return best;
    }

    private static void told(SoundWalkRig w, String who, double[] off, float speed) {
        int came = 0, over = 0;
        double most = 0;
        StringBuilder each = new StringBuilder();
        for (double d : off) {
            d /= speed;
            each.append(Double.isNaN(d) ? " -" : String.format(Locale.US, " %+.0f", d));
            if (Double.isNaN(d)) continue;
            came++;
            if (Math.abs(d) > 45) over++;
            if (Math.abs(d) > Math.abs(most)) most = d;
        }
        w.check(came == off.length && Math.abs(most) <= SoundWalkHolesTest.MAY,
                String.format(Locale.US, "%s: %d of %d clicks; most %+.0f ms, over 45 ms at %d", who, came, off.length, most, over));
        w.say("INFO  " + who + ", each, ms:" + each);
    }

    @Test public void film() throws Exception {
        SoundWalkRig w = new SoundWalkRig("bunch-film");
        w.step("the export's sound, film after film", () -> {
            List<SoundWalkHolesTest.Made> all = SoundWalkHolesTest.bunches(w, 1, 8, 32);
            SoundWalkHolesTest.Made holed = SoundWalkHolesTest.holedBunches(w, 32);
            w.check(holed.missing > 1, holed.name + String.format(Locale.US, ": %.1f s are missing", holed.missing));
            for (float speed : new float[]{1f, 1.5f}) for (long[][] parts : new long[][][]{cuts(), {{0, 10_000}, {10_000, END}}, {{3_300, END}}}) {
                String how = (parts.length == 40 ? "cut at 40 places" : parts.length == 2 ? "split in two" : "its start trimmed") + ", speed " + speed;
                List<SoundWalkBunchPreviewTest.Click> belong = belong(parts);
                double zero = Double.NaN;
                for (SoundWalkHolesTest.Made m : all) {
                    List<SoundWalkBunchPreviewTest.Click> came = exported(w, m, speed, parts);
                    if (Double.isNaN(zero)) {
                        // the encoder's own run-up, the same for every film of these parts
                        zero = SoundWalkBunchPreviewTest.middle(off(belong, came, 0));
                        w.check(Math.abs(zero) < 60, how + ": the sound's clock begins at " + zero + " ms");
                    }
                    told(w, m.name + ", " + how, off(belong, came, zero), speed);
                }
                if (speed != 1) continue;
                // the clicks that went with a lost block: those whose piece the film does not have
                List<SoundWalkBunchPreviewTest.Click> there = new ArrayList<>();
                for (SoundWalkBunchPreviewTest.Click c : belong) {
                    int k = (int) (c.second * (long) SoundWalkHolesTest.RATE / SoundWalkHolesTest.PIECE);
                    if (holed.piece.contains(k) && holed.piece.contains(k + 1) && holed.piece.contains(k + 2)) there.add(c);
                }
                told(w, holed.name + ", " + how, off(there, exported(w, holed, speed, parts), zero), speed);
            }
        });
        w.step("the whole film: each click against its picture", () -> {
            for (SoundWalkHolesTest.Made m : SoundWalkHolesTest.bunches(w, 1, 32)) {
                long[][] parts = {{0, 9500}, {12_500, END}};
                File f = SoundWalkHolesTest.made(w, "film.mp4", (x, l) -> x.export(SoundWalkHolesTest.project(w, m, 1f, parts)));
                SoundWalkRig.Film heard = new SoundWalkRig.Film(f, false);
                TreeMap<Integer, Integer> at = SoundWalkHolesTest.clicks(heard.left, heard.rate);
                TreeMap<Integer, Double> off = new TreeMap<>();
                for (int s : new int[]{1, 9, 14, 19}) {
                    double seen = SoundWalkHolesTest.jumps(f, s > 9 ? s - 3 : s);
                    if (at.containsKey(s) && !Double.isNaN(seen)) off.put(s, at.get(s) * 1000.0 / heard.rate - seen);
                }
                SoundWalkHolesTest.told(w, "film, " + m.name + ", 9.5 to 12.5 s cut out: the click against its picture", off, 4, SoundWalkHolesTest.MAY + 1000.0 / SoundWalkHolesTest.FPS);
            }
        });
        w.end();
    }
}