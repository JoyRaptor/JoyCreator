package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** The empty page's "Draw, or start from a photo" goes when words are painted onto it, and comes back only when an Undo empties the page. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushHintOverTest extends JoyBrushDaily {
    private boolean hint(boolean there) { return until(15_000, () -> (seen("=Draw, or start from a photo") != null) == there); }

    @Test
    public void theHintGoesWhenWordsArePainted() throws Exception {
        newDrawing("jb-hint-over");
        int[][] fine = new int[1][];
        step("words painted onto an empty page", () -> {
            check(hint(true), "an empty page says \"Draw, or start from a photo\"");
            shot("1-empty");
            press("Text: type words");
            type("Joy");
            Emu.shell("input keyevent 4");                                                   // (the keyboard lies over the tick box)
            Emu.sleep(3000);
            Emu.clickText("On: the words go on a text layer", 10_000);                      // (off: they are paint like any other)
            Emu.clickText("=Place", 10_000);
            if (!until(60_000, () -> seen("Done: let go of the selection") != null)) throw new AssertionError("the words do not lie selected");
            still();
            check(hint(false), "it is gone while the words are still picked up");
            shot("2-picked-up");
            letGo();
            check(hint(false), "and when they are let go");
            fine[0] = fine("3-let-go");
        });
        step("undone and done again", () -> {
            undo();
            check(hint(true), "one Undo empties the page, and it says so again");
            shot("4-undone");
            redo();
            check(hint(false), "one Redo brings the words back without it");
            same(fine[0], fine("5-redone"), 12, "the words as they were");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            check(hint(false), "nothing lies over the words");
            same(fine[0], fine("6-reopened"), 12, "the page is as it was left");
        });
        end();
    }
}