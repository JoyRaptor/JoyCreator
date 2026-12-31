import cc.joycreator.tape.PeakLine;
import cc.joycreator.tape.TapeGrowth;

import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.waveform.BandEnvelopeShaper;
import com.fadcam.ui.faditor.waveform.ShapedTape;

import java.util.Random;

/** STU-tapeheard: the tape of a sound as it is heard, laid over the recording's own stretch by stretch. See run-heardtape.sh. */
public final class HeardTapeTest {
    private static final float RATE = 44100 / 128f;
    private static final int FRAMES = Math.round(RATE * 120), PIECE = Math.round(5 * RATE), FROM = Math.round(20 * RATE), TO = Math.round(80 * RATE);
    private static int good, bad;

    private static void check(boolean ok, String what) {
        if (ok) good++; else bad++;
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
    }

    private static final float[][] ENV = new float[4][FRAMES];
    private static final float[] PEAK = new float[FRAMES];

    /** A stretch of it, {@code by} times as loud, the lowest band {@code bass} times. */
    private static void read(TapeGrowth g, int[] s, float by, float bass) {
        int n = s[1] - s[0];
        float[][] env = new float[4][n];
        float[] peak = new float[n];
        for (int i = 0; i < n; i++) {
            for (int b = 0; b < 4; b++) env[b][i] = ENV[b][FROM + s[0] + i] * by * (b == 0 ? bass : 1);
            peak[i] = PEAK[FROM + s[0] + i] * by;
        }
        g.put(s[0], s[1], env, peak, n, 0, true);
    }

    /** The most two tapes differ by, of 255; not where the clip begins, which cannot know what came before. */
    private static int apart(ShapedTape heard, ShapedTape rec, int band, int from, int to) {
        int most = 0;
        for (int i = Math.max(14, from); i < to; i++) most = Math.max(most, Math.abs((heard.level(band, 0)[i] & 0xFF) - (rec.level(band, 0)[FROM + i] & 0xFF)));
        return most;
    }

    public static void main(String[] args) {
        Random r = new Random(4);
        for (int i = 0; i < FRAMES; i++) {
            float loud = (i / (int) (RATE / 2)) % 2 == 0 ? 0.4f : 0.01f;
            for (int b = 0; b < 4; b++) ENV[b][i] = loud * (0.6f + 0.4f * r.nextFloat()) / (b + 1);
            PEAK[i] = loud * 1.4f;
        }
        BandedWaveformData rec = new BandedWaveformData(ENV, RATE, 120_000, 0, new int[]{110, 950, 6300}, true, true, new PeakLine(PEAK));
        ShapedTape tape = BandEnvelopeShaper.shapeToTape(rec, 0.2f, 1.15f, true);
        TapeGrowth.Beside beside = new TapeGrowth.Beside(rec);
        TapeGrowth g = TapeGrowth.over(rec, tape, beside, FROM, TO, 0.2f, 1.15f, true);
        int all = TO - FROM;
        check(g.frames() == all && Math.abs(g.raw.startOffsetMs - 20_000) <= 2, "it covers the clip's stretch of the recording only");
        check(apart(g.tape, tape, 1, 0, all) == 0, "before anything is read it is the recording's own tape");
        check(g.has(30_000L) && g.until(30_000L) == Long.MAX_VALUE && !g.whole(), "and nothing in it is hatched as unread");

        long[] look = {41_000, 49_000};
        check(g.wants(look), "what is in sight is wanted");
        int[] a = g.next(look, 2), b = g.next(look, 2);
        check(a[0] <= 21 * RATE && a[1] == b[0] && b[1] >= 29 * RATE && !g.wants(look), "two readers share what is in sight: " + a[0] + "-" + a[1] + ", " + b[0] + "-" + b[1]);
        read(g, a, 1, 0.1f);
        read(g, b, 1, 0.1f);
        check(g.shape(0.2f, 1.15f, true) && g.has(look), "read and drawn");
        check(apart(g.tape, tape, 0, a[0] + 200, b[1]) > 60, "the bass a card took away is gone from it, not blown up again");
        check(apart(g.tape, tape, 1, a[0], b[1]) <= 3, "the other bands stand as they were: " + apart(g.tape, tape, 1, a[0], b[1]));
        check(apart(g.tape, tape, 0, 0, a[0]) == 0 && apart(g.tape, tape, 0, b[1], all) == 0, "beside it the recording's own stays");

        // Another card moved: what is there stays until it is replaced.
        g.again();
        check(g.wants(look) && g.has(45_000L) && apart(g.tape, tape, 0, a[0] + 200, b[1]) > 60, "read anew, over what was there");
        for (int[] s; (s = g.next(look, 2)) != null; ) read(g, s, 0.5f, 1);
        g.shape(0.2f, 1.15f, true);
        check(g.whole() && g.sound() && g.done().complete, "all of it is read");
        check(apart(g.tape, tape, 1, 0, all) <= 3, "half as loud all along it has the same shape: " + apart(g.tape, tape, 1, 0, all));
        check(Math.abs(g.raw.peaks.full() - 0.5f * rec.peaks.loudest()) < 0.01 && Math.abs(g.raw.peaks.loudest() - 0.28f) < 0.01, "and stands half as high where the tape follows the volume");
        check(rec.peaks.full() == rec.peaks.loudest(), "a tape of its own is drawn against its own loudest");

        TapeGrowth h = TapeGrowth.over(g);
        check(apart(h.tape, tape, 1, 0, all) <= 3 && h.wants(look) && h.raw.rms[1] != g.raw.rms[1], "the next one begins as the last, with numbers of its own");
        float[][] kept = {g.raw.rms[0].clone(), g.raw.rms[1].clone(), g.raw.rms[2].clone(), g.raw.rms[3].clone()};
        TapeGrowth k = TapeGrowth.over(rec, tape, beside, FROM, TO, 0.2f, 1.15f, true);
        check(!k.put(kept, new float[all - 1]) && !k.whole(), "one of another length is not taken from the disk");
        check(k.put(kept, g.raw.peaks.pieces().clone()) && k.whole() && k.shape(0.2f, 1.15f, true), "one that was kept is");
        int off = 0;
        for (int band = 0; band < 4; band++) for (int i = 14; i < all; i++) off = Math.max(off, Math.abs((k.tape.level(band, 0)[i] & 0xFF) - (g.tape.level(band, 0)[i] & 0xFF)));
        check(off <= 3, "and is drawn the same: " + off);

        TapeGrowth m = TapeGrowth.over(rec, tape, beside, FROM, TO, 0.2f, 1.15f, true);
        int[] rest = m.rest();
        check(rest[0] == 0 && rest[1] == all && m.rest() == null, "a sound that is read from its start: all in one go");
        read(m, new int[]{0, 3 * PIECE}, 1, 1);
        m.back(3 * PIECE, all);
        check(m.rest()[0] == 3 * PIECE, "stopped, it goes on where it was");

        System.out.println("HeardTapeTest: " + good + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
