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
        Emu.sleep(3000);
        for (int i = 1; i <= words.length(); i++) {                                         // a letter at a time: the emulator's keyboard loses some of a burst
            String so = words.substring(0, i);
            Emu.shell("input text " + words.charAt(i - 1));
            until(20_000, () -> Emu.focusedSays(so));
        }
        check(until(20_000, () -> Emu.focusedSays(words)), "\"" + words + "\" is typed");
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

    /** The words' own layer picked in the layer column; whether T then offers to change them. The pop-up is closed again. */
    private boolean offersChange(String shot) throws Exception {
        layers(true);
        if (!layersSaid().contains("IN HAND \"T Creator")) press("T Creator — ");
        Emu.sleep(1500);
        layers(false);
        press("Text: type words");
        if (Emu.find("The words to place on the drawing", 15_000) == null) throw new AssertionError("T does not open");
        Emu.sleep(1500);
        boolean change = Emu.find("Change the words", 3000) != null;
        shot(shot);
        Emu.clickText("=Cancel", 5000);
        Emu.sleep(2000);
        return change;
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
            check(offersChange("8-before"), "before it is left: with the words' layer picked, T changes the words");
            String picked = layersSaid();
            leaveAndReopen();
            same(at[2], page("9-reopened"), 6, "the drawing is as it was left");
            String again = layersSaid();
            check(picked.equals(again), "the same layers, the same one in hand, the words kept: left " + picked + " (first " + left + "); opened " + again);
            check(offersChange("10-after"), "opened again: with the words' layer picked, T changes the words");
        });
        end();
    }
}