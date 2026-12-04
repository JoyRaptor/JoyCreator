import com.fadcam.ui.faditor.compositor.GaplessSeekMap;

/**
 * STU-5 D10: a tap in the second half of a 2x clip on a gapless project landed at the middle. The editor hands the
 * engine a position in SOURCE time (timeline time x speed); the engine read it as timeline time and clamped it to the
 * window's timeline length, which is half the source length at 2x.
 */
public class GaplessSeekMapTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }
    static boolean is(int[] r, int win, int local) { return r[0] == win && r[1] == local; }

    public static void main(String[] args) {
        // One clip at 2x: 10 s of source plays in 5 s of timeline, so its window is 5000 ms long on the timeline.
        long[] start = {0}, len = {5_000};
        float[] speed = {2f};
        // Tap at timeline 4 s -> source 8000.
        check(is(GaplessSeekMap.resolve(start, len, speed, 0, 0, 8_000), 0, 8_000), "2x clip: source 8000 stays 8000, not clamped to the middle");
        check(is(GaplessSeekMap.resolve(start, len, speed, 0, 0, 5_000), 0, 5_000), "2x clip: source 5000 (the middle) stays");
        check(is(GaplessSeekMap.resolve(start, len, speed, 0, 0, 99_000), 0, 10_000), "2x clip: past the end clamps to the source end (10000)");
        check(is(GaplessSeekMap.resolve(start, len, speed, 0, 0, -5), 0, 0), "negative clamps to 0");

        // Half speed: 10 s of source over 20 s of timeline.
        check(is(GaplessSeekMap.resolve(new long[]{0}, new long[]{20_000}, new float[]{0.5f}, 0, 0, 3_000), 0, 3_000), "0.5x clip: source 3000 stays");
        check(is(GaplessSeekMap.resolve(new long[]{0}, new long[]{20_000}, new float[]{0.5f}, 0, 0, 77_000), 0, 10_000), "0.5x clip: clamps to source end");

        // Normal speed keeps the old behaviour exactly.
        check(is(GaplessSeekMap.resolve(new long[]{0}, new long[]{4_000}, new float[]{1f}, 0, 0, 1_234), 0, 1_234), "1x: unchanged");
        check(is(GaplessSeekMap.resolve(new long[]{0}, new long[]{4_000}, new float[]{1f}, 0, 0, 9_000), 0, 4_000), "1x: clamps to the length");

        // A 2x clip looped once: two windows of 5000 timeline ms each (source 10000 each, 20000 across reps).
        long[] ls = {0, 5_000}, ll = {5_000, 5_000};
        float[] lsp = {2f, 2f};
        check(is(GaplessSeekMap.resolve(ls, ll, lsp, 0, 1, 12_000), 1, 2_000), "2x looped: source 12000 is 2000 into the second rep");
        check(is(GaplessSeekMap.resolve(ls, ll, lsp, 0, 1, 9_000), 0, 9_000), "2x looped: source 9000 is in the first rep");
        check(is(GaplessSeekMap.resolve(ls, ll, lsp, 0, 1, 50_000), 1, 10_000), "2x looped: past the end clamps to the last rep's end");

        // Other clips in the playlist are not touched: window 1 alone is the second clip's run (first = last = 1).
        long[] ms = {0, 0}, ml = {5_000, 3_000};
        float[] msp = {2f, 1f};
        check(is(GaplessSeekMap.resolve(ms, ml, msp, 1, 1, 2_500), 1, 2_500), "second clip at 1x resolves inside itself (first/last window range)");

        System.out.println(fail == 0 ? "PASS " + pass + " checks" : fail + " FAILED of " + (pass + fail));
        if (fail > 0) System.exit(1);
    }
}
