package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** A photo picked in the phone's own picker lies on the page as it is, sized and moved by its box, and all of it undone, redone and kept. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyPhotoTest extends JoyBrushDaily {
    @Test
    public void aPhotoIsPickedSizedAndMoved() throws Exception {
        newDrawing("jb-daily-photo");
        double[][] was = new double[2][];
        int[][] kept = new int[1][];
        step("a photo from the phone's picker", () -> {
            aPhoto();
            Bitmap b = look("1-brought-in");
            double[] r = box(b, RED), g = box(b, GREEN), bl = box(b, BLUE), y = box(b, YELLOW);
            check(r != null && g != null && bl != null && y != null, "all four colours are there: red " + said4(r) + ", green " + said4(g) + ", blue " + said4(bl) + ", yellow " + said4(y));
            check(r[2] <= g[0] + .01 && bl[2] <= y[0] + .01 && r[3] <= bl[1] + .01 && g[3] <= y[1] + .01, "the right way up and round");
            check(near(shape(r, y, b), PHOTO_W / (double) PHOTO_H, .03), "not stretched: " + shape(r, y, b) + " wide for 1 tall");
            was[0] = new double[]{r[0], r[1], y[2], y[3]};
        });
        step("made smaller by a corner", () -> {
            double[] p = was[0];
            // a corner sizes the box about its middle (the little cross): a sixth of the way in on this side is a third in all
            act(() -> drag(p[2] - .002, p[3] - .001, p[2] - (p[2] - p[0]) / 6, p[3] - (p[3] - p[1]) / 6));
            letGo();                                                                        // (while it is held, the old place shows through)
            still();
            Bitmap b = look("2-smaller");
            double[] r = box(b, RED), y = box(b, YELLOW);
            check(r != null && y != null, "the photo is there: red " + said4(r) + ", yellow " + said4(y));
            double by = (y[2] - r[0]) / (p[2] - p[0]);
            check(by > .55 && by < .75 && near(shape(r, y, b), PHOTO_W / (double) PHOTO_H, .03), "about two thirds the size (" + by + ") and not stretched (" + shape(r, y, b) + ")");
            check(near((r[0] + y[2]) / 2, (p[0] + p[2]) / 2, .02) && near((r[1] + y[3]) / 2, (p[1] + p[3]) / 2, .02), "its middle stayed where it was");
            was[1] = new double[]{r[0], r[1], y[2], y[3]};
        });
        step("moved by its middle", () -> {
            double[] p = was[1];
            double x = p[0] + (p[2] - p[0]) * .3, y0 = p[1] + (p[3] - p[1]) * .3;
            press("Undo", v -> v.getClass().getSimpleName().equals("TopButton") && String.valueOf(v.getContentDescription()).startsWith("Undo"));
            still();
            shot("3-size-undone");
            redo();
            act(() -> drag(x, y0, x + .1, y0 + .12));
            if (seen("Done: let go of the selection") != null) letGo();
            still();
            Bitmap b = look("3-moved");
            double[] r = box(b, RED), y = box(b, YELLOW);
            check(r != null && y != null && near(r[0] - p[0], .1, .02) && near(r[1] - p[1], .12, .02) && near(y[2] - r[0], p[2] - p[0], .01),
                "it went with the finger, the same size: from " + said4(p) + " to red " + said4(r) + ", yellow " + said4(y));
            kept[0] = page("4-done");
        });
        step("undone and done again", () -> {
            undo();
            double[] r = box(look("5-undo-move"), RED);
            check(r != null && near(r[0], was[1][0], .01) && near(r[1], was[1][1], .01), "one Undo puts it back where it was: " + said4(r));
            undo();
            r = box(look("6-undo-size"), RED);
            check(r != null && near(r[0], was[0][0], .01) && near(r[2] - r[0], (was[0][2] - was[0][0]) / 2, .02), "one more gives its size back: " + said4(r));
            undo();
            r = box(look("7-undo-photo"), RED);
            check(r == null, "one more takes the photo off: " + said4(r));
            redo(); redo(); redo();
            same(kept[0], page("8-redone"), 6, "three Redos bring all of it back");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(kept[0], page("9-reopened"), 6, "the drawing is as it was left");
        });
        end();
    }

    private static boolean near(double a, double b, double by) { return Math.abs(a - b) <= by; }

    /** The photo's width for a height of 1, from its first and last quarter. */
    private static double shape(double[] first, double[] last, Bitmap b) {
        return (last[2] - first[0]) * b.getWidth() / ((last[3] - first[1]) * b.getHeight());
    }
}