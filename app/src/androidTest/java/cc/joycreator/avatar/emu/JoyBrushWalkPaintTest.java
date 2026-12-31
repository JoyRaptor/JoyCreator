package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Three layers of paint across each other: the brush paints on the layer in hand and nowhere else, and the eraser takes from it and from no other. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkPaintTest extends JoyBrushWalkHand {
    /** Down the page on the lowest layer; across it on the middle and the top one; later a second one down the page on the lowest. */
    private static final double LEFT = .35, RIGHT = .65, MIDDLE = .35, TOP = .62, FREE = .485;

    /** Left of the middle band, left of the top one, left of the free row; the same right. */
    private static final double[] SIX = {LEFT, MIDDLE, LEFT, TOP, LEFT, FREE, RIGHT, MIDDLE, RIGHT, TOP, RIGHT, FREE};

    private void six(String shot, String what, int... want) throws Exception {
        int[] is = at(shot, SIX);
        String[] where = {"left, middle band", "left, top band", "left, free row", "right, middle band", "right, top band", "right, free row"};
        for (int i = 0; i < 6; i++) is(is[i], want[i], 8, what + ": " + where[i]);
    }

    @Test
    public void paintAndEraserKeepToTheirLayer() throws Exception {
        newDrawingWithFolder("jb-walk-paint");
        int[][] page = new int[5][];
        step("a band on each of three layers", () -> {
            broad();
            colour(ROSE);
            band(LEFT, .25, LEFT, .75);
            addLayer();
            makesLines(false);
            colour(LEAF);
            band(.2, MIDDLE, .8, MIDDLE);
            addLayer();
            colour(SEA);
            band(.2, TOP, .8, TOP);
            page[0] = page("1-three");
            check(names().size() == 3 && inHand() == 2, "three layers, the last one in hand: " + layersSaid());
            six("1-three", "three bands", LEAF, SEA, ROSE, LEAF, SEA, PAPER);
        });
        step("the eraser on the middle layer, across all three bands", () -> {
            onLayer(1);
            eraser();
            band(LEFT, .28, LEFT, .7);
            page[1] = page("2-rubbed-middle");
            six("2-rubbed-middle", "only the middle band is rubbed out", ROSE, SEA, ROSE, LEAF, SEA, PAPER);
            onlyAlong(page[0], page[1], LEFT, .28, LEFT, .7, 40, "the eraser takes nothing beside its way");
            undo();
            same(page[0], page("3-undone"), 4, "one Undo gives the paint back");
            redo();
            same(page[1], page("4-redone"), 4, "one Redo takes it again");
        });
        step("the brush on the lowest layer, under the other two", () -> {
            onLayer(0);
            brush();
            colour(SUN);
            band(RIGHT, .25, RIGHT, .75);
            page[2] = page("5-painted-lowest");
            six("5-painted-lowest", "the new band lies under the other layers", ROSE, SEA, ROSE, LEAF, SEA, SUN);
            onlyAlong(page[1], page[2], RIGHT, .25, RIGHT, .75, BROAD / 2.0 + 14, "the brush leaves nothing beside its way");
        });
        step("the eraser on the lowest layer", () -> {
            eraser();
            band(.25, FREE, .75, FREE);
            page[3] = page("6-rubbed-lowest");
            six("6-rubbed-lowest", "both bands of the lowest layer are cut", ROSE, SEA, PAPER, LEAF, SEA, PAPER);
            band(.25, TOP, .75, TOP);
            same(page[3], page("7-rubbed-under"), 6, "rubbed under the top band, the page looks the same");
        });
        step("the other two layers hidden", () -> {
            for (int i = 1; i < 3; i++) { pick(i); act(() -> option("=Hide")); }
            layers(false);
            page("8-lowest-alone");
            six("8-lowest-alone", "the lowest layer alone", ROSE, PAPER, PAPER, SUN, PAPER, PAPER);
            for (int i = 1; i < 3; i++) { pick(i); act(() -> option("=Show")); }
            layers(false);
            page[4] = page("9-shown");
            same(page[3], page[4], 6, "shown again, the page is as it was");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[4], page("10-reopened"), 6, "the drawing is as it was left");
            check(names().size() == 3, "with its three layers: " + names());
        });
        step("exported", () -> exported("11-canvas"));
        end();
    }
}
