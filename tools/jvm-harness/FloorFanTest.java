import com.fadcam.ui.nav.FanGeometry;

/** Hold-to-fan floor words (DR2-e, NAV_SPEC P4): where the children sit and which one a finger picks. */
public class FloorFanTest {
    static int bad = 0, n = 0;
    static void check(String name, boolean ok) { n++; System.out.println((ok ? "PASS  " : "FAIL  ") + name); if (!ok) bad++; }

    public static void main(String[] a) {
        // The Note 9 as the owner uses it: 1080 x 2220 at density 315/160; also a small 360 dp phone and a tablet.
        float[][] screens = { {1080f, 2076f, 315f / 160f}, {720f, 1400f, 2f}, {1600f, 2400f, 2f} };
        String[] names = { "Note 9", "small phone", "tablet" };
        for (int s = 0; s < screens.length; s++) {
            float w = screens[s][0], h = screens[s][1], d = screens[s][2];
            float ay = h - 22 * d;                         // the floor row, at the bottom
            float[] xs = { 36 * d, w * 0.3f, w / 2f, w * 0.7f, w - 36 * d };
            boolean inside = true, apart = true, above = true, hits = true, deadOk = true, farOk = true;
            for (int count = 1; count <= FanGeometry.MAX_ITEMS; count++) {
                for (float ax : xs) {
                    float[] c = FanGeometry.layout(count, ax, ay, w, h, d);
                    float hw = FanGeometry.ITEM_W_DP * d / 2f, hh = FanGeometry.ITEM_H_DP * d / 2f;
                    for (int i = 0; i < count; i++) {
                        float x = c[2 * i], y = c[2 * i + 1];
                        if (x - hw < 0 || x + hw > w || y - hh < 0 || y + hh > h) inside = false;
                        if (y > ay - FanGeometry.DEAD_DP * d) above = false;
                        for (int j = i + 1; j < count; j++) {
                            boolean overlap = Math.abs(x - c[2 * j]) < 2 * hw && Math.abs(y - c[2 * j + 1]) < 2 * hh;
                            if (overlap) apart = false;
                        }
                        if (FanGeometry.hit(c, ax, ay, x, y, d) != i) hits = false;
                        // a few dp off the centre still picks it
                        if (FanGeometry.hit(c, ax, ay, x + 10 * d, y - 10 * d, d) != i) hits = false;
                    }
                    if (FanGeometry.hit(c, ax, ay, ax, ay, d) != -1) deadOk = false;
                    if (FanGeometry.hit(c, ax, ay, ax + 5 * d, ay - 20 * d, d) != -1) deadOk = false;
                    if (FanGeometry.hit(c, ax, ay, ax, 4 * d, d) != -1) farOk = false;
                }
            }
            check(names[s] + ": every child is on the screen", inside);
            check(names[s] + ": no two children overlap", apart);
            check(names[s] + ": every child is above the thumb", above);
            check(names[s] + ": a finger on (or near) a child picks that child", hits);
            check(names[s] + ": letting go on the word itself picks nothing", deadOk);
            check(names[s] + ": letting go far away picks nothing", farOk);
        }

        float w = 1080f, h = 2076f, d = 315f / 160f, ay = h - 22 * d;
        float[] mid = FanGeometry.layout(3, w / 2f, ay, w, h, d);
        check("middle word: its centre child is straight above the thumb", Math.abs(mid[2] - w / 2f) < 1f && mid[3] < ay);
        check("middle word: the arc is symmetric", Math.abs((mid[0] + mid[4]) / 2f - w / 2f) < 1f);
        check("children are listed left to right", mid[0] < mid[2] && mid[2] < mid[4]);
        float radius = FanGeometry.RADIUS_DP * d;
        double r0 = Math.hypot(mid[2] - w / 2f, mid[3] - ay);
        check("the same reach every time: the radius is fixed", Math.abs(r0 - radius) < 1.0);

        float rightX = w - 36 * d, leftX = 36 * d;
        float[] right = FanGeometry.layout(3, rightX, ay, w, h, d);
        float[] left = FanGeometry.layout(3, leftX, ay, w, h, d);
        float meanR = (right[0] + right[2] + right[4]) / 3f, meanL = (left[0] + left[2] + left[4]) / 3f;
        check("a word at the right edge fans up and to the left", meanR < rightX);
        check("a word at the left edge fans up and to the right (the left-hand mirror)", meanL > leftX);
        check("left and right are mirror images", Math.abs((meanL - leftX) + (meanR - rightX)) < 2f);
        // Away from the edges (no slide), the lean alone must point the arc toward the middle.
        float[] r7 = FanGeometry.layout(3, w * 0.7f, ay, w, h, d), l3 = FanGeometry.layout(3, w * 0.3f, ay, w, h, d);
        check("right of centre leans left, left of centre leans right (no edge to push it)",
                r7[2] < w * 0.7f - 10 * d && l3[2] > w * 0.3f + 10 * d);

        float[] one = FanGeometry.layout(1, w / 2f, ay, w, h, d);
        check("one child sits straight up", one.length == 2 && Math.abs(one[0] - w / 2f) < 1f);
        float[] many = FanGeometry.layout(9, w / 2f, ay, w, h, d);
        check("more than the most children is clamped to " + FanGeometry.MAX_ITEMS, many.length == 2 * FanGeometry.MAX_ITEMS);

        System.out.println((bad == 0 ? "ALL PASS" : bad + " FAILED") + " (" + n + " checks)");
        System.exit(bad == 0 ? 0 : 1);
    }
}
