package cc.joycreator.avatar.emu;

import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Words in a TitleScreen look at Size 100 % stand whole on a new page; a bigger size is still the person's to choose. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWordsWideTest extends JoyBrushLooks {
    /** From where to where the letters run across the page, in the page's pixels, and how high their picture is. */
    private double[] across() throws Exception {
        Letters a = letters();
        return new double[]{a.left, a.right, a.pictureBottom - a.pictureTop};
    }

    private static SeekBar slider(View v) {
        if (v instanceof SeekBar && v.isShown()) return (SeekBar) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            SeekBar s = slider(((ViewGroup) v).getChildAt(i));
            if (s != null) return s;
        }
        return null;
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
            Letters a = letters();
            double over = Math.max(page[0] - a.pictureLeft - a.room[0] * a.size, a.pictureRight - page[0] - page[2] - a.room[2] * a.size);
            check(over <= 0, "their whole picture reaches past the page by no more than the look's own room: from " + Math.round(a.pictureLeft) + " to " + Math.round(a.pictureRight));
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
