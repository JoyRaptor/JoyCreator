package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.zip.ZipFile;

/**
 * "Add mask" with paint selected: what is inside the loop shows, the rest of the layer is hidden, near the loop and far from it, and so is
 * what is clipped to it. One Undo brings back the layer and the selection. The same in every file, in a copy, flattened, and opened again.
 * Painted light far away, it shows there. Only a file with such a mask has the new version number.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkMaskSelectTest extends JoyBrushWalkHand {
    /** On the rose band: inside the loop, and outside it; the yellow band far below; the green band clipped to them, in and out of the loop. */
    private static final double[] IN = {.42, .45}, OUT = {.25, .45}, FAR = {.3, .72}, GREEN_IN = {.56, .45}, GREEN_OUT = {.72, .45};
    private static final double[] FAR_RIGHT = {.7, .72};
    private static final String SELECTED = "Done: let go of the selection";

    private void looks(String shot, int out, int far, int greenOut, String when) throws Exception {
        is(at(shot, IN)[0], ROSE, 8, when + ": the band inside the loop");
        is(at(shot, OUT)[0], out, 8, when + ": the band outside it");
        is(at(shot, FAR)[0], far, 8, when + ": the band far from it");
        is(at(shot, GREEN_IN)[0], LEAF, 8, when + ": what is clipped to it, inside");
        is(at(shot, GREEN_OUT)[0], greenOut, 8, when + ": and outside");
    }

    private void aidsOff() {
        options();
        press("Hidden part, faint, on");
        press("Outline, on");
        press("Done: close the layer options");
        layers(false);
    }

    private void loop(double x0, double y0, double x1, double y1) {
        press("Select — ");
        for (int i = 0; i < 3 && seen(SELECTED) == null; i++) {                             // (a loop can go to shutting Select's settings)
            path(10, 0, x0, y0, x1, y0, x1, y1, x0, y1, x0, y0 + .004);
            until(15_000, () -> seen(SELECTED) != null);
        }
        if (seen(SELECTED) == null) throw new AssertionError("the loop picks nothing up");
        still();
    }

    /** The saved file's version number; and in every file of this drawing (the one before, the earlier versions) it is 19 just when such a mask is in it. */
    private int saved() throws Exception {
        File now = (File) call(jb, "workingFile");
        String name = now.getName().replace(".joybrush", "");
        int version = version(now);
        File[] near = now.getParentFile().listFiles(), old = new File(new File(now.getParentFile(), "recent"), name).listFiles();
        if (near != null) for (File f : near) if (f.getName().equals(now.getName() + ".bak")) version(f);
        if (old != null) for (File f : old) if (f.getName().endsWith(".joybrush")) version(f);
        return version;
    }

    private int version(File f) throws Exception {
        try (ZipFile zip = new ZipFile(f); java.io.InputStream in = zip.getInputStream(zip.getEntry("document.json"))) {
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            byte[] part = new byte[1 << 16];
            for (int n; (n = in.read(part)) > 0; ) all.write(part, 0, n);
            String text = all.toString("UTF-8");
            int v = new org.json.JSONObject(text).getInt("version");
            boolean mask = text.contains("maskHides");
            log.append(f.getName()).append(": version ").append(v).append(mask ? ", with such a mask\n" : "\n");
            check(mask ? v == 19 : v <= 18, f.getName() + " is a version " + v + (mask ? " with" : " without") + " such a mask");
            return v;
        }
    }

    @Test
    public void theLoopShowsAndTheRestIsHidden() throws Exception {
        newDrawingWithFolder("jb-walk-mask-select");
        int[][] page = new int[4][];                                                        // painted, masked, with the far band shown again, masked anew
        step("two bands on a layer, and a third clipped to it", () -> {
            for (double[] d : new double[][]{IN, OUT, FAR, GREEN_IN, GREEN_OUT, FAR_RIGHT}) doc(d[0], d[1]);
            addLayer();
            broad();
            makesLines(false);
            colour(ROSE);
            band(.18, .45, .8, .45);
            colour(SUN);
            band(.2, .72, .8, .72);
            addLayer();
            colour(LEAF);
            band(.55, .45, .76, .45);
            act(() -> option("=Clip to layer below"));
            layers(false);
            onLayer(1);
            page[0] = page("1-painted");
            looks("1-painted", ROSE, SUN, LEAF, "painted");
        });
        step("a loop round the middle, and a mask", () -> {
            loop(.34, .36, .64, .54);
            shot("2-looped");
            double[][] box = corners();
            option("=Add mask");
            layers(false);
            check(seen(SELECTED) == null, "the selection has done its work");
            shot("3-with-the-aids");
            aidsOff();                                                                      // (they are on the screen only, and the canvas is compared)
            page[1] = page("3-masked");
            looks("3-masked", PAPER, PAPER, PAPER, "masked");
            undo();
            shot("4-undo");
            check(seen(SELECTED) != null, "one Undo brings the selection back");
            double[][] again = corners();
            for (int i = 0; i < 4; i++) check(Math.hypot(again[i][0] - box[i][0], again[i][1] - box[i][1]) < 4, "its corner " + (i + 1) + " is where it was");
            letGo();
            same(page[0], page("5-let-go"), 6, "and the whole picture with it");
            redo();
            check(seen(SELECTED) == null, "Redo spends the selection again");
            same(page[1], page("6-redo"), 6, "one Redo masks it again");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[1], page("7-reopened"), 6, "the drawing is as it was left");
            check(saved() == 19, "the file says that it needs the newer app");
        });
        step("light painted on the mask, far from the loop", () -> {
            onLayer(1);
            option("=Paint on the mask");
            layers(false);
            brush();
            colour(SUN);                                                                    // (a mask goes by how much red there is: all of it)
            band(.2, .72, .45, .72);
            page[2] = page("8-light");
            looks("8-light", PAPER, SUN, PAPER, "painted light far away");
            is(at("8-light", FAR_RIGHT)[0], PAPER, 8, "the far band shows only where light was painted");
            canvasShows = page[2];
        });
        everyKind();
        step("a copy of the layer", () -> {
            onLayer(1);
            option("=Duplicate");
            layers(false);
            page("9-copied");
            is(at("9-copied", OUT)[0], PAPER, 8, "the copy hides the band outside the loop too");
            is(at("9-copied", FAR_RIGHT)[0], PAPER, 8, "and far from it");
            undo();
            same(page[2], page("10-copy-undone"), 6, "Undo takes the copy away");
        });
        step("the mask deleted", () -> {
            onLayer(1);
            option("=Delete mask");
            layers(false);
            same(page[0], page("11-no-mask"), 6, "the paint was only hidden");
            undo();
            same(page[2], page("12-mask-back"), 6, "Undo brings the mask back");
            check(seen(SELECTED) == null, "and no selection, which was not there then");
            redo();
            leaveAndReopen();
            same(page[0], page("13-reopened"), 6, "without the mask it is opened again whole");
            check(saved() <= 18, "and an older app can open it again");
        });
        step("a mask taken back, and the brush is on the layer again", () -> {
            onLayer(1);
            loop(.34, .36, .64, .54);
            option("=Add mask");
            layers(false);
            undo();
            letGo();
            brush();
            colour(SUN);
            band(.2, .6, .45, .6);
            page("13-brush");
            is(at("13-brush", .3, .6)[0], SUN, 8, "a stroke after Undo is paint, not mask");
            undo();
            same(page[0], page("13-brush-undone"), 6, "and one Undo takes it away");
        });
        step("merged with the layer below", () -> {
            onLayer(1);
            loop(.34, .36, .64, .54);
            option("=Add mask");
            layers(false);
            onLayer(2);
            option("=Clip to layer below");                                                 // (a layer with one clipped to it is not merged)
            layers(false);
            int[] before = page("14-unclipped");
            onLayer(1);
            option("=Merge down");
            boolean asks = Emu.find("This would change your picture", 3000) != null;
            shot("14-merge");
            check(!asks, "it does not say that the picture would change");
            if (asks) { Emu.clickText("=Merge anyway", 5000); Emu.sleep(4000); }
            layers(false);
            check(names().size() == 2, "there is one layer less: " + names());
            same(before, page("14-merged"), 6, "the picture is the same");
            undo(); undo(); undo();
            check(names().size() == 3, "Undo brings the layer back: " + names());
            letGo();
            same(page[0], page("14-undone"), 6, "and, three times, the layer without its mask");
        });
        step("masked anew and flattened", () -> {
            onLayer(1);
            loop(.34, .36, .64, .54);
            option("=Add mask");
            layers(false);
            page[3] = page("14-masked");
            looks("14-masked", PAPER, PAPER, PAPER, "masked anew");
            option("=Flatten");
            layers(false);
            still();
            same(page[3], page("15-flat"), 6, "flattened, the picture is the same");
            check(names().size() == 1, "one layer: " + names());
            leaveAndReopen();
            same(page[3], page("16-reopened"), 6, "and opened again");
            check(saved() <= 18, "a flattened drawing needs no newer app");
        });
        end();
    }
}
