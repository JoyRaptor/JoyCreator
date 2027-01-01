package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * A layer clipped to one with a mask, over a full page, with a hidden layer on top: left and opened again, in every kind of file,
 * the masked layer copied and frozen, all of it flattened, and undone again.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkMaskTest extends JoyBrushWalkHand {
    /** The band of the masked layer: whole at its left, behind the mask in its middle; the clipped band over it, and beside it; the hidden one. */
    private static final double[] BAND = {.25, .45}, MASKED = {.5, .45}, CLIPPED = {.7, .45}, BESIDE = {.7, .6}, HIDDEN = {.5, .72};
    private static final int DARK = 0xFF000000;

    private int ground(double[] at) throws Exception { return at("1-ground", at)[0]; }

    private void stack(String shot, String when) throws Exception {
        is(at(shot, BAND)[0], ROSE, 8, when + ": the rose band");
        is(at(shot, MASKED)[0], ground(MASKED), 8, when + ": its middle is behind the mask");
        is(at(shot, CLIPPED)[0], SEA, 8, when + ": the blue band on the rose one");
        is(at(shot, BESIDE)[0], ground(BESIDE), 8, when + ": and nowhere beside it");
        is(at(shot, HIDDEN)[0], ground(HIDDEN), 8, when + ": the hidden band does not show");
    }

    @Test
    public void maskedClippedHiddenAndFlattened() throws Exception {
        newDrawingWithFolder("jb-walk-mask");
        int[][] page = new int[3][];                                                        // the stack, with the copy, flattened
        List<?>[] names = new List<?>[2];
        step("a page of colour and a band", () -> {
            gradient();
            page("1-ground");
            for (double[] d : new double[][]{BAND, MASKED, CLIPPED, BESIDE, HIDDEN}) doc(d[0], d[1]);
            addLayer();
            broad();
            colour(ROSE);
            band(.2, .45, .8, .45);
        });
        step("a mask over its middle", () -> {
            option("=Add mask");
            layers(false);
            brush();
            colour(DARK);
            band(.5, .38, .5, .52);
            page("2-masked");
            is(at("2-masked", MASKED)[0], ground(MASKED), 8, "dark paint on the mask hides the band there");
            is(at("2-masked", BAND)[0], ROSE, 8, "and nowhere else");
            undo();
            page("3-undo");
            is(at("3-undo", MASKED)[0], ROSE, 8, "one Undo shows the band again");
            redo();
            page("4-redo");
            is(at("4-redo", MASKED)[0], ground(MASKED), 8, "one Redo hides it");
        });
        step("a band clipped to it", () -> {
            addLayer();
            brush();
            colour(SEA);
            band(.7, .3, .7, .65);
            act(() -> option("=Clip to layer below"));
            layers(false);
        });
        step("a hidden band on top", () -> {
            addLayer();
            colour(SUN);
            band(.2, .72, .8, .72);
            act(() -> option("=Hide"));
            layers(false);
            page[0] = page("5-stack");
            names[0] = names();
            stack("5-stack", "as painted");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[0], page("6-reopened"), 6, "the drawing is as it was left");
            stack("6-reopened", "opened again");
            check(names().equals(names[0]), "with its layers: " + names());
            canvasShows = page[0];
        });
        everyKind();
        step("the masked layer copied and frozen", () -> {
            onLayer(1);
            option("=Duplicate");
            layers(false);
            page[1] = page("7-copied");
            is(at("7-copied", MASKED)[0], ground(MASKED), 8, "the copy has the mask too");
            is(at("7-copied", CLIPPED)[0], ROSE, 8, "the copy lies over the layer and what is clipped to it");
            check(names().size() == names[0].size() + 1, "there is one layer more: " + names());
            names[1] = names();
            option("=Freeze layer");
            layers(false);
            same(page[1], page("8-frozen"), 6, "freezing changes nothing to see");
        });
        step("everything flattened", () -> {
            option("=Flatten");
            boolean asks = Emu.find("Some layers are hidden", 5000) != null;
            shot("9-flatten");
            check(asks, "it asks what becomes of the hidden layer");
            if (asks) { Emu.clickText("Keep hidden layers", 5000); Emu.sleep(5000); }
            layers(false);
            still();
            page[2] = page("10-flat");
            same(page[1], page[2], 6, "the picture is the same");
            check(names().size() == 2, "one layer, and the hidden one: " + names());
        });
        step("undone and done again", () -> {
            undo();
            same(page[1], page("11-undo"), 6, "one Undo brings the layers back, the same picture");
            check(names().equals(names[1]), "all of them: " + names());
            redo();
            same(page[2], page("12-redo"), 6, "one Redo flattens them again");
            check(names().size() == 2, "to two: " + names());
        });
        step("the hidden layer shown after it was opened again", () -> {
            leaveAndReopen();
            same(page[2], page("13-reopened"), 6, "the flat drawing is as it was left");
            onLayer(names().size() - 1);
            act(() -> option("=Show"));
            layers(false);
            page("14-shown");
            is(at("14-shown", HIDDEN)[0], SUN, 8, "the hidden band is still whole");
        });
        step("a flat picture again", () -> {                                                // (the export before was the layered file, and that is remembered)
            joybot("Files");
            press("Export…");
            press("○  Flat picture");
            for (int i = 0; i < 2 && seen("Choose a format") != null; i++) { back(); Emu.sleep(2000); }
        });
        step("exported", () -> exported("15-canvas"));
        end();
    }
}
