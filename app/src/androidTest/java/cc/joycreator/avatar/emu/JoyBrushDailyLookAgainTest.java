package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Words in a TitleScreen look, changed after the drawing was opened again: the new words come in the same look, undone, redone and kept. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyLookAgainTest extends JoyBrushLooks {
    @Test
    public void wordsInALookChangedAfterOpeningAgain() throws Exception {
        newDrawingWithFolder("jb-daily-look-again");
        int[][] fine = new int[3][];                                                        // the photo, the first words, the new ones
        String[] look = new String[1], left = new String[1];
        step("words in a look over a photo", () -> {
            aPhoto();
            letGo();
            fine[0] = fine("1-photo");
            press("Text: type words");
            type("Joy");
            place("Gold Crown", "Place", "2-look");
            letGo();
            fine[1] = fine("3-gold");
            dressed(fine[0], fine[1], "Gold Crown");
            look[0] = looksKept();
            check(look[0].contains("gold-crown"), "the layer keeps its look: " + look[0]);
        });
        step("opened again, and other words typed", () -> {
            leaveAndReopen();
            same(fine[1], fine("4-reopened"), 12, "the look is as it was left");
            check(offersChange("Joy", "5-offers"), "with the words' layer picked, T changes the words");
            reword("Toy", "6-change");
            fine[2] = fine("7-toy");
            dressed(fine[0], fine[2], "the new words");
            check(kept().contains("words=Toy") && !kept().contains("words=Joy"), "the layer keeps the new words: " + kept().trim().replace("\n", ", "));
            check(look[0].equals(looksKept()), "in the look they were in: " + look[0] + ", now " + looksKept());
            check(differ(fine[1], fine[2], 24)[0] > .002, "and the page shows other words");
        });
        step("undone and done again", () -> {
            undo();
            same(fine[1], fine("8-undone"), 12, "one Undo brings the old words back");
            redo();
            same(fine[2], fine("9-redone"), 12, "one Redo the new ones");
        });
        step("left and opened once more", () -> {
            left[0] = kept();
            leaveAndReopen();
            same(fine[2], fine("10-reopened"), 12, "the new words are as they were left");
            check(left[0].equals(kept()), "and are kept, with their look");
        });
        step("exported", () -> exported("11-canvas"));
        end();
    }
}
