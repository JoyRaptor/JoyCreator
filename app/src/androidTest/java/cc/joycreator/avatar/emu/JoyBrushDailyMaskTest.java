package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/** A mask painted on a layer over a photo: the photo shows where the finger went and nowhere else, and the layer's paint is all still there. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyMaskTest extends JoyBrushDaily {
    private static final double ROW = .42;

    /** The page's places on the finger's line. */
    private int[] line(String shot) throws Exception {
        android.graphics.Bitmap b = look(shot);
        int[] c = new int[30];
        for (int i = 0; i < c.length; i++) c[i] = around(b, (float) ((.3 + .4 * i / (c.length - 1)) * b.getWidth()), (float) (ROW * b.getHeight()));
        return c;
    }

    @Test
    public void aMaskHidesOnlyWhereItIsPainted() throws Exception {
        newDrawing("jb-daily-mask");
        int[][] page = new int[3][], line = new int[3][];                                   // the photo, the layer over it, the mask painted
        step("a photo, and a layer over it", () -> {
            aPhoto();
            letGo();
            page[0] = page("1-photo"); line[0] = line("1-photo");
            layers(true);
            press("Add a layer above");
            gradient();
            layers(false);
            page[1] = page("2-layer"); line[1] = line("2-layer");
        });
        step("a mask", () -> {
            options();
            press("Add mask");
            options();                                                                      // (what shows a mask to the person painting on it, off: the page then shows what it hides as hidden)
            press("Hidden part, faint, on");
            press("Outline, on");
            press("Done: close the layer options");
            layers(false);
            same(page[1], page("3-mask-new"), 3, "a new mask changes nothing");
            press("Brush — ");
            act(() -> drag(.25, ROW, .75, ROW));
            page[2] = page("4-mask-painted"); line[2] = line("4-mask-painted");
            double[] d = differ(line[0], line[2], 36);                                      // (the brush's dark is not quite black: a tenth of the layer stays)
            check(d[2] > 15 && d[0] <= .1, String.format(Locale.ROOT, "the photo shows along the finger's line (%.0f%% of %.0f places off by more than 36, the most %.0f)", d[0] * 100, d[2], d[1]));
            double[] rest = differ(page[1], page[2], 6);
            check(rest[0] < .08, String.format(Locale.ROOT, "and the layer everywhere else (%.1f%% of the page changed)", rest[0] * 100));
        });
        step("undone and done again", () -> {
            undo();
            same(page[1], page("5-undone"), 4, "one Undo gives the layer back whole");
            redo();
            same(page[2], page("6-redone"), 4, "and one Redo the mask");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[2], page("7-reopened"), 6, "the drawing is as it was left");
            same(line[2], line("7-reopened"), 6, "the finger's line too");
        });
        step("the mask taken off", () -> {
            options();
            press("Delete mask");
            layers(false);
            same(page[1], page("8-no-mask"), 6, "the layer's paint was only hidden: all of it is back");
        });
        end();
    }
}