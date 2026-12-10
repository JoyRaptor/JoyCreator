import com.fadcam.ui.faditor.ai.joybot.CutOut;

/** Joybot's cut-out on made-up pictures whose right answer is known. Exit 1 on any failure. */
public final class CutOutTest {
    private static int pass, fail;

    private static void check(String what, boolean ok, String detail) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what + ": " + detail); }
    }

    private static int alpha(int c) { return c >>> 24; }

    /** A w×h picture of [bg] with a filled circle of [fg] in the middle, and (optionally) a ring hole of [bg] inside it. */
    private static int[] disc(int w, int h, int bg, int fg, boolean hole) {
        int[] p = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            double d = Math.hypot(x - w / 2.0, y - h / 2.0);
            boolean in = d < w * 0.3 && !(hole && d < w * 0.08);
            p[y * w + x] = 0xFF000000 | (in ? fg : bg);
        }
        return p;
    }

    public static void main(String[] args) {
        int w = 120, h = 100;
        // 1. a red disc on white: white goes, red stays, the middle of the disc is solid
        int[] pic = disc(w, h, 0xFFFFFF, 0xD02020, false);
        CutOut.Result r = CutOut.cut(pic, w, h, 0.12, null, false);
        check("edge colour read as white", r.background == 0xFFFFFF, String.format("%06X", r.background));
        check("corner is clear", alpha(r.argb[0]) == 0, "alpha " + alpha(r.argb[0]));
        check("centre stays solid red", r.argb[50 * w + 60] == 0xFFD02020, String.format("%08X", r.argb[50 * w + 60]));
        double disc = Math.PI * Math.pow(w * 0.3, 2) / (w * h);
        check("about the outside went", Math.abs(r.cutFraction - (1 - disc)) < 0.03, "cut " + r.cutFraction + " want ~" + (1 - disc));

        // 2. a white hole INSIDE the disc that doesn't touch the edge stays (an eye's white on a white sheet)
        int[] holed = disc(w, h, 0xFFFFFF, 0x2040C0, true);
        CutOut.Result rh = CutOut.cut(holed, w, h, 0.12, null, false);
        check("inner white hole kept", alpha(rh.argb[50 * w + 60]) == 255, "alpha " + alpha(rh.argb[50 * w + 60]));

        // 3. a slightly uneven (noisy) green background still goes; a dark subject stays
        java.util.Random rnd = new java.util.Random(7);
        int[] noisy = disc(w, h, 0x30C040, 0x202020, false);
        for (int i = 0; i < noisy.length; i++) {
            if ((noisy[i] & 0xFFFFFF) == 0x30C040) {
                int g = 0xC0 + rnd.nextInt(21) - 10, rr = 0x30 + rnd.nextInt(11) - 5;
                noisy[i] = 0xFF000000 | (rr << 16) | (g << 8) | 0x40;
            }
        }
        CutOut.Result rn = CutOut.cut(noisy, w, h, 0.12, null, false);
        check("noisy green goes", rn.cutFraction > 0.6, "cut " + rn.cutFraction);
        check("dark subject stays", rn.argb[50 * w + 60] == 0xFF202020, String.format("%08X", rn.argb[50 * w + 60]));

        // 4. a speck far smaller than the subject goes; keep_specks keeps it
        int[] specky = disc(w, h, 0xFFFFFF, 0x000000, false);
        specky[5 * w + 5] = 0xFF000000; specky[5 * w + 6] = 0xFF000000;
        CutOut.Result rs = CutOut.cut(specky, w, h, 0.12, null, false);
        check("speck removed", alpha(rs.argb[5 * w + 5]) == 0 && rs.specks == 1, "specks " + rs.specks);
        CutOut.Result rk = CutOut.cut(specky, w, h, 0.12, null, true);
        check("speck kept on request", alpha(rk.argb[5 * w + 5]) == 255, "alpha " + alpha(rk.argb[5 * w + 5]));

        // 5. an anti-aliased rim: a pixel half way between red and white comes out half see-through and RED (no white halo)
        int[] rim = disc(w, h, 0xFFFFFF, 0xD02020, false);
        int edgeX = 60 + (int) Math.ceil(w * 0.3);   // first pixel outside the disc on the middle row
        rim[50 * w + edgeX] = 0xFF000000 | (((0xD0 + 0xFF) / 2) << 16) | (((0x20 + 0xFF) / 2) << 8) | ((0x20 + 0xFF) / 2);
        CutOut.Result ra = CutOut.cut(rim, w, h, 0.12, null, false);
        int c = ra.argb[50 * w + edgeX];
        check("rim pixel is partly see-through", alpha(c) > 40 && alpha(c) < 230, "alpha " + alpha(c));
        check("rim pixel colour un-mixed toward red", ((c >> 8) & 255) < 0x60, String.format("%08X", c));

        // 6. a named background colour is used instead of the edge's
        CutOut.Result rc = CutOut.cut(pic, w, h, 0.12, 0xD02020, false);
        check("named colour cuts the red", rc.background == 0xD02020, String.format("%06X", rc.background));

        System.out.println("CutOutTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
