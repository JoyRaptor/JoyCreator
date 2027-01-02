package androidx.media3.transformer;

import android.media.MediaExtractor;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * STU-aacindex: a picked film's times come from Android's reader, piece by piece. Its first piece may play before 0. What AacIndex reads
 * then, when the reader is at its end, when it never gets on, and where the clicks of such a film stand in the export's sound
 * ({@link ExportHolesTest}'s road).
 */
public final class PickedTest {
    private static final long BEFORE = 21_333;

    private static long[] walk(boolean stuck, long... times) throws Exception {
        Method m = Class.forName(ExportHolesTest.APP + "AacIndex").getDeclaredMethod("walk", MediaExtractor.class);
        m.setAccessible(true);
        try {
            return (long[]) m.invoke(null, new MediaExtractor(stuck, times));
        } catch (InvocationTargetException e) {
            throw (Exception) e.getCause();
        }
    }

    private static void same(String who, long... times) throws Exception {
        long[] got = walk(false, times);
        ExportHolesTest.check(Arrays.equals(times, got), who + ": " + got.length + " of " + times.length + " pieces");
    }

    private static long[] even(int n, long first) {
        long[] t = new long[n];
        for (int i = 0; i < n; i++) t[i] = first + i * 64_000L / 3;
        return t;
    }

    public static void main(String[] args) throws Exception {
        same("from 0 on", even(9000, 0));
        same("the first piece 21 ms before 0", even(9000, -BEFORE));
        same("the first piece at -1 us, what the reader says at its end", even(50, -1));
        same("three pieces before 0", even(50, -3 * BEFORE));
        same("no piece at all");
        long[] bunch = new long[640];
        for (int i = 0; i < bunch.length; i++) bunch[i] = i / 64 * 1_365_333L;
        same("64 pieces at one and the same time", bunch);
        long t0 = System.nanoTime();
        for (long[] times : new long[][]{even(1, 0), even(50, -BEFORE)}) try {
            walk(true, times);
            ExportHolesTest.check(false, "a reader that never gets on is given up");
        } catch (IOException e) {
            ExportHolesTest.check((System.nanoTime() - t0) / 1e9 < 5, "a reader that never gets on is given up: " + e.getMessage());
        }

        ExportHolesTest.LENGTH = 300;
        for (int kind = 0; kind < 3; kind++) {
            boolean holes = kind == 1;
            String name = kind == 0 ? "nothing wrong" : holes ? "171 ms gone every 20 s" : "clock 0.1 % off";
            ExportHolesTest.Source s = ExportHolesTest.source(name, kind == 2 ? 0.001 : 0, 1, 0, t -> holes && t > 10 && t % 20 >= 0.3 && t % 20 < 0.47);
            for (int i = 0; i < s.pts.size(); i++) s.pts.set(i, s.pts.get(i) - BEFORE);
            long[] read = walk(false, s.times());
            s.pts.clear();
            for (long t : read) s.pts.add(t);
            for (double speed : new double[]{1, 1.5}) for (boolean cut : new boolean[]{false, true}) {
                // the second clip begins between two clicks
                ExportHolesTest.Cut[] c = cut ? ExportHolesTest.of(s, 0, 100_500, 150_500, 300_000) : ExportHolesTest.of(s, 0, 300_000);
                List<Double> came = ExportHolesTest.clicks(ExportHolesTest.exported(speed, false, c), ExportHolesTest.RATE);
                double most = 0;
                int asked = 0;
                for (int sec = 1; sec < 300; sec++) {
                    if (!s.has(sec) || cut && sec > 100 && sec < 151) continue;
                    asked++;
                    double want = (sec * 1000 - BEFORE / 1000.0 - (cut && sec > 150 ? 50_000 : 0)) / speed, off = 1e9;
                    for (double x : came) if (Math.abs(x - want) < Math.abs(off)) off = x - want;
                    if (Math.abs(off) > Math.abs(most)) most = off;
                }
                ExportHolesTest.check(Math.abs(most) <= ExportHolesTest.MAY && came.size() == asked,
                        String.format(Locale.US, "five minutes, %s, %s, %.1fx: %d of %d clicks, the farthest %+.0f ms off", name, cut ? "cut" : "one clip", speed, came.size(), asked, most));
            }
        }
        System.out.println(ExportHolesTest.pass + " passed, " + ExportHolesTest.fail + " failed");
        if (ExportHolesTest.fail > 0) System.exit(1);
    }
}