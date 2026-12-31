package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/** Paint looped by a finger with Select, moved, then turned: it is all there once, nothing stays where it was, and the layer under it is untouched. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkSelectTest extends JoyBrushWalkHand {
    /** The two marks: a long rose one, a short yellow one under its left half; and how far down they go. */
    private static final double HIGH = .33, LOW = .39, DOWN = .29;
    private static final double[] OLD = {.4, HIGH, .6, HIGH, .42, LOW}, NEW = {.4, HIGH + DOWN, .6, HIGH + DOWN, .42, LOW + DOWN}, UNDER = {.25, .5, .5, .5, .75, .5};

    /** A loop round what is between these; Select is in the hand. */
    private void loop(double x0, double y0, double x1, double y1) {
        for (int i = 0; i < 3 && seen("Done: let go of the selection") == null; i++) {      // (a loop can go to shutting Select's settings)
            path(10, 0, x0, y0, x1, y0, x1, y1, x0, y1, x0, y0 + .004);
            until(15_000, () -> seen("Done: let go of the selection") != null);
        }
        if (seen("Done: let go of the selection") == null) throw new AssertionError("the loop picks nothing up");
        still();
    }

    /** Both marks are as large as they were: neither lost, nor there twice. */
    private void once(double[][] was, String shot) {
        int[] c = {ROSE, SUN};
        for (int i = 0; i < 2; i++) {
            double[] is = patch(shot, c[i]);
            check(Math.abs(is[2] / was[i][2] - 1) <= .06, String.format(Locale.ROOT, "%s: the %s mark is there once and whole (%.0f of it before, %.0f now)", shot, i == 0 ? "rose" : "yellow", was[i][2], is[2]));
        }
    }

    private void all(String shot, double[] places, int[] want, String what) throws Exception {
        int[] is = at(shot, places);
        for (int i = 0; i < is.length; i++) is(is[i], want[i], 8, what + ", place " + (i + 1));
    }

    @Test
    public void paintIsMovedAndTurned() throws Exception {
        newDrawingWithFolder("jb-walk-select");
        int[][] page = new int[3][];                                                        // painted, moved, turned
        double[][] was = new double[2][], put = new double[2][];
        int[] rose = {ROSE, ROSE, SUN}, paper = {PAPER, PAPER, PAPER}, leaf = {LEAF, LEAF, LEAF};
        step("a band, and two marks of paint on a layer over it", () -> {
            broad();
            makesLines(false);
            colour(LEAF);
            band(.2, .5, .8, .5);
            addLayer();
            colour(ROSE);
            band(.35, HIGH, .65, HIGH);
            colour(SUN);
            band(.35, LOW, .5, LOW);
            page[0] = page("1-painted");
            all("1-painted", OLD, rose, "the marks");
            was[0] = patch("1-painted", ROSE); was[1] = patch("1-painted", SUN);
        });
        step("looped and moved down", () -> {
            press("Select — ");
            loop(.24, .26, .76, .45);
            shot("2-looped");
            act(() -> drag(.42, HIGH, .42, HIGH + DOWN));
            shot("3-in-the-hand");
            letGo();
            page[1] = page("4-moved");
            all("4-moved", NEW, rose, "the marks lie where they were put");
            all("4-moved", OLD, paper, "nothing is left where they were");
            all("4-moved", UNDER, leaf, "the band below is untouched");
            once(was, "4-moved");
            put[0] = patch("4-moved", ROSE); put[1] = patch("4-moved", SUN);
            for (int i = 0; i < 2; i++) check(Math.abs(put[i][0] - was[i][0]) < 8 && Math.abs(put[i][1] - was[i][1] - DOWN * screenBox().height()) < 8,
                String.format(Locale.ROOT, "mark %d went straight down with the finger (from %.0f,%.0f to %.0f,%.0f)", i + 1, was[i][0], was[i][1], put[i][0], put[i][1]));
        });
        step("looped again and turned a quarter", () -> {
            loop(.24, .55, .76, .75);
            double[][] c = corners();
            turn((c[0][0] + c[2][0]) / 2, (c[0][1] + c[2][1]) / 2, 90);
            shot("5-in-the-hand");
            letGo();
            page[2] = page("6-turned");
            once(was, "6-turned");
            double[] r = patch("6-turned", ROSE), y = patch("6-turned", SUN);
            double ax = put[1][0] - put[0][0], ay = put[1][1] - put[0][1], bx = y[0] - r[0], by = y[1] - r[1];
            double deg = -Math.toDegrees(Math.atan2(ax * by - ay * bx, ax * bx + ay * by)), far = Math.hypot(bx, by) / Math.hypot(ax, ay);
            check(Math.abs(deg - 90) < 4 && Math.abs(far - 1) < .04, String.format(Locale.ROOT, "both marks turned together by 90 degrees (%.1f), as far apart as before (%.2f)", deg, far));
            all("6-turned", UNDER, leaf, "the band below is untouched");
            all("6-turned", OLD, paper, "the first place is still empty");
        });
        step("undone and done again", () -> {
            undo();
            same(page[1], page("7-undo-turn"), 6, "one Undo takes the turn back");
            undo();
            same(page[0], page("8-undo-move"), 6, "one more the move");
            redo(); redo();
            same(page[2], page("9-redone"), 6, "two Redos bring both back");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[2], page("10-reopened"), 6, "the drawing is as it was left");
            once(was, "10-reopened");
        });
        step("exported", () -> exported("11-canvas"));
        end();
    }
}
