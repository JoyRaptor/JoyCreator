package cc.joycreator.textlab;

/**
 * TX-k: a drawing as the letters. Ink on white paper and a drawing on a see-through layer both give solid
 * strokes; the drawing is cropped to its marks, scaled to the letters' height, padded, both sides even.
 */
public class TlInkTest {
    static int fails = 0, oks = 0;

    static void check(boolean ok, String what) {
        if (ok) oks++;
        else { fails++; System.out.println("FAIL: " + what); }
    }

    static int argb(int a, int r, int g, int b) {
        return a << 24 | r << 16 | g << 8 | b;
    }

    public static void main(String[] args) {
        int w = 120, h = 80;
        // 1. a grey-ish scan: paper 225, a dark bar (ink 40) from x 30..90, y 30..50
        int[] page = new int[w * h];
        for (int i = 0; i < page.length; i++) page[i] = argb(255, 225, 222, 215);
        for (int y = 30; y < 50; y++) for (int x = 30; x < 90; x++) page[y * w + x] = argb(255, 40, 38, 45);
        int[] c = TlInk.coverage(page, w, h);
        check(c[40 * w + 60] == 255, "ink on paper is full cover");
        check(c[10 * w + 10] == 0, "the paper is no cover, though it is not white");
        // 2. a drawing on a see-through layer: its own alpha, whatever its colour
        int[] layer = new int[w * h];
        for (int y = 30; y < 50; y++) for (int x = 30; x < 90; x++) layer[y * w + x] = argb(200, 255, 255, 255);
        int[] c2 = TlInk.coverage(layer, w, h);
        check(c2[40 * w + 60] == 200 && c2[5] == 0, "a see-through drawing keeps its own cover (white marks too)");
        // 3. a blank page
        int[] blank = new int[w * h];
        for (int i = 0; i < blank.length; i++) blank[i] = argb(255, 240, 240, 240);
        int[] c3 = TlInk.coverage(blank, w, h);
        boolean none = true;
        for (int v : c3) none &= v == 0;
        check(none, "a blank page has no ink");
        check(TlInk.fit(c3, w, h, 100, 10) == null, "nothing to fit on a blank page");
        // 4. the fit: the 60 x 20 bar made 100 tall (300 wide), 10 px pad round it
        TlInk.Fit f = TlInk.fit(c, w, h, 100, 10);
        check(f != null, "the bar is found");
        if (f != null) {
            check(f.inkH == 100 && f.inkW == 300, "cropped to the marks and scaled to the letters' height (" + f.inkW + " x " + f.inkH + ")");
            check(f.w % 2 == 0 && f.h % 2 == 0, "both sides even for the distance transform");
            check(f.alpha[5 * f.w + 5] == 0 && f.alpha[(10 + 50) * f.w + 10 + 150] == 255, "the pad is empty and the bar solid");
        }
        // 5. a very long line is held to 8 of its own heights
        int[] longLine = new int[1000 * 10];
        for (int x = 0; x < 1000; x++) longLine[5 * 1000 + x] = 255;
        TlInk.Fit l = TlInk.fit(longLine, 1000, 10, 50, 0);
        check(l != null && l.inkW <= 400 && l.inkW >= 398, "a long signature is shrunk to fit (" + (l == null ? 0 : l.inkW) + " wide)");
        System.out.println((fails == 0 ? "ok   " : "FAILED ") + oks + " of " + (oks + fails) + " drawing-as-letters checks");
        if (fails > 0) System.exit(1);
    }
}
