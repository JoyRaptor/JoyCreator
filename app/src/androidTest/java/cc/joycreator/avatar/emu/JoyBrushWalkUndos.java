package cc.joycreator.avatar.emu;

import android.view.View;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** What the two walks of many edits share: each edit is kept as it looked, then Undo all the way to the empty page and Redo all the way back. */
abstract class JoyBrushWalkUndos extends JoyBrushWalkHand {
    private final List<int[]> pages = new ArrayList<>();
    private final List<List<String>> layers = new ArrayList<>();
    private final List<String> rects = new ArrayList<>(), edits = new ArrayList<>();

    void keep(String edit) throws Exception {
        layers(false);
        edits.add(edit);
        pages.add(page("a" + (pages.size() + 10) + "-" + edit.replace(' ', '-')));
        layers.add(names());
        rects.add(Arrays.toString(pageRect()));
    }

    void edit(String what, Step s) {
        step(what, () -> {
            s.run();
            keep(what);
        });
    }

    /** The page as it stood after that edit: its picture, its layers and its size. */
    private void stands(int i, String how, String shot) throws Exception {
        check(names().equals(layers.get(i)), how + ": the layers are " + names() + ", they were " + layers.get(i));
        String r = Arrays.toString(pageRect());
        check(r.equals(rects.get(i)), how + ": the page is " + r + ", it was " + rects.get(i));
        same(pages.get(i), page(shot), 6, how);
    }

    private boolean can(String way) {
        View b = seen(v -> v.getClass().getSimpleName().equals("TopButton") && String.valueOf(v.getContentDescription()).startsWith(way));
        return b != null && b.isEnabled();
    }

    /** The page's upper edge pulled down. */
    void cropFromAbove(double by) throws Exception {
        joybot("Files");
        press("Crop or resize the page");
        Emu.sleep(4000);
        List<double[]> all = new ArrayList<>();
        seen(v -> {
            if (!"Drag to resize".contentEquals(String.valueOf(v.getContentDescription()))) return false;
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            all.add(new double[]{at[0] + v.getWidth() / 2.0, at[1] + v.getHeight() / 2.0});
            return false;
        });
        double w = screenBox().width(), h = screenBox().height();
        double[] top = null;
        for (double[] p : all) if (top == null || p[1] < top[1] - 4 || p[1] < top[1] + 4 && Math.abs(p[0] - w / 2) < Math.abs(top[0] - w / 2)) top = p;
        if (top == null) throw new AssertionError("the page has no edges to drag");
        double[] t = top;
        shot("crop-ready");
        act(() -> drag(t[0] / w, t[1] / h, t[0] / w, t[1] / h + by));
        press("=Done");                                                                     // (Android's reader does not see the note; the views have it)
        still();
    }

    /** The page as it is when a walk begins: a broad brush in the hand. */
    void begin(String dir) throws Exception {
        newDrawingWithFolder(dir);
        step("the brush made broad", () -> {
            broad();
            colour(ROSE);
            keep("empty page");
        });
    }

    void backAndForth() throws Exception {
        int n = pages.size() - 1;
        step("Undo, all the way", () -> {
            for (int i = n - 1; i >= 0; i--) {
                undo();
                stands(i, "Undo of \"" + edits.get(i + 1) + "\"", "b" + (10 + n - i) + "-undo");
            }
            check(!can("Undo"), "on the empty page there is nothing more to undo");
        });
        step("Redo, all the way", () -> {
            for (int i = 1; i <= n; i++) {
                redo();
                stands(i, "Redo of \"" + edits.get(i) + "\"", "c" + (10 + i) + "-redo");
            }
            check(!can("Redo"), "at the last edit there is nothing more to redo");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            stands(n, "opened again", "d1-reopened");
        });
        step("exported", () -> exported("d2-canvas"));
        end();
    }
}
