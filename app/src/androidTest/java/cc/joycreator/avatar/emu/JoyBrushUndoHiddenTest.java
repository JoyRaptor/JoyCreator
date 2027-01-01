package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * JB-undohidden: a hidden layer that Undo or Redo brings back is hidden, as it was when it went: deleted, dropped by Flatten, or a copy.
 * A layer that never went keeps how it stands now, since Hide is no undo step.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushUndoHiddenTest extends JoyBrushWalkHand {
    /** A band for each of the four layers, and one more stroke. */
    private static final double[] ROWS = {.3, .4, .5, .6}, MORE = {.5, .7};
    private static final int[] INKS = {ROSE, SEA, LEAF, SUN};

    /** Which layers are shown, from the bottom. */
    private List<Boolean> shown() throws Exception {
        List<Boolean> s = new ArrayList<>();
        for (Object l : (Iterable<?>) call(call(get(jb, "canvas"), "getLayers"), "getLayers")) s.add((Boolean) call(l, "getVisible"));
        return s;
    }

    private void stands(String shot, int[] was, String when, Boolean... want) throws Exception {
        layers(false);
        int[] now = page(shot);
        check(shown().equals(Arrays.asList(want)), when + ": shown " + shown() + ", wanted " + Arrays.asList(want));
        same(was, now, 6, when + ": the picture");
    }

    @Test
    public void whatComesBackIsHiddenAsItWas() throws Exception {
        newDrawing("jb-undo-hidden");
        int[][] page = new int[1][];
        step("four layers with a band each", () -> {
            broad();
            makesLines(false);
            for (int i = 0; i < 4; i++) {
                if (i > 0) addLayer();
                colour(INKS[i]);
                band(.3, ROWS[i], .7, ROWS[i]);
            }
        });
        step("a layer hidden, and an older stroke undone", () -> {
            band(.3, MORE[1], .7, MORE[1]);                                                 // on the top layer
            onLayer(1);
            option("=Hide");
            layers(false);
            undo();
            page("1-older");
            is(at("1-older", .5, MORE[1])[0], PAPER, 8, "the stroke is undone");
            is(at("1-older", .5, ROWS[1])[0], PAPER, 8, "and the layer hidden since stays hidden");
            check(shown().equals(Arrays.asList(true, false, true, true)), "only that one is hidden: " + shown());
            onLayer(3);
            option("=Hide");
            layers(false);
            page[0] = page("2-two-hidden");
        });
        step("a hidden layer deleted, and undone", () -> {
            onLayer(1);
            option("=Delete layer");
            undo();
            stands("3-deleted-undone", page[0], "Undo of Delete", true, false, true, false);
        });
        step("three deleted one after another, and undone", () -> {
            for (int i = 3; i >= 1; i--) {
                onLayer(i);
                option("=Delete layer");
                layers(false);
            }
            check(names().size() == 1, "one is left: " + names());
            for (int i = 0; i < 3; i++) undo();
            stands("4-three-undone", page[0], "three Undos", true, false, true, false);
        });
        step("a hidden layer copied, undone and done again", () -> {
            onLayer(1);
            option("=Duplicate");
            layers(false);
            List<Boolean> copied = shown();
            check(copied.equals(Arrays.asList(true, false, false, true, false)), "the copy is hidden too: " + copied);
            undo();
            redo();
            stands("5-copy-redone", page[0], "Redo of Duplicate", true, false, false, true, false);
            undo();
        });
        step("flattened without the hidden ones, and undone", () -> {
            onLayer(0);
            option("=Flatten");
            check(Emu.find("Discard hidden layers", 10_000) != null, "it asks what becomes of the hidden layers");
            Emu.clickText("Discard hidden layers", 5000);
            Emu.sleep(5000);
            layers(false);
            check(names().size() == 1, "one is left: " + names());
            undo();
            stands("6-flat-undone", page[0], "Undo of Flatten", true, false, true, false);
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            stands("7-reopened", page[0], "opened again", true, false, true, false);
        });
        end();
    }
}