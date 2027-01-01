package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * On a page cropped from its left: painted marks copied onto the layer below, seen there alone, cut from their own layer, undone and
 * done again; left, opened again and exported; and pasted into another drawing. They lie to the pixel where they were, each time.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkPasteTest extends JoyBrushWalkHand {
    private static final double HIGH = .33, LOW = .39;
    private static final double[] MARKS = {.45, HIGH, .65, HIGH, .47, LOW}, BELOW = {.45, .5, .75, .5};
    private static final int[] INKS = {ROSE, ROSE, SUN}, PAPERS = {PAPER, PAPER, PAPER}, LEAVES = {LEAF, LEAF};

    private void all(String shot, double[] places, int[] want, String what) throws Exception {
        int[] is = at(shot, places);
        for (int i = 0; i < is.length; i++) is(is[i], want[i], 8, what + ", place " + (i + 1));
    }

    /** Where that place of the drawing is on the screen now, in shares of it. */
    private double[] now(double x, double y) throws Exception {
        float[] d = doc(x, y);
        kotlin.Pair<?, ?> p = (kotlin.Pair<?, ?>) call(call(get(jb, "canvas"), "getView"), "docToScreen", d[0], d[1]);
        return new double[]{(Float) p.getFirst() / screenBox().width(), (Float) p.getSecond() / screenBox().height()};
    }

    private boolean held() { return seen("Done: let go of the selection") != null; }

    /** A loop round both marks; Select is in the hand. */
    private void loop() throws Exception {
        double[] a = now(.36, .26), b = now(.78, .45);
        for (int i = 0; i < 3 && !held(); i++) {
            path(10, 0, a[0], a[1], b[0], a[1], b[0], b[1], a[0], b[1], a[0], a[1] + .004);
            until(15_000, this::held);
        }
        if (!held()) throw new AssertionError("the loop picks nothing up");
        still();
    }

    private void more(String row) { press("More actions for the selected"); press(row); Emu.sleep(3000); }

    /** Paste from Select's own settings; what comes is let go of where it lies. */
    private void paste(String shot) throws Exception {
        press("Select — ");
        if (seen("Paste the copied paint") == null) press("Select — ");
        act(() -> press("Paste the copied paint"));
        Emu.sleep(3000);
        shot(shot);
        if (!held()) { back(); Emu.sleep(1500); }
        if (held()) letGo();
    }

    /** The page's left edge pulled inwards. */
    private void cropFromTheLeft(double by) throws Exception {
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
        if (all.isEmpty()) throw new AssertionError("the page has no edges to drag");
        double w = screenBox().width(), h = screenBox().height(), low = 1e9, high = 0;
        for (double[] p : all) { low = Math.min(low, p[1]); high = Math.max(high, p[1]); }
        double mid = (low + high) / 2;
        double[] left = null;
        for (double[] p : all) if (left == null || p[0] < left[0] - 4 || p[0] < left[0] + 4 && Math.abs(p[1] - mid) < Math.abs(left[1] - mid)) left = p;
        double[] l = left;
        shot("crop-ready");
        act(() -> drag(l[0] / w, l[1] / h, l[0] / w + by, l[1] / h));
        if (Emu.find("=Done", 1000) == null) {                                              // (the note with Done goes by itself; asked for again, it comes back)
            joybot("Files");
            press("Crop or resize the page");
        }
        Emu.clickText("=Done", 10_000);
        still();
    }

    @Test
    public void copiedPaintLiesWhereItWas() throws Exception {
        newDrawingWithFolder("jb-walk-paste");
        int[][] page = new int[3][];                                                        // cropped, pasted, cut
        step("a band, and two marks on a layer over it", () -> {
            broad();
            makesLines(false);
            colour(LEAF);
            band(.4, .5, .8, .5);
            addLayer();
            colour(ROSE);
            band(.4, HIGH, .7, HIGH);
            colour(SUN);
            band(.4, LOW, .55, LOW);
            page("0-painted");
            all("0-painted", MARKS, INKS, "the marks");
            all("0-painted", BELOW, LEAVES, "the band");
        });
        step("the page cropped from its left", () -> {
            int[] was = pageRect();
            cropFromTheLeft(.15);
            int[] is = pageRect();
            check(is[0] > was[0] + 50 && is[1] == was[1] && is[0] + is[2] == was[0] + was[2], "only its left edge came in: " + java.util.Arrays.toString(was) + ", then " + java.util.Arrays.toString(is));
            page[0] = page("1-cropped");
            all("1-cropped", MARKS, INKS, "the marks are still whole");
        });
        step("copied onto the layer below", () -> {
            press("Select — ");
            loop();
            more("Copy the selected paint");
            if (held()) letGo();
            onLayer(0);
            paste("2-pasted");
            same(page[0], page("3-pasted"), 6, "the copy lies exactly on the marks");
            onLayer(1);
            act(() -> option("=Hide"));
            layers(false);
            page[1] = page("4-alone");
            same(page[0], page[1], 6, "without the marks' own layer the copy is there, whole and in its place");
        });
        step("shown again, and the marks cut from their own layer", () -> {
            act(() -> option("=Show"));
            layers(false);
            press("Select — ");
            loop();
            more("Cut: copy the selected paint");
            if (held()) letGo();
            onLayer(0);
            act(() -> option("=Hide"));
            layers(false);
            page[2] = page("5-cut");
            all("5-cut", MARKS, PAPERS, "the marks are gone from their own layer");
        });
        step("undone and done again", () -> {
            undo();
            same(page[0], page("6-undo-hide"), 6, "one Undo shows the layer below, with its copy");
            undo();
            if (held()) letGo();
            onLayer(0);
            act(() -> option("=Hide"));
            layers(false);
            page("7-undo-cut");
            all("7-undo-cut", MARKS, INKS, "one more brings the marks back on their own layer");
            act(() -> option("=Show"));
            layers(false);
        });
        step("left and opened again", () -> {
            int[] was = pageRect();
            leaveAndReopen();
            same(page[0], page("8-reopened"), 6, "the drawing is as it was left");
            check(java.util.Arrays.equals(was, pageRect()), "the page is as small as it was");
        });
        step("exported", () -> exported("9-canvas"));
        step("pasted into another drawing", () -> {
            jb.finish();
            until(30_000, jb::isDestroyed);
            drawing = DrawingLibrary.create(app);
            openIt();
            paste("10-pasted");
            page("11-elsewhere");
            all("11-elsewhere", MARKS, INKS, "the marks lie where they lay in the first drawing");
            all("11-elsewhere", BELOW, new int[]{PAPER, PAPER}, "the band did not come with them");
        });
        end();
    }
}
