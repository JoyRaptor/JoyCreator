package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The colours JoyBrush reads under its icons and the eyedropper are the ones on the screen, at the place asked for. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushColoursReadTest extends JoyBrushLooks {
    private static final int ACROSS = 20, DOWN = 30;

    @Test
    public void whatIsReadIsWhatIsSeen() throws Exception {
        newDrawing("jb-colours-read");
        step("a photo's four colours", () -> {
            aPhoto();
            letGo();
            Emu.sleep(5000);
            Bitmap s = Emu.screen();
            shot("1-screen");
            View canvas = (View) call(get(jb, "canvas"), "getView");
            int[] at = new int[2];
            Emu.ins().runOnMainSync(() -> canvas.getLocationOnScreen(at));
            float[] all = new float[2 * ACROSS * DOWN];
            for (int i = 0; i < ACROSS * DOWN; i++) {
                all[2 * i] = canvas.getWidth() * (.18f + .6f * (i % ACROSS) / (ACROSS - 1));
                all[2 * i + 1] = canvas.getHeight() * (.2f + .6f * (i / ACROSS) / (DOWN - 1));
            }
            same(canvas, s, at, all, "all over the page");
            same(canvas, s, at, new float[]{all[0], all[1], all[2 * ACROSS - 2], all[2 * ACROSS - 1], all[all.length - 2], all[all.length - 1]}, "three places far apart");
            same(canvas, s, at, new float[]{all[all.length / 2], all[all.length / 2 + 1]}, "one place");
        });
        end();
    }

    private void same(View canvas, Bitmap s, int[] at, float[] p, String what) throws Exception {
        CountDownLatch l = new CountDownLatch(1);
        int[][] got = {null};
        kotlin.jvm.functions.Function1<int[], kotlin.Unit> hear = c -> { got[0] = c; l.countDown(); return kotlin.Unit.INSTANCE; };
        ui(() -> call(canvas, "sampleScreen", p, hear));
        if (!l.await(60, TimeUnit.SECONDS)) throw new AssertionError(what + ": no answer");
        int off = 0, looked = 0;
        java.util.Set<Integer> kinds = new java.util.HashSet<>();
        for (int i = 0; i < p.length / 2; i++) {
            int seen = around(s, p[2 * i] + at[0], p[2 * i + 1] + at[1]);
            if (seen == 0) continue;                                                        // an edge between two colours
            looked++;
            kinds.add(seen >> 21 & 7 | (seen >> 13 & 7) << 3 | (seen >> 5 & 7) << 6);
            if (apart(seen, got[0][i]) > 16) off++;
        }
        check(got[0].length == p.length / 2 && looked >= p.length / 2 * 3 / 4 && off == 0, what + ": " + looked + " places looked at, " + kinds.size() + " kinds of colour, " + off + " read wrong");
        if (p.length > 100) check(kinds.size() >= 4, "the page has colours to tell apart");
    }
}
