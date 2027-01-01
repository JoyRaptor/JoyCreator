package androidx.media3.transformer;

import com.fadcam.ui.faditor.export.PieceSpan;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * STU-bunchcut: films of our recorders from before 2026-12-24 have their sound stamped many pieces at a time (cameras 32, screen and
 * webcam 8), all of a bunch within a few ms, though they sound one after the other. Media3 throws away what is stamped before a cut, so
 * a clip lost up to a whole bunch of its opening and its voice ran that much ahead of the picture.
 *
 * <p>The export's real sound path from the decoder on, as {@link ExportHolesTest}. Here the app's own SoundStamps says each piece's time,
 * as its reader does in the app; without that class the stamps go in as they are in the file, which is how it was.</p>
 */
public final class BunchCutTest {
    static final String STAMPS = "com.fadcam.ui.faditor.export.SoundStamps";
    static final double MAY = 25;
    static int pass, fail;

    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    /** The times as the app reads them; the very same array when it leaves a film alone. */
    static long[] read(long[] pts, int rate) throws Exception {
        try {
            Method m = Class.forName(STAMPS).getDeclaredMethod("right", long[].class, int.class);
            m.setAccessible(true);
            return (long[]) m.invoke(null, pts, rate);
        } catch (ClassNotFoundException e) { return pts; }
    }

    static ExportHolesTest.Source asRead(ExportHolesTest.Source s) throws Exception {
        long[] r = read(s.times(), s.rate);
        for (int i = 0; i < r.length; i++) s.pts.set(i, r[i]);
        return s;
    }

    /** How far each click of the second clip is off, ms; clicks are {@code every} s apart, so up to half of that is told. */
    static double[] off(ExportHolesTest.Source s, double speed, boolean alone, long in, long out) throws Exception {
        long lead = alone ? 0 : 9500;
        ExportHolesTest.Cut cut = new ExportHolesTest.Cut(s, in, out);
        short[] x = alone ? ExportHolesTest.exported(speed, false, cut) : ExportHolesTest.exported(speed, false, new ExportHolesTest.Cut(s, 0, lead), cut);
        List<Double> got = ExportHolesTest.clicks(x, s.rate);
        double most = 0, sum = 0;
        int n = 0, lost = 0, every = ExportHolesTest.EVERY;
        for (int i = every; i < s.seconds; i += every) {
            if (i * 1000 < in || i * 1000 >= out - 30 || !s.has(i)) continue;
            double want = (lead + i * 1000 - in) / speed, near = 1e9;
            for (double g : got) if (Math.abs(g - want) < Math.abs(near)) near = g - want;
            n++;
            if (Math.abs(near) > every * 500 / speed) { lost++; continue; }
            sum += Math.abs(near);
            if (Math.abs(near) > Math.abs(most)) most = near;
        }
        return new double[]{most, n == lost ? 0 : sum / (n - lost), lost, Math.abs(x.length * 1000.0 / s.rate - (lead + out - in) / speed)};
    }

    /** 40 places to cut, all through a few bunches; 13 where the speed or the film is a special one. */
    static void cuts(ExportHolesTest.Source s, int bunch, double speed, boolean alone, double may) throws Exception {
        double most = 0, sum = 0, length = 0;
        int over = 0, lost = 0;
        int places = speed == 1 && s.name.endsWith("at once") ? 40 : 13;
        double step = bunch * 1024e3 / s.rate * 2.3 / places;
        for (int i = 0; i < places; i++) {
            long in = Math.round(20_050 + i * step);
            double[] o = off(s, speed, alone, in, in + 14_000);
            if (Math.abs(o[0]) > Math.abs(most)) most = o[0];
            if (Math.abs(o[0]) > 45) over++;
            sum += o[1];
            lost += o[2];
            length = Math.max(length, o[3]);
        }
        check(Math.abs(most) <= may && lost == 0 && length < 30, String.format(Locale.US, "%s, speed %.1f, %s, %d places to cut: most %+.0f ms, %.0f on average, over 45 ms at %d; %d clicks lost",
                s.name, speed, alone ? "the film's first clip, its start trimmed" : "a clip after another", places, most, sum / places, over, lost));
    }

    static void same(ExportHolesTest.Source s, String what) throws Exception {
        long[] p = s.times();
        check(read(p, s.rate) == p, "left alone: " + what);
    }

    /** Pieces a film's own writer could have put so; {@code stamps} in ms. */
    static ExportHolesTest.Source of(String name, double[] stamps) {
        ExportHolesTest.Source s = new ExportHolesTest.Source(name);
        for (int i = 0; i < stamps.length; i++) { s.pts.add(Math.round(stamps[i] * 1000)); s.from.add(i * ExportHolesTest.PIECE); }
        return s;
    }

    public static void main(String[] a) throws Exception {
        ExportHolesTest.Lost none = t -> false;
        ExportHolesTest.EVERY = 3;
        for (int bunch : new int[]{32, 8, 64}) {
            String name = bunch == 32 ? "cameras, 32 at once" : bunch == 8 ? "screen, 8 at once" : "64 at once";
            for (double fast : new double[]{0, 0.001, 0.005}) for (double speed : new double[]{1, 1.5, 0.5}) {
                if (fast > 0 && speed != 1) continue;
                ExportHolesTest.Source s = asRead(ExportHolesTest.source(name + (fast > 0 ? String.format(Locale.US, ", its clock %.1f %% off", fast * 100) : ""), fast, bunch, 0, none));
                cuts(s, bunch, speed, false, MAY);
                cuts(s, bunch, speed, true, MAY);
            }
            // The moment a block is handed over is not exact: each bunch's first time is off by up to this, in no order
            ExportHolesTest.Source late = ExportHolesTest.source(name + ", each handed over up to 8 ms late", 0, bunch, 0, none);
            Random when = new Random(3);
            double by = 0;
            for (int i = 0; i < late.pts.size(); i++) { if (i % bunch == 0) by = when.nextDouble() * 8000; late.pts.set(i, late.pts.get(i) + Math.round(by)); }
            cuts(asRead(late), bunch, 1, false, MAY + 8);
            // Recording paused: a long distance in the times, or none when the recorder closed them up (then a bunch is cut short)
            ExportHolesTest.Source paused = asRead(ExportHolesTest.source(name + ", a pause of 9 s left open", 0, bunch, 0, t -> t >= 6 && t < 15));
            check(paused.missing > 8000, paused.name + ": " + Math.round(paused.missing) + " ms are missing");
            cuts(paused, bunch, 1, false, MAY + 10);
            ExportHolesTest.Source closed = ExportHolesTest.source(name + ", a pause closed up", 0, bunch, 0, none);
            for (int i = 0, cut = bunch * 20 + bunch * 2 / 3; i < closed.pts.size(); i++) if (i >= cut) {
                // from here on the blocks begin at another place than every so many pieces from the start
                int in = (i - cut) % bunch;
                closed.pts.set(i, Math.round((i - in) * 1024e6 / 48000 + in * (bunch == 8 ? 3000 : 300)));
            }
            cuts(asRead(closed), bunch, 1, false, MAY);
            // Cut out of a longer film without coding it anew: it begins in the middle of a bunch
            ExportHolesTest.Source part = ExportHolesTest.source(name + ", cut out of a longer film", 0, bunch, 0, none);
            for (int i = bunch / 3; i > 0; i--) { part.pts.remove(0); part.from.remove(0); }
            cuts(asRead(part), bunch, 1, false, MAY);
            // Blocks were lost eight pieces at a time by the screen's recorder and a whole read at a time by the cameras'.
            double block = bunch * 1024.0 / 48000;
            ExportHolesTest.Source holed = asRead(ExportHolesTest.source(name + ", and holes", 0, bunch, 0, t -> ((long) (t / block)) % 11 == 5));
            check(holed.missing > 1000, holed.name + ": " + Math.round(holed.missing) + " ms are missing");
            cuts(holed, bunch, 1, false, MAY + 10);
            cuts(holed, bunch, 1.5, false, MAY + 10);
        }
        // what is no bunch: the very same times come back
        ExportHolesTest.LENGTH = 600;
        same(ExportHolesTest.source("", 0, 1, 0, none), "pieces one apart");
        same(ExportHolesTest.source("", 0, 1, 0, t -> t % 2 >= 0.3 && t % 2 < 0.47), "the same with many small holes");
        same(ExportHolesTest.source("", 0, 1, 0, t -> t % 0.35 >= 0.17), "the same with as many holes as sound");
        same(ExportHolesTest.source("", 0.001, 1, 9, none), "times uneven by 9 ms either way");
        same(ExportHolesTest.source("", 0, 2, 0, none), "two at once, as today's recorders could be");
        same(ExportHolesTest.source("", 0, 1, 15, none), "times uneven by 15 ms either way");
        for (int other : new int[]{4, 5, 6, 10, 12, 16, 24, 48}) same(ExportHolesTest.source("", 0, other, 0, none), other + " at once, which no recorder of ours wrote");
        Random random = new Random(7);
        for (int i = 0; i < 200; i++) {
            double[] ms = new double[2000];
            double t = 0, wild = random.nextDouble() * 40, lost = random.nextDouble() * 0.1;
            for (int k = 0; k < ms.length; k++) { ms[k] = t; t += Math.max(0.1, 21.333 + (random.nextDouble() - 0.5) * wild) + (random.nextDouble() < lost ? random.nextDouble() * 700 : 0); }
            long[] p = of("", ms).times();
            if (read(p, 48000) != p) { check(false, "left alone: wild times " + i); break; }
            if (i == 199) check(true, "left alone: 200 films with wild times and holes");
        }
        // half of it bunched, half not (the sound meter switched on in the take)
        double[] half = new double[3200];
        for (int k = 0; k < half.length; k++) half[k] = k < 1600 ? (k - k % 32) * 21.3333 + k % 32 * 0.3 : k * 21.3333;
        same(of("", half), "a film that changes its kind in the middle");
        ExportHolesTest.LENGTH = 60;
        for (boolean first : new boolean[]{true, false}) {
            ExportHolesTest.Source mixed = ExportHolesTest.source("32 at once in its " + (first ? "first" : "second") + " half", 0, 32, 0, none);
            for (int i = 0; i < mixed.pts.size(); i++) if (first == i >= 46 * 32) mixed.pts.set(i, Math.round(i * 1024e6 / 48000));
            long[] was = mixed.times();
            check(read(was, 48000) == was, "left as it is today: " + mixed.name);
            double most = 0;
            for (long in : new long[]{10_100, 10_300, 10_500, 10_650, 44_100, 44_300, 44_500, 44_650}) {
                double[] o = off(mixed, 1, false, in, in + 14_000);
                if (Math.abs(o[0]) > Math.abs(most)) most = o[0];
            }
            System.out.println(String.format(Locale.US, "TOLD  %s: a clip is up to %+.0f ms off, as today", mixed.name, most));
        }
        // the cost, for a film of 54 minutes
        ExportHolesTest.LENGTH = 54 * 60;
        for (int bunch : new int[]{1, 32}) {
            long[] p = ExportHolesTest.source("", 0.001, bunch, 0, none).times();
            read(p, 48000);
            long t0 = System.nanoTime();
            boolean mine = read(p, 48000) != p;
            double took = (System.nanoTime() - t0) / 1e6;
            check(mine == bunch > 1 && took < 200, String.format(Locale.US, "54 minutes, %d pieces, %d at once: %.1f ms here", p.length, bunch, took));
        }
        // holes in a bunched film: as long after as before
        ExportHolesTest.LENGTH = 60;
        for (int bunch : new int[]{8, 32}) {
            double block = bunch * 1024.0 / 48000;
            ExportHolesTest.Source s = ExportHolesTest.source("", 0, bunch, 0, t -> ((long) (t / block + 0.01)) % 11 == 5);
            long[] p = s.times(), r = read(p, 48000);
            double worst = 0;
            boolean up = true;
            for (int k = 0; k < r.length; k++) { worst = Math.max(worst, Math.abs(r[k] / 1000.0 - s.from.get(k) / 48.0)); up &= k == 0 || r[k] > r[k - 1]; }
            Object found = Class.forName("com.fadcam.ui.faditor.export.SoundHoles").getMethod("in", long[].class, int.class).invoke(null, r, 48000);
            long us = (Long) found.getClass().getMethod("missingUs").invoke(found);
            check(r != p && up && worst < 1 && Math.abs(us / 1000.0 - s.missing) < 25, String.format(Locale.US, "%d at once with holes: each piece's time at most %.2f ms off; %.0f ms are missing, %.0f found", bunch, worst, s.missing, us / 1000.0));
        }
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
