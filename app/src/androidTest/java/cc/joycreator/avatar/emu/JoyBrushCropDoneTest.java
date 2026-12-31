package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** "Crop or resize the page": the note with Done is there as long as the frame is, and goes with it. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushCropDoneTest extends JoyBrushExports {
    private static final String NOTE = "Drag an edge to crop";

    private boolean frame() { return seen("Drag to resize") != null; }
    private boolean done() { return Emu.find("=Done", 1000) != null && Emu.find(NOTE, 1000) != null; }

    private void crop(String shot) throws Exception {
        joybot("Files");
        press("Crop or resize the page");
        Emu.sleep(4000);
        shot(shot);
        check(frame() && done(), "the page has its frame, and the note with Done is there");
    }

    /** The middle handle of the page's lower edge, in pixels of the screen. */
    private double[] lowEdge() {
        double mid = screenBox().width() / 2.0;
        double[][] low = {null};
        seen(v -> {
            if (!"Drag to resize".contentEquals(String.valueOf(v.getContentDescription()))) return false;
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            double[] p = {at[0] + v.getWidth() / 2.0, at[1] + v.getHeight() / 2.0}, l = low[0];
            if (l == null || p[1] > l[1] + 4 || p[1] > l[1] - 4 && Math.abs(p[0] - mid) < Math.abs(l[0] - mid)) low[0] = p;
            return false;
        });
        if (low[0] == null) throw new AssertionError("the page has no edges to drag");
        return low[0];
    }

    @Test
    public void doneStaysAsLongAsTheFrame() throws Exception {
        newDrawing("jb-crop-done");
        int[][] r = new int[2][];
        step("the note waits for the person", () -> {
            r[0] = pageRect();
            crop("1-frame");
            Emu.sleep(25_000);                                                              // (no note stays longer than 14 s by itself)
            shot("2-later");
            check(frame() && done(), "half a minute later both are still there");
            double[] p = lowEdge();
            double w = screenBox().width(), h = screenBox().height();
            act(() -> drag(p[0] / w, p[1] / h, p[0] / w, p[1] / h - .12));
            r[1] = pageRect();
            check(r[1][3] < r[0][3] * .92, "the edge was dragged: " + java.util.Arrays.toString(r[0]) + ", then " + java.util.Arrays.toString(r[1]));
            Emu.sleep(20_000);
            shot("3-dragged");
            check(frame() && done(), "and after a drag");
        });
        step("another note comes over it", () -> {
            Emu.ins().runOnMainSync(() -> cc.joycreator.joybrush.android.chrome.JbPopups.note(jb, "Another note"));
            check(until(3000, () -> Emu.find("=Another note", 0) != null), "the other note is shown");
            check(until(20_000, () -> Emu.find("=Another note", 0) == null && done()), "when it has gone, Done is back");
            shot("4-back");
        });
        step("Done", () -> {
            Emu.clickText("=Done", 10_000);
            check(until(8000, () -> !frame() && Emu.find(NOTE, 0) == null), "Done takes the frame and the note away");
            Emu.sleep(5000);
            shot("5-done");
            check(!frame() && Emu.find(NOTE, 0) == null, "and they stay away");
            check(java.util.Arrays.equals(r[1], pageRect()), "the page keeps its new size");
            undo();
            check(java.util.Arrays.equals(r[0], pageRect()), "one Undo gives the old one back");
        });
        step("the frame let go another way", () -> {
            crop("6-frame");
            Object boards = get(jb, "boardController");
            Emu.ins().runOnMainSync(() -> { try { call(boards, "select", (Object) null); } catch (Exception e) { throw new AssertionError(e); } });
            check(until(8000, () -> !frame() && Emu.find(NOTE, 0) == null), "the note goes with the frame");
            shot("7-let-go");
        });
        end();
    }
}