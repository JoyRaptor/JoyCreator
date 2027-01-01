package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import cc.joycreator.joybrush.android.JoybotHands;

/**
 * DAY-12, seen: a photo's page cropped on every side, so that it no longer begins at the drawing's corner. Joybot draws on it and
 * selects what it drew, those lines are cut and pasted, Select tells the page's own photo from a mark on it; left, opened again, exported.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkCroppedPageTest extends JoyBrushWalkHand {
    /** In percent of the page: Joybot's two lines, a mark painted by hand, and places with nothing but the photo. */
    private static final double[] UPPER = {10, 25, 40, 25}, LOWER = {10, 75, 40, 75}, MARK = {65, 30, 85, 30}, BARE = {75, 60};

    /** That percent of the page as it is now, in the drawing's own pixels. */
    private double[] onPage(double x, double y) throws Exception {
        int[] r = pageRect();
        return new double[]{r[0] + x / 100 * r[2], r[1] + y / 100 * r[3]};
    }

    /** A place of the drawing, in pixels of the screen. */
    private double[] screen(double[] doc) throws Exception {
        kotlin.Pair<?, ?> p = (kotlin.Pair<?, ?>) call(call(get(jb, "canvas"), "getView"), "docToScreen", (float) doc[0], (float) doc[1]);
        return new double[]{(Float) p.getFirst(), (Float) p.getSecond()};
    }

    /** The same for a percent of the page, in shares of the screen. */
    private double[] share(double x, double y) throws Exception {
        double[] p = screen(onPage(x, y));
        return new double[]{p[0] / screenBox().width(), p[1] / screenBox().height()};
    }

    private int seenAt(String shot, double x, double y) throws Exception {
        double[] p = screen(onPage(x, y));
        return around(picture(shot), (float) p[0], (float) p[1]);
    }

    /** Joybot's lines lie at the percent it was told, and the photo is bare beside them. */
    private void lines(String shot, boolean there, String when) throws Exception {
        is(seenAt(shot, 25, UPPER[1]), there ? LEAF : RED, there ? 10 : 24, when + ", a quarter down the page: " + (there ? "the line" : "the photo's red"));
        is(seenAt(shot, 25, LOWER[1]), there ? LEAF : BLUE, there ? 10 : 24, when + ", three quarters down: " + (there ? "the line" : "the photo's blue"));
        is(seenAt(shot, 25, 40), RED, 24, when + ", between them: the photo's red");
    }

    private void tap(double x, double y) throws Exception {
        double[] p = share(x, y);
        path(1, 30, p[0], p[1], p[0], p[1]);
        Emu.sleep(4000);
    }

    private boolean held() { return seen("Done: let go of the selection") != null; }

    /** One edge of the page (0 left, 1 top, 2 right, 3 bottom) dragged to this place of the drawing. */
    private void edge(int side, double to) throws Exception {
        List<double[]> all = new ArrayList<>();
        seen(v -> {
            if (!"Drag to resize".contentEquals(String.valueOf(v.getContentDescription()))) return false;
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            all.add(new double[]{at[0] + v.getWidth() / 2.0, at[1] + v.getHeight() / 2.0});
            return false;
        });
        if (all.isEmpty()) throw new AssertionError("the page has no edges to drag");
        int a = side % 2, b = 1 - a, way = side < 2 ? 1 : -1;
        double low = 1e9, high = -1e9;
        for (double[] p : all) { low = Math.min(low, p[b]); high = Math.max(high, p[b]); }
        double mid = (low + high) / 2;
        double[] h = null;
        for (double[] p : all) if (h == null || way * p[a] < way * h[a] - 4 || way * p[a] < way * h[a] + 4 && Math.abs(p[b] - mid) < Math.abs(h[b] - mid)) h = p;
        int[] r = pageRect();
        double now = side < 2 ? r[side] : r[side - 2] + r[side];
        double by = screen(new double[]{to, to})[a] - screen(new double[]{now, now})[a], w = screenBox().width(), t = screenBox().height();
        double[] z = h.clone();
        z[a] += by;
        double[] from = h;
        act(() -> drag(from[0] / w, from[1] / t, z[0] / w, z[1] / t));
    }

    @Test
    public void joybotAndSelectOnACroppedPage() throws Exception {
        newDrawingWithFolder("jb-walk-cropped");
        int[][] page = new int[2][];                                                        // with Joybot's lines; with the mark too
        int[][] rect = new int[1][];
        step("a photo, and the page cropped into it from every side", () -> {
            broad();
            aPhoto();
            double[][] c = corners();
            Object view = call(get(jb, "canvas"), "getView");
            kotlin.Pair<?, ?> a = (kotlin.Pair<?, ?>) call(view, "screenToDoc", (float) c[0][0], (float) c[0][1]), z = (kotlin.Pair<?, ?>) call(view, "screenToDoc", (float) c[2][0], (float) c[2][1]);
            double l = (Float) a.getFirst(), t = (Float) a.getSecond(), r = (Float) z.getFirst(), b = (Float) z.getSecond();
            letGo();
            shot("1-photo");
            joybot("Files");
            press("Crop or resize the page");
            Emu.sleep(4000);
            edge(0, l + (r - l) * .12);
            edge(1, t + (b - t) * .12);
            edge(2, r - 12);
            edge(3, b - 12);
            shot("2-crop");
            press("=Done");
            still();
            rect[0] = pageRect();
            check(rect[0][0] > 40 && rect[0][1] > 40, "the page no longer begins at the drawing's corner: " + Arrays.toString(rect[0]));
            page("3-cropped");
            lines("3-cropped", false, "before Joybot");
        });
        step("Joybot draws two lines and selects one of them", () -> {
            addLayer();
            brush();
            colour(LEAF);
            log.append(JoybotHands.draw(Arrays.asList(words("line", UPPER), words("line", LOWER)), null, true, null)).append('\n');
            still();
            page[0] = page("4-drawn");
            lines("4-drawn", true, "drawn by Joybot");
            String said = JoybotHands.select(Arrays.asList("inside 5,15 45,20"), null);
            Emu.sleep(2500);
            shot("5-selected");
            check(said.contains("Selected 1 line inside the box"), "it selects the upper line by its place on the page: " + said);
            JoybotHands.select(Arrays.asList("none"), null);
        });
        step("both lines cut and pasted", () -> {
            press("Select — ");
            check(JoybotHands.select(Arrays.asList("all"), null).contains("2 lines selected now"), "both lines are selected");
            Emu.sleep(2500);
            press("More actions for the selected lines");
            act(() -> press("Cut: copy the selected lines"));
            page("6-cut");
            lines("6-cut", false, "cut");
            for (int i = 0; i < 3 && seen("Paste the copied editable lines") == null; i++) press("Select — ");
            act(() -> press("Paste the copied editable lines"));
            shot("7-pasted");
            if (held()) letGo();
            same(page[0], page("8-pasted"), 6, "pasted, they lie where they were on the page");
            lines("8-pasted", true, "pasted");
        });
        step("a mark painted on a layer of its own", () -> {
            makesLines(false);
            addLayer();
            brush();
            colour(SEA);
            double[] a = share(MARK[0], MARK[1]), b = share(MARK[2], MARK[3]);
            band(a[0], a[1], b[0], b[1]);
            page[1] = page("9-mark");
            is(seenAt("9-mark", 75, MARK[1]), SEA, 10, "the mark is where the finger went");
        });
        step("Select tells the mark from the page's own photo", () -> {
            int photo = inHand() - 2, mark = inHand();
            onLayer(mark - 1);
            press("Select — ");
            tap(75, MARK[1]);
            shot("10-mark-held");
            check(held() && inHand() == mark, "a tap on the mark picks it up, on its own layer");
            tap(BARE[0], BARE[1]);
            shot("11-let-go");
            check(!held() && inHand() == mark, "a tap beside it lets go, and does not pick up the page's photo (layer in hand " + inHand() + ")");
            tap(BARE[0], BARE[1]);
            shot("12-photo-held");
            check(held() && inHand() == photo, "with nothing held, a tap on the photo picks that up (layer in hand " + inHand() + ")");
            if (held()) letGo();
            same(page[1], page("13-after"), 6, "nothing of the picture moved");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            check(Arrays.equals(rect[0], pageRect()), "the page is the same part of the drawing: " + Arrays.toString(pageRect()));
            same(page[1], page("14-reopened"), 6, "the drawing is as it was left");
            lines("14-reopened", true, "opened again");
        });
        step("exported", () -> exported("15-canvas"));
        end();
    }

    private static String words(String kind, double[] p) { return String.format(Locale.ROOT, "%s %.0f,%.0f %.0f,%.0f", kind, p[0], p[1], p[2], p[3]); }
}