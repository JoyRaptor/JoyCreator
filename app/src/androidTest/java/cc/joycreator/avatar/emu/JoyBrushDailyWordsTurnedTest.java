package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.transform.TransformOverlayView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/** Words moved and turned over a photo: opened again they stand as they were left, and new words come in the same place and turn. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyWordsTurnedTest extends JoyBrushDaily {
    /** The letters on the screen: their middle, how far they lean against the clock in degrees, and how long they are, in pixels. */
    private double[] stand(String shot) throws Exception {
        Bitmap b = look(shot);
        double n = 0, x = 0, y = 0, xx = 0, yy = 0, xy = 0;
        for (int v = b.getHeight() / 10; v < b.getHeight() * 9 / 10; v += 2) for (int u = b.getWidth() * 13 / 100; u < b.getWidth() * 97 / 100; u += 2)
            if (apart(b.getPixel(u, v), 0xFF1B1C20) < 16) { n++; x += u; y += v; xx += (double) u * u; yy += (double) v * v; xy += (double) u * v; }
        if (n < 500) throw new AssertionError("no words on the page (" + shot + ")");
        x /= n; y /= n; xx = xx / n - x * x; yy = yy / n - y * y; xy = xy / n - x * y;
        double lean = -Math.toDegrees(.5 * Math.atan2(2 * xy, xx - yy)), length = Math.sqrt(12 * ((xx + yy) / 2 + Math.hypot((xx - yy) / 2, xy)));
        log.append(String.format(Locale.ROOT, "%s: the words' middle at %.0f,%.0f, leaning %.1f, %.0f long\n", shot, x, y, lean, length));
        return new double[]{x, y, lean, length};
    }

    private void stands(double[] a, double[] b, double dx, double dy, double deg, double longer, String what) {
        double off = Math.hypot(b[0] - a[0] - dx, b[1] - a[1] - dy) / screenBox().width(), lean = Math.abs(b[2] - a[2] - deg), size = Math.abs(b[3] / a[3] - 1);
        check(off <= .03 && lean <= 4 && size <= longer, String.format(Locale.ROOT, "%s (%.1f%% of the screen's width off, %.1f degrees off, %.1f%% off in length)", what, off * 100, lean, size * 100));
    }

    @Test
    public void wordsMovedAndTurned() throws Exception {
        newDrawing("jb-daily-words-turned");
        int w = screenBox().width(), h = screenBox().height();
        double dx = .04 * w, dy = .1 * h, deg = 30;
        int[][] fine = new int[3][];                                                        // upright, moved and turned, the new words
        double[][] at = new double[4][];                                                    // upright, moved and turned, the new words, the same opened again
        String[] kept = new String[2];
        step("words over a photo, moved and turned", () -> {
            aPhoto();
            letGo();
            press("Text: type words");
            type("Creator");
            Emu.clickText("=Place", 10_000);
            if (!until(20_000, () -> seen("Done: let go of the selection") != null)) throw new AssertionError("the words do not lie selected");
            still();
            float[] k = new float[2];
            int[] o = new int[2];
            View box = seen(v -> v instanceof TransformOverlayView && ((TransformOverlayView) v).rotateHandlePosition(new float[2]));
            if (box == null) throw new AssertionError("no box round the words");
            Emu.ins().runOnMainSync(() -> { ((TransformOverlayView) box).rotateHandlePosition(k); box.getLocationOnScreen(o); });
            double cx = k[0] + o[0], cy = .5 * h;                                             // (the words come in the middle of the photo)
            shot("1-placed");
            act(() -> drag(cx / w - .1, cy / h, cx / w - .1 + dx / w, (cy + dy) / h));
            shot("2-moved");
            turn(cx + dx, cy + dy, deg);
            shot("3-turned");
            letGo();
            fine[1] = fine("4-stands");
            at[1] = stand("4-stands");
        });
        step("undone and done again", () -> {
            undo(); undo();
            fine[0] = fine("5-upright");
            at[0] = stand("5-upright");
            stands(at[0], at[1], dx, dy, deg, .05, "the words went with the finger and turned by 30 degrees, the same size");
            redo(); redo();
            same(fine[1], fine("6-redone"), 12, "two Redos move and turn them again");
        });
        step("left and opened again", () -> {
            kept[0] = kept();
            leaveAndReopen();
            Emu.sleep(5000);
            same(fine[1], fine("7-reopened"), 12, "the words stand as they were left");
            check(kept[0].equals(kept()), "the words are kept, with their place: left " + kept[0].trim().replace("\n", ", ") + "; opened " + kept().trim().replace("\n", ", "));
            check(offersChange("Creator", "8-offers"), "with the words' layer picked, T changes the words");
        });
        step("other words of the same letters", () -> {
            press("Text: type words");
            type("Reactor");
            Emu.clickText("=Change", 10_000);
            check(until(30_000, () -> kept().contains("Reactor")), "the layer keeps the new words");
            still();
            if (seen("Done: let go of the selection") != null) letGo();
            fine[2] = fine("9-changed");
            at[2] = stand("9-changed");
            stands(at[1], at[2], 0, 0, 0, .12, "the new words stand in the old ones' place, turn and size");
            check(differ(fine[1], fine[2], 24)[0] > .002, "and they are other words");
            undo();
            same(fine[1], fine("10-undone"), 12, "one Undo brings the old words back");
            redo();
            same(fine[2], fine("11-redone"), 12, "one Redo the new ones");
        });
        step("left and opened once more", () -> {
            kept[1] = kept();
            leaveAndReopen();
            Emu.sleep(5000);
            same(fine[2], fine("12-reopened"), 12, "the new words stand as they were left");
            check(kept[1].equals(kept()), "and are kept, with their place");
            check(offersChange("Reactor", "13-offers"), "T still changes the words");
        });
        end();
    }
}
