package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * STU-w-newunder: what is new lies on top. A red picture covers the middle of the film, on a lane that has a place in the order, as
 * every picture the person adds has. The strip's Text puts its words in the middle: they must be seen. The strip's Duplicate copies
 * the picture: the copy lies directly above it. A yellow picture further up stays where it is.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkNewOnTopTest {

    private static FaditorProject project(String name, boolean yellow) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("new on top " + name, 4000);
        StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, 0.5f, 0.5f, 0.6f, 3, 0, 4000);
        if (yellow) StateWalkMaskHand.picture(p, "yellow", StateWalkMaskHand.YELLOW, 0.9f, 0.1f, 0.15f, 4, 0, 4000);
        return p;
    }

    /** Every row from the top down, and what lies in it. */
    private static List<String> rows(StateWalkMaskHand h) {
        List<String> out = new ArrayList<>();
        Look.main(() -> {
            for (Track t : h.project().getTimeline().getVisualBand()) {
                StringBuilder s = new StringBuilder();
                for (TimedItem it : t.getItems()) s.append(it.getId()).append(' ');
                out.add(s.toString().trim());
            }
        });
        return out;
    }

    private static int row(List<String> rows, String item) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).contains(item)) return i;
        throw new AssertionError(item + " is on no row");
    }

    private static Set<String> all(StateWalkMaskHand h) {
        Set<String> out = new HashSet<>();
        Look.main(() -> { for (TextOverlayItem o : h.project().getTimeline().getTextOverlays()) out.add(o.getId()); });
        return out;
    }

    private static String added(StateWalkMaskHand h, Set<String> before) {
        Set<String> now = all(h);
        now.removeAll(before);
        if (now.size() != 1) throw new AssertionError("there are " + now.size() + " new things, not one");
        return now.iterator().next();
    }

    private static int white(Bitmap b) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
            int c = b.getPixel(x, y);
            if (Color.red(c) > 200 && Color.green(c) > 200 && Color.blue(c) > 200) n++;
        }
        return n;
    }

    private static void above(StateWalkMaskHand h, String what, String upper, String lower) {
        List<String> rows = rows(h);
        String line = what + " is on row " + row(rows, upper) + ", what it should lie over on row " + row(rows, lower) + " (0 is the top)";
        h.look.info(line);
        if (row(rows, upper) >= row(rows, lower)) throw new AssertionError(line);
    }

    @Test public void newWordsAreSeen() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-new-words")) {
            h.open(project("words", false));
            int before = white(h.preview(1000, "0-before"));
            Set<String> had = all(h);
            h.tool("Text");
            Look.ins().sendStringSync("HHHHH");
            Look.sleep(1500);
            h.look.shot("1-typed");
            h.closeDrawer();
            String words = added(h, had), red = h.item("red").getId();
            Bitmap seen = h.preview(1500, "2-words");
            h.look.step("the-row", () -> above(h, "the text", words, red));
            h.look.step("the-picture", () -> {
                int n = white(seen);
                h.look.info("white points: " + before + " before, " + n + " with the words");
                if (n < before + 80) throw new AssertionError("the words cannot be seen: " + before + " white points before, " + n + " after");
            });
            h.leaveAndReopen();
            h.look.step("the-row-after-reopening", () -> above(h, "the text", words, red));
            h.end();
        }
    }

    @Test public void aCopyLiesOverItsOriginal() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-new-copy")) {
            h.open(project("copy", true));
            String red = h.item("red").getId(), yellow = h.item("yellow").getId();
            h.playhead(1000);
            h.choose(red, 0.5f, 0.5f);
            List<String> rows = rows(h);
            Set<String> had = all(h);
            int steps = h.steps();
            h.tool("Duplicate");
            h.look.shot("1-copied");
            String copy = added(h, had);
            h.look.step("the-row", () -> {
                above(h, "the copy", copy, red);
                above(h, "the yellow picture", yellow, copy);
            });
            h.look.step("a-finger-meets-the-copy", () -> { h.letGo(); h.choose(copy, 0.5f, 0.5f); });
            h.look.step("undo", () -> {
                h.letGo();
                h.undoTo(steps);
                if (!rows.equals(rows(h))) throw new AssertionError("Undo left the rows " + rows(h) + ", they were " + rows);
            });
            h.look.step("redo", () -> {
                h.redoTo(steps + 1);
                above(h, "the copy", copy, red);
                above(h, "the yellow picture", yellow, copy);
            });
            h.leaveAndReopen();
            h.look.step("the-row-after-reopening", () -> above(h, "the copy", copy, red));
            h.end();
        }
    }
}