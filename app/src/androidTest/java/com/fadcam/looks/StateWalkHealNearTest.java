package com.fadcam.looks;

import android.graphics.Rect;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk (STU-healnear): a cut, and 200 ms on another one, so that the piece between can go. The button joins the film again only
 * with the playhead on the cut, as near as a thing on the timeline is pulled to an edge at that zoom (8 dp) and never over 250 ms, and says which it will do.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkHealNearTest {
    private static final long CUT = 1500, NEXT = 1700;

    private StateWalkMaskHand h;
    private StateWalkFilmHand f;

    private interface Walk { void go() throws Exception; }

    private void walk(String name, Walk w) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(name)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            h.open(StateWalkFilmHand.project(name));
            w.go();
            h.end();
        }
    }

    private EditorTimelineView strip() { return (EditorTimelineView) Look.get(h.a, "editorTimeline"); }

    private double msPerDp() {
        double[] is = {0};
        Look.main(() -> is[0] = strip().getMsPerPixel() * Look.app().getResources().getDisplayMetrics().density);
        return is[0];
    }

    private boolean heals() {
        String[] is = {null};
        Look.main(() -> is[0] = ((TextView) Look.get(h.a, "toolSplitIcon")).getText() + "/" + ((TextView) Look.get(h.a, "toolSplitLabel")).getText());
        if (is[0].equals("healing/Heal")) return true;
        if (is[0].equals("content_cut/Split")) return false;
        throw new AssertionError("the button says " + is[0]);
    }

    /** With the playhead here: what the button says, and what a press on it does to the number of clips, as one step that Undo takes back. */
    private void press(String what, long at, boolean heal) {
        h.look.step(what, () -> {
            h.playhead(at);
            int clips = f.clips(), steps = h.steps();
            boolean says = heals();
            h.look.shot(what);
            h.press(h.a.findViewById(R.id.tool_split));
            Look.sleep(1500);
            String line = what + ", at " + at + " ms, " + Math.round(8 * msPerDp()) + " ms to 8 dp: the button says " + (says ? "Heal" : "Split") + ", clips " + clips + " to " + f.clips() + ", steps " + steps + " to " + h.steps();
            h.look.info(line);
            if (says != heal || f.clips() != clips + (heal ? -1 : 1) || h.steps() != steps + 1) throw new AssertionError(line);
        });
    }

    /** Two fingers on the timeline until so many ms lie under one dp, at most or at least. */
    private void zoom(boolean in, double msPerDp) {
        Rect on = Look.placeNow((View) strip());
        for (int i = 0; i < 12 && (in ? msPerDp() > msPerDp : msPerDp() < msPerDp); i++) {
            float y = f.bar(0).centerY();
            Look.pinch(on.exactCenterX(), y, on.width() * (in ? 0.25f : 0.6f), on.width() * (in ? 0.6f : 0.25f));
            Look.sleep(1200);
        }
        if (in ? msPerDp() > msPerDp : msPerDp() < msPerDp) throw new AssertionError("NOTHING PROVEN: the timeline would not zoom, " + msPerDp() + " ms to a dp");
    }

    @Test public void aShortPieceCutOut() throws Exception {
        walk("walk-heal-near", () -> {
            h.film(0);
            int first = h.steps();
            double whole = f.length();
            press("1-the-first-cut", CUT, false);
            press("2-the-second-cut", NEXT, false);
            h.look.step("3-the-piece-between-goes", () -> {
                f.tapClip(1, 100);
                h.tool("Delete");
                h.look.info(f.told());
                h.look.shot("3-gone");
                if (f.clips() != 3 || Math.abs(whole - f.length() - (NEXT - CUT)) > 40) throw new AssertionError("without the piece: " + f.told() + ", the film was " + Math.round(whole));
            });
            h.look.step("4-one-undo-each", () -> {
                int[] clips = {4, 3, 2};
                for (int i = 0; i < 3; i++) {
                    h.undoTo(first + 2 - i);
                    if (f.clips() != clips[i]) throw new AssertionError("after " + (i + 1) + " Undo: " + f.told());
                }
            });
        });
    }

    @Test public void onTheCutItHeals() throws Exception {
        walk("walk-heal-on-it", () -> {
            h.film(0);
            press("1-cut", CUT, false);
            int cut = h.steps();
            press("2-on-the-cut", CUT, true);
            h.undoTo(cut);
            // In: 8 dp are 32 ms or less. The cut itself, and 100 ms beside it, which is far on the screen.
            zoom(true, 4);
            h.film(0);
            press("3-in-on-the-cut", CUT, true);
            h.undoTo(cut);
            h.film(1);
            press("4-in-beside-the-cut", CUT + 100, false);
            h.undoTo(cut);
            // Out: 200 ms are less than a finger can tell; beyond 250 ms it is a cut all the same, though 8 dp are more than 300 ms.
            zoom(false, 39);
            h.film(0);
            press("5-out-on-the-cut", CUT, true);
            h.undoTo(cut);
            h.film(1);
            press("6-out-a-hair-beside-it", CUT + 200, true);
            h.undoTo(cut);
            h.film(1);
            press("7-out-and-not-near", CUT + 300, false);
        });
    }

    private void says(String what, long after, boolean heal) {
        h.look.step(what, () -> {
            String line = what + ", " + Math.round(8 * msPerDp()) + " ms to 8 dp, " + after + " ms after the cut: the button says " + (heals() ? "Heal" : "Split");
            h.look.info(line);
            h.look.shot(what);
            if (heals() != heal) throw new AssertionError(line);
        });
    }

    /** The playhead stays after the cut and only two fingers change the zoom: the button's word goes with it. */
    @Test public void theWordFollowsTheZoom() throws Exception {
        walk("walk-heal-zoom", () -> {
            h.film(0);
            press("1-cut", CUT, false);
            h.film(1);
            h.playhead(CUT + 100);
            says("2-as-it-opens", 100, true);
            zoom(true, 5);
            says("3-in", 100, false);
            h.playhead(CUT + 200);
            says("4-in-further-off", 200, false);
            zoom(false, 39);
            says("5-out", 200, true);
        });
    }
}
