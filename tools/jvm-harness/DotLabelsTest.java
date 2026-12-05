import cc.joycreator.avatar.ui.DotLabels;

/**
 * DotLabelsTest (look part 2, PARITY row 26): the pins' names on the picture never run together. The four Neck pins the head in hand
 * showed (one per drawing, at the spots the 12-05 phone picture had them) get one Neck; pins with different names close together
 * all get their name, none over another name or over a dot. {@code -Dfault=old} puts back the stage's old placement (each name up
 * and right of its dot, no check) to show the test fails on it.
 */
public class DotLabelsTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL: " + what);
        }
    }

    static final boolean OLD = "old".equals(System.getProperty("fault"));
    static final float H = 20, R = 7, PAD = 6, NEAR = 88;   // (the halved phone picture: 88 px = 64 dp, the stage's own number)

    static float[][] place(float[] x, float[] y, String[] names, float[] w) {
        if (!OLD) return DotLabels.place(x, y, names, w, H, R, PAD, NEAR);
        float[][] out = new float[x.length][];                     // the old StageView: text at x + 1.1 r, baseline y - 1.1 r
        for (int i = 0; i < x.length; i++)
            if (names[i] != null) out[i] = new float[]{x[i] + R * 1.1f, y[i] - R * 1.1f - 11, x[i] + R * 1.1f + w[i], y[i] - R * 1.1f};
        return out;
    }

    static void noOverlaps(float[][] p, float[] x, float[] y, String what) {
        for (int i = 0; i < p.length; i++) {
            if (p[i] == null) continue;
            for (int j = i + 1; j < p.length; j++) ok(p[j] == null || !DotLabels.overlap(p[i], p[j]), what + ": names " + i + " and " + j + " overlap");
            for (int k = 0; k < x.length; k++)
                if (k != i) ok(!(x[k] > p[i][0] && x[k] < p[i][2] && y[k] > p[i][1] && y[k] < p[i][3]), what + ": name " + i + " covers dot " + k);
        }
    }

    static int written(float[][] p) {
        int n = 0;
        for (float[] q : p) if (q != null) n++;
        return n;
    }

    public static void main(String[] a) {
        // the head in hand: four Neck pins (12-05 phone picture, in its pixels)
        float[] hx = {175, 229, 210, 234}, hy = {272, 278, 293, 317};
        String[] neck = {"Neck", "Neck", "Neck", "Neck"};
        float[] nw = {30, 30, 30, 30};
        float[][] p = place(hx, hy, neck, nw);
        noOverlaps(p, hx, hy, "four Neck pins");
        ok(written(p) == 1, "four Neck pins close together: one Neck written (" + written(p) + ")");

        // a leg: different names close together, each written, none over another
        float[] lx = {100, 104, 108, 120, 96}, ly = {100, 118, 136, 140, 141};
        String[] leg = {"Hip", "Knee", "Ankle", "Toe", "Heel"};
        float[] lw = {22, 28, 36, 24, 28};
        p = place(lx, ly, leg, lw);
        noOverlaps(p, lx, ly, "a leg's pins");
        ok(written(p) == 5, "a leg's five different names are all written (" + written(p) + ")");

        // the same name far apart (two eyes' pivots): both written
        float[] ex = {100, 300}, ey = {100, 100};
        p = place(ex, ey, new String[]{"Turns about", "Turns about"}, new float[]{60, 60});
        ok(written(p) == 2, "the same name far apart is written at both");
        noOverlaps(p, ex, ey, "two far pins");

        // a name at the right edge of nothing still gets a pill the width of its words plus padding
        p = place(new float[]{50}, new float[]{50}, new String[]{"Neck"}, new float[]{30});
        ok(p[0] != null && Math.abs((p[0][2] - p[0][0]) - (30 + 2 * PAD)) < 0.01f && Math.abs((p[0][3] - p[0][1]) - H) < 0.01f, "one pill, words plus padding");
        ok(p[0] != null && p[0][0] > 50, "a lone name sits to the right of its dot, as the pilot's");

        System.out.println("DotLabelsTest " + pass + "/" + fail + (OLD ? " (fault=old)" : ""));
        if (fail > 0) System.exit(1);
    }
}
