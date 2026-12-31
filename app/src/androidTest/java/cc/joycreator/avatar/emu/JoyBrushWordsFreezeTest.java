package cc.joycreator.avatar.emu;

import android.os.Looper;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Words are put into the page's shape beside the app's main thread, which has to stay free for fingers and keys. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWordsFreezeTest extends JoyBrushDaily {
    /** What the main thread is doing, looked at every 20 ms while [run] goes on; how often it was found shaping words. */
    private int shaping(String what, Runnable run) {
        Thread main = Looper.getMainLooper().getThread();
        boolean[] on = {true};
        int[] n = {0, 0};
        String[] where = {""};
        long from = SystemClock.uptimeMillis();
        Thread t = new Thread(() -> {
            while (on[0]) {
                n[0]++;
                for (StackTraceElement e : main.getStackTrace()) {
                    String s = e.getClassName() + "." + e.getMethodName();
                    if (!s.endsWith(".PaintClip.moved") && !s.contains(".TextStamp.of") && !s.contains(".Resample.")) continue;
                    n[1]++;
                    where[0] = s;
                    break;
                }
                SystemClock.sleep(20);
            }
        });
        t.start();
        run.run();
        on[0] = false;
        log.append(what).append(": the main thread was looked at ").append(n[0]).append(" times in ").append(SystemClock.uptimeMillis() - from)
                .append(" ms, and was shaping words ").append(n[1]).append(" times ").append(where[0]).append('\n');
        return n[1];
    }

    @Test
    public void wordsAreShapedBesideTheMainThread() throws Exception {
        newDrawing("jb-words-freeze");
        int[][] fine = new int[2][];
        int[] busy = new int[2];
        step("new words", () -> {
            press("Text: type words");
            type("Creator");
            busy[0] = shaping("Place", () -> {
                Emu.clickText("=Place", 10_000);
                if (!until(60_000, () -> seen("Done: let go of the selection") != null)) throw new AssertionError("the words do not lie selected");
            });
            still();
            act(() -> press("Flip horizontal"));
            press("More actions");
            press("Distort corners");
            Emu.sleep(3000);
            double w = screenBox().width(), h = screenBox().height();
            double[] low = null;
            for (double[] k : corners()) if (low == null || k[0] + k[1] > low[0] + low[1]) low = k;
            double[] k = low;
            act(() -> drag(k[0] / w, k[1] / h, k[0] / w, k[1] / h + .07));
            letGo();
            fine[0] = fine("1-words");
        });
        step("other words in their shape", () -> {
            press("Text: type words");
            type("Reactor");
            busy[1] = shaping("Change", () -> {
                Emu.clickText("=Change", 10_000);
                if (!until(120_000, () -> kept().contains("Reactor"))) throw new AssertionError("the layer does not keep the new words");
            });
            check(until(10_000, () -> Emu.find("The words to place on the drawing", 0) == null), "the pop-up has closed");
            still();
            fine[1] = fine("2-changed");
            check(differ(fine[0], fine[1], 24)[0] > .002, "they are other words");
            undo();
            same(fine[0], fine("3-undone"), 12, "one Undo brings the old words back");
            redo();
            same(fine[1], fine("4-redone"), 12, "one Redo the new ones");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            Emu.sleep(5000);
            same(fine[1], fine("5-reopened"), 12, "the new words stand as they were left");
        });
        step("the main thread", () -> {
            check(busy[0] == 0, "new words are not shaped on the main thread (found at it " + busy[0] + " times)");
            check(busy[1] == 0, "nor are changed words (found at it " + busy[1] + " times)");
        });
        end();
    }
}