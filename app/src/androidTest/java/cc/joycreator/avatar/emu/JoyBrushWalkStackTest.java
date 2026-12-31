package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/** Three layers that cross in one place: dragged into another order, one made see-through, then merged with the one below; each step with Undo and Redo. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkStackTest extends JoyBrushWalkHand {
    /** Where all three cross, and a place each has for itself: the rose, the leaf, the sea one. */
    private static final double[] FOUR = {.5, .45, .25, .45, .5, .7, .3, .29};

    private void four(String shot, String what, int cross, int rose) throws Exception {
        int[] is = at(shot, FOUR);
        is(is[0], cross, 8, what + ": where all cross");
        is(is[1], rose, 8, what + ": the rose band alone");
        is(is[2], LEAF, 8, what + ": the green band alone");
        is(is[3], SEA, 8, what + ": the blue band alone");
    }

    @Test
    public void orderOpacityAndMerge() throws Exception {
        newDrawingWithFolder("jb-walk-stack");
        int[][] page = new int[5][];                                                        // as painted, blue lowest, rose on top, see-through, merged
        List<?>[] names = new List<?>[3];
        double[] half = new double[1];
        step("three bands across each other", () -> {
            broad();
            colour(ROSE);
            band(.2, .45, .8, .45);
            addLayer();
            colour(LEAF);
            band(.5, .25, .5, .75);
            addLayer();
            colour(SEA);
            band(.25, .25, .75, .65);
            page[0] = page("1-three");
            names[0] = names();
            four("1-three", "as painted", SEA, ROSE);
        });
        step("the top layer dragged to the bottom", () -> {
            dragLayer(2, 0);
            names[1] = names();
            check(names[1].equals(java.util.Arrays.asList(names[0].get(2), names[0].get(0), names[0].get(1))), "it is the lowest now: " + names[0] + ", then " + names[1]);
            page[1] = page("2-blue-lowest");
            four("2-blue-lowest", "blue lowest", LEAF, ROSE);
        });
        step("the rose layer dragged to the top", () -> {
            dragLayer(1, 2);
            names[2] = names();
            check(names[2].equals(java.util.Arrays.asList(names[0].get(2), names[0].get(1), names[0].get(0))), "it is the highest now: " + names[2]);
            page[2] = page("3-rose-highest");
            four("3-rose-highest", "rose highest", ROSE, ROSE);
        });
        step("the order undone and done again", () -> {
            undo();
            same(page[1], page("4-undo"), 4, "one Undo takes back the last drag");
            undo();
            same(page[0], page("5-undo"), 4, "one more the first");
            check(names().equals(names[0]), "with the old order: " + names());
            redo(); redo();
            same(page[2], page("6-redone"), 4, "two Redos bring the new order back");
            check(names().equals(names[2]), "in the column too: " + names());
        });
        step("the rose layer made see-through", () -> {
            pick(2);
            opacity(.5);
            half[0] = opacityOf(2);
            check(Math.abs(half[0] - .5) < .06, "the slider stands at about a half: " + half[0]);
            page[3] = page("7-half");
            four("7-half", "rose at a half", over(ROSE, half[0], LEAF), over(ROSE, half[0], PAPER));
            undo();
            same(page[2], page("8-undo"), 4, "one Undo makes it whole");
            redo();
            same(page[3], page("9-redo"), 4, "one Redo see-through again");
        });
        step("merged with the layer below", () -> {
            onLayer(2);
            option("=Merge down");
            boolean asks = Emu.find("This would change your picture", 3000) != null;
            shot("10-merge");
            check(!asks, "it does not say that the picture would change");
            if (asks) { Emu.clickText("=Merge anyway", 5000); Emu.sleep(4000); }
            layers(false);
            check(names().size() == 2, "there is one layer less: " + names());
            page[4] = page("11-merged");
            same(page[3], page[4], 4, "the picture is the same");
            four("11-merged", "merged", over(ROSE, half[0], LEAF), over(ROSE, half[0], PAPER));
            undo();
            check(names().equals(names[2]) && Math.abs(opacityOf(2) - half[0]) < .01, "one Undo brings the layer back, still see-through: " + names() + ", " + opacityOf(names().size() - 1));
            same(page[3], page("12-undo"), 4, "with the same picture");
            redo();
            check(names().size() == 2, "one Redo merges them again: " + names());
            same(page[3], page("13-redo"), 4, "with the same picture");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[3], page("14-reopened"), 6, "the drawing is as it was left");
            check(names().size() == 2, "with its two layers: " + names());
        });
        step("exported", () -> exported("15-canvas"));
        end();
    }
}
