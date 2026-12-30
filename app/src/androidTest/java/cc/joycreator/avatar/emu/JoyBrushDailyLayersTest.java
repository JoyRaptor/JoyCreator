package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** A layer's everyday options over a photo: copied, hidden and shown, emptied, deleted, with undo and redo; words copied with their layer stay words. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyLayersTest extends JoyBrushExports {
    private int words(String w) { return kept().split("words=" + w, -1).length - 1; }

    @Test
    public void aLayerIsCopiedHiddenEmptiedAndDeleted() throws Exception {
        newDrawingWithFolder("jb-daily-layers");
        int[][] page = new int[3][];                                                        // the photo, the page without it, words on it
        int[] n = new int[3];                                                               // how many layers, the copy or the photo in hand, the other
        String[] left = new String[1];
        step("a photo's layer copied", () -> {
            aPhoto();
            letGo();
            page[0] = page("1-photo");
            n[0] = names().size();
            int photo = inHand();
            option("=Duplicate");
            layers(false);
            check(names().size() == n[0] + 1, "there is one more layer: " + names());
            same(page[0], page("2-copied"), 6, "the page looks the same");
            n[1] = inHand();
            n[2] = n[1] == photo ? photo + 1 : photo;
        });
        step("hidden and shown", () -> {
            option("=Hide");
            layers(false);
            same(page[0], page("3-one-hidden"), 6, "one of the two hidden, the other still shows the photo");
            pick(n[2]);
            act(() -> option("=Hide"));
            layers(false);
            page[1] = page("4-both-hidden");
            changed(page[0], page[1], .3, "both hidden, the photo is gone");
            act(() -> option("=Show"));
            layers(false);
            same(page[0], page("5-shown"), 6, "Show brings it back");
        });
        step("emptied", () -> {
            act(() -> option("=Clear layer"));
            layers(false);
            same(page[1], page("6-cleared"), 6, "Clear layer takes the paint away");
            check(names().size() == n[0] + 1, "and leaves the layer");
            undo();
            same(page[0], page("7-undo-clear"), 6, "one Undo gives it back");
            redo();
            same(page[1], page("8-redo-clear"), 6, "one Redo empties it again");
            undo();
        });
        step("deleted", () -> {
            act(() -> option("=Delete layer"));
            layers(false);
            same(page[1], page("9-deleted"), 6, "Delete layer takes the photo away");
            check(names().size() == n[0], "with its layer: " + names());
            undo();
            same(page[0], page("10-undo-delete"), 6, "one Undo gives it back");
            check(names().size() == n[0] + 1, "with its layer: " + names());
            redo();
            same(page[1], page("11-redo-delete"), 6, "one Redo deletes it again");
            pick(n[1] > n[2] ? n[1] - 1 : n[1]);
            act(() -> option("=Show"));
            layers(false);
            same(page[0], page("12-the-other"), 6, "the other of the two still has the whole photo");
        });
        step("words copied with their layer", () -> {
            press("Text: type words");
            type("Joy");
            Emu.clickText("=Place", 10_000);
            Emu.sleep(5000);
            letGo();
            check(words("Joy") == 1, "the words are on a layer: " + layersSaid());
            option("=Duplicate");
            layers(false);
            check(words("Joy") == 2, "the copy of their layer has words too: " + layersSaid());
            page[2] = page("13-words");
            left[0] = kept();
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[2], page("14-reopened"), 6, "the drawing is as it was left");
            check(left[0].equals(kept()), "both layers of words are kept: left " + left[0].trim().replace("\n", ", ") + "; opened " + kept().trim().replace("\n", ", "));
        });
        step("exported", () -> exported("15-canvas"));
        end();
    }
}
