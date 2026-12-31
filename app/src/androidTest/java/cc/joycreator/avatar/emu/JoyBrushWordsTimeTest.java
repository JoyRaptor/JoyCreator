package cc.joycreator.avatar.emu;

import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Where the time goes between Place and the words: with Joybot in the pop-up, and with him out of sight. Not to land. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWordsTimeTest extends JoyBrushDaily {
    private static int hide(View v) {
        int n = 0;
        if (v.getClass().getSimpleName().contains("Joybot")) { v.setVisibility(View.INVISIBLE); return 1; }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) n += hide(((ViewGroup) v).getChildAt(i));
        return n;
    }

    @Test
    public void whereTheTimeGoes() throws Exception {
        newDrawing("jb-words-time");
        for (int k = 0; k < 6; k++) {
            boolean hidden = k % 2 == 1;
            step("round " + k, () -> {
                press("Text: type words");
                type("Creator");
                int[] n = {0};
                if (hidden) Emu.ins().runOnMainSync(() -> { for (View w : android.view.inspector.WindowInspector.getGlobalWindowViews()) n[0] += hide(w); });
                Emu.sleep(2000);
                long from = SystemClock.uptimeMillis();
                Emu.clickText("=Place", 10_000);
                long pressed = SystemClock.uptimeMillis();
                if (!until(120_000, () -> seen("Done: let go of the selection") != null)) throw new AssertionError("the words do not lie selected");
                log.append("Joybot ").append(hidden ? "out of sight (" + n[0] + ")" : "as he is").append(": ").append(SystemClock.uptimeMillis() - from)
                        .append(" ms, the press itself ").append(pressed - from).append('\n');
                letGo();
            });
        }
        android.util.Log.i("WordsTime", log.toString());
        end();
    }
}
