package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** A photo cut out of its layer and pasted onto another, then copied and pasted once more beside it; undone, redone and kept. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyPasteTest extends JoyBrushExports {
    /** Select's own settings (a tap on Select while it is in the hand), and Paste paint in them. */
    private void paste() {
        for (int i = 0; i < 3 && seen("=Paste paint") == null; i++) press("Select — ");
        act(() -> press("=Paste paint"));
    }

    @Test
    public void aPhotoIsCutCopiedAndPasted() throws Exception {
        newDrawingWithFolder("jb-daily-paste");
        int[][] page = new int[4][];                                                        // the photo, without it, pasted, a second one beside it
        double[][] red = new double[2][];
        int[] n = new int[1];
        step("a photo, made smaller", () -> {
            aPhoto();
            double[][] c = corners();
            double w = screenBox().width(), h = screenBox().height(), x = Math.max(c[1][0], c[2][0]), y = Math.max(c[2][1], c[3][1]), l = Math.min(c[0][0], c[3][0]), t = Math.min(c[0][1], c[1][1]);
            act(() -> drag((x - 2) / w, (y - 2) / h, (x - (x - l) / 4) / w, (y - (y - t) / 4) / h));
            page[0] = page("1-photo");
            red[0] = box(look("1-photo"), RED);
            check(red[0] != null, "the photo is there: red " + said4(red[0]));
        });
        step("cut, and pasted onto a new layer", () -> {
            press("More actions");
            act(() -> press("Cut: copy the selected paint"));
            page[1] = page("2-cut");
            check(box(look("2-cut"), RED) == null, "Cut takes the photo off the page");
            layers(true);
            press("Add a layer above");
            n[0] = inHand();
            layers(false);
            paste();
            check(seen("Done: let go of the selection") != null, "what was pasted lies picked up");
            letGo();
            page[2] = page("3-pasted");
            same(page[0], page[2], 6, "the photo is back where it was");
            check(inHand() == n[0], "on the new layer");
        });
        step("undone and done again", () -> {
            undo();
            same(page[1], page("4-undo-paste"), 6, "one Undo takes the pasted photo off");
            redo();
            same(page[2], page("5-redo-paste"), 6, "one Redo puts it back");
        });
        step("copied, and a second one moved beside it", () -> {
            for (int i = 0; i < 3 && seen("=Select all paint") == null; i++) press("Select — ");
            press("=Select all paint");
            Emu.sleep(4000);
            press("More actions");
            press("Copy the selected paint for pasting");
            Emu.sleep(4000);
            same(page[2], page("6-copied"), 6, "Copy changes nothing");
            letGo();
            paste();
            double w = screenBox().width(), h = screenBox().height();
            double[][] c = corners();
            double x = (c[0][0] + c[2][0]) / 2 / w - .08, y = (c[0][1] + c[2][1]) / 2 / h - .05;
            act(() -> drag(x, y, x + .06, y + .2));
            letGo();
            page[3] = page("7-two");
            red[1] = box(look("7-two"), RED);
            check(red[1] != null && Math.abs(red[1][0] - red[0][0]) <= .01 && Math.abs(red[1][1] - red[0][1]) <= .01 && red[1][3] > red[0][3] + .1,
                "the first stayed and the second lies lower: red " + said4(red[0]) + ", now " + said4(red[1]));
            undo(); undo();
            same(page[2], page("8-undone"), 6, "two Undos leave the first one alone");
            redo(); redo();
            same(page[3], page("9-redone"), 6, "two Redos bring the second back");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[3], page("10-reopened"), 6, "the drawing is as it was left");
        });
        step("exported", () -> exported("11-canvas"));
        end();
    }
}
