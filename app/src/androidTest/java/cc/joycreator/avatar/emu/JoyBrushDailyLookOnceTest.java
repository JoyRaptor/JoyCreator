package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Words in a TitleScreen look, placed and changed with one press each on a phone that has drawn no look yet; undone, redone and kept. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyLookOnceTest extends JoyBrushLooks {
    @Test
    public void aLookIsPlacedWithOnePress() throws Exception {
        newDrawing("jb-daily-look-once");
        int[][] fine = new int[3][];                                                        // the empty page, the first look, the second
        String[] left = new String[1];
        step("one press of Place", () -> {
            fine[0] = fine("1-empty");
            press("Text: type words");
            type("Joy");
            placeOnce("Gold Crown", "Place", "2-place");
            fine[1] = fine("3-gold");
            dressed(fine[0], fine[1], "Gold Crown");
        });
        step("one press of Change", () -> {
            press("Text: type words");
            check(Emu.find("Change the words", 15_000) != null, "T offers to change the words");
            placeOnce("Chrome '84", "Change", "4-change");
            fine[2] = fine("5-chrome");
            dressed(fine[0], fine[2], "Chrome '84");
            check(looksKept().contains("chrome-84"), "the layer keeps the new look: " + looksKept());
        });
        step("undone and done again", () -> {
            undo();
            same(fine[1], fine("6-undone"), 12, "one Undo brings the first look back");
            redo();
            same(fine[2], fine("7-redone"), 12, "one Redo the second");
        });
        step("left and opened again", () -> {
            left[0] = kept();
            leaveAndReopen();
            same(fine[2], fine("8-reopened"), 12, "the look is as it was left");
            check(left[0].equals(kept()), "the words and their look are kept");
        });
        end();
    }
}
