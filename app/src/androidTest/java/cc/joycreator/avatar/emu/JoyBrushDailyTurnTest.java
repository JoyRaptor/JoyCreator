package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.transform.TransformOverlayView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/** A photo turned by the round button under its box, then pulled out of shape a corner at a time, and all of it undone, redone and kept. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyTurnTest extends JoyBrushDaily {
    private static final int[] FOUR = {RED, GREEN, BLUE, YELLOW};
    private static final String[] CORNER = {"top left", "top right", "bottom right", "bottom left"};

    /** The middle of each of the photo's colours, in pixels of the screen. */
    private double[][] middles(Bitmap b) {
        double[][] m = new double[4][3];
        for (int y = b.getHeight() / 10; y < b.getHeight() * 95 / 100; y += 2) for (int x = 0; x < b.getWidth(); x += 2) for (int i = 0; i < 4; i++)
            if (apart(b.getPixel(x, y), FOUR[i]) <= 24) { m[i][0] += x; m[i][1] += y; m[i][2]++; }
        for (int i = 0; i < 4; i++) {
            check(m[i][2] > 2000, "colour " + i + " of the photo is there");
            m[i][0] /= m[i][2]; m[i][1] /= m[i][2];
        }
        return m;
    }

    /** The photo's four corners as they lie on the screen, in pixels: top left, top right, bottom right, bottom left. */
    private static double[][] corners(Bitmap b) {
        double[] best = {1e9, 1e9, 1e9, 1e9};
        double[][] c = new double[4][2];
        for (int y = b.getHeight() / 10; y < b.getHeight() * 95 / 100; y++) for (int x = 0; x < b.getWidth(); x++) {
            int p = b.getPixel(x, y);
            if (apart(p, RED) > 24 && apart(p, GREEN) > 24 && apart(p, BLUE) > 24 && apart(p, YELLOW) > 24) continue;
            int[] by = {x + y, y - x, -x - y, x - y};
            for (int i = 0; i < 4; i++) if (by[i] < best[i]) { best[i] = by[i]; c[i][0] = x; c[i][1] = y; }
        }
        return c;
    }

    /** Every colour's middle went round every other's by {@code deg} (against the clock), and none came nearer or went further. */
    private void turned(double[][] a, double[][] b, double deg, String what) {
        double worst = 0, stretch = 0;
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 4; i++) for (int j = i + 1; j < 4; j++) {
            double ax = a[j][0] - a[i][0], ay = a[j][1] - a[i][1], bx = b[j][0] - b[i][0], by = b[j][1] - b[i][1];
            double is = -Math.toDegrees(Math.atan2(ax * by - ay * bx, ax * bx + ay * by));
            s.append(String.format(Locale.ROOT, " %.1f", is));
            worst = Math.max(worst, Math.abs(is - deg));
            stretch = Math.max(stretch, Math.abs(Math.hypot(bx, by) / Math.hypot(ax, ay) - 1));
        }
        check(worst <= 3 && stretch <= .03, String.format(Locale.ROOT, "%s: turned by %.0f degrees, the same size and shape (seen:%s; %.1f%% off in size)", what, deg, s, stretch * 100));
    }

    /** The round button dragged round the box's middle by {@code deg} against the clock. */
    private void turn(double cx, double cy, double deg) {
        View box = seen(v -> v instanceof TransformOverlayView && ((TransformOverlayView) v).rotateHandlePosition(new float[2]));
        if (box == null) throw new AssertionError("no box with a turn button");
        float[] k = new float[2];
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> { ((TransformOverlayView) box).rotateHandlePosition(k); box.getLocationOnScreen(at); });
        double x = k[0] + at[0], y = k[1] + at[1], a = Math.atan2(y - cy, x - cx) - Math.toRadians(deg), r = Math.hypot(x - cx, y - cy) * .8;
        double w = screenBox().width(), h = screenBox().height();
        log.append(String.format(Locale.ROOT, "the turn button is at %.0f,%.0f\n", x, y));
        act(() -> drag(x / w, y / h, (cx + r * Math.cos(a)) / w, (cy + r * Math.sin(a)) / h));
    }

    /** One corner went by (dx, dy) and the others stayed, within 2 hundredths of the screen's width. */
    private void onlyOne(double[][] a, double[][] b, int which, double dx, double dy, int w) {
        StringBuilder s = new StringBuilder();
        boolean ok = true;
        for (int i = 0; i < 4; i++) {
            double x = b[i][0] - a[i][0], y = b[i][1] - a[i][1];
            s.append(String.format(Locale.ROOT, " %s %.0f,%.0f", CORNER[i], x, y));
            ok &= Math.hypot(x - (i == which ? dx : 0), y - (i == which ? dy : 0)) <= .025 * w;
        }
        check(ok, String.format(Locale.ROOT, "only the %s corner went with the finger, by %.0f,%.0f pixels (went:%s)", CORNER[which], dx, dy, s));
    }

    @Test
    public void aPhotoIsTurnedAndPulledOutOfShape() throws Exception {
        newDrawing("jb-daily-turn");
        int[][] page = new int[6][];                                                        // smaller, turned, turned on, a corner in, a corner out, reopened
        double[][][] m = new double[3][][], c = new double[3][][];
        double[] mid = new double[2];
        int w = screenBox().width(), h = screenBox().height();
        step("a photo, made smaller", () -> {
            aPhoto();
            double[][] k = corners(look("1-brought-in"));
            act(() -> drag((k[2][0] - 2) / w, (k[2][1] - 2) / h, (k[2][0] - (k[2][0] - k[0][0]) / 5) / w, (k[2][1] - (k[2][1] - k[0][1]) / 5) / h));
            Bitmap b = look("2-smaller");
            m[0] = middles(b);
            for (double[] p : m[0]) { mid[0] += p[0] / 4; mid[1] += p[1] / 4; }
            page[0] = page("2-smaller");
        });
        step("turned an eighth", () -> {
            turn(mid[0], mid[1], 45);
            m[1] = middles(look("3-turned"));
            turned(m[0], m[1], 45, "the photo");
            page[1] = page("3-turned");
        });
        step("turned on to a quarter", () -> {
            turn(mid[0], mid[1], 45);
            Bitmap b = look("4-quarter");
            m[2] = middles(b);
            turned(m[0], m[2], 90, "the photo");
            c[0] = corners(b);
            page[2] = page("4-quarter");
        });
        step("Distort: a corner pushed in", () -> {
            press("Distort: move each corner on its own");
            Emu.sleep(5000);
            double dx = -.12 * w, dy = -.05 * h;
            act(() -> drag((c[0][2][0] - 2) / w, (c[0][2][1] - 2) / h, (c[0][2][0] + dx) / w, (c[0][2][1] + dy) / h));
            c[1] = corners(look("5-corner-in"));
            onlyOne(c[0], c[1], 2, dx, dy, w);
            page[3] = page("5-corner-in");
        });
        step("another pulled out", () -> {
            double dx = .04 * w, dy = -.09 * h;
            act(() -> drag((c[1][1][0] - 2) / w, (c[1][1][1] + 2) / h, (c[1][1][0] + dx) / w, (c[1][1][1] + dy) / h));
            c[2] = corners(look("6-corner-out"));
            onlyOne(c[1], c[2], 1, dx, dy, w);
            letGo();
            page[4] = page("7-done");
        });
        step("undone and done again", () -> {
            for (int i = 3; i >= 0; i--) {
                undo();
                same(page[i], page("8-undo-" + (4 - i)), 6, "Undo " + (4 - i) + " takes back one step");
            }
            for (int i = 0; i < 4; i++) redo();
            same(page[4], page("9-redone"), 6, "four Redos bring all of it back");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[4], page("10-reopened"), 6, "the drawing is as it was left");
        });
        end();
    }
}
