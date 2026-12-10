import com.fadcam.ui.faditor.model.SplitPoint;

/** STU-5c (code review D9): a split of a sped clip keeps the clip's timeline length. */
public class SplitPointTest {
    static int passed = 0, failed = 0;

    static void check(String n, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }

    public static void main(String[] a) {
        float[] speeds = {0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f};
        java.util.Random r = new java.util.Random(20261209L);
        int lostOld = 0, lostNew = 0, far = 0, outside = 0, cases = 0;
        for (int k = 0; k < 20000; k++) {
            float s = speeds[r.nextInt(speeds.length)];
            long in = r.nextInt(60000);
            long out = in + 1000 + r.nextInt(300000);
            long min = in + 100, max = out - 100;
            long split = min + (long) (r.nextDouble() * (max - min));
            long whole = SplitPoint.timelineMs(in, out, s);
            if (SplitPoint.timelineMs(in, split, s) + SplitPoint.timelineMs(split, out, s) != whole) lostOld++;
            long m = SplitPoint.balanced(in, out, split, s, min, max);
            if (SplitPoint.timelineMs(in, m, s) + SplitPoint.timelineMs(m, out, s) != whole) lostNew++;
            if (Math.abs(m - split) > Math.ceil(s) + 1) far++;
            if (m < min || m > max) outside++;
            cases++;
        }
        check("(control: cutting where asked does lose a millisecond on sped clips: " + lostOld + " of " + cases + ")", lostOld > 0);
        check("every split keeps the clip's length (" + lostNew + " lost)", lostNew == 0);
        check("the cut moves at most the speed in media ms (under a frame)", far == 0);
        check("the cut stays inside the allowed range", outside == 0);
        check("normal speed is never moved", SplitPoint.balanced(0, 10000, 3333, 1f, 100, 9900) == 3333);
        // the review's own example: a 3x clip of 1000 ms media split in the middle
        long m = SplitPoint.balanced(0, 1000, 500, 3f, 100, 900);
        check("3x, 1000 ms media, split at 500: halves add to 333 (" + m + ")",
                SplitPoint.timelineMs(0, m, 3f) + SplitPoint.timelineMs(m, 1000, 3f) == 333);

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
