import cc.joycreator.tape.HalfTape;
import cc.joycreator.tape.TapeGrowth;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;

/** STU-tapebehind: what is read of a long sound's tape so far, kept on the disk through a kill. See run-halftape.sh. */
public final class HalfTapeTest {
    private static final float RATE = 44100 / 128f;
    private static final int FRAMES = Math.round(RATE * 1200);
    private static final int[] SPLITS = {110, 950, 6300};
    private static final long[] LOOK = {600_000, 608_000};
    private static int good, bad;

    private static void check(boolean ok, String what) {
        if (ok) good++; else bad++;
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
    }

    private static final float[][] ENV = new float[5][FRAMES];   // four bands and the peaks

    private static TapeGrowth fresh() { return new TapeGrowth(FRAMES, RATE, 0, 1_200_000, SPLITS, true); }

    /** Reads {@code many} stretches as the app does, each kept. */
    private static void read(TapeGrowth g, HalfTape h, int many) {
        for (int[] s; many-- > 0 && (s = g.next(LOOK)) != null; ) {
            int n = s[1] - s[0];
            float[][] env = new float[4][];
            for (int b = 0; b < 4; b++) env[b] = Arrays.copyOfRange(ENV[b], s[0], s[1] + 9);   // the list it is read into is longer
            float[] peak = Arrays.copyOfRange(ENV[4], s[0], s[1] + 9);
            g.put(s[0], s[1], env, peak, n, 0, true);
            h.add(s[0], s[1], env, peak, n, 0);
        }
    }

    private static boolean same(TapeGrowth a, TapeGrowth b) {
        for (int i = 0; i < 4; i++) if (!Arrays.equals(a.raw.band(i), b.raw.band(i))) return false;
        return Arrays.equals(a.raw.peaks.pieces(), b.raw.peaks.pieces()) && a.part() == b.part();
    }

    public static void main(String[] args) throws Exception {
        Random r = new Random(4);
        for (float[] e : ENV) for (int i = 0; i < FRAMES; i++) e[i] = r.nextFloat();
        if (args.length > 0) {   // the one that is killed
            HalfTape h = new HalfTape(new File(args[0]), "a", FRAMES);
            TapeGrowth g = fresh();
            h.open(g);
            System.out.println("reading");
            for (; ; Thread.sleep(5)) {
                if (g.whole()) g = fresh();
                read(g, h, 1);
            }
        }
        File dir = Files.createTempDirectory("half").toFile(), f = new File(dir, "x.half");
        TapeGrowth g = fresh();
        HalfTape h = new HalfTape(f, "a", FRAMES);
        check(h.open(g) == 0 && g.part() == 0, "nothing kept: nothing there");
        read(g, h, 5);
        float part = g.part();
        h.close();
        TapeGrowth back = fresh();
        h = new HalfTape(f, "a", FRAMES);
        check(h.open(back) == 5 && same(g, back) && part > 0.05f && part < 1, "closed after five stretches: they are there, " + part);
        check(back.has(LOOK) && !back.has(1_000L), "what was in sight is in it, the start is not");
        read(back, h, 3);
        h.close();
        TapeGrowth more = fresh();
        h = new HalfTape(f, "a", FRAMES);
        check(h.open(more) == 8 && same(back, more), "read on and closed again: eight");
        h.close();

        long whole = f.length();
        try (RandomAccessFile x = new RandomAccessFile(f, "rw")) { x.setLength(whole - 1000); }
        TapeGrowth torn = fresh();
        h = new HalfTape(f, "a", FRAMES);
        check(h.open(torn) == 7 && torn.part() < more.part(), "its end is torn off: the seven before it hold");
        read(torn, h, 1);
        h.close();
        TapeGrowth mended = fresh();
        h = new HalfTape(f, "a", FRAMES);
        check(h.open(mended) == 8 && same(torn, mended), "and the next goes behind them");
        h.close();

        try (RandomAccessFile x = new RandomAccessFile(f, "rw")) {
            x.seek(f.length() / 2);
            int b = x.read();
            x.seek(f.length() / 2);
            x.write(b ^ 0x55);
        }
        TapeGrowth wrong = fresh();
        h = new HalfTape(f, "a", FRAMES);
        int n = h.open(wrong);
        check(n > 0 && n < 8, "a wrong byte in the middle: only what is before it, " + n);
        h.close();

        TapeGrowth other = fresh();
        h = new HalfTape(f, "b", FRAMES);
        check(h.open(other) == 0 && other.part() == 0, "another recording under the same name: nothing of it is used");
        while (!other.whole()) read(other, h, 1);
        h.close();
        TapeGrowth all = fresh();
        h = new HalfTape(f, "b", FRAMES);
        h.open(all);
        check(all.whole() && all.sound() && same(other, all), "closed between the last stretch and the end: whole");
        h.drop();
        check(!f.exists(), "gone once the whole is kept");

        for (int i = 0; i < 9; i++) {
            HalfTape o = new HalfTape(new File(dir, "o" + i + ".half"), "a", FRAMES);
            o.open(fresh());
            o.close();
        }
        check(dir.listFiles().length <= 4, "never more than four: " + dir.listFiles().length);

        // Killed, not closed.
        File k = new File(dir, "k.half");
        Process p = new ProcessBuilder(new File(System.getProperty("java.home"), "bin/java").getPath(), "-cp", System.getProperty("java.class.path"), "HalfTapeTest", k.getPath()).redirectErrorStream(true).start();
        p.getInputStream().read();
        for (int i = 0; i < 500 && k.length() < 2_000_000; i++) Thread.sleep(10);
        p.destroyForcibly().waitFor();
        TapeGrowth after = fresh();
        h = new HalfTape(k, "a", FRAMES);
        n = h.open(after);
        boolean right = n > 0;
        int read = 0;
        for (int i = 0; i < FRAMES; i++) if (after.raw.band(1)[i] != 0) {
            read++;
            right &= after.raw.band(1)[i] == ENV[1][i];
        }
        check(right && read > 10_000, "killed while it read: " + n + " stretches hold, " + read + " frames, each right");
        h.drop();
        for (File x : dir.listFiles()) x.delete();
        dir.delete();
        System.out.println("HalfTapeTest: " + good + " ok, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
}