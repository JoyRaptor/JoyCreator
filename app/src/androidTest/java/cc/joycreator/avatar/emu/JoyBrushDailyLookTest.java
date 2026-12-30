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

    /** The words and looks JoyBrush keeps on the layers. */
    private String kept() {
        StringBuilder s = new StringBuilder();
        try {
            Object canvas = get(jb, "canvas");
            for (Object l : (Iterable<?>) call(call(canvas, "getLayers"), "getLayers")) s.append(call(canvas, "layerText", (String) call(l, "getId"))).append('\n');
        } catch (Exception e) { throw new AssertionError(e); }
        return s.toString();
    }

    /**
     * The look picked and the pop-up's button pressed, until the words are drawn. A phone with no graphics chip can take longer over a look
     * than JoyBrush waits (30 s, StudioTextLab's TIMED_OUT in the phone's log): it then says so, and the look is tried again as a person would.
     */
    private void place(String look, String button, String shot) throws Exception {
        String was = kept();
        for (int i = 1; i <= 5; i++) {
            if (Emu.find("The words to place on the drawing", 2000) == null) press("Text: type words");
            Emu.clickText("TitleScreen look", 15_000);
            Emu.clickText("=" + look, 60_000);
            Emu.sleep(i == 1 ? 60_000 : 5000);                                              // (the looks' own little pictures are drawn first)
            shot(shot + "-" + i);
            Emu.clickText("=" + button, 10_000);
            long t = android.os.SystemClock.uptimeMillis();
            boolean gone = until(120_000, () -> Emu.find("The words to place on the drawing", 0) == null);
            boolean not = !until(8000, () -> !was.equals(kept()));                             // (what it says goes by itself, often before the pop-up is seen gone)
            log.append(look).append(", try ").append(i).append(": ").append(not ? "not drawn" : "drawn").append(" after ").append(android.os.SystemClock.uptimeMillis() - t).append(" ms\n");
            shot(shot + "-" + i + "-gone");
            check(gone, "the pop-up closes by itself");
            if (!not) { still(); return; }
        }
        throw new AssertionError(look + " was not drawn in five tries");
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
            log.append("left: ").append(layersSaid()).append('\n');
            leaveAndReopen();
            page("11-reopened");
            same(fine[2], fine("11-reopened"), 12, "the look is as it was left");
            log.append("opened: ").append(layersSaid()).append(" (that the words can no longer be changed is JoyBrushDailyTextTest's red)\n");
        });
        end();
    }
}
