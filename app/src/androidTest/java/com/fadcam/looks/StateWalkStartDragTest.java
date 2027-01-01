package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk (STU-startdrag): a clip's own start dragged by the finger, and what lies over the clip goes with its footage. Film A is
 * 0-4000, film B 4000-7000. A red picture, a region and a bookmark lie over the later part of A, a region and a blue picture over its
 * beginning, a region over B. Dragged in: one step, and each starts on the same picture of the film as before; one Undo, one Redo.
 * Dragged out again, all is where it was, without Undo. A drag taken away by the phone midway ends where it was, as EditorTimelineView.cutTouchShort
 * has it: one step, all with their footage. Then "Leave them", the
 * second clip's start, and a clip twice as fast, and the film is the preview.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkStartDragTest {
    private StateWalkMaskHand h;
    private StateWalkFilmHand f;

    private MarkerWorkspace.State marks() { return (MarkerWorkspace.State) Look.get(h.a, "markerState"); }

    /** Every layer and mark with its times. */
    private String told() {
        StringBuilder b = new StringBuilder();
        Look.main(() -> {
            for (String n : new String[]{"early", "later"}) { TextOverlayItem o = h.item(n); b.append(n).append(' ').append(o.getStartMs()).append('-').append(o.getEndMs()).append("; "); }
            for (MarkerWorkspace.Region r : marks().sortedRegions()) b.append(r.name).append(' ').append(r.inMs).append('-').append(r.outMs).append("; ");
            for (MarkerWorkspace.Point p : marks().sortedPoints()) b.append("bookmark ").append(p.timeMs);
        });
        return b.toString();
    }

    private void are(String when, String want) {
        String is = told();
        h.look.info(when + ": " + is + "; " + f.told());
        String[] a = is.split("[ ;-]+"), b = want.split("[ ;-]+");
        boolean ok = a.length == b.length;
        for (int i = 0; ok && i < a.length; i++) {
            ok = Character.isDigit(a[i].charAt(0)) && Character.isDigit(b[i].charAt(0)) ? Math.abs(Long.parseLong(a[i]) - Long.parseLong(b[i])) <= 2 : a[i].equals(b[i]);
        }
        if (!ok) throw new AssertionError(when + ": " + is + "; it should be " + want);
    }

    private void oneStep(int before) { if (h.steps() != before + 1) throw new AssertionError((h.steps() - before) + " steps, not one"); }

    /** Pulled two seconds ago: the line would still be there. */
    private void nothingAsked(String when) {
        View[] asked = new View[1];
        Look.main(() -> asked[0] = Look.first(v -> Look.says(v, "Leave them", true) || Look.says(v, "Move them", true)));
        if (asked[0] != null) throw new AssertionError(when + ": the line asks, and no layer moved");
    }

    private long start() { return f.timeline().getClip(0).getInPointMs(); }

    @Test public void allGoesWithTheFootage() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-start-drag")) {
            h = hand;
            f = new StateWalkFilmHand(h);
            FaditorProject p = new FaditorProject("TEST walk start drag");
            p.getTimeline().addClip(StateWalkFilmHand.project("films").getTimeline().getClip(0));
            p.getTimeline().addClip(StateWalkFilmHand.project("films").getTimeline().getClip(1));
            p.setTrueLayerOrder(true);
            StateWalkMaskHand.picture(p, "early", StateWalkMaskHand.GREEN, 0.2f, 0.88f, 0.15f, 1, 200, 700);
            StateWalkMaskHand.picture(p, "later", StateWalkMaskHand.RED, 0.8f, 0.88f, 0.15f, 2, 2500, 3500);
            h.open(p);
            MarkerWorkspace.State s = marks().copy();
            s.regions.add(new MarkerWorkspace.Region("Start", 100, 600, 1));
            s.regions.add(new MarkerWorkspace.Region("Verse", 2500, 3500, 2));
            s.regions.add(new MarkerWorkspace.Region("Next", 4500, 5500, 3));
            s.points.add(new MarkerWorkspace.Point("here", 3000, 1));
            Look.call(h.a, "changeMarkerState", s, "TEST marks");
            Look.sleep(1000);
            String made = told();
            Bitmap verse = f.preview("0-verse-starts", 1, 2600), inside = f.preview("0-verse-ends", 1, 3400);
            int none = h.steps();

            f.pullEnd(0, false, 1000);
            long d = start();
            String in = "early 0-500; later " + (2500 - d) + "-" + (3500 - d) + "; Verse " + (2500 - d) + "-" + (3500 - d)
                    + "; Next " + (4500 - d) + "-" + (5500 - d) + "; bookmark " + (3000 - d);
            h.look.shot("1-dragged-in");
            h.look.step("1-dragged-in", () -> { are("dragged in", in); oneStep(none); });
            h.look.step("1-on-the-same-pictures", () -> {
                h.same("where they start", f.preview("1-verse-starts", 1, 2600 - d), verse);
                h.same("where they end", f.preview("1-verse-ends", 1, 3400 - d), inside);
            });
            h.look.step("1-one-undo-one-redo", () -> {
                h.undoTo(none);
                are("undone", made);
                h.redoTo(none + 1);
                are("done again", in);
            });
            f.pullEnd(0, false, -d - 200);      // the finger takes the end a little beside its middle; a film stops at its own beginning
            h.look.step("2-dragged-out-again", () -> {
                if (start() != 0) throw new AssertionError("the clip starts at " + start() + ", so nothing can be said");
                are("dragged out again", made);
            });
            h.undoTo(none);
            h.look.step("3-taken-away-midway", () -> {
                takenAway();
                long t = start();
                are("taken away", "early 0-500; later " + (2500 - t) + "-" + (3500 - t) + "; Verse " + (2500 - t) + "-" + (3500 - t)
                        + "; Next " + (4500 - t) + "-" + (5500 - t) + "; bookmark " + (3000 - t));
                oneStep(none);
                h.undoTo(none);
                are("taken away, undone", made);
                if (start() != 0) throw new AssertionError("undone, the clip starts at " + start());
            });
            h.undoTo(none);
            h.look.step("4-left-where-they-stood", () -> {
                f.pullEnd(0, false, 1000);
                h.look.tap(h.look.want("Leave them", 5000));
                Look.sleep(1200);
                h.look.shot("4-left");
                are("left", made);
                oneStep(none);
                h.undoTo(none);
                are("left, undone", made);
            });
            h.undoTo(none);
            h.look.step("5-the-second-clip", () -> {
                f.pullEnd(1, false, 400);
                long b = f.timeline().getClip(1).getInPointMs();
                are("the second clip's start", made.replace("Next 4500-5500", "Next " + Math.max(4000, 4500 - b) + "-" + (5500 - b)));   // its first film may be cut away
                nothingAsked("a start dragged with nothing over its clip");
            });
            h.undoTo(none);
            h.look.step("5-an-end-pulled-in", () -> {
                f.pullEnd(0, true, -300);
                long e = 4000 - f.timeline().getClip(0).getOutPointMs();
                are("the first clip's end", made.replace("Next 4500-5500", "Next " + (4500 - e) + "-" + (5500 - e)));
                nothingAsked("an end pulled in, the layers over the clip");
            });
            h.undoTo(none);
            h.look.step("6-twice-as-fast", () -> {
                f.speed(0, "2x", 2f);
                int fast = h.steps();
                String was = told();
                f.pullEnd(0, false, 500);
                long e = Math.round(start() / 2.0);
                are("dragged in, twice as fast", "early 0-500; later " + (1250 - e) + "-" + (2250 - e) + "; Verse " + (1250 - e) + "-" + (1750 - e)
                        + "; Next " + (2500 - e) + "-" + (3500 - e) + "; bookmark " + (1500 - e));
                oneStep(fast);
                h.undoTo(fast);
                are("twice as fast, undone", was);
            });
            h.undoTo(none);
            f.pullEnd(0, false, 1000);
            long g = start();
            long[] at = {2600 - g, 3400 - g, 4000 - g + 500};
            Bitmap[] seen = f.previews("7-again", 1, at);
            h.look.step("7-the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "7-film", at, seen));
            h.end();
        }
    }

    /** The clip's start pulled in, and the touch taken away by the phone before the finger is lifted. */
    private void takenAway() {
        f.tapClip(0, 700);
        RectF r = f.bar(0);
        float x = r.left + 5.5f * Look.app().getResources().getDisplayMetrics().density, y = r.centerY();
        long down = SystemClock.uptimeMillis();
        Look.touch(down, MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= 20; i++) { Look.sleep(25); Look.touch(down, MotionEvent.ACTION_MOVE, x + r.width() * 0.25f * i / 20, y); }
        if (start() < 300) throw new AssertionError("the finger did not hold the clip's start: it is at " + start());
        Look.touch(down, MotionEvent.ACTION_CANCEL, x + r.width() * 0.25f, y);
        Look.sleep(1500);
    }
}
