package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, regions (rows 329, 164 and 1401, and the region chips of 103): the playhead's time held opens Marks; Set In there, the
 * playhead moved on, "End region here" on the floating chip. A second one is begun and given up. The chip's arrows go to the region's
 * two ends, Loop keeps the playing film inside it, the export's Range row has a chip for it and says its length. Undo and Redo, the
 * start of the film thrown away, leaving and opening. The region's own film is cut by our FFmpeg: that part is for a phone.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkRegionTest {
    private static final long IN = 1500, OUT = 4600;
    private static final String END_HERE = "End region here", CANCEL = "Cancel the half-made region", CHIP = "Region: Region 1";

    private StateWalkMaskHand h;
    private StateWalkTitleHand t;

    private void open(StateWalkMaskHand hand) throws Exception {
        h = hand;
        t = new StateWalkTitleHand(h);
        FaditorProject p = StateWalkTitleHand.films("region", 0.86f, 0.18f, 500, 6500);
        StateWalkTitleHand.title(p, "PART", 0.5f, 0.16f, 1000, 6000);
        t.f.ownFilms();
        h.open(p);
    }

    private MarkerWorkspace.State marks() { return (MarkerWorkspace.State) Look.get(h.a, "markerState"); }

    private String told() {
        StringBuilder b = new StringBuilder();
        for (MarkerWorkspace.Region r : marks().regions) b.append(r.name).append(' ').append(r.inMs).append('-').append(r.outMs).append("; ");
        b.append(marks().loopEnabled ? "loop on, " : "loop off, ").append(marks().points.size()).append(" bookmarks");
        for (MarkerWorkspace.Point q : marks().points) b.append(" at ").append(q.timeMs);
        return b.toString();
    }

    /** What the playhead's top reads, beside where the film stands. */
    private String top() {
        long at = t.s.head();
        return "the film stands at " + at + ", the playhead's top reads " + (at - (Integer) Look.get(t.f.strip(), "playheadDrawOffsetMs"));
    }

    /** The time on the playhead's top, in screen pixels. */
    private float[] time() {
        float[] at = new float[2];
        Look.main(() -> {
            RectF r = (RectF) Look.get(t.f.strip(), "chipRect");
            int[] on = new int[2];
            t.f.strip().getLocationOnScreen(on);
            at[0] = on[0] + r.centerX();
            at[1] = on[1] + r.centerY();
        });
        return at;
    }

    /** The playhead's time held, then the Regions tab. */
    private void regions() throws Exception {
        float[] at = time();
        long down = SystemClock.uptimeMillis();
        Look.touch(down, MotionEvent.ACTION_DOWN, at[0], at[1]);
        Look.sleep(1200);
        Look.touch(down, MotionEvent.ACTION_UP, at[0], at[1]);
        Look.sleep(1500);
        h.tab("Regions");
    }

    private void isRegion(String when, int region, long in, long out) {
        h.look.info(when + ": " + told());
        MarkerWorkspace.Region r = marks().regions.get(region);
        if (Math.abs(r.inMs - in) > 40 || Math.abs(r.outMs - out) > 40) throw new AssertionError(when + ": " + told() + "; it should be " + in + "-" + out);
    }

    /** By hand: In at one moment, the drawer away, the end at another. */
    private void make() throws Exception {
        h.playhead(IN);
        regions();
        h.look.shot("regions");
        h.pressInDrawer("Set In");
        Look.sleep(800);
        h.closeDrawer();
        h.playhead(OUT);
        View chip = h.look.want(END_HERE, 5000);
        h.look.shot("half-made");
        h.look.tap(chip);
        Look.sleep(1000);
        if (marks().regions.size() != 1) throw new AssertionError("no region was made: " + told());
    }

    private boolean shown(String words) {
        View[] v = {null};
        Look.main(() -> v[0] = Look.first(x -> Look.says(x, words, true)));
        return v[0] != null;
    }

    private void head(String when, long want) {
        long is = t.s.head();
        h.look.info(when + ": the playhead is at " + is);
        if (Math.abs(is - want) > 60) throw new AssertionError(when + ": the playhead is at " + is + ", not " + want);
    }

    private void rangeChip() throws Exception {
        View c = h.look.want(CHIP, 6000);
        Look.main(() -> c.requestRectangleOnScreen(new Rect(0, 0, c.getWidth(), c.getHeight()), true));
        Look.sleep(700);
        Rect row = Look.placeNow((View) c.getParent().getParent());
        for (int i = 0; i < 5 && Look.placeNow(c).right > row.right; i++) {
            Look.swipe(row.right - 0.15f * row.width(), row.exactCenterY(), row.left + 0.15f * row.width(), row.exactCenterY(), 500);
            Look.sleep(900);
        }
        h.look.tap(c);
        Look.sleep(1000);
        h.look.shot("range-region");
    }

    private void away() {
        for (int i = 0; i < 4 && shown("Export now"); i++) {
            Look.back();
            Look.sleep(1200);
        }
    }

    /** The sheet offers the region and says how long its film will be. */
    private void inTheSheet() throws Exception {
        h.letGo();
        t.openExport();
        try {
            rangeChip();
            h.look.want("Exports 00:03", 5000);
        } finally { away(); }
    }

    @Test public void madeByHandAndLooped() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-region")) {
            open(hand);
            Bitmap was = t.see(2500, "0-before");
            int before = h.steps();
            h.look.step("1-in-here-and-end-there", () -> {
                make();
                isRegion("made", 0, IN, OUT);
                if (!"Region 1".equals(marks().regions.get(0).name)) throw new AssertionError(told());
                if (h.steps() != before + 1) throw new AssertionError((h.steps() - before) + " steps for one region");
                if (shown(END_HERE)) throw new AssertionError("the chip still waits for an end");
            });
            int made = h.steps();
            h.look.step("2-a-second-given-up", () -> {
                h.playhead(5200);
                regions();
                h.pressInDrawer("Set In");
                Look.sleep(800);
                h.closeDrawer();
                h.look.want(END_HERE, 5000);
                h.look.tap(h.look.want(CANCEL, 5000));
                Look.sleep(800);
                h.look.shot("given-up");
                if (shown(END_HERE) || shown(CANCEL)) throw new AssertionError("the chip still waits for an end");
                if (marks().regions.size() != 1 || h.steps() != made) throw new AssertionError(told() + ", " + (h.steps() - made) + " more steps");
            });
            h.look.step("3-the-arrows", () -> {
                h.playhead(2500);
                h.look.tap(h.look.want("Jump to the previous mark", 5000));
                Look.sleep(1200);
                head("back", IN);
                h.look.tap(h.look.want("Jump to the next mark", 5000));
                Look.sleep(1200);
                head("on", OUT);
                h.look.tap(h.look.want("Jump to the next mark", 5000));
                Look.sleep(1200);
                head("past the last", OUT);
            });
            h.look.step("4-the-region-shows-in-its-drawer", () -> {
                regions();
                h.look.want("Region Region 1, from 0:01.5 to 0:04.6", 5000);
                h.look.shot("its-row");
                h.closeDrawer();
            });
            h.look.step("5-loop", () -> {
                regions();
                h.pressInDrawer("Loop");
                Look.sleep(800);
                h.look.shot("loop-on");
                h.closeDrawer();
                if (!marks().loopEnabled || h.steps() != made + 1) throw new AssertionError(told() + ", " + (h.steps() - made) + " steps");
                h.playhead(3000);
                h.look.info("before Play: " + top());
                View play = h.a.findViewById(R.id.btn_play_pause);
                h.look.tap(play);
                long end = SystemClock.uptimeMillis() + 20_000, last = 3000, least = 99_999, most = 0;
                int round = 0;
                StringBuilder seen = new StringBuilder();
                while (SystemClock.uptimeMillis() < end) {
                    long at = t.s.head();
                    if (at < last - 1000) round++;
                    least = Math.min(least, at);
                    most = Math.max(most, at);
                    seen.append(at).append(' ');
                    last = at;
                    Look.sleep(250);
                }
                h.look.tap(play);
                Look.sleep(1200);
                long rest = t.s.head();
                Look.sleep(1500);
                h.look.info("played: " + seen + "; went round " + round + " times");
                if (round < 2 || least < IN - 60 || most > OUT + 400) throw new AssertionError("from " + least + " to " + most + ", round " + round + " times in 20 s");
                if (t.s.head() != rest) throw new AssertionError("Pause did not hold it: " + rest + ", then " + t.s.head());
            });
            h.look.step("6-the-export-offers-it", () -> {
                int steps = h.steps();
                inTheSheet();
                if (h.steps() != steps) throw new AssertionError("the sheet made " + (h.steps() - steps) + " steps");
            });
            h.look.step("7-a-tap-on-the-time-drops-a-bookmark", () -> {
                h.playhead(2500);
                int steps = h.steps();
                String top = top();
                h.look.info("played and paused, then moved: " + top);
                float[] at = time();
                Look.tapAt(at[0], at[1]);
                Look.sleep(1500);
                h.look.shot("bookmark");
                h.look.info(told());
                if (marks().points.size() != 1 || Math.abs(marks().points.get(0).timeMs - 2500) > 40 || h.steps() != steps + 1) {
                    throw new AssertionError(top + "; " + told() + ", " + (h.steps() - steps) + " steps");
                }
            });
            h.letGo();
            int all = h.steps();
            String full = told();
            h.look.step("8-undone-and-done-again", () -> {
                h.undoTo(before);
                h.look.shot("undone");
                if (!marks().regions.isEmpty() || !marks().points.isEmpty() || marks().loopEnabled) throw new AssertionError("undone: " + told());
                if (shown("Jump to the next mark")) throw new AssertionError("the chip still stands with nothing to jump to");
                h.redoTo(all);
                if (!full.equals(told())) throw new AssertionError("done again: " + told() + ", it was " + full);
            });
            h.redoTo(all);
            h.look.step("9-the-picture-is-as-it-was", () -> h.same("the preview", t.see(2500, "9-after"), was));
            h.look.step("10-the-start-of-the-film-thrown-away", () -> {
                t.s.cutOffTheStart(500);
                h.look.info("500 ms gone before it: " + told() + " (the footage it held is now at " + (IN - 500) + "-" + (OUT - 500) + ")");
                MarkerWorkspace.Region r = marks().regions.get(0);
                if (Math.abs(r.outMs - r.inMs - (OUT - IN)) > 40) throw new AssertionError("its length changed: " + told());
            });
            String kept = told();
            h.look.step("11-reopened", () -> {
                h.leaveAndReopen();
                h.look.shot("reopened");
                if (!kept.equals(told())) throw new AssertionError("reopened: " + told() + ", it was " + kept);
                inTheSheet();
            });
            away();
            h.end();
        }
    }

    @Test public void itsFilm() throws Exception {
        Assume.assumeTrue("SKIPPED: our FFmpeg is an ARM library and does not run translated", StateWalkTitleHand.partsCanBeMade());
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-region-film")) {
            open(hand);
            long[] at = {1700, 2500, 3500, 4300};
            Bitmap[] seen = t.sees("0-whole", at);
            make();
            h.look.step("1-the-region-is-the-film", () -> t.film(t.export("region", this::rangeChip), "1-region", IN, OUT - IN, at, seen));
            h.end();
        }
    }
}
