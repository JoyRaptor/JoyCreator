package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * The bucket goes by what a person sees: a band that crosses a closed box stops it while the band shows, and no longer once a mask hides
 * that band, or the band is clipped to a layer that has nothing there.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkBucketTest extends JoyBrushWalkHand {
    private static final double[] LEFT = {.38, .5}, MIDDLE = {.5, .5}, RIGHT = {.62, .5};
    private static final int DARK = 0xFF000000;

    private void tapped(String shot, String when, boolean stopped) throws Exception {
        onLayer(3);
        press("Paint bucket");
        act(() -> path(1, 60, LEFT[0], LEFT[1], LEFT[0], LEFT[1]));
        page(shot);
        is(at(shot, LEFT)[0], SEA, 8, when + ": the box is filled where it was tapped");
        is(at(shot, RIGHT)[0], stopped ? PAPER : SEA, 8, when + (stopped ? ": and not past the band" : ": and to its other side"));
    }

    @Test
    public void whatIsHiddenDoesNotStopIt() throws Exception {
        newDrawing("jb-walk-bucket");
        int[][] page = new int[2][];
        step("a closed box, and a band across it on a layer of its own", () -> {
            for (double[] d : new double[][]{LEFT, MIDDLE, RIGHT}) doc(d[0], d[1]);
            broad();
            makesLines(false);
            colour(ROSE);
            act(() -> path(20, 0, .3, .42, .7, .42, .7, .58, .3, .58, .3, .42, .36, .42));
            addLayer();                                                                     // empty: what the band is clipped to later
            addLayer();
            colour(SUN);
            band(.5, .4, .5, .6);
            addLayer();                                                                     // what the bucket paints on
            colour(SEA);
            page[0] = page("1-box");
            is(at("1-box", MIDDLE)[0], SUN, 8, "the band is there");
        });
        step("the band shows", () -> {
            tapped("2-stopped", "a band that shows", true);
            undo();
            same(page[0], page("3-undo"), 6, "one Undo takes the fill away");
        });
        step("a mask hides the band", () -> {
            onLayer(2);
            option("=Add mask");
            layers(false);
            brush();
            colour(DARK);
            for (double x : new double[]{.48, .5, .52}) band(x, .38, x, .62);
            page("4-hidden");
            is(at("4-hidden", MIDDLE)[0], PAPER, 8, "the band is hidden");
            onLayer(3);
            brush();
            colour(SEA);
            tapped("5-masked", "a hidden band", false);
            undo();
        });
        step("the mask deleted, and the band clipped to an empty layer", () -> {
            onLayer(2);
            option("=Delete mask");
            option("=Clip to layer below");
            layers(false);
            page[1] = page("6-clipped");
            is(at("6-clipped", MIDDLE)[0], PAPER, 8, "the band does not show");
            tapped("7-clipped", "a band clipped away", false);
            undo();
            same(page[1], page("8-undo"), 6, "one Undo takes the fill away");
        });
        end();
    }
}
