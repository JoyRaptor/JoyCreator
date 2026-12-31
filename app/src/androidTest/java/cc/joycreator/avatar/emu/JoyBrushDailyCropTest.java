package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** The page cropped by its lower edge over a photo, undone, redone, kept, exported at its new size, and pulled out again with nothing lost. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyCropTest extends JoyBrushExports {
    /** The page's lower edge: its middle handle, in pixels of the screen. */
    private double[] lowEdge() {
        java.util.List<double[]> all = new java.util.ArrayList<>();
        seen(v -> {
            if (!"Drag to resize".contentEquals(String.valueOf(v.getContentDescription()))) return false;
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            all.add(new double[]{at[0] + v.getWidth() / 2.0, at[1] + v.getHeight() / 2.0});
            return false;
        });
        double mid = screenBox().width() / 2.0;
        double[] low = null;
        for (double[] p : all) if (low == null || p[1] > low[1] + 4 || p[1] > low[1] - 4 && Math.abs(p[0] - mid) < Math.abs(low[0] - mid)) low = p;
        if (low == null) throw new AssertionError("the page has no edges to drag");
        return low;
    }

    private void crop(double by, String shot) throws Exception {
        joybot("Files");
        press("Crop or resize the page");
        Emu.sleep(4000);
        shot(shot + "-ready");
        double[] p = lowEdge();
        double w = screenBox().width(), h = screenBox().height();
        act(() -> drag(p[0] / w, p[1] / h, p[0] / w, p[1] / h + by));
        shot(shot + "-dragged");
        if (Emu.find("=Done", 1000) == null) {                                              // (the note with Done goes by itself; asked for again, it comes back)
            log.append("the note with Done had gone by itself\n");
            joybot("Files");
            press("Crop or resize the page");
        }
        Emu.clickText("=Done", 10_000);
        still();
    }

    private String size() throws Exception { return java.util.Arrays.toString(pageRect()); }

    @Test
    public void thePageIsCroppedAndPulledOutAgain() throws Exception {
        newDrawingWithFolder("jb-daily-crop");
        int[][] page = new int[2][];                                                        // whole, cropped
        int[][] r = new int[3][];
        step("a photo", () -> {
            aPhoto();
            letGo();
            page[0] = page("1-photo");
            r[0] = pageRect();
        });
        step("the page cropped from below", () -> {
            crop(-.12, "2");
            r[1] = pageRect();
            check(r[1][0] == r[0][0] && r[1][1] == r[0][1] && r[1][2] == r[0][2] && r[1][3] < r[0][3] * .92 && r[1][3] > r[0][3] * .6,
                "only its lower edge went up: " + java.util.Arrays.toString(r[0]) + ", then " + size());
            page[1] = page("3-cropped");
        });
        step("undone and done again", () -> {
            undo();
            check(java.util.Arrays.equals(r[0], pageRect()), "one Undo gives the old size back: " + size());
            same(page[0], page("4-undone"), 6, "with the whole photo");
            redo();
            check(java.util.Arrays.equals(r[1], pageRect()), "one Redo crops it again: " + size());
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            check(java.util.Arrays.equals(r[1], pageRect()), "the page is as small as it was left: " + size());
            same(page[1], page("5-reopened"), 6, "with the same picture");
        });
        step("exported", () -> exported("6-canvas"));
        step("pulled out again", () -> {
            crop(.12, "7");
            r[2] = pageRect();
            check(r[2][3] > r[1][3] * 1.08, "the page is longer again: " + size());
            int[] now = page("8-pulled-out");
            for (int i = 0; i < now.length; i++) if (places()[i][1] > r[2][1] + r[2][3] - 8 || places()[i][1] > r[0][1] + r[0][3] - 8) now[i] = 0;
            same(page[0], now, 6, "what was cut had only been hidden: it is there");
        });
        end();
    }
}
