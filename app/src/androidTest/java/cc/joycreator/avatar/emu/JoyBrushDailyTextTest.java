package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Words typed over a photo, changed, undone, redone, and still words after the drawing was left and opened again. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyTextTest extends JoyBrushDaily {

    private void type(String words, String button) throws Exception {
        Emu.clickText("The words to place on the drawing", 15_000);
        for (int i = 0; i < 24; i++) Emu.shell("input keyevent 67");
        Emu.shell("input text " + words);
        check(until(60_000, () -> Emu.focusedSays(words)), "\"" + words + "\" is typed");
        Emu.sleep(1000);
        shot("typed-" + words);
        Emu.clickText("=" + button, 10_000);
        Emu.sleep(5000);
    }

    /** The share of the screen's middle that is the brush's near-black. */
    private static double dark(Bitmap b) {
        int n = 0, d = 0;
        for (int y = b.getHeight() / 5; y < b.getHeight() * 85 / 100; y += 2) for (int x = b.getWidth() * 16 / 100; x < b.getWidth() * 8 / 10; x += 2, n++)
            if (apart(b.getPixel(x, y), 0xFF1B1C20) < 16) d++;
        return d / (double) n;
    }

    @Test
    public void wordsOverAPhoto() throws Exception {
        newDrawing("jb-daily-text");
        int[][] at = new int[3][];                                                          // the photo, the first words, the second
        double[] ink = new double[3];
        step("words over a photo", () -> {
            aPhoto();
            letGo();
            at[0] = page("1-photo"); ink[0] = dark(look("1-photo"));
            press("Text: type words");
            type("Joy", "Place");
            letGo();
            at[1] = page("2-words"); ink[1] = dark(look("2-words"));
            check(ink[0] < .002 && ink[1] > .004, "the words are on the photo in the brush's colour (" + ink[0] * 100 + "% of it dark before, " + ink[1] * 100 + "% now)");
        });
        step("the words changed", () -> {
            press("Text: type words");
            type("Creator", "Change");
            if (seen("Done: let go of the selection") != null) letGo();
            at[2] = page("3-changed"); ink[2] = dark(look("3-changed"));
            check(ink[2] > ink[1] * 1.3, "the longer word is there instead (" + ink[2] * 100 + "% dark)");
        });
        step("undone and done again", () -> {
            undo();
            same(at[1], page("4-undo-change"), 6, "one Undo brings the first words back");
            undo();
            same(at[0], page("5-undo-words"), 6, "one more leaves the photo alone");
            redo(); redo();
            same(at[2], page("6-redone"), 6, "two Redos bring the new words back");
        });
        step("left and opened again", () -> {
            String left = layersSaid();
            leaveAndReopen();
            same(at[2], page("7-reopened"), 6, "the drawing is as it was left");
            String again = layersSaid();
            check(left.equals(again), "the same layers, the same one in hand: left " + left + "; opened " + again);
            press("Text: type words");
            Emu.find("The words to place on the drawing", 15_000);
            boolean change = Emu.find("Change the words", 5000) != null;
            shot("8-words-again");
            check(change, "T opens the words to change them, as it did before the drawing was left");
            back();
            Emu.sleep(1000);
        });
        step("the words' own layer after that", () -> {
            if (seen("The words to place on the drawing") != null || Emu.find("=Cancel", 1000) != null) Emu.clickText("=Cancel", 3000);
            layers(true);
            press("T Creator — ");
            Emu.sleep(1500);
            log.append("layers now: ").append(layersSaid()).append('\n');
            layers(false);
            press("Text: type words");
            boolean change = Emu.find("Change the words", 15_000) != null;
            shot("9-from-its-layer");
            check(change, "with their layer picked, the words can be changed");
            Emu.clickText("=Cancel", 5000);
        });
        end();
    }
}