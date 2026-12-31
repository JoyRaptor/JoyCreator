package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** A drawing of painted layers (a see-through one, one in Multiply with a piece rubbed out, a hidden one), left right after its last stroke, opened again and exported: the same picture each time. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkKeptTest extends JoyBrushWalkHand {
    /** The rubbed place, the hidden band's, the last stroke's. */
    private static final double[] GAP = {.5, .5}, HIDDEN = {.3, .62}, LAST = {.5, .74};

    @Test
    public void whatIsKeptAndExportedIsTheCanvas() throws Exception {
        newDrawingWithFolder("jb-walk-kept");
        int[][] page = new int[4][];
        int[] ground = new int[3];
        step("a page of colour, and a see-through band", () -> {
            gradient();
            page[0] = page("1-ground");
            ground[0] = at("1-ground", GAP)[0]; ground[1] = at("1-ground", HIDDEN)[0]; ground[2] = at("1-ground", LAST)[0];
            addLayer();
            broad();
            colour(ROSE);
            band(.2, .35, .8, .35);
            opacity(.5);
        });
        step("paint in Multiply, a piece of it rubbed out", () -> {
            addLayer();
            makesLines(false);
            colour(SEA);
            band(.2, .5, .8, .5);
            options();
            press("Blend: ");
            act(() -> press("Blend mode Multiply"));
            layers(false);
            page[1] = page("2-multiply");
            is(at("2-multiply", GAP)[0], times(SEA, ground[0]), 8, "the blue band darkens the page as Multiply does");
            eraser();
            band(.5, .44, .5, .56);
            page("3-rubbed");
            is(at("3-rubbed", GAP)[0], ground[0], 6, "where it is rubbed the page shows");
        });
        step("a hidden band", () -> {
            addLayer();
            brush();
            colour(SUN);
            band(.2, .62, .8, .62);
            act(() -> option("=Hide"));
            layers(false);
            page[2] = page("4-hidden");
            is(at("4-hidden", HIDDEN)[0], ground[1], 6, "the hidden band does not show");
        });
        step("one more stroke, and left at once", () -> {
            addLayer();
            colour(LEAF);
            doc(.3, .74); doc(.7, .74);                                                     // (where the stroke goes, read before the drawing is opened anew)
            path(20, 0, .3, .74, .7, .74);
            leaveAndReopen();
            page[3] = page("5-reopened");
            is(at("5-reopened", LAST)[0], LEAF, 8, "the last stroke is there");
            is(at("5-reopened", HIDDEN)[0], ground[1], 6, "the hidden band is still hidden");
            is(at("5-reopened", GAP)[0], ground[0], 6, "the rubbed place is still open");
            check(names().size() == 5, "with its five layers: " + names());
            onlyAlong(page[2], page[3], .3, .74, .7, .74, BROAD / 2.0 + 14, "all the rest is as it was left");
            canvasShows = page[3];
        });
        everyKind();
        step("opened a second time", () -> {
            leaveAndReopen();
            same(page[3], page("6-reopened"), 6, "exporting changed nothing");
        });
        end();
    }

    private static int times(int a, int b) {
        int c = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) c |= Math.round((a >> s & 255) * (b >> s & 255) / 255f) << s;
        return c;
    }
}
