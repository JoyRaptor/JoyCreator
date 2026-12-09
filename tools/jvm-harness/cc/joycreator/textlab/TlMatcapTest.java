package cc.joycreator.textlab;

/** P046 material from a photo: finding the ball and making the sphere picture (run-tlmatcap.sh). */
public final class TlMatcapTest {

    private static int pass, fail;

    private static void check(String what, boolean ok) {
        if (ok) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    /** A w x h photo: grey table, a ball at (cx, cy) radius r, red at its top, blue at its bottom. */
    private static int[] photo(int w, int h, double cx, double cy, double r) {
        int[] p = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double dx = x + 0.5 - cx, dy = y + 0.5 - cy;
                if (dx * dx + dy * dy <= r * r) {
                    double t = (dy / r + 1) / 2;                       // 0 top, 1 bottom
                    int red = (int) Math.round(255 * (1 - t)), blue = (int) Math.round(255 * t);
                    p[y * w + x] = 0xff000000 | (red << 16) | (40 << 8) | blue;
                } else {
                    p[y * w + x] = 0xff808080 + ((x * 7 + y * 13) % 5);    // a grey table with a little grain
                }
            }
        }
        return p;
    }

    public static void main(String[] a) {
        // a ball off centre on a table
        int w = 400, h = 300;
        TlMatcap.Circle c = TlMatcap.find(photo(w, h, 250, 140, 80), w, h);
        check("a ball on a table is found", c != null && c.found);
        check("its centre (" + (c == null ? 0 : c.x) + ", " + (c == null ? 0 : c.y) + ") is the ball's (250, 140)",
                c != null && Math.abs(c.x - 250) < 3 && Math.abs(c.y - 140) < 3);
        check("its radius " + (c == null ? 0 : c.r) + " is the ball's, trimmed a little (76.8)",
                c != null && c.r > 74 && c.r < 80);

        // the sphere picture: rows bottom to top, so its LAST row is the ball's top (red), its first the bottom (blue)
        int n = 64;
        int[] s = TlMatcap.sphere(photo(w, h, 250, 140, 80), w, h, c, n);
        int top = s[(n - 4) * n + n / 2], bottom = s[3 * n + n / 2], mid = s[(n / 2) * n + n / 2];
        check("the sphere's top is the ball's top (red): " + Integer.toHexString(top), ((top >> 16) & 255) > 200 && (top & 255) < 60);
        check("the sphere's bottom is the ball's bottom (blue): " + Integer.toHexString(bottom), (bottom & 255) > 200 && ((bottom >> 16) & 255) < 60);
        check("the middle is half way", Math.abs(((mid >> 16) & 255) - (mid & 255)) < 30);
        // outside the circle: the rim, never the grey table
        int corner = s[0];
        check("a corner carries the rim's colour, not the table: " + Integer.toHexString(corner), TlMatcap.dist(corner, 0xff808080) > 100);
        boolean anyGrey = false;
        for (int px : s) if (TlMatcap.dist(px, 0xff808080) < 30) anyGrey = true;
        check("no table anywhere in the sphere", !anyGrey);

        // a close-up: the ball fills the frame, no table to see
        TlMatcap.Circle full = TlMatcap.find(photo(200, 200, 100, 100, 150), 200, 200);
        check("a close-up uses the centre circle", full != null && !full.found && Math.abs(full.x - 100) < 1 && full.r > 90);

        // a long thing (a pen on a table) is not a ball: the centre circle, not its box
        int[] pen = new int[300 * 200];
        for (int y = 0; y < 200; y++) for (int x = 0; x < 300; x++)
            pen[y * 300 + x] = (y > 90 && y < 110 && x > 20 && x < 280) ? 0xff101010 : 0xff808080;
        TlMatcap.Circle pc = TlMatcap.find(pen, 300, 200);
        check("a long shape is not taken for a ball", pc != null && !pc.found);

        check("a photo too small to read gives nothing", TlMatcap.find(new int[8 * 8], 8, 8) == null);
        check("the border's colour is the table's", TlMatcap.dist(TlMatcap.borderColour(photo(w, h, 250, 140, 80), w, h), 0xff808080) < 8);

        System.out.println((fail == 0 ? "ok   " : "FAIL ") + pass + " of " + (pass + fail) + " material-from-a-photo checks");
        if (fail > 0) System.exit(1);
    }
}
