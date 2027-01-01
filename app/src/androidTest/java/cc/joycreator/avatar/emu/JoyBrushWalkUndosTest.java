package cc.joycreator.avatar.emu;

import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Many kinds of edit one after another on one page (fill, paint, layers, see-through, Multiply, the eraser, a copy, hidden, deleted, merged,
 * the page cropped from above), then Undo all the way to the empty page and Redo all the way back: each step is the picture it was.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkUndosTest extends JoyBrushWalkHand {
    private final List<int[]> pages = new ArrayList<>();
    private final List<List<String>> layers = new ArrayList<>();
    private final List<String> rects = new ArrayList<>(), edits = new ArrayList<>();

    private void keep(String edit) throws Exception {
        layers(false);
        edits.add(edit);
        pages.add(page("a" + (pages.size() + 10) + "-" + edit.replace(' ', '-')));
        layers.add(names());
        rects.add(Arrays.toString(pageRect()));
    }

    private void edit(String what, Step s) {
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
    private void cropFromAbove(double by) throws Exception {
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
        if (Emu.find("=Done", 1000) == null) {                                              // (the note with Done goes by itself; asked for again, it comes back)
            joybot("Files");
            press("Crop or resize the page");
        }
        Emu.clickText("=Done", 10_000);
        still();
    }

    @Test
    public void everyEditUndoneAndDoneAgain() throws Exception {
        newDrawingWithFolder("jb-walk-undos");
        step("the brush made broad", () -> {
            broad();
            colour(ROSE);
            keep("empty page");
        });
        edit("page filled", this::gradient);
        edit("rose band", () -> { brush(); band(.2, .4, .8, .4); });
        edit("new layer", this::addLayer);
        edit("green band", () -> { colour(LEAF); band(.5, .3, .5, .75); });
        edit("see-through", () -> opacity(.5));
        edit("Multiply", () -> {
            options();
            press("Blend: ");
            act(() -> press("Blend mode Multiply"));
        });
        edit("rubbed", () -> { eraser(); band(.4, .55, .6, .55); });
        edit("copied", () -> option("=Duplicate"));
        edit("hidden", () -> option("=Hide"));
        edit("deleted", () -> option("=Delete layer"));
        step("the layer of the green band in hand", () -> { if (inHand() != 1) onLayer(1); });
        edit("merged", () -> {
            option("=Merge down");
            if (Emu.find("This would change your picture", 3000) == null) return;
            Emu.clickText("=Merge anyway", 5000);
            Emu.sleep(4000);
        });
        edit("cropped from above", () -> cropFromAbove(.1));
        edit("blue band", () -> { brush(); colour(SEA); band(.25, .65, .75, .65); });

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
