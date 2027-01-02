package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, a title's letter case and its fit to width (row 382): a typed title over the film, a standing picture and a moving one
 * mixed in with Multiply. The case button goes through its three ways and back; the width chip goes to Fit, where longer words take no
 * more room; each visit to the drawer is one Undo. It moves by keys, is cut in two, the film is shortened, left and opened, and the
 * film is the paused preview.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTitleFitTest {
    private static final long[] AT = {700, 1800, 2900, 4600};
    /** Here the moving picture is still left of the title's middle. */
    private static final long TOUCH = 600;
    private static final String CASE = "Letter case: %s. Tap to change.", WIDTH = "Text width: %s. Tap to change";

    /** One touch of the case button in a visit of its own. */
    private static Bitmap nextCase(StateWalkTitleHand t, TextOverlayItem o, String was, String is) throws Exception {
        t.h.playhead(TOUCH);
        t.drawer(o, 0.5f, 0.5f, "Text");
        t.h.pressInDrawer(String.format(CASE, was));
        t.h.look.want(String.format(CASE, is), 5000);
        t.h.look.shot("case-" + is);
        Look.sleep(4000);
        t.h.look.shot("later-" + is);      // for the eye: are the old words gone from under the new?
        t.h.letGo();
        return t.see(AT[1], "case-" + is);
    }

    private static float wide(StateWalkTitleHand t, String what, Bitmap b) {
        RectF r = StateWalkTitleHand.words(b, 0.3f, 0.7f);
        t.h.look.info(what + ": the words stand at " + StateWalkShapeHand.said(r));
        if (r == null) throw new AssertionError(what + ": no words");
        return r.width();
    }

    @Test public void caseAndWidth() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-title-fit")) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            com.fadcam.ui.faditor.model.FaditorProject project = StateWalkTitleHand.films("title fit", 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(project);
            TextOverlayItem o = t.addTitle(500, "the wide river");
            Bitmap[] plain = t.sees("1-plain", AT);
            int before = h.steps();

            Bitmap first = nextCase(t, o, "Normal case", "Capitalise first letters");
            Bitmap all = nextCase(t, o, "Capitalise first letters", "All caps");
            Bitmap small = nextCase(t, o, "All caps", "Small caps");
            Bitmap none = nextCase(t, o, "Small caps", "Normal case");
            h.look.step("2-each-case-looks-its-own", () -> {
                float p = wide(t, "plain", plain[1]), f = wide(t, "first letters", first), a = wide(t, "all caps", all), s = wide(t, "small caps", small);
                if (!(f > p + 0.004f && a > f + 0.02f && s > p + 0.004f && s < a - 0.004f)) throw new AssertionError("widths " + p + ", " + f + ", " + a + ", " + s);
            });
            h.look.step("2-and-back-to-plain", () -> h.same("normal case again", none, plain[1]));
            h.look.step("2-one-undo-a-visit", () -> {
                if (h.steps() != before + 4) throw new AssertionError((h.steps() - before) + " steps for 4 visits");
                h.undoTo(before + 2);
                h.same("back to all caps", t.see(AT[1], "2-undone"), all);
            });
            h.undoTo(before + 2);

            // The width chip: Auto, Wide, Medium, Narrow, Fit, all in one visit.
            int had = h.steps();
            h.playhead(TOUCH);
            t.drawer(o, 0.5f, 0.5f, "Text");
            for (String now : new String[]{"Auto width", "Wrap · wide", "Wrap · medium", "Wrap · narrow"}) h.pressInDrawer(String.format(WIDTH, now));
            h.look.want(String.format(WIDTH, "Fit to width"), 5000);
            h.look.shot("fit");
            h.letGo();
            Bitmap fit = t.see(AT[1], "3-fit");
            float[] is = {0};
            h.look.step("3-fits-its-box", () -> {
                is[0] = wide(t, "fit", fit);
                // The box is 12 letters-high wide: 12 times a tenth of the height.
                if (Math.abs(is[0] - 1.2f * 9 / 16) > 0.04f) throw new AssertionError("the words are " + is[0] + " of the film wide, the box " + 1.2f * 9 / 16);
            });
            h.look.step("3-one-undo", () -> {
                if (h.steps() != had + 1) throw new AssertionError((h.steps() - had) + " steps for one visit");
                h.undoTo(had);
                h.same("not fitted", t.see(AT[1], "3-undone"), all);
                h.redoTo(had + 1);
                h.same("fitted again", t.see(AT[1], "3-redone"), fit);
            });
            h.redoTo(had + 1);

            // More words: the box stays, the letters get smaller.
            h.playhead(TOUCH);
            t.drawer(o, 0.5f, 0.5f, "Text");
            h.touchPicture(0.5f, 0.5f);      // the cursor into the words, then to their end
            Look.sleep(2000);
            Look.ins().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_MOVE_END);
            t.type(" at night");
            h.look.shot("longer");
            h.letGo();
            h.look.info("the title says \"" + o.getText() + "\"");
            Bitmap longer = t.see(AT[1], "4-longer");
            h.look.step("4-longer-words-same-width", () -> {
                float w = wide(t, "longer", longer);
                if (!o.getText().endsWith(" at night")) throw new AssertionError("it says \"" + o.getText() + "\"");
                if (Math.abs(w - is[0]) > 0.02f) throw new AssertionError("the words are " + w + " wide, they were " + is[0]);
            });

            // It goes down by keys.
            h.playhead(TOUCH);
            t.drawer(o, 0.5f, 0.5f, "Transform");
            h.look.tap(t.diamond("Pos Y"));
            h.playhead(4000);
            t.pull("Pos Y", 0.05f);
            h.look.shot("keyed");
            h.letGo();
            Bitmap[] keyed = t.sees("5-keyed", AT);
            h.look.step("5-it-goes-down", () -> {
                float a = StateWalkTitleHand.words(keyed[0], 0.2f, 0.76f).centerY(), b = StateWalkTitleHand.words(keyed[2], 0.2f, 0.76f).centerY(), c = StateWalkTitleHand.words(keyed[3], 0.2f, 0.76f).centerY();
                h.look.info("heights " + a + ", " + b + ", " + c);
                if (b < a + 0.02f || c < b + 0.02f) throw new AssertionError("heights " + a + ", " + b + ", " + c);
            });

            t.splitLayer(o, 2400);
            Bitmap[] cut = t.sees("6-cut", AT);
            t.same("6-a-cut-changes-nothing", AT, cut, keyed);
            t.f.pullEnd(1, true, -500);
            int after = h.steps();
            Bitmap[] done = t.sees("7-shorter", AT);
            h.look.step("8-all-undone-and-done-again", () -> {
                h.undoTo(before);
                h.same("undone", t.see(AT[1], "8-undone"), plain[1]);
                h.redoTo(after);
                h.same("done again", t.see(AT[2], "8-redone"), done[2]);
            });
            h.redoTo(after);
            h.leaveAndReopen();
            t.same("9-reopened", AT, t.sees("9-reopened", AT), done);
            h.look.step("10-the-film-is-the-preview", () -> t.film(h.export(), "10-film", AT, done));
            h.end();
        }
    }
}
