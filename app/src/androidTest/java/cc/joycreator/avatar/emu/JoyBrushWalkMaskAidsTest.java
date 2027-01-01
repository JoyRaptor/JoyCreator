package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * A mask's two aids, in its layer's options: a thin line along its edge, and what it hides still faintly there. They show while the brush
 * is on the mask and never otherwise: not when the brush is off it, not in a file. Each goes with its tick, and the ticks are remembered.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkMaskAidsTest extends JoyBrushWalkHand {
    /** Of the rose band: whole, hidden; and a hidden place of the page with nothing painted on it. */
    private static final double[] BAND = {.3, .45}, MASKED = {.5, .45}, EMPTY = {.5, .53};
    private static final int DARK = 0xFF000000;

    /** Where the line is between the whole part of the band and its hidden part: {dark pixels, white ones}, on the band's middle. */
    private int[] line(String shot) throws Exception {
        Bitmap b = picture(shot);
        Object view = call(get(jb, "canvas"), "getView");
        float[] l = doc(BAND[0], BAND[1]), m = doc(MASKED[0], MASKED[1]);
        kotlin.Pair<?, ?> p = (kotlin.Pair<?, ?>) call(view, "docToScreen", l[0], l[1]), q = (kotlin.Pair<?, ?>) call(view, "docToScreen", m[0], m[1]);
        int y = Math.round((Float) p.getSecond()), dark = 0, white = 0;
        for (int x = Math.round((Float) p.getFirst()); x <= Math.round((Float) q.getFirst()); x++) {
            int c = b.getPixel(x, y), hi = Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c))), lo = Math.min(Color.red(c), Math.min(Color.green(c), Color.blue(c)));
            if (hi < 40) dark++;
            if (lo > 245) white++;
        }
        log.append(shot).append(": ").append(dark).append(" dark and ").append(white).append(" white pixels between the two parts\n");
        return new int[]{dark, white};
    }

    private void outlined(String shot, boolean is, String when) throws Exception {
        int[] n = line(shot);
        if (is) check(n[0] >= 2 && n[0] <= 16 && n[1] >= 1, when + ": a thin line, white edged in black, lies along the mask's edge");
        else check(n[0] == 0, when + ": there is no line");
    }

    private void tick(String row, boolean on) {
        options();
        press(row + (on ? ", off" : ", on"));
        check(seen(row + (on ? ", on" : ", off")) != null, "\"" + row + "\" is " + (on ? "ticked" : "not ticked") + ", and the options stay open");
        press("Done: close the layer options");
        layers(false);
    }

    private void onMask(boolean on) { option(on ? "=Paint on the mask" : "=Paint on the layer"); layers(false); }

    @Test
    public void theAidsShowOnlyWhileTheBrushIsOnTheMask() throws Exception {
        newDrawingWithFolder("jb-walk-mask-aids");
        int[][] none = new int[1][];
        int third = over(ROSE, 1 / 3.0, PAPER);
        step("a band, and a mask over its middle", () -> {
            for (double[] d : new double[][]{BAND, MASKED, EMPTY}) doc(d[0], d[1]);
            addLayer();
            broad();
            colour(ROSE);
            band(.2, .45, .8, .45);
            option("=Add mask");
            layers(false);
            page("1-mask");
            is(at("1-mask", MASKED)[0], ROSE, 8, "a new mask shows everything");
            brush();
            colour(DARK);
            band(.5, .36, .5, .56);
            page("2-both");
            is(at("2-both", MASKED)[0], third, 10, "what the mask hides is still there, at a third");
            is(at("2-both", BAND)[0], ROSE, 8, "the rest is as it was");
            is(at("2-both", EMPTY)[0], PAPER, 8, "where nothing is painted there is nothing to see");
            outlined("2-both", true, "both ticked from the start");
        });
        step("one tick after the other", () -> {
            tick("Hidden part, faint", false);
            page("3-line-only");
            is(at("3-line-only", MASKED)[0], PAPER, 8, "without it the hidden part is gone");
            outlined("3-line-only", true, "the line alone");
            tick("Outline", false);
            page("4-none");
            is(at("4-none", MASKED)[0], PAPER, 8, "the hidden part is still gone");
            outlined("4-none", false, "neither ticked");
            tick("Hidden part, faint", true);
            page("5-faint-only");
            is(at("5-faint-only", MASKED)[0], third, 10, "the faint part alone");
            outlined("5-faint-only", false, "the faint part alone");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            onLayer(1);
            page("6-off-the-mask");
            is(at("6-off-the-mask", MASKED)[0], PAPER, 8, "with the brush on the layer the mask hides all it hides");
            outlined("6-off-the-mask", false, "with the brush on the layer");
            onMask(true);
            page("7-on-the-mask");
            is(at("7-on-the-mask", MASKED)[0], third, 10, "on the mask again, the faint part is still ticked");
            outlined("7-on-the-mask", false, "and the line is still not");
            tick("Outline", true);
            page("8-both");
            outlined("8-both", true, "ticked again");
        });
        step("one Undo is the stroke, never a tick", () -> {
            brush();
            band(.35, .4, .35, .5);
            page("9-more");
            is(at("9-more", .35, .45)[0], third, 10, "a second stroke on the mask");
            undo();
            page("10-undo");
            is(at("10-undo", .35, .45)[0], ROSE, 8, "is taken back by one Undo");
        });
        step("a file made while the brush is on the mask", () -> {
            exported0("11-canvas");
            is(inFile(MASKED)[0], PAPER, 8, "the file has nothing of the hidden part");
            is(inFile(BAND)[0], ROSE, 8, "and the band beside it");
            Bitmap with = picture("file-png");
            tick("Hidden part, faint", false);
            tick("Outline", false);
            none[0] = page("11-none");
            exported("11-none-canvas");
            check(with.sameAs(picture("file-png")), "the file made with both ticked is pixel for pixel the one made with neither");
        });
        step("the brush off the mask", () -> {
            onMask(false);
            page("12-layer");
            is(at("12-layer", MASKED)[0], PAPER, 8, "the hidden part is gone");
            outlined("12-layer", false, "off the mask");
            same(none[0], page("12-layer-again"), 0, "with neither ticked the canvas was just this while the brush was on the mask");
        });
        step("exported", () -> exported("13-canvas"));
        end();
    }

    /** As {@link #exported}, when the canvas shows more than the file is to have: only the file is fetched. */
    private void exported0(String shot) throws Exception {
        int had = fails;
        exported(shot);
        if (fails > had) { log.append("(the canvas differs from the file here, as it should: the aids are not in it)\n"); fails = had; }
    }
}