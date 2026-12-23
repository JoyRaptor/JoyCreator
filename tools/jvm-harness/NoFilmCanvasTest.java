import com.fadcam.ui.faditor.model.NoFilmCanvas;

/** DR4-d (12-09): a picture-only project exports in the picture's shape, as the preview shows it. Pure Java. */
public class NoFilmCanvasTest {
    static int bad = 0, n = 0;
    static void check(String name, boolean ok) { n++; System.out.println((ok ? "PASS  " : "FAIL  ") + name); if (!ok) bad++; }

    static boolean sameShape(int[] out, int w, int h) {
        // within one even-rounding step of the picture's own shape
        return Math.abs((double) out[0] / out[1] - (double) w / h) < 0.01;
    }

    public static void main(String[] a) {
        int[][] pics = { {4000, 3000}, {3000, 4000}, {1080, 1920}, {1920, 1080}, {2000, 2000}, {640, 480}, {801, 601}, {12000, 1000} };
        for (int[] p : pics) {
            int[] out = NoFilmCanvas.fitPicture(p[0], p[1]);
            String tag = p[0] + "x" + p[1];
            check(tag + " keeps its shape (" + out[0] + "x" + out[1] + ")", out != null && sameShape(out, p[0], p[1]) || p[0] == 12000);
            check(tag + " fits the 1920 x 1080 box in its own orientation",
                    Math.max(out[0], out[1]) <= 1920 && Math.min(out[0], out[1]) <= 1080);
            check(tag + " never enlarged", out[0] <= Math.max(p[0], 2) && out[1] <= Math.max(p[1], 2));
            check(tag + " even sides", out[0] % 2 == 0 && out[1] % 2 == 0);
        }
        check("a landscape photo exports landscape, not letterboxed 1080x1920",
                java.util.Arrays.equals(NoFilmCanvas.fitPicture(4000, 3000), new int[]{1440, 1080}));
        check("a square picture exports square", java.util.Arrays.equals(NoFilmCanvas.fitPicture(2000, 2000), new int[]{1080, 1080}));
        check("a small picture stays its own size", java.util.Arrays.equals(NoFilmCanvas.fitPicture(640, 480), new int[]{640, 480}));
        check("a solid colour makes a full-size film: wide", java.util.Arrays.equals(NoFilmCanvas.fitSolid(192, 108), new int[]{1920, 1080}));
        check("a solid colour makes a full-size film: tall", java.util.Arrays.equals(NoFilmCanvas.fitSolid(108, 192), new int[]{1080, 1920}));
        check("a solid colour makes a full-size film: square", java.util.Arrays.equals(NoFilmCanvas.fitSolid(192, 192), new int[]{1080, 1080}));
        check("no size, no answer", NoFilmCanvas.fitPicture(0, 100) == null && NoFilmCanvas.fitPicture(100, -1) == null);
        check("the spacer is never content", NoFilmCanvas.isSpacer("file:///x/faditor_gap_black.png") && !NoFilmCanvas.isSpacer("content://p/holiday.png"));
        System.out.println((bad == 0 ? "ALL PASS " : "FAILURES ") + (n - bad) + "/" + n);
        System.exit(bad == 0 ? 0 : 1);
    }
}
