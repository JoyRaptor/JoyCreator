import cc.joycreator.avatar.intake.AutoCutout;
import cc.joycreator.avatar.intake.SheetCutter;

import java.util.List;

/** The Cut out door on a made-up picture: three blobs and a speck on a flat background. */
public class AutoCutoutTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static void rect(int[] px, int W, int x0, int y0, int w, int h, int c) {
        for (int y = y0; y < y0 + h; y++) for (int x = x0; x < x0 + w; x++) px[y * W + x] = c;
    }

    public static void main(String[] a) {
        int W = 400, H = 300, BG = 0xFFF0E8D8, RED = 0xFFCC2222, BLUE = 0xFF2244CC, GREEN = 0xFF22AA22;
        int[] px = new int[W * H];
        java.util.Arrays.fill(px, BG);
        rect(px, W, 220, 150, 60, 60, BLUE);      // medium, drawn first on purpose
        rect(px, W, 40, 40, 100, 80, RED);        // biggest
        rect(px, W, 320, 20, 30, 30, GREEN);      // smallest real part
        rect(px, W, 200, 20, 5, 5, RED);          // a speck
        SheetCutter.Sheet s = SheetCutter.read(px, W, H);
        List<SheetCutter.Comp> r = AutoCutout.ranked(s);
        ok(r.size() == 3, "three parts offered, the speck left out (" + r.size() + ")");
        ok(r.size() == 3 && r.get(0).n > r.get(1).n && r.get(1).n > r.get(2).n, "biggest first");
        SheetCutter.Piece p0 = r.isEmpty() ? null : SheetCutter.extract(s, r.get(0));
        ok(p0 != null && p0.w == 100 && p0.h == 80, "the first is the red one, cut to its own size");
        AutoCutout.Ticks t = new AutoCutout.Ticks(r);
        ok(t.count() == 3 && t.kept().size() == 3, "all ticked to begin with");
        t.flip(1);
        ok(t.count() == 2 && !t.isOn(1) && t.kept().size() == 2 && t.kept().get(1) == r.get(2), "one tap drops one, order kept");
        t.flip(1);
        ok(t.count() == 3, "a second tap brings it back");
        // a picture with nothing on it offers nothing
        int[] empty = new int[W * H];
        java.util.Arrays.fill(empty, BG);
        ok(AutoCutout.ranked(SheetCutter.read(empty, W, H)).isEmpty(), "a blank picture offers nothing");
        System.out.println((fail > 0 ? "FAILED " : "PASSED ") + pass + " checks, " + fail + " failures");
        System.exit(fail > 0 ? 1 : 0);
    }
}
