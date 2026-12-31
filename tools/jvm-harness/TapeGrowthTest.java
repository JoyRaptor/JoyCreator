import cc.joycreator.tape.PeakLine;
import cc.joycreator.tape.TapeGrowth;

import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.waveform.BandEnvelopeShaper;
import com.fadcam.ui.faditor.waveform.ShapedTape;

import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/** STU-tapefirst: a long sound's tape while it is read, stretch by stretch: the order, what is drawn, and the whole. See run-tapegrowth.sh. */
public final class TapeGrowthTest {
    private static final float RATE = 44100 / 128f;
    private static final int FRAMES = Math.round(RATE * 3600), PIECE = Math.round(5 * RATE);
    private static final int[] SPLITS = {110, 950, 6300};
    private static int good, bad;

    private static void check(boolean ok, String what) {
        if (ok) good++; else bad++;
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
    }

    /** Four bands and the peaks of an hour; louder towards its end. */
    private static final float[][] ENV = new float[4][FRAMES];
    private static final float[] PEAK = new float[FRAMES];

    private static void read(TapeGrowth g, int[] s) {
        int n = s[1] - s[0];
        float[][] env = new float[4][n];
        float[] peak = new float[n];
        for (int b = 0; b < 4; b++) System.arraycopy(ENV[b], s[0], env[b], 0, n);
        System.arraycopy(PEAK, s[0], peak, 0, n);
        g.put(s[0], s[1], env, peak, n, 0, true);
    }

    private static TapeGrowth fresh() { return new TapeGrowth(FRAMES, RATE, 0, 3_600_000, SPLITS, true); }

    /** The most that two tapes differ by in any frame, of 255; not in the first 40 ms of a stretch, which cannot know yet what came before. */
    private static int apart(ShapedTape a, ShapedTape b, boolean seams) {
        int most = 0;
        for (int band = 0; band < 4; band++) for (int i = 0; i < FRAMES; i++) if (seams || i % PIECE > 14) {
            most = Math.max(most, Math.abs((a.level(band, 0)[i] & 0xFF) - (b.level(band, 0)[i] & 0xFF)));
        }
        return most;
    }

    /** Every level of the pyramid holds the higher of the two below it. */
    private static boolean stands(ShapedTape t) {
        for (int b = 0; b < 4; b++) for (int l = 1; l < t.levelCount(b); l++) {
            byte[] was = t.level(b, l - 1), now = t.level(b, l);
            for (int i = 0; i < now.length; i++) {
                int x = was[2 * i] & 0xFF, y = 2 * i + 1 < was.length ? was[2 * i + 1] & 0xFF : 0;
                if ((now[i] & 0xFF) != Math.max(x, y)) return false;
            }
        }
        return true;
    }

    public static void main(String[] args) throws Exception {
        Random r = new Random(4);
        for (int i = 0; i < FRAMES; i++) {
            float loud = (i / (int) (RATE / 2)) % 2 == 0 ? 0.1f + 0.5f * i / FRAMES : 0.002f;
            for (int b = 0; b < 4; b++) ENV[b][i] = loud * (0.6f + 0.4f * r.nextFloat()) / (b + 1);
            PEAK[i] = loud * 1.4f;
        }
        ShapedTape whole = BandEnvelopeShaper.shapeToTape(new BandedWaveformData(ENV, RATE, 3_600_000, 0, SPLITS, true), 0.2f, 1.15f, true);

        // ── the order
        TapeGrowth g = fresh();
        long[] look = {2_401_000, 2_409_000};
        int[] s = g.next(look);
        check(s[0] == 480 * PIECE && s[1] == s[0] + PIECE, "minute 40 in sight: its 5 s come first");
        int[] two = g.next(look);
        check(two[0] == s[1] && two[1] == two[0] + PIECE && !g.wants(look), "then the other 5 s in sight");
        int[] near = g.next(look);
        check(near[1] == s[0], "then right beside them");
        check(near[1] - near[0] == 16 * PIECE, "out of sight sixteen in one go");
        check(!g.has(look), "taken is not read");
        g.back(two[0], two[1]);
        check(g.wants(look), "given back it is wanted again");
        two = g.next(look);
        check(two[0] == s[1] && two[1] == two[0] + PIECE, "and comes next");
        read(g, s);
        read(g, two);
        g.back(near[0], near[1] - 3 * PIECE);
        read(g, new int[]{near[1] - 3 * PIECE, near[1]});
        check(g.has(look) && g.has(2_405_000L) && !g.has(2_300_000L), "read, it is there, and only it");
        check(g.shape(0.2f, 1.15f, true) && (g.tape.level(1, 0)[s[0] + 100] & 0xFF) > 100, "and it is drawn");
        int lo = near[1] - 3 * PIECE, hi = lo + 5 * PIECE;
        check(g.tape.level(1, 0)[lo - 100] == 0 && g.tape.level(1, 0)[hi + 100] == 0, "nothing beside it");
        long end = g.until(2_405_000L), next = g.until(0);
        check(Math.abs(end - hi / RATE * 1000) < 200 && Math.abs(next - lo / RATE * 1000) < 200, "where the read stretch ends and where it begins: " + end + ", " + next);
        s = g.next(new long[]{600_000, 610_000});
        check(s[0] < 610 * RATE && s[1] > 600 * RATE && s[1] - s[0] == PIECE, "a jump to minute 10: that is next");
        g = fresh();
        s = g.next(null);
        check(s[0] == 0, "not in sight at all: from the start");
        check(g.has(null), "and it lets others go first");
        g = fresh();
        s = g.next(new long[]{0, 3_600_000});
        check(s[1] - s[0] == 16 * PIECE && s[0] <= FRAMES / 2 + PIECE && s[1] >= FRAMES / 2 - PIECE, "all of it in sight: from the middle, sixteen in one go");

        // ── on four threads, looked at somewhere else each time, drawn as it comes
        TapeGrowth h = fresh();
        AtomicBoolean wrong = new AtomicBoolean();
        Thread[] many = new Thread[4];
        for (int i = 0; i < many.length; i++) {
            Random x = new Random(i);
            (many[i] = new Thread(() -> {
                try {
                    for (int[] p; (p = h.next(new long[]{x.nextInt(3_500_000), 3_550_000})) != null; ) {
                        read(h, p);
                        h.shape(0.2f, 1.15f, true);
                    }
                } catch (Throwable t) {
                    t.printStackTrace();
                    wrong.set(true);
                }
            })).start();
        }
        for (Thread t : many) t.join();
        check(!wrong.get() && h.whole() && h.part() == 1f && h.sound(), "four threads read all of it, each stretch once");
        h.shape(0.2f, 1.15f, true);
        check(stands(h.tape), "its smaller sizes fit its full one");
        int d = apart(h.tape, whole, false);
        check(d <= 10, "drawn piece by piece it is what one reading draws, to " + d + " of 255");
        BandedWaveformData done = h.done();
        check(done.complete && done.growing == null && apart(BandEnvelopeShaper.shapeToTape(done, 0.2f, 1.15f, true), whole, true) == 0, "and the whole is exactly it");
        PeakLine one = new PeakLine(PEAK.clone());
        boolean same = done.peaks.loudest() == one.loudest();
        for (int i = 0; i < 500; i++) {
            int a = r.nextInt(FRAMES), b = Math.min(FRAMES, a + 1 + r.nextInt(5000));
            same &= done.peaks.max(a, b) == one.max(a, b);
        }
        check(same, "the peaks too");
        check(h.shape(0.6f, 1.15f, false) && apart(h.tape, BandEnvelopeShaper.shapeToTape(done, 0.6f, 1.15f, false), false) <= 10, "a knob moved: all that is drawn follows");

        // ── a sound that breaks off
        g = fresh();
        for (int[] p; (p = g.next(null)) != null; ) {
            if (p[0] < FRAMES / 2) read(g, p); else g.put(p[0], p[1], new float[4][0], new float[0], 0, 0, true);
        }
        check(g.whole() && !g.sound() && !g.done().complete, "half of it missing is not called whole");

        System.out.println("TapeGrowthTest: " + good + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
