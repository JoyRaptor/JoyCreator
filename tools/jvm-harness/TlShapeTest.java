import cc.joycreator.textlab.TlShape;

/**
 * TX-i / W1-P039: a picture's outline as particle birthplaces. A filled square in a picture gives
 * outline points on its four sides facing out, inside points within it, all scaled to the picture's
 * height and centred, and unused slots marked so no particle is born there.
 */
public class TlShapeTest {
    static int fails = 0, oks = 0;

    static void check(boolean ok, String what) {
        if (ok) oks++;
        else { fails++; System.out.println("FAIL: " + what); }
    }

    public static void main(String[] args) {
        int w = 200, h = 100;
        int[] a = new int[w * h];
        // a square from x 70..130, y 20..80 (top to bottom), fully covered
        for (int y = 20; y < 80; y++) for (int x = 70; x < 130; x++) a[y * w + x] = 255;
        float[] e = TlShape.emitter(a, w, h);
        check(e.length == TlShape.COLS * TlShape.ROWS * 4, "emitter is 64 x 128 RGBA");
        int outline = 0, onEdge = 0, facingOut = 0, inside = 0, inInside = 0;
        for (int row = 0; row < TlShape.ROWS; row++) {
            for (int col = 0; col < TlShape.COLS; col++) {
                int k = (row * TlShape.COLS + col) * 4;
                float x = e[k], y = e[k + 1], nx = e[k + 2], ny = e[k + 3];
                if (x < -50) continue;
                // the square, in picture-height units with the picture centred: x -0.3..0.3, y -0.3..0.3
                if (row < 64) {
                    outline++;
                    double ex = Math.abs(x) - 0.3, ey = Math.abs(y) - 0.3;
                    boolean edge = (Math.abs(ex) < 0.03 && Math.abs(y) < 0.33) || (Math.abs(ey) < 0.03 && Math.abs(x) < 0.33);
                    if (edge) onEdge++;
                    if (nx * x + ny * y > 0) facingOut++;
                } else {
                    inside++;
                    if (Math.abs(x) < 0.3 && Math.abs(y) < 0.3) inInside++;
                }
            }
        }
        check(outline > 3000, "the outline rows are filled (" + outline + ")");
        check(onEdge > outline * 0.95, "outline points lie on the square's sides (" + onEdge + " of " + outline + ")");
        check(facingOut > outline * 0.95, "outline directions face out (" + facingOut + " of " + outline + ")");
        check(inside > 1000 && inInside > inside * 0.97, "inside points lie inside (" + inInside + " of " + inside + ")");
        // y is up: a shape at the top of the picture has positive y
        int[] top = new int[w * h];
        for (int y = 4; y < 24; y++) for (int x = 90; x < 110; x++) top[y * w + x] = 255;
        float[] t = TlShape.emitter(top, w, h);
        double sy = 0; int ny = 0;
        for (int k = 0; k < 64 * TlShape.COLS * 4; k += 4) if (t[k] > -50) { sy += t[k + 1]; ny++; }
        check(ny > 0 && sy / ny > 0.3, "y is up (a shape at the top of the picture sits above the middle: " + (ny > 0 ? sy / ny : 0) + ")");
        float[] none = TlShape.emitter(new int[w * h], w, h);
        check(none[0] < -50, "an empty picture gives no birthplaces");
        System.out.println((fails == 0 ? "ok   " : "FAILED ") + oks + " of " + (oks + fails) + " picture outline checks");
        if (fails > 0) System.exit(1);
    }
}
