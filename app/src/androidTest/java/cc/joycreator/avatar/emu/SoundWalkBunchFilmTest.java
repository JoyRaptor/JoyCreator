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
        SoundWalkRig.Film f = new SoundWalkRig.Film(SoundWalkHolesTest.made(w, "sound.m4a",
                (x, l) -> x.exportAudioOnly(SoundWalkHolesTest.project(w, m, speed, parts), to.getPath(), l)), false);
        CRC32 sum = new CRC32();
        for (double v : f.left) { int q = (int) Math.round(v * 32768); sum.update(q); sum.update(q >> 8); }
        w.say(String.format(Locale.US, "INFO  %s, %d parts, speed %.1f: %d ms, its sound's sum %08x", m.name, parts.length, speed, f.lengthMs, sum.getValue()));
        List<SoundWalkBunchPreviewTest.Click> l = new ArrayList<>();
        // in the film's own time, before its speed
        for (int[] c : SoundWalkHolesTest.every(f.left, f.rate)) l.add(new SoundWalkBunchPreviewTest.Click(c[0], c[1] * 1000.0 / f.rate * speed));
        return l;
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