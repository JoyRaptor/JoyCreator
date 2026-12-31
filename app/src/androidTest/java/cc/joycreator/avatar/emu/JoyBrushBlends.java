package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.util.Locale;

/** A photo of soft colours over the photo of four, in blend modes held against the mode's own sum (written here from the W3C's and Photoshop's). */
abstract class JoyBrushBlends extends JoyBrushDaily {
    /** The screen gives whole numbers of 255: how far the colours under and over may be from what is read. */
    private static final double READ = 1.5 / 255;
    private static final int OFF = 8;

    void inEach(String dir, String[] modes) throws Exception {
        newDrawing(dir);
        int[][] at = new int[5][];                                                          // the empty page, the photo, the photo over it, the first mode, the last
        step("a photo, and a second photo over it", () -> {
            at[0] = page("0-paper");
            aPhoto();
            letGo();
            at[1] = page("1-photo");
            aPhoto(c -> {
                Bitmap b = Bitmap.createBitmap(PHOTO_W, PHOTO_H, Bitmap.Config.ARGB_8888);
                int[] px = new int[PHOTO_W * PHOTO_H];
                for (int i = 0; i < px.length; i++) {
                    double x = i % PHOTO_W / (double) PHOTO_W, y = i / PHOTO_W / (double) PHOTO_H;
                    px[i] = Color.rgb((int) (40 + 190 * x), (int) (25 + 200 * y), (int) (230 - 180 * x));
                }
                b.setPixels(px, 0, PHOTO_W, 0, 0, PHOTO_W, PHOTO_H);
                c.drawBitmap(b, 0, 0, null);
            });
            letGo();
            at[2] = page("2-second");
            changed(at[1], at[2], .4, "the second photo covers the first");
        });
        for (String mode : modes) step(mode, () -> {
            options();
            press("Blend: ");
            press("=Blend mode " + mode);
            layers(false);
            int[] is = page("3-" + mode.toLowerCase(Locale.ROOT).replace(' ', '-'));
            int n = 0, off = 0;
            double most = 0;
            String worst = "";
            for (int i = 0; i < is.length; i++) {
                int under = at[1][i], over = at[2][i];
                if (is[i] == 0 || at[0][i] == 0 || under == 0 || over == 0 || !plain(under)) continue;      // (on the photos only, and not where two of the first one's colours meet)
                if (mode.equals("Hue") && span(rgb(over)) < .15) continue;                                  // (a grey has no hue to read)
                // it cuts through the paper too (GlPaintEngine's own words), and what a hole looks like is not the walk's to say: nothing of the three is left
                double by = mode.equals("Erase below") ? Math.max(0, 40 - Math.min(apart(is[i], at[0][i]), Math.min(apart(is[i], under), apart(is[i], over)))) : beyond(mode, rgb(under), rgb(over), rgb(is[i])) * 255;
                n++;
                if (by > OFF) off++;
                if (by > most) { most = by; worst = String.format(Locale.ROOT, ": #%06X under, #%06X over, #%06X seen", under & 0xFFFFFF, over & 0xFFFFFF, is[i] & 0xFFFFFF); }
            }
            check(n > 300 && off <= n * .01, String.format(Locale.ROOT, "%s is its own sum on the photo (%.1f%% of %d places off by more than %d, the most %.0f%s)", mode, off * 100.0 / Math.max(1, n), n, OFF, most, worst));
            if (mode.equals("Erase below")) log.append(String.format(Locale.ROOT, "where it cuts the screen shows #%06X\n", is[is.length / 2 + WIDE / 2] & 0xFFFFFF));
            at[4] = is;
            if (mode.equals(modes[0])) at[3] = is;
        });
        step("undone and done again", () -> {
            for (int i = 1; i < modes.length; i++) undo();
            same(at[3], page("4-undo-to-first"), 4, "an Undo for each mode goes back to " + modes[0]);
            undo();
            same(at[2], page("5-undo-to-normal"), 4, "one more to the plain photo");
            for (String ignored : modes) redo();
            same(at[4], page("6-redone"), 4, "and the Redos to " + modes[modes.length - 1]);
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(at[4], page("7-reopened"), 6, "the drawing is as it was left");
        });
        end();
    }

    private static boolean plain(int c) { return apart(c, RED) < 12 || apart(c, GREEN) < 12 || apart(c, BLUE) < 12 || apart(c, YELLOW) < 12; }

    private static double[] rgb(int c) { return new double[]{(c >> 16 & 255) / 255.0, (c >> 8 & 255) / 255.0, (c & 255) / 255.0}; }

    /** How far the colour is outside all that the sum gives for colours a reading's width round the two read: a mode that jumps or divides makes much of a little. */
    private static double beyond(String mode, double[] under, double[] over, double[] is) {
        double[] lo = {1, 1, 1}, hi = {0, 0, 0};
        for (int u = -1; u <= 1; u++) for (int o = -1; o <= 1; o++) {
            double[] b = new double[3], s = new double[3];
            for (int i = 0; i < 3; i++) { b[i] = in(under[i] + u * READ); s[i] = in(over[i] + o * READ); }
            double[] r = sum(mode, b, s);
            for (int i = 0; i < 3; i++) { lo[i] = Math.min(lo[i], in(r[i])); hi[i] = Math.max(hi[i], in(r[i])); }
        }
        double by = 0;
        for (int i = 0; i < 3; i++) by = Math.max(by, Math.max(lo[i] - is[i], is[i] - hi[i]));
        return by;
    }

    private static double in(double v) { return Math.max(0, Math.min(1, v)); }

    private static double[] sum(String mode, double[] b, double[] s) {
        switch (mode) {
            case "Hue": return light(vivid(s, span(b)), grey(b));
            case "Saturation": return light(vivid(b, span(s)), grey(b));
            case "Colour": return light(s, grey(b));
            case "Luminosity": return light(b, grey(s));
            case "Darker colour": return grey(s) < grey(b) ? s : b;
            case "Lighter colour": return grey(s) > grey(b) ? s : b;
            default:
                double[] r = new double[3];
                for (int i = 0; i < 3; i++) r[i] = one(mode, b[i], s[i]);
                return r;
        }
    }

    private static double one(String mode, double b, double s) {
        switch (mode) {
            case "Add": return b + s;
            case "Colour dodge": return b == 0 ? 0 : s == 1 ? 1 : b / (1 - s);
            case "Colour burn": return b == 1 ? 1 : s == 0 ? 0 : 1 - (1 - b) / s;
            case "Linear burn": return b + s - 1;
            case "Hard light": return s <= .5 ? 2 * b * s : 1 - 2 * (1 - b) * (1 - s);
            case "Soft light": return s <= .5 ? b - (1 - 2 * s) * b * (1 - b) : b + (2 * s - 1) * ((b <= .25 ? ((16 * b - 12) * b + 4) * b : Math.sqrt(b)) - b);
            case "Vivid light": return s <= .5 ? in(one("Colour burn", b, 2 * s)) : in(one("Colour dodge", b, 2 * s - 1));
            case "Linear light": return b + 2 * s - 1;
            case "Pin light": return s <= .5 ? Math.min(b, 2 * s) : Math.max(b, 2 * s - 1);
            case "Hard mix": return b + s >= 1 ? 1 : 0;
            case "Exclusion": return b + s - 2 * b * s;
            case "Subtract": return b - s;
            case "Divide": return s == 0 ? 1 : b / s;
            default: throw new AssertionError("no sum for " + mode);
        }
    }

    private static double grey(double[] c) { return .3 * c[0] + .59 * c[1] + .11 * c[2]; }

    private static double span(double[] c) { return Math.max(c[0], Math.max(c[1], c[2])) - Math.min(c[0], Math.min(c[1], c[2])); }

    /** The colour with this much between its least and its most. */
    private static double[] vivid(double[] c, double span) {
        double lo = Math.min(c[0], Math.min(c[1], c[2])), was = span(c);
        double[] r = new double[3];
        if (was > 0) for (int i = 0; i < 3; i++) r[i] = (c[i] - lo) * span / was;
        return r;
    }

    /** The colour made as light as asked, drawn in towards its grey where it would leave what a screen can show. */
    private static double[] light(double[] c, double to) {
        double by = to - grey(c);
        double[] r = {c[0] + by, c[1] + by, c[2] + by};
        double lo = Math.min(r[0], Math.min(r[1], r[2])), hi = Math.max(r[0], Math.max(r[1], r[2]));
        for (int i = 0; i < 3 && lo < 0; i++) r[i] = to + (r[i] - to) * to / (to - lo);
        for (int i = 0; i < 3 && hi > 1; i++) r[i] = to + (r[i] - to) * (1 - to) / (hi - to);
        return r;
    }
}
