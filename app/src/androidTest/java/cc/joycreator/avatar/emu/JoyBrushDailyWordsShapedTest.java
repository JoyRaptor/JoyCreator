package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/** Words made narrow by a corner pulled sideways, flipped and pulled out of shape over a photo: opened again they stand as they were left, and new words come in the same place and shape. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyWordsShapedTest extends JoyBrushExports {
    /** The letters on the screen: {left, top, right, bottom} in pixels, then how far below the top the letters at the left and at the right end begin, and their heights there. */
    private double[] letters(String shot) throws Exception {
        Bitmap b = look(shot);
        int w = b.getWidth(), h = b.getHeight();
        int[] col = new int[w], row = new int[h];
        for (int y = h / 10; y < h * 9 / 10; y++) for (int x = w * 13 / 100; x < w * 97 / 100; x++)
            if (apart(b.getPixel(x, y), 0xFF1B1C20) < 16) { col[x]++; row[y]++; }
        int[] c = ends(col), r = ends(row);
        if (c == null || r == null) throw new AssertionError("no words on the page (" + shot + ")");
        double[] a = {c[0], r[0], c[1], r[1], 0, 0, 0, 0};
        for (int side = 0; side < 2; side++) {
            int wide = (c[1] - c[0]) / 10, from = side == 0 ? c[0] : c[1] - wide, top = -1, low = -1;
            for (int y = r[0]; y <= r[1]; y++) for (int x = from; x <= from + wide; x++)
                if (apart(b.getPixel(x, y), 0xFF1B1C20) < 16) { if (top < 0) top = y; low = y; break; }
            a[4 + side] = top - r[0];
            a[6 + side] = low - top;
        }
        log.append(shot).append(": the letters are at ").append(java.util.Arrays.toString(a)).append('\n');
        return a;
    }

    private static int[] ends(int[] n) {
        int a = -1, z = -1;
        for (int i = 0; i < n.length; i++) if (n[i] >= 4) { if (a < 0) a = i; z = i; }
        return a < 0 ? null : new int[]{a, z};
    }

    /** The word's first letter, a capital, is at its right end: mirrored. */
    private static boolean mirrored(double[] a) { return a[5] < a[4] - .1 * (a[3] - a[1]); }

    private double[] lowRight() throws Exception {
        double[] low = null;
        for (double[] k : corners()) if (low == null || k[0] + k[1] > low[0] + low[1]) low = k;
        return low;
    }

    private void sameBox(double[] a, double[] b, String what) {
        double worst = 0;
        for (int i = 0; i < 4; i++) worst = Math.max(worst, Math.abs(a[i] - b[i]) / screenBox().width());
        check(worst <= .06, String.format(Locale.ROOT, "%s (the edge furthest off is off by %.1f%% of the screen's width)", what, worst * 100));
    }

    @Test
    public void wordsStretchedFlippedAndDistorted() throws Exception {
        newDrawingWithFolder("jb-daily-words-shaped");
        int[][] fine = new int[2][];                                                        // out of shape, the new words
        double[][] at = new double[5][];                                                    // as placed, stretched, flipped, out of shape, the new words
        String[] kept = new String[2];
        step("words over a photo, stretched, flipped and pulled out of shape", () -> {
            aPhoto();
            letGo();
            press("Text: type words");
            type("Creator");
            Emu.clickText("=Place", 10_000);
            if (!until(20_000, () -> seen("Done: let go of the selection") != null)) throw new AssertionError("the words do not lie selected");
            still();
            double w = screenBox().width(), h = screenBox().height();
            shot("1-placed");
            double[] c = lowRight();
            act(() -> drag(c[0] / w, c[1] / h, c[0] / w - .12, c[1] / h));                        // (the box is sized about its middle: both sides come in)
            if (seen("Done: let go of the selection") == null) throw new AssertionError("the corner was missed: the words were let go");
            shot("2-stretched");
            act(() -> press("Flip horizontal"));
            shot("3-flipped");
            press("More actions");
            press("Distort corners");
            Emu.sleep(3000);
            double[] k = lowRight();
            act(() -> drag(k[0] / w, k[1] / h, k[0] / w, k[1] / h + .07));
            shot("4-out-of-shape");
            letGo();
            fine[0] = fine("5-stands");
            at[3] = letters("5-stands");
        });
        step("undone and done again", () -> {
            undo();
            at[2] = letters("6-undo-distort");
            undo();
            at[1] = letters("7-undo-flip");
            undo();
            at[0] = letters("8-undo-stretch");
            double wide = (at[1][2] - at[1][0]) / (at[0][2] - at[0][0]), tall = (at[1][3] - at[1][1]) / (at[0][3] - at[0][1]);
            check(wide > .45 && wide < .8 && Math.abs(tall - 1) < .05, "the corner pulled sideways made them narrow, not low: " + wide + " times as wide, " + tall + " times as tall");
            check(!mirrored(at[0]) && !mirrored(at[1]) && mirrored(at[2]), "the flip mirrored them");
            sameBox(at[1], at[2], "in their place");
            check(at[3][7] > at[2][7] * 1.25 && Math.abs(at[3][6] / at[2][6] - 1) < .35, "the corner made the right end taller: " + at[2][7] + ", then " + at[3][7] + " (left " + at[2][6] + ", then " + at[3][6] + ")");
            redo(); redo(); redo();
            same(fine[0], fine("9-redone"), 12, "three Redos bring all of it back");
        });
        step("left and opened again", () -> {
            kept[0] = kept();
            leaveAndReopen();
            Emu.sleep(5000);
            same(fine[0], fine("10-reopened"), 12, "the words stand as they were left");
            check(kept[0].contains("Creator") && kept[0].equals(kept()), "the words are kept, with their shape: left " + kept[0].trim().replace("\n", ", ") + "; opened " + kept().trim().replace("\n", ", "));
            check(offersChange("Creator", "11-offers"), "with the words' layer picked, T changes the words");
        });
        step("other words of the same letters", () -> {
            press("Text: type words");
            type("Reactor");
            Emu.clickText("=Change", 10_000);
            check(until(30_000, () -> kept().contains("Reactor")), "the layer keeps the new words");
            still();
            if (seen("Done: let go of the selection") != null) letGo();
            fine[1] = fine("12-changed");
            at[4] = letters("12-changed");
            sameBox(at[3], at[4], "the new words stand in the old ones' place and size");
            check(mirrored(at[4]), "mirrored as they were");
            check(at[4][7] > at[2][7] * 1.25, "and taller at the right end, as they were: " + at[4][7] + " for " + at[3][7]);
            check(differ(fine[0], fine[1], 24)[0] > .002, "and they are other words");
            undo();
            same(fine[0], fine("13-undone"), 12, "one Undo brings the old words back");
            redo();
            same(fine[1], fine("14-redone"), 12, "one Redo the new ones");
        });
        step("left and opened once more", () -> {
            kept[1] = kept();
            leaveAndReopen();
            Emu.sleep(5000);
            same(fine[1], fine("15-reopened"), 12, "the new words stand as they were left");
            check(kept[1].equals(kept()), "and are kept, with their shape");
        });
        step("exported", () -> exported("16-canvas"));
        end();
    }
}
