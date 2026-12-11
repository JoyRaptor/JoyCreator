import com.fadcam.ui.dialogkit.RestingHaze;

/**
 * UI-DIALOGS step 5 / DLG-b: the resting heat shimmer under Joybot. Checks it stays faint, stays near his seat,
 * fades out at both ends of each strand, loops with no seam, comes up only after he lands, never moves its strands
 * together, and stays small (a fixed handful of points: the "cheap" half of the owner's rule).
 *
 * Run: bash tools/jvm-harness/run-dialogkit.sh
 */
public class DialogKitHazeTest {

    static int fails = 0, checks = 0;

    static void check(boolean c, String n) {
        checks++;
        if (!c) { fails++; System.out.println("FAIL  " + n); }
    }

    public static void main(String[] args) {
        int n = RestingHaze.POINTS;
        float[] x = new float[n], y = new float[n], a = new float[n];
        float[] x2 = new float[n], y2 = new float[n], a2 = new float[n];

        // 1. Small and fixed: at most 3 strands of 16 points a frame.
        check(RestingHaze.STRANDS >= 1 && RestingHaze.STRANDS <= 3, "strands " + RestingHaze.STRANDS);
        check(n >= 6 && n <= 16, "points " + n);

        float maxA = 0f, minX = 1f, maxX = 0f;
        for (int i = 0; i < RestingHaze.STRANDS; i++) {
            for (long ms = 0; ms < RestingHaze.PERIOD_MS * 2; ms += 37) {
                RestingHaze.strand(i, ms, x, y, a);
                // 2. Faint: never above the peak, which is itself faint.
                for (int k = 0; k < n; k++) { maxA = Math.max(maxA, a[k]); minX = Math.min(minX, x[k]); maxX = Math.max(maxX, x[k]); }
                // 3. Fades out at his seat and at the top.
                check(a[0] < 0.02f, "strand " + i + " at " + ms + " ms shows at the seat: " + a[0]);
                check(a[n - 1] < 0.02f, "strand " + i + " at " + ms + " ms shows at the top: " + a[n - 1]);
                // 4. Rises from the seat (y 0) to the top (y 1), in order.
                check(y[0] == 0f && y[n - 1] == 1f, "strand " + i + " spans the box");
                for (int k = 1; k < n; k++) check(y[k] > y[k - 1], "strand " + i + " rises at point " + k);
                // 5. Loops with no seam: one period later it is the same picture.
                RestingHaze.strand(i, ms + RestingHaze.PERIOD_MS, x2, y2, a2);
                for (int k = 0; k < n; k++) {
                    check(Math.abs(x[k] - x2[k]) < 1e-5f && Math.abs(a[k] - a2[k]) < 1e-5f,
                            "strand " + i + " seam at " + ms + " ms point " + k);
                }
            }
        }
        check(maxA <= 0.2f && maxA > 0.05f, "peak alpha " + maxA + " (faint but there)");
        // 6. Stays under him: the strands keep to the middle third of his box.
        check(minX > 0.28f && maxX < 0.72f, "strands wander " + minX + ".." + maxX);

        // 7. It moves (a still shimmer is a smudge), and the strands never move together.
        RestingHaze.strand(0, 0, x, y, a);
        RestingHaze.strand(0, RestingHaze.PERIOD_MS / 4, x2, y2, a2);
        float moved = 0f;
        for (int k = 0; k < n; k++) moved = Math.max(moved, Math.abs(x[k] - x2[k]));
        check(moved > 0.005f, "strand 0 moves " + moved);
        float[] xa = new float[n], xb = new float[n];
        RestingHaze.strand(0, 500, xa, y, a);
        RestingHaze.strand(1, 500, xb, y, a);
        float same = 0f;
        for (int k = 1; k < n - 1; k++) same = Math.max(same, Math.abs((xa[k] - 0.38f) - (xb[k] - 0.5f)));
        check(same > 0.003f, "strands 0 and 1 waver in step (" + same + ")");

        // 8. Only once he has landed, easing up, never past full.
        check(RestingHaze.level(-50) == 0f && RestingHaze.level(0) == 0f, "nothing before he lands");
        float last = 0f;
        for (long ms = 1; ms <= RestingHaze.RISE_MS + 200; ms += 10) {
            float l = RestingHaze.level(ms);
            check(l >= last && l <= 1f, "level at " + ms + " is " + l);
            last = l;
        }
        check(RestingHaze.level(RestingHaze.RISE_MS) == 1f, "full once risen");
        check(RestingHaze.level(RestingHaze.RISE_MS / 4) < 0.3f, "eases in");

        System.out.println("DialogKitHazeTest: " + (checks - fails) + "/" + checks + " pass");
        if (fails > 0) System.exit(1);
    }
}
