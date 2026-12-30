package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.graphics.Bitmap;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

import cc.joycreator.joybrush.android.JoyBrushActivity;
import cc.joycreator.joybrush.android.library.DrawingLibrary;
import cc.joycreator.joybrush.android.library.DrawingsActivity;

/** What reading JoyBrush's list of features found (12-30): a gradient forgotten, a list with no door, a menu named that is gone. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushSmallFindsTest extends JoyBrushHands {

    /** A straight gradient chosen in the bucket is still what the bucket lays after JoyBrush was closed and opened again. */
    @Test
    public void theBucketKeepsItsGradient() throws Exception {
        newDrawing("jb-bucket");
        step("a gradient, before", () -> {
            hold("Paint bucket");
            press("Fill with a straight gradient");
            press("Fill the whole page of this layer");
            back();                                                                // the settings go, the bucket stays in the hand
            Emu.sleep(1500);
            ramp("before");
            press("Undo");
        });
        step("closed and opened again", this::leaveAndReopen);
        step("a gradient, after", () -> {
            if (!Boolean.TRUE.equals(get(jb, "fillInHand"))) press("Paint bucket");
            shot("after-0-bucket");
            ramp("after");
        });
        end();
    }

    /** One drag of the bucket across the page: dark where it began, light where it ended. */
    private void ramp(String when) throws Exception {
        Bitmap was = look(when + "-1-page");
        drag(.25, .45, .7, .45);
        double from = light(was, .3, .4);
        if (untilPage(45_000, s -> from - light(s, .3, .4) > 30)) Emu.sleep(1000);
        Bitmap is = look(when + "-2-dragged");
        double a0 = light(was, .3, .4), b0 = light(was, .65, .4), a = light(is, .3, .4), m = light(is, .475, .4), b = light(is, .65, .4);
        check(a0 - a > 30 && b - a > 60 && m > a + 15 && m < b - 15, String.format(Locale.ROOT,
            "%s: the bucket lays a gradient (page %.0f and %.0f; now %.0f, %.0f, %.0f from start to end)", when, a0, b0, a, m, b));
    }

    /** Joybot, Files, Recent drawings: the list of drawings, one of them opened, and Back to the first. */
    @Test
    public void recentDrawingsHasADoor() throws Exception {
        String other = DrawingLibrary.create(app);
        newDrawing("jb-recent");
        step("Recent drawings", () -> {
            JoyBrushActivity first = jb;
            joybot("Files");
            shot("1-files");
            press("Recent drawings…");
            check(until(20_000, () -> Emu.resumed() instanceof DrawingsActivity), "the row opens the drawings list");
            Emu.sleep(2000);
            shot("2-list");
            String name = null;
            for (DrawingLibrary.Drawing d : DrawingLibrary.list(app)) if (d.file.equals(other)) name = d.name;
            press(name + ", ");
            check(until(60_000, () -> Emu.resumed() instanceof JoyBrushActivity && Emu.resumed() != first), "a drawing in it opens");
            Emu.sleep(5000);
            shot("3-other");
            JoyBrushActivity second = (JoyBrushActivity) Emu.resumed();
            check(((java.io.File) call(second, "workingFile")).getName().equals(other), "and it is the one that was tapped");
            for (int i = 0; i < 6 && Emu.resumed() != first; i++) { back(); Emu.sleep(2500); }
            check(Emu.resumed() == first, "Back leads to the first drawing again");
        });
        end();
    }

    /** Flatten's question says where its answer can be changed later, and it can be changed there. */
    @Test
    public void flattenSaysWhereItsChoiceLives() throws Exception {
        newDrawing("jb-flatten");
        step("Flatten with a hidden layer", () -> {
            if (seen("Add a layer above") == null) press("=Layers");
            press("Add a layer above");
            options();
            press("=Hide");
            if (seen("=Flatten") == null) options();
            press("=Flatten");
            shot("1-question");
            View row = seen("Don't ask again");
            String words = row == null ? "nothing" : String.valueOf(row.getContentDescription());
            check(words.contains("Joybot") && words.contains("Layers") && !words.contains("⋯"), "the question names the place: " + words);
            press("Don't ask again");
            press("Keep hidden layers");
            Emu.sleep(3000);
            joybot("Layers");
            shot("2-layers");
            check(seen("Hidden layers on Flatten: Keep") != null, "and the choice stands there");
            for (int i = 0; i < 3 && seen("Hidden layers on Flatten: Ask") == null; i++) press("Hidden layers on Flatten: ");
        });
        end();
    }

    private void options() {
        press("the layer in hand", v -> v.getContentDescription() != null && v.getContentDescription().toString().endsWith("tap again for its options, hold to move it") && isCurrent(v));
        if (seen("Done: close the layer options") == null) press("the layer in hand", v -> v.getContentDescription() != null && v.getContentDescription().toString().contains("again for its options"));
    }

    private boolean isCurrent(View v) {
        Object[] name = {null};
        try {
            Object canvas = get(jb, "canvas"), id = call(canvas, "getActiveLayerId");
            Object layer = call(call(canvas, "getLayers"), "get", id);
            name[0] = call(layer, "getName");
        } catch (Exception e) {
            return true;
        }
        return v.getContentDescription().toString().startsWith(name[0] + " ");
    }
}