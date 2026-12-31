package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;
import android.widget.SeekBar;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** A photo sharpened, blurred and given a soft edge by the sliders of Adjust colour, each one Undo; kept when it is opened again. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyFocusTest extends JoyBrushExports {
    private static final int DARK = 0xFF6E6E6E, PALE = 0xFF969696;
    private double[] photo;

    /** How sharp the stripes in the photo's upper half are: the mean square of the steps between pixels 3 apart. */
    private double sharp(Bitmap b) {
        double sum = 0;
        int n = 0;
        for (double y = .15; y < .42; y += .03) {
            int v = (int) ((photo[1] + (photo[3] - photo[1]) * y) * b.getHeight());
            for (int u = (int) ((photo[0] + (photo[2] - photo[0]) * .15) * b.getWidth()); u < (photo[0] + (photo[2] - photo[0]) * .85) * b.getWidth(); u++, n++) {
                double d = (b.getPixel(u + 3, v) >> 8 & 255) - (b.getPixel(u, v) >> 8 & 255);
                sum += d * d;
            }
        }
        return sum / n;
    }

    /** How many pixels it takes from the paper to the photo's red, over its lower right edge (the strip lies over the left one): the middle of nine rows. */
    private int edge(Bitmap b) {
        int[] w = new int[9];
        int paper = b.getPixel((int) (photo[2] * b.getWidth()) + 12, (int) ((photo[1] + photo[3]) / 2 * b.getHeight()));
        for (int i = 0; i < 9; i++) {
            int v = (int) ((photo[1] + (photo[3] - photo[1]) * (.65 + .02 * i)) * b.getHeight());
            for (int u = (int) (photo[2] * b.getWidth()) + 12; u > (photo[0] + photo[2]) / 2 * b.getWidth(); u--)
                if (apart(b.getPixel(u, v), RED) > 24 && apart(b.getPixel(u, v), paper) > 24) w[i]++;
        }
        java.util.Arrays.sort(w);
        return w[4];
    }

    /** A slider of Adjust colour pulled to the right by a finger and let go; the panel is closed again. */
    private void slide(String name, double to, String shot) throws Exception {
        press("Adjust colour: hue");
        java.util.function.Predicate<View> is = v -> v instanceof SeekBar && String.valueOf(v.getContentDescription()).startsWith(name + ": ");
        View[] s = {null};
        if (!until(15_000, () -> (s[0] = seen(is)) != null)) throw new AssertionError("no slider " + name);
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> s[0].requestRectangleOnScreen(new Rect(0, 0, s[0].getWidth(), s[0].getHeight()), true));
        Emu.sleep(1500);
        Emu.ins().runOnMainSync(() -> s[0].getLocationOnScreen(at));
        int pad = s[0].getPaddingLeft(), wide = s[0].getWidth() - pad - s[0].getPaddingRight();
        double w = screenBox().width(), y = (at[1] + s[0].getHeight() / 2.0) / screenBox().height(), x = at[0] + pad;
        shot(shot + "-panel");
        act(() -> drag((x + 2) / w, y, (x + wide * to) / w, y));
        Emu.sleep(6000);
        back();
        Emu.sleep(2500);
        check(seen("Done: let go of the selection") != null, "the photo is still picked up when the panel is closed");
    }

    @Test
    public void aPhotoIsSharpenedBlurredAndSoftened() throws Exception {
        newDrawingWithFolder("jb-daily-focus");
        int[][] fine = new int[4][];                                                        // as it came, sharper, blurred, with a soft edge
        double[] sharp = new double[3];
        int[] edge = new int[3];
        step("a photo", () -> {
            aPhoto(c -> {
                Paint p = new Paint();
                c.drawColor(RED);
                for (int i = 0; i * 30 < PHOTO_W; i++) {
                    p.setColor(i % 2 == 0 ? DARK : PALE);
                    c.drawRect(i * 30, 0, i * 30 + 30, PHOTO_H / 2f, p);
                }
            });
            double[] c = {1e9, 1e9, -1e9, -1e9};
            for (double[] k : corners()) {
                c[0] = Math.min(c[0], k[0] / screenBox().width()); c[1] = Math.min(c[1], k[1] / screenBox().height());
                c[2] = Math.max(c[2], k[0] / screenBox().width()); c[3] = Math.max(c[3], k[1] / screenBox().height());
            }
            photo = c;
            fine[0] = fine("1-photo");
            sharp[0] = sharp(look("1-photo"));
        });
        step("sharpened", () -> {
            slide("Sharpen", .8, "2-sharpen");
            fine[1] = fine("2-sharper");
            sharp[1] = sharp(look("2-sharper"));
            check(sharp[1] > sharp[0] * 1.15, "the stripes are crisper (" + sharp[0] + " before, " + sharp[1] + " now)");
        });
        step("blurred", () -> {
            slide("Blur", .6, "3-blur");
            fine[2] = fine("3-blurred");
            sharp[2] = sharp(look("3-blurred"));
            check(sharp[2] < sharp[1] * .6, "the stripes are softer (" + sharp[1] + " before, " + sharp[2] + " now)");
        });
        step("a soft edge", () -> {
            slide("Soft edge", .9, "4-soft");
            letGo();
            fine[3] = fine("4-soft-edge");
            edge[1] = edge(look("4-soft-edge"));
        });
        step("undone and done again", () -> {
            undo();
            same(fine[2], fine("5-undo-edge"), 12, "one Undo takes the soft edge back");
            edge[0] = edge(look("5-undo-edge"));
            check(edge[1] > edge[0] + 6, "with it the edge fades (" + edge[0] + " pixels wide without, " + edge[1] + " with)");
            undo();
            same(fine[1], fine("6-undo-blur"), 12, "one more the blur");
            undo();
            same(fine[0], fine("7-undo-sharpen"), 12, "one more the sharpening");
            redo(); redo(); redo();
            same(fine[3], fine("8-redone"), 12, "three Redos bring all of it back");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(fine[3], fine("9-reopened"), 12, "the photo is as it was left");
            edge[2] = edge(look("9-reopened"));
            check(Math.abs(edge[2] - edge[1]) <= 3, "with its soft edge (" + edge[1] + " pixels wide, then " + edge[2] + ")");
        });
        step("exported", () -> exported("10-canvas"));
        end();
    }
}
