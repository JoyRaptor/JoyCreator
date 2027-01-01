package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * The line erasers over three editable lines that cross, with paint on the layer below: Whole lines, Trim to crossing and Part of a line
 * each take what their name says and no paint; a piece left over is picked up by itself; undone, done again, left, opened again, exported.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkErasersTest extends JoyBrushWalkHand {
    private static final double ROW1 = .33, ROW2 = .42, PAINT = .62;
    /** Left and right of the upright line on each row, the upright line between the rows, the paint. */
    private static final double[] PLACES = {.28, ROW1, .7, ROW1, .28, ROW2, .66, ROW2, .5, .375, .3, PAINT, .7, PAINT};

    private void all(String shot, String what, int... want) throws Exception {
        int[] is = at(shot, PLACES);
        for (int i = 0; i < is.length; i++) is(is[i], want[i], 8, what + ", place " + (i + 1));
    }

    private boolean held() { return seen("Done: let go of the selection") != null; }

    /** How many editable lines the layer in hand has. */
    private int lines() throws Exception { return ((List<?>) call(call(get(jb, "selection"), "getTool"), "benchActiveLines")).size(); }

    /** One of the erasers, from the drawer behind the strip's Eraser. */
    private void takes(String name, String id) throws Exception {
        eraser();
        press("Eraser — ");
        press(name + ". ");
        Emu.sleep(2000);
        check(id.equals(String.valueOf(call(call(get(jb, "tools"), "getCurrent"), "getBrushId"))), "the eraser in the hand is " + name);
        shot("eraser-" + name.toLowerCase(java.util.Locale.ROOT).replace(' ', '-'));
    }

    @Test
    public void eachTakesWhatItsNameSays() throws Exception {
        newDrawingWithFolder("jb-walk-erasers");
        List<int[]> pages = new ArrayList<>();                                              // as drawn, trimmed, a part gone, the piece deleted
        step("paint, and three lines over it", () -> {
            broad();
            makesLines(false);
            colour(LEAF);
            band(.2, PAINT, .8, PAINT);
            addLayer();
            makesLines(true);
            colour(ROSE);
            band(.2, ROW1, .8, ROW1);
            colour(SUN);
            band(.2, ROW2, .8, ROW2);
            colour(SEA);
            band(.5, .27, .5, .55);
            pages.add(page("1-drawn"));
            all("1-drawn", "as drawn", ROSE, ROSE, SUN, SUN, SEA, LEAF, LEAF);
            check(lines() == 3, "three editable lines: " + lines());
        });
        step("Whole lines", () -> {
            takes("Whole lines", "joybrush.eraser.lines");
            band(.3, ROW2 - .03, .3, ROW2 + .03);
            page("2-whole");
            all("2-whole", "the touched line is gone from end to end, and only it", ROSE, ROSE, PAPER, PAPER, SEA, LEAF, LEAF);
            check(lines() == 2, "two lines are left: " + lines());
            undo();
            same(pages.get(0), page("3-undo"), 6, "one Undo brings it back");
            check(lines() == 3, "as a line: " + lines());
            drag(.3, PAINT - .03, .3, PAINT + .03);
            Emu.sleep(4000);
            same(pages.get(0), page("4-over-paint"), 6, "over paint alone it takes nothing");
        });
        step("Trim to crossing", () -> {
            takes("Trim to crossing", "joybrush.eraser.trim");
            band(.3, ROW1 - .03, .3, ROW1 + .03);
            pages.add(page("5-trimmed"));
            all("5-trimmed", "the line is gone as far as the one that crosses it", PAPER, ROSE, SUN, SUN, SEA, LEAF, LEAF);
            check(lines() == 3, "still three lines: " + lines());
        });
        step("Part of a line", () -> {
            takes("Part of a line", "joybrush.eraser.part");
            band(.58, ROW2, .74, ROW2);
            pages.add(page("6-part"));
            all("6-part", "only what the eraser went over is gone", PAPER, ROSE, SUN, PAPER, SEA, LEAF, LEAF);
            is(at("6-part", .79, ROW2)[0], SUN, 8, "the end beyond it stands");
            check(lines() == 4, "the line is two now, four in all: " + lines());
        });
        step("the piece left over is a line of its own", () -> {
            press("Select — ");
            for (int i = 0; i < 3 && !held(); i++) { path(1, 40, .79, ROW2, .79, ROW2); until(15_000, this::held); }
            check(held(), "a tap picks it up");
            shot("7-picked");
            act(() -> press("=Delete"));
            pages.add(page("8-piece-deleted"));
            is(at("8-piece-deleted", .79, ROW2)[0], PAPER, 8, "the piece is gone");
            all("8-piece-deleted", "and nothing else", PAPER, ROSE, SUN, PAPER, SEA, LEAF, LEAF);
        });
        step("undone and done again", () -> {
            for (int i = 2; i >= 0; i--) {
                undo();
                if (held()) letGo();
                same(pages.get(i), page((11 - i) + "-undo"), 6, "Undo brings back step " + (i + 1));
            }
            check(lines() == 3, "three whole lines again: " + lines());
            for (int i = 1; i <= 3; i++) {
                redo();
                if (held()) letGo();
                same(pages.get(i), page((11 + i) + "-redo"), 6, "Redo does step " + (i + 1) + " again");
            }
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(pages.get(3), page("15-reopened"), 6, "the drawing is as it was left");
            check(lines() == 3, "with its three lines: " + lines());
        });
        step("exported", () -> exported("16-canvas"));
        end();
    }
}
