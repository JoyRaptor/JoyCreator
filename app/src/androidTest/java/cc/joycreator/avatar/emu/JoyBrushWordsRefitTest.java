package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Longer words put in place of short ones stay on the page, where they stood and as big as they fit; in a look the letters use the page's width. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWordsRefitTest extends JoyBrushLooks {
    private void onThePage(Letters a, int[] page, String what) {
        check(a.left >= page[0] && a.right <= page[0] + page[2] && a.top >= page[1] && a.bottom <= page[1] + page[3], what + ": every letter is on the page (" + a + ", the page is " + page[2] + " x " + page[3] + ")");
    }

    private void nothingWritten() {
        for (int i = 0; i < 6 && kept().contains("words="); i++) undo();
        check(!kept().contains("words="), "Undo takes the words away again");
    }

    @Test
    public void longerWordsStayOnThePage() throws Exception {
        newDrawing("jb-words-refit");
        int[] page = pageRect();
        Letters[] at = new Letters[5];
        String[] was = new String[1];
        step("plain words moved to the side, then longer ones", () -> {
            again("Joy");
            Emu.clickText("Plain letters", 10_000);
            Emu.clickText("=Place", 10_000);
            if (!until(60_000, () -> seen("Done: let go of the selection") != null)) throw new AssertionError("the words do not lie selected");
            still();
            double w = screenBox().width(), h = screenBox().height(), x = 0, y = 0;
            for (double[] k : corners()) { x += k[0] / 4 / w; y += k[1] / 4 / h; }
            double cx = x, cy = y;
            act(() -> drag(cx, cy, cx + .2, cy + .1));
            letGo();
            shot("1-at-the-side");
            at[0] = letters();
            again("Joy wins");
            Emu.clickText("=Change", 10_000);
            check(until(60_000, () -> kept().contains("words=Joy wins")), "the layer keeps the new words");
            still();
            shot("2-longer");
            at[1] = letters();
            onThePage(at[1], page, "longer plain words");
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
            onThePage(at[2], page, "a short word");
            was[0] = kept();
            again("TEST words");
            placeOnce("Dark Steel", "Change", "5-change");
            shot("6-changed");
            at[3] = letters();
            onThePage(at[3], page, "longer words in its place");
            check(at[3].right - at[3].left > page[2] * .85, "the letters use the page's width: " + Math.round(at[3].right - at[3].left) + " of " + page[2]);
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
            onThePage(at[4], page, "placed words");
            check(at[4].right - at[4].left > page[2] * .85, "the letters use the page's width: " + Math.round(at[4].right - at[4].left) + " of " + page[2]);
        });
        end();
    }
}
