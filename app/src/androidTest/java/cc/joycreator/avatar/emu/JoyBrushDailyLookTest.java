package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Words in a TitleScreen look over a photo, changed to another look, undone, redone, and as they were when the drawing is opened again. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyLookTest extends JoyBrushDaily {
    /** The middle of the screen in many small places: words are small beside the page. */
    private int[] fine(String shot) throws Exception {
        Bitmap b = look(shot);
        int[] c = new int[120 * 200];
        for (int i = 0; i < c.length; i++)
            c[i] = b.getPixel((int) ((.16 + .64 * (i % 120) / 119) * b.getWidth()), (int) ((.2 + .65 * (i / 120) / 199) * b.getHeight())) | 0xFF000000;
        return c;
    }

    /** The share of the page the words took, and that it is not one flat colour as plain letters are. */
    private double dressed(int[] photo, int[] now, String what) {
        Map<Integer, Integer> of = new HashMap<>();
        int n = 0, most = 0;
        for (int i = 0; i < now.length; i++) {
            if (apart(photo[i], now[i]) <= 24) continue;
            n++;
            int k = (now[i] >> 21 & 7) << 6 | (now[i] >> 13 & 7) << 3 | now[i] >> 5 & 7;
            of.put(k, of.getOrDefault(k, 0) + 1);
            most = Math.max(most, of.get(k));
        }
        double share = n / (double) now.length;
        check(share > .004 && of.size() >= 6 && most < n * .7, String.format(Locale.ROOT, "%s: dressed letters are on the photo (%.1f%% of it, %d kinds of colour, the commonest %.0f%% of them)", what, share * 100, of.size(), most * 100.0 / Math.max(1, n)));
        return share;
    }

    /** The button of the Text pop-up, and the wait until the look is drawn and the pop-up has gone by itself. */
    private void press(String button, String shot) throws Exception {
        Emu.clickText("=" + button, 10_000);
        Emu.sleep(1500);
        shot(shot);
        long t = android.os.SystemClock.uptimeMillis();
        boolean gone = until(120_000, () -> Emu.find("The words to place on the drawing", 0) == null);
        log.append("the pop-up went after ").append(android.os.SystemClock.uptimeMillis() - t).append(" ms\n");
        check(gone, "the pop-up closes when the look is drawn");
        Emu.sleep(1500);
        shot(shot + "-gone");
        still();
    }

    @Test
    public void wordsInALookOverAPhoto() throws Exception {
        newDrawing("jb-daily-look");
        int[][] page = new int[3][], fine = new int[3][];                                   // the photo, the first look, the second
        step("words in a look over a photo", () -> {
            aPhoto();
            letGo();
            page[0] = page("1-photo"); fine[0] = fine("1-photo");
            press("Text: type words");
            type("Joy");
            Emu.clickText("TitleScreen look", 10_000);
            Emu.clickText("=Gold Crown", 60_000);
            Emu.sleep(5000);
            shot("2-looks");
            press("Place", "3-drawing");
            check(seen("Done: let go of the selection") != null, "the words lie selected on the page");
            letGo();
            page[1] = page("4-gold"); fine[1] = fine("4-gold");
            dressed(fine[0], fine[1], "Gold Crown");
        });
        step("another look", () -> {
            press("Text: type words");
            check(Emu.find("Change the words", 15_000) != null, "T offers to change the words");
            Emu.sleep(5000);
            shot("5-change");
            Emu.clickText("=Neon Bar", 60_000);
            Emu.sleep(3000);
            press("Change", "6-drawing");
            if (seen("Done: let go of the selection") != null) letGo();
            page[2] = page("7-neon"); fine[2] = fine("7-neon");
            dressed(fine[0], fine[2], "Neon Bar");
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
            log.append("left: ").append(layersSaid()).append('\n');
            leaveAndReopen();
            page("11-reopened");
            same(fine[2], fine("11-reopened"), 12, "the look is as it was left");
            log.append("opened: ").append(layersSaid()).append(" (that the words can no longer be changed is JoyBrushDailyTextTest's red)\n");
        });
        end();
    }
}
