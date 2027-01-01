package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import cc.joycreator.joybrush.android.JoyBrushActivity;
import cc.joycreator.joybrush.android.picture.SizedDrawing;
import kotlin.Unit;

/**
 * A mask's two aids are for the eye alone: what JoyBrush itself takes from the picture is the picture, whether they are ticked or not.
 * And what they cost a stroke on a mask, on a large page with a big soft brush.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushMaskTrueTest extends JoyBrushWalkHand {
    private static final double[] BAND = {.3, .45}, MASKED = {.5, .45};

    private interface Ask { void of(Object canvas, java.util.function.Consumer<Object> answer) throws Exception; }

    /** What the canvas answers, which comes later and on the main thread. */
    private Object asked(String what, Ask a) throws Exception {
        Object canvas = get(jb, "canvas");
        Object[] got = {null};
        boolean[] is = {false};
        Throwable[] bad = {null};
        Emu.ins().runOnMainSync(() -> {
            try {
                a.of(canvas, r -> { got[0] = r; is[0] = true; });
            } catch (Exception e) { bad[0] = e; }
        });
        if (bad[0] != null) throw new AssertionError(what, bad[0]);
        check(until(60_000, () -> is[0]), what + ": there is an answer");
        return got[0];
    }

    private int colourAt(double[] at) throws Exception {
        return (Integer) asked("the colour picked at " + at[0], (c, back) -> call(c, "sampleAt", (float) (at[0] * screenBoxOnMain()[0]), (float) (at[1] * screenBoxOnMain()[1]),
            (kotlin.jvm.functions.Function1<Integer, Unit>) argb -> { back.accept(argb); return Unit.INSTANCE; }));
    }

    private int[] screenBoxOnMain() {
        android.view.View d = jb.getWindow().getDecorView();
        return new int[]{d.getWidth(), d.getHeight()};
    }

    private String likeAt(double[] at) throws Exception {
        float[] d = doc(at[0], at[1]);
        return String.valueOf(asked("the paint like that at " + at[0], (c, back) -> call(c, "paintLike", d[0], d[1], 20f,
            (kotlin.jvm.functions.Function2<Object, Object, Unit>) (loop, why) -> { back.accept(loop); return Unit.INSTANCE; })));
    }

    private int[] small() throws Exception {
        String id = (String) call(get(jb, "canvas"), "getActiveLayerId");
        Map<?, ?> m = (Map<?, ?>) asked("the layer's small picture", (c, back) -> call(c, "layerThumbnails", Collections.singletonList(id), 120, 200, null,
            (kotlin.jvm.functions.Function1<Object, Unit>) r -> { back.accept(r); return Unit.INSTANCE; }));
        return (int[]) m.get(id);
    }

    private void aids(boolean on) {
        for (String row : new String[]{"Hidden part, faint", "Outline"}) {
            options();
            if (seen(row + (on ? ", off" : ", on")) != null) press(row + (on ? ", off" : ", on"));
            press("Done: close the layer options");
            layers(false);
        }
    }

    /** All the layer's paint copied with the brush on the mask, pasted on a layer of its own, looked at, and taken back. */
    private int[] copied(String shot) throws Exception {
        for (int i = 0; i < 3 && seen("=Select all paint") == null; i++) press("Select — ");
        press("=Select all paint");
        Emu.sleep(4000);
        press("More actions");
        press("Copy the selected paint for pasting");
        Emu.sleep(4000);
        letGo();
        addLayer();
        for (int i = 0; i < 3 && seen("=Paste paint") == null; i++) press("Select — ");
        act(() -> press("=Paste paint"));
        letGo();
        int[] p = page(shot);
        undo();
        undo();
        onLayer(1);
        option("=Paint on the mask");
        layers(false);
        return p;
    }

    private int[] filled(String shot, boolean on) throws Exception {
        float[] d = doc(MASKED[0], MASKED[1]);
        act(() -> Emu.ins().runOnMainSync(() -> {
            try { call(get(jb, "canvas"), "tapFill", d[0], d[1], null); } catch (Exception e) { throw new AssertionError(e); }
        }));
        if (on) aids(false);
        int[] p = page(shot);
        undo();
        if (on) aids(true);
        return p;
    }

    private void aMask() throws Exception {
        doc(BAND[0], BAND[1]); doc(MASKED[0], MASKED[1]);
        option("=Add mask");
        layers(false);
        brush();
        colour(0xFF000000);
    }

    @Test
    public void whatIsTakenFromThePictureIsThePicture() throws Exception {
        newDrawingWithFolder("jb-mask-true");
        int[][] small = new int[2][], copy = new int[2][], fill = new int[2][];
        String[] like = new String[2];
        step("a band with its middle hidden, the brush on the mask", () -> {
            addLayer();
            broad();
            makesLines(false);
            colour(ROSE);
            band(.2, .45, .8, .45);
            aMask();
            band(.5, .36, .5, .56);
            page("1-both");
            is(at("1-both", MASKED)[0], over(ROSE, 1 / 3.0, PAPER), 10, "the hidden part is faintly there");
        });
        step("the colour picker", () -> {
            is(colourAt(MASKED), PAPER, 2, "it takes the paper where the band is hidden, not the faint rose");
            is(colourAt(BAND), ROSE, 4, "and the band beside it");
            page("2-picked");
            is(at("2-picked", MASKED)[0], over(ROSE, 1 / 3.0, PAPER), 10, "the faint part is on the screen again after it");
        });
        step("small picture, select by colour, copy, fill: both ticked", () -> {
            small[0] = small(); like[0] = likeAt(BAND);
            check(like[0].length() > 20, "the band's outline is found (" + like[0].length() + " letters)");
            fill[0] = filled("3-filled", true);
            copy[0] = copied("4-copied");
        });
        step("the same with neither", () -> {
            aids(false);
            small[1] = small(); like[1] = likeAt(BAND);
            fill[1] = filled("5-filled-plain", false);
            copy[1] = copied("6-copied-plain");
            check(Arrays.equals(small[0], small[1]), "the layer's small picture is the same");
            check(like[0].equals(like[1]), "the colour's outline is the same");
            same(fill[0], fill[1], 0, "the bucket paints the same");
            same(copy[0], copy[1], 0, "the copy is the same");
        });
        step("the Library's picture, left while on the mask", () -> {
            aids(true);
            leaveAndReopen();
            Emu.sleep(5000);
            File[] thumb = {null};
            for (cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing d : cc.joycreator.joybrush.android.library.DrawingLibrary.list(app))
                if (d.thumbPath != null && (thumb[0] == null || new File(d.thumbPath).lastModified() > thumb[0].lastModified())) thumb[0] = new File(d.thumbPath);
            check(thumb[0] != null, "the Library has a picture of it");
            Bitmap b = BitmapFactory.decodeFile(thumb[0].getPath());
            Emu.save(b, new File(out, "7-library.png"));
            int[] r = pageRect();
            float[] m = doc(MASKED[0], MASKED[1]), w = doc(BAND[0], BAND[1]);
            int hid = b.getPixel((int) ((m[0] - r[0]) * b.getWidth() / r[2]), (int) ((m[1] - r[1]) * b.getHeight() / r[3]));
            int whole = b.getPixel((int) ((w[0] - r[0]) * b.getWidth() / r[2]), (int) ((w[1] - r[1]) * b.getHeight() / r[3]));
            is(Color.alpha(hid) == 0 ? PAPER : hid, PAPER, 8, "the hidden part is not in it");
            is(whole, ROSE, 12, "the band is");
        });
        end();
    }

    /** A stroke's frames on the mask: {how many, middle, 95 of 100, the longest}, each to the end of its drawing, in ms. */
    private double[] stroke(String what) throws Exception {
        Object stats = get(get(jb, "canvas"), "frameStats");
        call(stats, "start");
        path(60, 0, .2, .3, .8, .4, .2, .55, .8, .65);
        call(stats, "stop");
        Emu.sleep(1500);
        List<Double> ms = new java.util.ArrayList<>();
        for (Object o : (List<?>) get(stats, "busy")) ms.add((Double) o);
        Collections.sort(ms);
        if (ms.isEmpty()) throw new AssertionError(what + ": no frame was drawn");
        double[] r = {ms.size(), ms.get(ms.size() / 2), ms.get((ms.size() - 1) * 95 / 100), ms.get(ms.size() - 1)};
        log.append(String.format(Locale.ROOT, "%s: %.0f frames, the middle one %.1f ms, 95 of 100 within %.1f, the longest %.1f%n", what, r[0], r[1], r[2], r[3]));
        undo();
        return r;
    }

    @Test
    public void whatTheyCostAStroke() throws Exception {
        newDrawing("jb-mask-speed");
        jb.finish();
        Emu.sleep(3000);
        jb = open(JoyBrushActivity.class, SizedDrawing.INSTANCE.empty(app, 4096, 4096, "Large"));
        Emu.sleep(8000);
        double[][] t = new double[8][];
        step("a page of 4096 by 4096, a band on it, a big soft brush on its mask", () -> {
            int[] r = pageRect();
            check(r[2] == 4096 && r[3] == 4096, "the page is large (" + r[2] + " x " + r[3] + ")");
            addLayer();
            broad();
            colour(ROSE);
            band(.2, .45, .8, .45);
            aMask();
            press("Brush — ");
            press("Unibrush brushes");
            press("Soft.");
            if (seen("Unibrush brushes") != null) back();
            Emu.sleep(1500);
            press("Size — ");
            slide("=Size", Math.log(600 / .5) / Math.log(4096 / .5));
            log.append("the brush: ").append(call(call(get(jb, "canvas"), "getPreset"), "getName")).append(", ").append(call(call(get(jb, "tools"), "getCurrent"), "getSizePx")).append(" wide\n");
            shot("1-brush");
            back();
            Emu.sleep(1500);
            path(60, 0, .2, .35, .8, .5, .2, .6);
            Emu.sleep(4000);
            shot("2-mask");
        });
        step("the strokes, in turn", () -> {
            String[] how = {"neither", "the line alone", "the faint part alone", "both"};
            for (int round = 0; round < 2; round++) for (int i = 0; i < 4; i++) {
                boolean line = i == 1 || i == 3, faint = i >= 2;
                Object c = get(jb, "canvas");
                Emu.ins().runOnMainSync(() -> {
                    try { call(c, "setMaskOutline", line); call(c, "setMaskFaint", faint); } catch (Exception e) { throw new AssertionError(e); }
                });
                Emu.sleep(1500);
                t[round * 4 + i] = stroke("round " + (round + 1) + ", " + how[i]);
            }
            shot("3-after");
            log.append(String.format(Locale.ROOT, "beside plain, the middle frame: line %.2f, faint %.2f, both %.2f times%n",
                (t[1][1] + t[5][1]) / (t[0][1] + t[4][1]), (t[2][1] + t[6][1]) / (t[0][1] + t[4][1]), (t[3][1] + t[7][1]) / (t[0][1] + t[4][1])));
            check((t[1][1] + t[5][1]) / (t[0][1] + t[4][1]) < 1.25, "the line costs a stroke's frame less than a quarter more");
        });
        end();
    }
}