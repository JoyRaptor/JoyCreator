package cc.joycreator.avatar.emu;

import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * Earlier versions: a drawing of three layers taken back to how it was at first, which puts aside what stood there; that is brought
 * back whole from the same list, kept after leaving, painted on, undone and exported.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkVersionsTest extends JoyBrushWalkHand {
    private static final double[] FIRST = {.5, .35}, SECOND = {.5, .5}, HIDDEN = {.5, .62}, LATER = {.5, .74};

    /** The rows of the list of earlier versions, the newest first; the list is open. */
    private List<View> versions() {
        joybot("Files");
        press("Earlier versions…");
        List<View> rows = new ArrayList<>();
        until(15_000, () -> {
            rows.clear();
            seen(v -> { if (String.valueOf(v.getContentDescription()).startsWith("Go back to the drawing as it was")) rows.add(0, v); return false; });
            return !rows.isEmpty();
        });
        if (rows.isEmpty()) throw new AssertionError("the list of earlier versions is empty");
        log.append(rows.size()).append(" earlier versions\n");
        return rows;
    }

    private void goBackTo(View row) {
        act(() -> Emu.tap(row));
        Emu.sleep(5000);
        still();
    }

    @Test
    public void whatStoodThereComesBackWhole() throws Exception {
        newDrawingWithFolder("jb-walk-versions");
        int[][] page = new int[3][];                                                        // the first band, all of it, gone back
        List<?>[] names = new List<?>[1];
        step("one band, kept", () -> {
            broad();
            makesLines(false);
            colour(ROSE);
            band(.2, FIRST[1], .8, FIRST[1]);
            page[0] = page("1-first");
            is(at("1-first", FIRST)[0], ROSE, 8, "the first band");
            leaveAndReopen();
        });
        step("a band in Multiply over it, and a hidden one", () -> {
            addLayer();
            brush();
            colour(SEA);
            band(.5, .3, .5, .55);
            options();
            press("Blend: ");
            act(() -> press("Blend mode Multiply"));
            layers(false);
            addLayer();
            colour(SUN);
            band(.2, HIDDEN[1], .8, HIDDEN[1]);
            act(() -> option("=Hide"));
            layers(false);
            page[1] = page("2-all");
            names[0] = names();
            is(at("2-all", SECOND)[0], SEA, 8, "the second band on the paper");
            is(at("2-all", HIDDEN)[0], PAPER, 8, "the hidden one does not show");
        });
        step("back to the oldest version", () -> {
            List<View> rows = versions();
            shot("3-list");
            goBackTo(rows.get(rows.size() - 1));
            page[2] = page("4-gone-back");
            int first = at("4-gone-back", FIRST)[0];
            log.append(String.format(java.util.Locale.ROOT, "the oldest version has #%06X where the first band goes\n", first & 0xFFFFFF));
            check(apart(first, ROSE) <= 8 || apart(first, PAPER) <= 8, "the drawing is as it was before the second band");
            is(at("4-gone-back", SECOND)[0], PAPER, 8, "the second band is not there");
            check(names().size() < names[0].size(), "nor its layers: " + names());
        });
        step("and back again to what stood there", () -> {
            goBackTo(versions().get(0));
            same(page[1], page("5-back-again"), 6, "all of it is there again");
            check(names().equals(names[0]), "with its layers: " + names());
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[1], page("6-reopened"), 6, "the drawing is as it was left");
            check(names().equals(names[0]), "with its layers: " + names());
            pick(names().size() - 1);
            act(() -> option("=Show"));
            layers(false);
            page("7-shown");
            is(at("7-shown", HIDDEN)[0], SUN, 8, "the hidden band is whole");
            undo();
            same(page[1], page("8-hidden-again"), 6, "one Undo hides it again");
        });
        step("painted on, undone and done again", () -> {
            addLayer();
            brush();
            colour(LEAF);
            band(.2, LATER[1], .8, LATER[1]);
            int[] more = page("9-more");
            is(at("9-more", LATER)[0], LEAF, 8, "a new band goes on it");
            undo();
            same(page[1], page("10-undo"), 6, "one Undo takes only that away");
            redo();
            same(more, page("11-redo"), 6, "one Redo brings it back");
        });
        step("exported", () -> exported("12-canvas"));
        end();
    }
}
