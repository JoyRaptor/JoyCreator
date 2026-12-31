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

    private static final String[] WAYS = {"as it is", "Joybot out of sight", "the pop-up out of sight", "the old way", "as it is, the main thread looked at every 20 ms"};

    @Test
    public void whereTheTimeGoes() throws Exception {
        newDrawing("jb-words-time");
        int[] order = {0, 0, 1, 2, 3, 4, 4, 3, 2, 1, 0};                                 // (the first places new words and warms up)
        for (int at = 0; at < order.length; at++) {
            int k = at;
            int way = order[k];
            String words = k % 2 == 0 ? "Creator" : "Reactor", button = k == 0 ? "=Place" : "=Change";
            step("round " + k, () -> {
                press("Text: type words");
                type(words);
                int[] n = {0};
                if (way == 1) Emu.ins().runOnMainSync(() -> { for (View w : android.view.inspector.WindowInspector.getGlobalWindowViews()) n[0] += hide(w); });
                cc.joycreator.joybrush.android.text.TextTool.MODE = way == 2 || way == 3 ? way : 0;
                Emu.sleep(2000);
                boolean[] on = {way == 4};
                Thread main = android.os.Looper.getMainLooper().getThread();
                Thread t = new Thread(() -> { while (on[0]) { main.getStackTrace(); SystemClock.sleep(20); } });
                t.start();
                Emu.clickText(button, 10_000);
                long pressed = SystemClock.uptimeMillis();
                boolean there = until(180_000, () -> kept().contains("words=" + words));
                on[0] = false;
                log.append("TIME ").append(k).append(' ').append(WAYS[way]).append(n[0] > 0 ? " (" + n[0] + ")" : "").append(": ")
                        .append(there ? SystemClock.uptimeMillis() - pressed : -1).append(" ms from the press\n");
                android.util.Log.i("WordsTime", "round " + k + " " + WAYS[way]);
                Emu.sleep(4000);
                if (k == 0) letGo();
            });
        }
        end();
    }
}
