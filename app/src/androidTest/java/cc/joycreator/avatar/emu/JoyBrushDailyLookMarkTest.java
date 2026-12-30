package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** "Change the words" marks the look the words are in, before the drawing is left and when it is opened again. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyLookMarkTest extends JoyBrushLooks {
    /** The look with the ring in the pop-up of the words in hand; the pop-up is closed again. */
    private String marked(String shot) throws Exception {
        press("Text: type words");
        check(Emu.find("Change the words", 15_000) != null, "T offers to change the words");
        String[] ring = {"none"};
        until(60_000, () -> {
            for (String l : new String[]{"Dark Steel", "Chrome '84", "Gold Crown"}) {
                android.view.accessibility.AccessibilityNodeInfo n = Emu.find("=" + l, 0);
                for (int up = 0; n != null && up < 3; up++, n = n.getParent()) if (n.isSelected()) { ring[0] = l; return true; }
            }
            return false;
        });
        Emu.sleep(5000);
        shot(shot);
        Emu.clickText("=Cancel", 5000);
        Emu.sleep(2000);
        return ring[0];
    }

    @Test
    public void theLookInUseIsMarked() throws Exception {
        newDrawing("jb-daily-look-mark");
        step("words in a look", () -> {
            press("Text: type words");
            type("Joy");
            place("Chrome '84", "Place", "1-look");
            letGo();
            check(looksKept().contains("chrome-84"), "the words are in Chrome '84: " + looksKept());
            String is = marked("2-change");
            check(is.equals("Chrome '84"), "Change the words marks the look in use, Chrome '84 (marked: " + is + ")");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            check(offersChange("Joy", "3-offers"), "with the words' layer picked, T changes the words");
            check(looksKept().contains("chrome-84"), "the words are still in Chrome '84: " + looksKept());
            String is = marked("4-change");
            check(is.equals("Chrome '84"), "Change the words still marks it (marked: " + is + ")");
        });
        step("Cancel while a look is drawn", () -> {
            String was = kept();
            press("Text: type words");
            Emu.clickText("=Gold Crown", 60_000);
            Emu.sleep(1500);
            Emu.clickText("=Change", 10_000);
            Emu.sleep(3000);
            Emu.clickText("=Cancel", 5000);
            check(until(10_000, () -> Emu.find("The words to place on the drawing", 0) == null), "Cancel closes the pop-up at once");
            Emu.sleep(90_000);
            shot("5-cancelled");
            check(was.equals(kept()), "and the words stay as they were: " + looksKept());
        });
        end();
    }
}
