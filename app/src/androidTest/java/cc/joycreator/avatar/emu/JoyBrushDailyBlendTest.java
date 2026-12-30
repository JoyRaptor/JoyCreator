package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/** A layer over a photo in each of the blend modes people use, held against the mode's own sum, colour by colour. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyBlendTest extends JoyBrushDaily {
    private static final String[] MODES = {"Multiply", "Screen", "Overlay", "Darken", "Lighten", "Difference"};

    private static double blend(String mode, double under, double over) {
        switch (mode) {
            case "Multiply": return under * over;
            case "Screen": return 1 - (1 - under) * (1 - over);
            case "Overlay": return under < .5 ? 2 * under * over : 1 - 2 * (1 - under) * (1 - over);
            case "Darken": return Math.min(under, over);
            case "Lighten": return Math.max(under, over);
            default: return Math.abs(under - over);
        }
    }

    @Test
    public void aLayerBlendsWithThePhotoUnderIt() throws Exception {
        newDrawing("jb-daily-blend");
        int[][] at = new int[4][];                                                          // the photo, the layer over it, the last mode, Multiply
        step("a photo, and a layer over it", () -> {
            aPhoto();
            letGo();
            at[0] = page("1-photo");
            layers(true);
            press("Add a layer above");
            gradient();
            layers(false);
            at[1] = page("2-layer");
            changed(at[0], at[1], .5, "the gradient covers the photo");
        });
        for (String mode : MODES) step(mode, () -> {
            options();
            press("Blend: ");
            press("Blend mode " + mode);
            layers(false);
            int[] is = page("3-" + mode.toLowerCase(Locale.ROOT)), should = new int[is.length];
            for (int i = 0; i < is.length; i++) {
                if (at[0][i] == 0 || at[1][i] == 0 || apart(at[0][i], 0xFFFFFFFF) < 20) continue;      // (on the photo only)
                int c = 0xFF000000;
                for (int s = 0; s <= 16; s += 8) c |= (int) Math.round(255 * blend(mode, (at[0][i] >> s & 255) / 255.0, (at[1][i] >> s & 255) / 255.0)) << s;
                should[i] = c;
            }
            double[] d = differ(is, should, 8);
            check(d[2] > 300 && d[0] <= .01, String.format(Locale.ROOT, "%s is its own sum on the photo (%.1f%% of %.0f places off by more than 8, the most %.0f)", mode, d[0] * 100, d[2], d[1]));
            at[2] = is;
            if (mode.equals("Multiply")) at[3] = is;
        });
        step("undone and done again", () -> {
            for (int i = 1; i < MODES.length; i++) undo();
            same(at[3], page("4-undo-to-multiply"), 4, "an Undo for each mode goes back to Multiply");
            undo();
            same(at[1], page("5-undo-to-normal"), 4, "one more to the plain layer");
            for (String ignored : MODES) redo();
            same(at[2], page("6-redone"), 4, "and the Redos to the last mode");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(at[2], page("7-reopened"), 6, "the drawing is as it was left");
        });
        end();
    }
}