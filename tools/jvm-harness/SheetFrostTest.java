import cc.joycreator.avatar.ui.FrostBlur;
import cc.joycreator.avatar.ui.RoomLook;

/**
 * Checklist 19: the frost where the window cannot blur (the Note 9). A strip of the Perform panel at the Note 9's scale
 * (density 2.625): rows of 12 sp words (3 px strokes, light on the panel grey) and a lit cyan chip with dark words, copied at
 * 1/8 by taking one pixel per block (the worst sampling a copy can do), blurred by FrostBlur and covered by the pilot's 72%
 * ground. Words must not read: no step of more than 2 levels from one copy pixel (3 dp) to the next where the words were.
 * The room must still show: the chip comes through by at least 8 levels (the sheet is never solid).
 * Planted fault: -Dfault=noblur (the sheet without frost, what the Note 9 had at 72%) must FAIL.
 */
public class SheetFrostTest {
    static final int PANEL = 0x14, INK = 0xE4, CYAN_B = 0xEE, GROUND = 0x0F;

    public static void main(String[] a) {
        boolean noBlur = "noblur".equals(System.getProperty("fault"));
        float density = 2.625f;
        int W = 1080, H = 480;
        int[] img = new int[W * H];
        java.util.Arrays.fill(img, PANEL);
        java.util.Random rnd = new java.util.Random(7);
        // words: rows 30 px tall, words 60..140 px long with 20 px gaps, glyph strokes 3 px wide every 3..9 px
        for (int row = 0; row < 4; row++) {
            int y0 = 20 + row * 60;
            for (int x = 10; x < W - 150; ) {
                int len = 60 + rnd.nextInt(80);
                for (int gx = x; gx < x + len; gx += 3 + rnd.nextInt(7))
                    for (int yy = y0 + rnd.nextInt(8); yy < y0 + 22 + rnd.nextInt(8); yy++)
                        for (int k = 0; k < 3; k++) img[yy * W + gx + k] = INK;
                x += len + 20;
            }
        }
        // a lit chip (blue channel of #22d3ee) 300 x 84 with dark words inside
        int cx0 = 100, cy0 = 300, cw = 300, ch = 84;
        for (int y = cy0; y < cy0 + ch; y++) for (int x = cx0; x < cx0 + cw; x++) img[y * W + x] = CYAN_B;
        for (int gx = cx0 + 30; gx < cx0 + cw - 30; gx += 4 + rnd.nextInt(5))
            for (int y = cy0 + 30; y < cy0 + 56; y++) for (int k = 0; k < 3; k++) img[y * W + gx + k] = 0x10;

        int S = FrostBlur.SCALE, bw = W / S, bh = H / S;
        int[] small = new int[bw * bh];
        for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) {
            int v = img[(y * S + S / 2) * W + x * S + S / 2];                    // one pixel per block
            small[y * bw + x] = 0xFF000000 | v;                                  // (blue channel only: the brightest one here)
        }
        int r = FrostBlur.radius(density);
        if (!noBlur) FrostBlur.blur(small, bw, bh, r, FrostBlur.PASSES);
        float g = RoomLook.SHEET_ALPHA;
        float[] out = new float[small.length];
        for (int i = 0; i < small.length; i++) out[i] = g * GROUND + (1 - g) * (small[i] & 255);

        // word rows: the largest step between neighbouring copy pixels
        float step = 0;
        for (int y = 2; y < 270 / S; y++) for (int x = 1; x < bw - 1; x++) {
            step = Math.max(step, Math.abs(out[y * bw + x] - out[y * bw + x - 1]));
            step = Math.max(step, Math.abs(out[y * bw + x] - out[(y - 1) * bw + x]));
        }
        float chip = out[((cy0 + ch / 2) / S) * bw + (cx0 + cw / 2) / S] - (g * GROUND + (1 - g) * PANEL);
        int fails = 0;
        System.out.println("radius " + r + " copy px, passes " + FrostBlur.PASSES + (noBlur ? " (fault: no blur)" : ""));
        boolean ok1 = step <= 2f;
        System.out.println((ok1 ? "ok   " : "FAIL ") + "words do not read: largest step " + step + " levels (want <= 2)");
        if (!ok1) fails++;
        boolean ok2 = chip >= 8f;
        System.out.println((ok2 ? "ok   " : "FAIL ") + "the room still shows: the lit chip comes through by " + chip + " levels (want >= 8)");
        if (!ok2) fails++;
        boolean ok3 = RoomLook.SHEET_ALPHA < 1f && RoomLook.SHEET_ALPHA_NO_BLUR < 1f;
        System.out.println((ok3 ? "ok   " : "FAIL ") + "never solid: frost ground " + RoomLook.SHEET_ALPHA + ", plain ground " + RoomLook.SHEET_ALPHA_NO_BLUR);
        if (!ok3) fails++;
        System.out.println(fails == 0 ? "SheetFrostTest: all passed" : "SheetFrostTest: " + fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
