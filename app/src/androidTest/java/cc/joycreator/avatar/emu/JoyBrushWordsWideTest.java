package cc.joycreator.avatar.emu;

import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Words in a TitleScreen look at Size 100 % stand whole on a new page; a bigger size is still the person's to choose. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWordsWideTest extends JoyBrushLooks {
    /** From where to where the words' picture runs across the page, in the page's pixels, and how high it is. */
    private double[] across() {
        Matcher m = Pattern.compile("w=(\\d+), h=(\\d+), place=\\[([^\\]]*)]").matcher(kept());
        if (!m.find()) throw new AssertionError("no words with a place: " + kept());
        double w = Double.parseDouble(m.group(1)), h = Double.parseDouble(m.group(2));
        String[] s = m.group(3).split(", ");
        double[] k = new double[9];
        for (int i = 0; i < 9; i++) k[i] = Double.parseDouble(s[i]);
        return new double[]{k[2] / k[8], (k[0] * w + k[2]) / (k[6] * w + k[8]), k[4] * h / k[8]};
    }

    private static SeekBar slider(View v) {
        if (v instanceof SeekBar && v.isShown()) return (SeekBar) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            SeekBar s = slider(((ViewGroup) v).getChildAt(i));
            if (s != null) return s;
        }
        return null;
    }

    /** The pop-up once more, and its little pictures drawn first: with them the emulator is too busy to take the keys, and Android ended the app. */
    private void again(String words) throws Exception {
        press("Text: type words");
        Emu.sleep(60_000);
        type(words);
    }

    @Test
    public void aLookIsNoWiderThanThePage() throws Exception {
        newDrawing("jb-words-wide");
        int[] page = pageRect();
        double[][] at = new double[3][];
        step("Size 100 %", () -> {
            press("Text: type words");
            type("TEST words");
            placeOnce("Dark Steel", "Place", "1-place");
            shot("2-words");
            at[0] = across();
            check(at[0][0] >= page[0] && at[0][1] <= page[2], "the words stand whole on the page: from " + Math.round(at[0][0]) + " to " + Math.round(at[0][1]) + " of " + page[2]);
            check(at[0][1] - at[0][0] > page[2] * .7, "and use its width");
        });
        step("Size 200 %", () -> {
            undo();
            again("TEST words");
            Emu.ins().runOnMainSync(() -> {
                for (View w : android.view.inspector.WindowInspector.getGlobalWindowViews()) { SeekBar s = slider(w); if (s != null) s.setProgress(175); }
            });
            placeOnce("Dark Steel", "Place", "3-place");
            shot("4-big");
            at[1] = across();
            double times = (at[1][1] - at[1][0]) / (at[0][1] - at[0][0]);
            check(times > 1.9 && times < 2.1, "twice the size is twice as wide: " + times);
        });
        step("a short word", () -> {
            undo();
            again("Joy");
            placeOnce("Dark Steel", "Place", "5-place");
            shot("6-short");
            at[2] = across();
            check(at[2][0] >= page[0] && at[2][1] <= page[2], "a short word stands whole on the page");
            check(at[2][2] > at[0][2] * 1.1, "and keeps its full size: " + Math.round(at[2][2]) + " high, the long ones " + Math.round(at[0][2]));
        });
        end();
    }
}
