package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * Editable lines: two grouped, moved, picked up again by a tap on one of them, a third deleted, all of it undone and done again; the
 * drawing left and opened again, and the group cut out of it and pasted into another drawing, where it is exported.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkLinesTest extends JoyBrushWalkHand {
    private static final double HIGH = .33, LOW = .39, DOWN = .29;
    /** Places of the rose line, the yellow one, the green one; where the first two are put; where nothing ever is. */
    private static final double[] OLD = {.4, HIGH, .6, HIGH, .42, LOW}, NEW = {.4, HIGH + DOWN, .6, HIGH + DOWN, .42, LOW + DOWN}, GREEN = {.25, .5, .5, .5, .75, .5};
    private static final int[] MARKS = {ROSE, ROSE, SUN}, PAPERS = {PAPER, PAPER, PAPER}, LEAVES = {LEAF, LEAF, LEAF};

    private void all(String shot, double[] places, int[] want, String what) throws Exception {
        int[] is = at(shot, places);
        for (int i = 0; i < is.length; i++) is(is[i], want[i], 8, what + ", place " + (i + 1));
    }

    private boolean held() { return seen("Done: let go of the selection") != null; }

    /** Select does this until it holds something. */
    private void until(Runnable picks, String what) {
        for (int i = 0; i < 3 && !held(); i++) { picks.run(); until(15_000, this::held); }
        if (!held()) throw new AssertionError(what + " picks nothing up");
        still();
    }

    private void loop(double x0, double y0, double x1, double y1) { until(() -> path(10, 0, x0, y0, x1, y0, x1, y1, x0, y1, x0, y0 + .004), "the loop"); }

    private void tap(double x, double y) { until(() -> path(1, 40, x, y, x, y), "the tap"); }

    /** One row of the selection's More. */
    private void more(String row) { press("More actions for the selected"); press(row); Emu.sleep(2500); }

    /** How many editable lines the layer in hand has. */
    private int lines() throws Exception { return ((List<?>) call(call(get(jb, "selection"), "getTool"), "benchActiveLines")).size(); }

    @Test
    public void groupedMovedCutAndPastedElsewhere() throws Exception {
        newDrawingWithFolder("jb-walk-lines");
        List<int[]> pages = new ArrayList<>();                                              // as drawn, moved, moved back, one deleted
        step("three lines", () -> {
            broad();
            makesLines(true);
            colour(LEAF);
            band(.2, .5, .8, .5);
            colour(ROSE);
            band(.35, HIGH, .65, HIGH);
            colour(SUN);
            band(.35, LOW, .5, LOW);
            pages.add(page("1-drawn"));
            all("1-drawn", OLD, MARKS, "the two marks");
            check(lines() == 3, "the layer has three editable lines: " + lines());
        });
        step("two of them grouped and moved", () -> {
            press("Select — ");
            loop(.24, .26, .76, .45);
            more("=Group");
            shot("2-grouped");
            act(() -> drag(.42, HIGH, .42, HIGH + DOWN));
            letGo();
            pages.add(page("3-moved"));
            all("3-moved", NEW, MARKS, "the marks lie where they were put");
            all("3-moved", OLD, PAPERS, "nothing is left where they were");
            all("3-moved", GREEN, LEAVES, "the green line is untouched");
        });
        step("a tap on one of them picks up both", () -> {
            tap(.6, HIGH + DOWN);
            shot("4-tapped");
            act(() -> drag(.6, HIGH + DOWN, .6, HIGH));
            letGo();
            pages.add(page("5-moved-back"));
            all("5-moved-back", OLD, MARKS, "both are back in their first place");
            all("5-moved-back", NEW, PAPERS, "and nowhere else");
        });
        step("the third one deleted", () -> {
            tap(.25, .5);
            act(() -> press("=Delete"));
            pages.add(page("6-deleted"));
            all("6-deleted", GREEN, PAPERS, "the green line is gone");
            all("6-deleted", OLD, MARKS, "the two marks are not");
            check(lines() == 2, "two editable lines are left: " + lines());
        });
        step("undone and done again", () -> {
            undo();
            if (held()) letGo();                                                            // (Undo brings a deleted line back picked up)
            same(pages.get(2), page("7-undo"), 6, "one Undo brings the green line back");
            undo();
            if (held()) letGo();
            same(pages.get(1), page("8-undo"), 6, "one more the second move back");
            undo();
            if (held()) letGo();
            same(pages.get(0), page("9-undo"), 6, "one more the first move");
            check(lines() == 3, "all three are editable lines: " + lines());
            for (int i = 1; i <= 3; i++) {
                redo();
                if (held()) letGo();
                same(pages.get(i), page((9 + i) + "-redo"), 6, "Redo " + i + " does it again");
            }
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(pages.get(3), page("13-reopened"), 6, "the drawing is as it was left");
            check(lines() == 2, "with its two editable lines: " + lines());
        });
        step("the group cut out of it", () -> {
            press("Select — ");
            tap(.6, HIGH);
            more("Cut: copy the selected lines");
            until(20_000, () -> !held());
            still();
            page("14-cut");
            all("14-cut", OLD, PAPERS, "both lines are gone");
            check(lines() == 0, "no line is left: " + lines());
        });
        step("and pasted into another drawing", () -> {
            jb.finish();
            until(30_000, jb::isDestroyed);
            drawing = DrawingLibrary.create(app);
            openIt();
            press("Select — ");
            press("Select — ");
            shot("15-select-settings");
            act(() -> press("Paste the copied editable lines"));
            if (seen("Select every editable line") != null) { back(); Emu.sleep(1500); }
            shot("16-pasted");
            if (held()) letGo();
            pages.add(page("17-pasted"));
            all("17-pasted", OLD, MARKS, "the marks lie where they lay in the first drawing");
            check(lines() == 2, "as two editable lines: " + lines());
            leaveAndReopen();
            same(pages.get(4), page("18-reopened"), 6, "the second drawing is as it was left");
            check(lines() == 2, "its lines are still editable: " + lines());
        });
        step("exported", () -> exported("19-canvas"));
        end();
    }
}
