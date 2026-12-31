package cc.joycreator.avatar.emu;

import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Words stand where nothing lies over them: on the page and clear of the tools. Longer words put in place of short ones stay there, where
 * they stood and as big as they fit; in a look the letters use the width there is.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWordsRefitTest extends JoyBrushLooks {
    private int[] page;

    /** Every letter is on the page, and no bar of tools lies over one. */
    private void seenWhole(Letters a, String what) throws Exception {
        check(a.left >= page[0] && a.right <= page[0] + page[2] && a.top >= page[1] && a.bottom <= page[1] + page[3], what + ": every letter is on the page (" + a + ", the page is " + page[2] + " x " + page[3] + ")");
        for (double[] t : tools())
            check(a.right <= t[0] || a.left >= t[2] || a.bottom <= t[1] || a.top >= t[3], what + ": no letter is under the tools" + String.format(java.util.Locale.ROOT, " (letters %.0f to %.0f, tools %.0f to %.0f)", a.left, a.right, t[0], t[2]));
    }

    /** From where to where nothing lies over the page beside these letters. */
    private double[] free(Letters a) throws Exception {
        double from = page[0], to = page[0] + page[2];
        for (double[] t : tools()) {
            if (t[3] <= a.top || t[1] >= a.bottom) continue;
            if (t[0] + t[2] < 2 * page[0] + page[2]) from = Math.max(from, t[2]); else to = Math.min(to, t[0]);
        }
        log.append("free from ").append(Math.round(from)).append(" to ").append(Math.round(to)).append('\n');
        return new double[]{from, to};
    }

    /** As wide as there is room for, or as big as a short word is (a wide page has room to spare); in the middle of the free part. */
    private void usesTheWidth(Letters a, double full, String what) throws Exception {
        double[] f = free(a);
        double share = (a.right - a.left) / (f[1] - f[0]);
        check(share > .85 || a.size > full * .98, what + ": the letters use the free width: " + Math.round(share * 100) + " % of it, " + Math.round(a.size) + " px to the em");
        check(Math.abs(a.left + a.right - f[0] - f[1]) / 2 < page[2] * .02, what + ": in the middle of the free part");
    }

    private void nothingWritten() {
        for (int i = 0; i < 6 && kept().contains("words="); i++) undo();
        check(!kept().contains("words="), "Undo takes the words away again");
    }

    private static SeekBar slider(View v) {
        if (v instanceof SeekBar && v.isShown()) return (SeekBar) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            SeekBar s = slider(((ViewGroup) v).getChildAt(i));
            if (s != null) return s;
        }
        return null;
    }

    /** Plain words placed at this size (in hundredths) and dragged by a finger to a place of the screen (in shares of it). */
    private void plain(String words, int size, double toX, double toY) throws Exception {
        again(words);
        Emu.clickText("Plain letters", 10_000);
        Emu.ins().runOnMainSync(() -> {
            for (View w : android.view.inspector.WindowInspector.getGlobalWindowViews()) { SeekBar s = slider(w); if (s != null) s.setProgress(size - 25); }
        });
        Emu.clickText("=Place", 10_000);
        if (!until(60_000, () -> seen("Done: let go of the selection") != null)) throw new AssertionError("the words do not lie selected");
        still();
        double w = screenBox().width(), h = screenBox().height(), x = 0, y = 0;
        for (double[] k : corners()) { x += k[0] / 4 / w; y += k[1] / 4 / h; }
        double cx = x, cy = y;
        act(() -> drag(cx, cy, toX, toY));
        letGo();
    }

    private void change(String words) {
        again(words);
        Emu.clickText("=Change", 10_000);
        check(until(60_000, () -> kept().contains("words=" + words + ",")), "the layer keeps the new words");
        still();
    }

    @Test
    public void wordsStandClearOfTheEdgesAndTheTools() throws Exception {
        newDrawing("jb-words-refit");
        page = pageRect();
        Letters[] at = new Letters[9];
        String[] was = new String[1];
        step("plain words moved to the side, then longer ones", () -> {
            plain("Joy", 100, .7, .6);
            shot("1-at-the-side");
            at[0] = letters();
            change("Joy win");
            shot("2-longer");
            at[1] = letters();
            seenWhole(at[1], "longer plain words");
            check(Math.abs(at[1].size / at[0].size - 1) < .02, "as big as the short ones: " + at[0].size + ", then " + at[1].size);
            check(Math.abs(at[1].top + at[1].bottom - at[0].top - at[0].bottom) < 8, "and as high on the page");
            check(at[1].right > at[0].right - page[2] * .1, "still at the side");
            nothingWritten();
        });
        step("a short word in a look, then longer ones", () -> {
            again("Joy");
            placeOnce("Dark Steel", "Place", "3-place");
            shot("4-short");
            at[2] = letters();
            seenWhole(at[2], "a short word");
            was[0] = kept();
            again("TEST words");
            placeOnce("Dark Steel", "Change", "5-change");
            shot("6-changed");
            at[3] = letters();
            seenWhole(at[3], "longer words in its place");
            usesTheWidth(at[3], at[2].size, "longer words in its place");
            check(Math.abs(at[3].top + at[3].bottom - at[2].top - at[2].bottom) < 8, "as high on the page as the short word");
            undo();
            check(was[0].equals(kept()), "one Undo brings the short word back");
            nothingWritten();
        });
        step("the long words placed anew", () -> {
            again("TEST words");
            placeOnce("Dark Steel", "Place", "7-place");
            shot("8-placed");
            at[4] = letters();
            seenWhole(at[4], "placed words");
            usesTheWidth(at[4], at[2].size, "placed words");
            nothingWritten();
        });
        step("words above the column of tools, or below it", () -> {
            double[] t = tools().get(0);
            double high = 250, bar = screenBox().height() * .07, end = page[1] + page[3];
            boolean above = t[1] - bar > high;
            check(above || end - t[3] > high, "there is room beside the column's end: it stands from " + Math.round(t[1]) + " to " + Math.round(t[3]));
            plain("Joy", 50, .26, (above ? (t[1] + bar) / 2 : (t[3] + end) / 2) / screenBox().height());
            at[5] = letters();
            change("Joy wins");
            shot("9-past-the-column");
            at[6] = letters();
            seenWhole(at[6], "words past the column's end");
            check(Math.abs(at[6].left + at[6].right - at[5].left - at[5].right) < 8 && Math.abs(at[6].size / at[5].size - 1) < .02, "the tools are not beside them: they stay where they stood, as big (" + at[5] + ", then " + at[6] + ")");
            nothingWritten();
        });
        step("both columns open", () -> {
            layers(true);
            again("TEST words");
            placeOnce("Dark Steel", "Place", "10-place");
            shot("11-both-columns");
            at[7] = letters();
            check(tools().size() == 2, "the tools and the layers both stand over the page");
            seenWhole(at[7], "between the columns");
            usesTheWidth(at[7], at[2].size, "between the columns");
            nothingWritten();
            layers(false);
        });
        step("the page zoomed in a little", () -> {
            Object canvas = get(jb, "canvas"), view = call(canvas, "getView");
            float x = screenBox().width() / 2f, y = screenBox().height() / 2f;
            Emu.ins().runOnMainSync(() -> {
                try {
                    call(view, "setZoomAbout", x, y, 1.15f);
                    call(canvas, "requestRender");
                } catch (Exception e) { throw new AssertionError(e); }
            });
            Emu.sleep(3000);
            again("TEST words");
            placeOnce("Dark Steel", "Place", "12-place");
            shot("13-zoomed");
            at[8] = letters();
            seenWhole(at[8], "on a page zoomed in");
            nothingWritten();
        });
        step("recent colours beside the tools", () -> {
            Emu.ins().runOnMainSync(() -> {
                for (int i = 0; i < 12; i++) com.fadcam.ui.faditor.tools.ColorRecents.push(jb, 0xFF000000 | i * 0x140A05);
            });
            Emu.sleep(2000);
            check(tools().size() == 2, "the recent colours stand beside the column");
            again("TEST words");
            placeOnce("Dark Steel", "Place", "14-place");
            shot("15-recent-colours");
            Letters a = letters();
            seenWhole(a, "beside the recent colours");
        });
        end();
    }
}
