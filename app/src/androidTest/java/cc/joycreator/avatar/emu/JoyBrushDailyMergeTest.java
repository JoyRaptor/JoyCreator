package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Layers made one: merged down, then flattened with one hidden and with all in sight. The picture stays what it was, with undo and redo and when opened again. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyMergeTest extends JoyBrushExports {
    /** JoyBrush asks only when the picture would change; here it would not. */
    private void notAsked(String shot) throws Exception {
        boolean asks = Emu.find("This would change your picture", 3000) != null;
        check(!asks, "it does not say that the picture would change");
        if (!asks) return;
        shot(shot + "-asks");
        Emu.clickText(Emu.find("=Merge anyway", 1000) != null ? "=Merge anyway" : "=Flatten anyway", 5000);
        Emu.sleep(4000);
    }

    @Test
    public void layersAreMergedAndFlattened() throws Exception {
        newDrawingWithFolder("jb-daily-merge");
        int[][] page = new int[2][], fine = new int[2][];                                   // all of it, the top layer hidden
        int[] n = new int[1];
        step("a photo, a line over it, words on top", () -> {
            aPhoto();
            letGo();
            layers(true);
            press("Add a layer above");
            layers(false);
            press("Brush — ");
            act(() -> drag(.25, .35, .75, .4));
            press("Text: type words");
            type("Joy");
            Emu.clickText("=Place", 10_000);
            Emu.sleep(5000);
            letGo();
            page[0] = page("1-all"); fine[0] = fine("1-all");
            n[0] = names().size();
        });
        step("the words merged into the line's layer", () -> {
            option("=Merge down");
            notAsked("2-merge");
            layers(false);
            check(names().size() == n[0] - 1, "there is one layer less: " + names());
            check(!kept().contains("Joy"), "the words are paint now");
            same(page[0], page("3-merged"), 6, "the picture is the same");
            same(fine[0], fine("3-merged"), 12, "the letters too");
            undo();
            check(names().size() == n[0] && kept().contains("Joy"), "one Undo brings the words' layer back: " + layersSaid());
            same(fine[0], fine("4-undone"), 12, "with the same picture");
            redo();
            check(names().size() == n[0] - 1, "one Redo merges them again: " + names());
            same(fine[0], fine("5-redone"), 12, "with the same picture");
        });
        step("flattened with the top layer hidden", () -> {
            int top = names().size() - 1;
            pick(top);
            act(() -> option("=Hide"));
            pick(top - 1);
            layers(false);
            page[1] = page("6-hidden"); fine[1] = fine("6-hidden");
            changed(fine[0], fine[1], .005, "the line and the words are hidden");
            option("=Flatten");
            check(Emu.find("Some layers are hidden", 5000) != null, "it asks about the hidden layer");
            shot("7-asks");
            press("Keep hidden layers");
            notAsked("7-flatten");
            Emu.sleep(5000);
            layers(false);
            check(names().size() == 2, "what was in sight is one layer, the hidden one stays: " + names());
            same(fine[1], fine("8-flattened"), 12, "the picture is the same");
            undo();
            check(names().size() == n[0] - 1, "one Undo brings the layers back: " + names());
            same(fine[1], fine("9-undone"), 12, "with the same picture");
            redo();
            check(names().size() == 2, "one Redo flattens them again: " + names());
            pick(1);
            act(() -> option("=Show"));
            layers(false);
            same(fine[0], fine("10-shown"), 12, "the hidden layer shown again, the picture is whole");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[0], page("11-reopened"), 6, "the drawing is as it was left");
            same(fine[0], fine("11-reopened"), 12, "the letters too");
            check(names().size() == 2, "with its two layers: " + names());
        });
        step("all of it flattened", () -> {
            option("=Flatten");
            notAsked("12-flatten");
            Emu.sleep(5000);
            layers(false);
            check(names().size() == 1, "one layer is left: " + names());
            same(fine[0], fine("13-one"), 12, "the picture is the same");
        });
        step("exported", () -> exported("14-canvas"));
        end();
    }
}
