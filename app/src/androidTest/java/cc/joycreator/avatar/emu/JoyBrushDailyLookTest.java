package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/** Words in a TitleScreen look over a photo, changed to another look, undone, redone, and as they were when the drawing is opened again. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyLookTest extends JoyBrushLooks {
    @Test
    public void wordsInALookOverAPhoto() throws Exception {
        newDrawing("jb-daily-look");
        int[][] page = new int[3][], fine = new int[3][];                                   // the photo, the first look, the second
        String[] left = new String[1];
        step("words in a look over a photo", () -> {
            aPhoto();
            letGo();
            page[0] = page("1-photo"); fine[0] = fine("1-photo");
            press("Text: type words");
            type("Joy");
            place("Gold Crown", "Place", "2-look");
            check(seen("Done: let go of the selection") != null, "the words lie selected on the page");
            letGo();
            page[1] = page("4-gold"); fine[1] = fine("4-gold");
            dressed(fine[0], fine[1], "Gold Crown");
        });
        step("another look", () -> {
            press("Text: type words");
            check(Emu.find("Change the words", 15_000) != null, "T offers to change the words");
            place("Chrome '84", "Change", "5-change");
            if (seen("Done: let go of the selection") != null) letGo();
            page[2] = page("7-chrome"); fine[2] = fine("7-chrome");
            dressed(fine[0], fine[2], "Chrome '84");
            double[] d = differ(fine[1], fine[2], 24);
            check(d[0] > .003, String.format(Locale.ROOT, "it is another look than the first (%.1f%% of the page changed)", d[0] * 100));
        });
        step("undone and done again", () -> {
            undo();
            page("8-undo-look");
            same(fine[1], fine("8-undo-look"), 12, "one Undo brings the first look back");
            undo();
            page("9-undo-words");
            same(fine[0], fine("9-undo-words"), 12, "one more leaves the photo alone");
            redo(); redo();
            page("10-redone");
            same(fine[2], fine("10-redone"), 12, "two Redos bring the second look back");
        });
        step("left and opened again", () -> {
            left[0] = kept();
            leaveAndReopen();
            page("11-reopened");
            same(fine[2], fine("11-reopened"), 12, "the look is as it was left");
            check(left[0].equals(kept()), "the words and their look are kept: left " + left[0].trim().replace("\n", ", ") + "; opened " + kept().trim().replace("\n", ", "));
            check(offersChange("Joy", "12-change"), "with the words' layer picked, T changes the words");
        });
        end();
    }
}
