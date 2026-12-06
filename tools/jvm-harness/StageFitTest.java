import cc.joycreator.avatar.ui.StageFit;

/**
 * Audit item 6: the character is framed like the pilot's (al-app.js fit / fitTo). On a Note 9 sized stage with Topps' drawing box:
 * the feet are never under the strip and buttons, the head never under the hint pill, 14 dp clear of the sides, centred, and alive
 * with room to walk it stands at the pilot's size (its width a 2.4th of the stage's), not filling the stage.
 */
public class StageFitTest {
    static int fails = 0;

    static void ok(String what, boolean pass, String detail) {
        System.out.println((pass ? "ok   " : "FAIL ") + what + "  " + detail);
        if (!pass) fails++;
    }

    public static void main(String[] a) {
        float dp = 2.625f, W = 1080, H = 1010;                       // the Note 9's stage at its 1080-wide setting
        double[] topps = {96, 24, 436, 500};                          // a drawing box inside a 512 x 512 canvas
        float top = 92 * dp, strip = (28 + 96) * dp;                  // the hint pill's foot; the strip and its buttons
        for (boolean alive : new boolean[]{false, true}) {
            float[] b = StageFit.box(topps, 512, 512, alive, 0, 0);
            float[] v = StageFit.fit(b, W, H, top, strip, dp, 512, 512);
            float s = v[0], ox = v[1], oy = v[2];
            float headY = (float) topps[1] * s + oy, feetY = (float) topps[3] * s + oy;
            float left = (float) topps[0] * s + ox, right = (float) topps[2] * s + ox;
            String k = alive ? "alive: " : "still: ";
            ok(k + "feet above the strip", feetY <= H - strip + 0.5f, "feet " + feetY + " strip top " + (H - strip));
            ok(k + "head below the hint pill", headY >= top - 0.5f, "head " + headY + " pill foot " + top);
            ok(k + "14 dp clear of the sides", b[0] * s + ox >= 14 * dp - 0.5f && b[2] * s + ox <= W - 14 * dp + 0.5f, "box " + (b[0] * s + ox) + ".." + (b[2] * s + ox));
            ok(k + "centred", Math.abs((left + right) / 2 - W / 2) < 1f, "middle " + (left + right) / 2);
            if (alive) {
                float most = (W - 2 * 14 * dp) / 2.4f;
                ok(k + "room to walk: the pilot's size", right - left <= most + 1f, "width " + (right - left) + " most " + most);
            } else {
                ok(k + "not the whole canvas (its own box)", feetY - headY > 0.5f * (H - top - strip), "height " + (feetY - headY));
            }
        }
        float[] squeezed = StageFit.fit(StageFit.box(topps, 512, 512, false, 0, 0), W, 300, top, strip, dp, 512, 512);
        ok("a short stage drops both rooms", squeezed[2] + 24 * squeezed[0] >= 44 * dp - 0.5f, "oy " + squeezed[2]);
        System.out.println(fails == 0 ? "StageFitTest: all passed" : "StageFitTest: " + fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
