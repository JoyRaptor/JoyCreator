import com.fadcam.ui.faditor.sprite.SpriteGridDetector;

/** SpriteGridDetector.fromStats: the grid of a sheet read off its empty gutters, and no drawing cut (run-griddetector.sh). */
public class GridDetectorTest {
    static int passes, fails;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) passes++; else fails++;
    }

    /** boxes: x0,y0,x1,y1 of ink. */
    static SpriteGridDetector.Result read(int w, int h, int[][] boxes) {
        boolean[][] ink = new boolean[h][w];
        for (int[] b : boxes) for (int y = b[1]; y < b[3]; y++) for (int x = b[0]; x < b[2]; x++) ink[y][x] = true;
        int[] c = new int[w], r = new int[h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (!ink[y][x]) { c[x]++; r[y]++; }
        return SpriteGridDetector.fromStats(c, r, w, h);
    }

    /** Every box lies inside one cell of the grid that was read. */
    static boolean whole(SpriteGridDetector.Result r, int w, int h, int[][] boxes) {
        float cw = (w - 2f * r.marginX - (r.cols - 1) * r.spacingX) / r.cols, ch = (h - 2f * r.marginY - (r.rows - 1) * r.spacingY) / r.rows;
        for (int[] b : boxes) {
            boolean in = false;
            for (int i = 0; i < r.cols * r.rows; i++) {
                float x = r.marginX + (i % r.cols) * (cw + r.spacingX), y = r.marginY + (i / r.cols) * (ch + r.spacingY);
                in |= b[0] >= x - 1 && b[1] >= y - 1 && b[2] <= x + cw + 1 && b[3] <= y + ch + 1;
            }
            if (!in) return false;
        }
        return true;
    }

    public static void main(String[] a) {
        // a character hopping: wide and low, then tall and narrow, feet at different heights, 128 px cells
        int[][] hop = new int[8][];
        int[] wide = {90, 72, 62, 72, 90, 72, 62, 72}, top = {60, 40, 24, 40, 60, 40, 24, 40}, foot = {120, 112, 104, 112, 120, 112, 104, 112};
        for (int i = 0; i < 8; i++) {
            int x = i % 4 * 128 + 64, y = i / 4 * 128;
            hop[i] = new int[]{x - wide[i] / 2, y + top[i], x + wide[i] / 2, y + foot[i]};
        }
        SpriteGridDetector.Result r = read(512, 256, hop);
        check(r != null && r.cols == 4 && r.rows == 2, "a hopping character: 4 x 2");
        check(r != null && whole(r, 512, 256, hop), "no hand or foot is cut off");

        // a strip of one row, standing low in its cells
        int[][] strip = new int[6][];
        for (int i = 0; i < 6; i++) strip[i] = new int[]{i * 100 + 20 + i, 40, i * 100 + 76 + 2 * i, 98};
        r = read(600, 100, strip);
        check(r != null && r.cols == 6 && r.rows == 1 && whole(r, 600, 100, strip), "one row, standing low: 6 x 1, whole");

        // filled tiles with a border: exactly the measured grid, as before
        int[][] tiles = new int[12][];
        for (int i = 0; i < 12; i++) { int x = 4 + i % 4 * 66, y = 4 + i / 4 * 66; tiles[i] = new int[]{x, y, x + 64, y + 64}; }
        r = read(4 * 66 + 6, 3 * 66 + 6, tiles);
        check(r != null && r.cols == 4 && r.rows == 3 && r.marginX == 4 && r.spacingX == 2 && r.marginY == 4 && r.spacingY == 2, "filled tiles keep their margin and spacing");

        check(read(200, 200, new int[][]{{20, 20, 180, 180}}) == null, "one drawing is no grid");
        System.out.println("GridDetectorTest: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
