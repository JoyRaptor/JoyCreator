package cc.joycreator.avatar.emu;

import android.graphics.Color;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/** A colour from each place that gives one: the full picker, its Cancel, a pick kept by leaving the picker, the wheel, the page itself. The colour picked is the colour painted and exported. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkColourTest extends JoyBrushWalkHand {
    private static final double[] ROW = {.28, .37, .46, .55, .64};
    private static final double[] FIVE = {.5, ROW[0], .5, ROW[1], .5, ROW[2], .5, ROW[3], .5, ROW[4]};
    /** A hue far from every colour used before it. */
    private static final int TURN = 285;

    /** A band with the colour in the hand; what the page shows there. */
    private int paints(int row, String shot) throws Exception {
        band(.25, ROW[row], .75, ROW[row]);
        page(shot);
        return at(shot, .5, ROW[row])[0];
    }

    @Test
    public void theColourPickedIsTheColourPainted() throws Exception {
        newDrawingWithFolder("jb-walk-colour");
        int[] want = new int[5];
        int[][] page = new int[3][];
        step("a colour set in the full picker", () -> {
            broad();
            colour(want[0] = ROSE);
            is(paints(0, "1-set"), ROSE, 3, "the band is the colour set");
        });
        step("another one tried, then Cancel", () -> {
            openPicker();
            circle(SEA);
            shot("2-tried");
            sheetButton("Cancel");
            want[1] = ROSE;
            is(paints(1, "3-cancelled"), ROSE, 3, "the band is still the old colour");
        });
        step("one tapped, and the picker left with Back", () -> {
            openPicker();
            circle(want[2] = SUN);
            back();
            sheetGone();
            is(paints(2, "4-left"), SUN, 3, "the band is the colour tapped");
        });
        step("the wheel turned", () -> {
            press("Colour — ");
            View wheel = seen("Colour wheel");
            if (wheel == null) throw new AssertionError("the wheel does not open");
            double[] c = middle(wheel);
            double r = (Math.min(wheel.getWidth(), wheel.getHeight()) / 2.0 - 2 * app.getResources().getDisplayMetrics().density) * .92, w = screenBox().width(), h = screenBox().height();
            double[] p = new double[10];
            for (int i = 0; i < 5; i++) {                                                   // (a finger that slides along the ring for its last 20 degrees)
                double a = Math.toRadians(TURN - 90 - 5 * (4 - i));
                p[2 * i] = c[0] + r * Math.cos(a) / w; p[2 * i + 1] = c[1] + r * Math.sin(a) / h;
            }
            path(4, 60, p);
            Emu.sleep(1500);
            shot("5-wheel");
            back();
            Emu.sleep(1500);
            float[] was = new float[3], now = new float[3];
            Color.colorToHSV(SUN, was);
            want[3] = Color.HSVToColor(new float[]{TURN, was[1], was[2]});
            int seen = paints(3, "6-wheel-painted");
            Color.colorToHSV(seen, now);
            check(seen != 0 && Math.abs(now[0] - TURN) < 4 && Math.abs(now[1] - was[1]) < .03 && Math.abs(now[2] - was[2]) < .03, String.format(Locale.ROOT,
                "the band has the hue turned to, as strong and as light as before (hue %.0f, wanted %d; %.2f and %.2f, wanted %.2f and %.2f)", now[0], TURN, now[1], now[2], was[1], was[2]));
            is(seen, inkInHand(), 3, "and is the colour the swatch shows");
            want[3] = seen;
        });
        step("a colour taken from the page", () -> {
            page[0] = page("7-before");
            double[] s = middle(seen("Colour — "));
            double lift = 76 * app.getResources().getDisplayMetrics().density / screenBox().height();      // (a finger takes the colour above its tip)
            path(30, 500, s[0], s[1], .4, ROW[0] + lift);
            Emu.sleep(2500);
            same(page[0], page[1] = page("8-taken"), 3, "taking a colour leaves nothing on the page");
            is(inkInHand(), ROSE, 3, "the colour in the hand is the first band's");
            want[4] = ROSE;
            is(paints(4, "9-taken-painted"), ROSE, 3, "and it is what is painted");
            page[2] = page("10-all");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[2], page("11-reopened"), 4, "the drawing is as it was left");
            int[] is = at("11-reopened", FIVE);
            for (int i = 0; i < 5; i++) is(is[i], want[i], 3, "band " + (i + 1));
        });
        step("exported", () -> {
            exported("12-canvas");
            int[] is = inFile(FIVE);
            for (int i = 0; i < 5; i++) is(is[i], want[i], 3, "band " + (i + 1) + " in the file");
        });
        end();
    }
}
