package com.fadcam.looks;

import android.content.Context;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.widget.CompoundButton;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/**
 * STATE walk, "everything snaps one way", by finger: an object dragged in the picture and a bar dragged on the timeline, let go a little
 * beside a place the Snapping panel says is caught. With the magnet it lies exactly there, without it where the finger left it, and each
 * row of the panel (hold the magnet) rules its own kind and no other. A chosen and an unchosen object are caught alike.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkSnapTest {
    private static final float X = 0.25f, Y = 0.3f, FREE = 0.4f;
    /** Beside the middle of the film, and beside the yellow picture's own middle. */
    private static final float BY_MIDDLE = 0.51f, BY_OTHER = 0.708f, OTHER = 0.7f;

    private StateWalkMaskHand h;
    private int base;

    private static void plainSettings() {
        Look.app().getSharedPreferences("studio_snap", Context.MODE_PRIVATE).edit().clear().commit();
    }

    /** One row of the magnet's panel, the magnet itself held for it. */
    private void row(String says, boolean on) throws Exception {
        h.look.hold(h.a.findViewById(R.id.btn_soft_snap), 1200, null);
        CompoundButton b = (CompoundButton) h.look.waitFor("the row " + says, v -> v instanceof CompoundButton && Look.says(v, says, true), 6000);
        Look.sleep(700);
        if (b.isChecked() != on) h.look.tap(b);
        boolean is = b.isChecked();
        h.look.shot("panel-" + says + "-" + on);
        Look.back();
        Look.sleep(900);
        if (is != on) throw new AssertionError(says + " could not be set to " + on);
    }

    /** From where it stands to there, the object chosen before or not. Where its middle then is. */
    private float[] drag(String name, boolean chosen, float x, float y) {
        h.undoTo(base);
        h.letGo();
        h.playhead(1000);
        TextOverlayItem o = h.item(name);
        float sx = o.getCenterX(), sy = o.getCenterY();
        if (chosen) { h.choose(o.getId(), sx, sy); Look.sleep(1200); }
        h.dragPicture(sx, sy, x, y);
        o = h.item(name);
        float[] is = {o.getCenterX(), o.getCenterY()};
        h.look.info(String.format(Locale.US, "%s %s, led to %.4f, %.4f, lies at %.4f, %.4f", name, chosen ? "chosen" : "not chosen", x, y, is[0], is[1]));
        if (Math.abs(is[0] - sx) < 0.05f) throw new AssertionError("it did not go along: it is at " + is[0] + ", " + is[1]);
        return is;
    }

    private void caught(String name, boolean chosen, float to, float at) {
        float x = drag(name, chosen, to, FREE)[0];
        if (Math.abs(x - at) > 0.0015f) throw new AssertionError("let go at " + to + " it lies at " + x + ", not caught by " + at);
    }

    private void free(String name, boolean chosen, float to, float at) {
        float x = drag(name, chosen, to, FREE)[0];
        if (Math.abs(x - at) < 0.0015f) throw new AssertionError("let go at " + to + " it was caught by " + at);
        if (Math.abs(x - to) > 0.008f) throw new AssertionError("let go at " + to + " it lies at " + x);
    }

    @Test public void inThePicture() throws Exception {
        plainSettings();
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-snap-picture")) {
            h = hand;
            FaditorProject p = StateWalkMaskHand.film("snap picture", 4000);
            StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, X, Y, 0.2f, 3, 0, 4000);
            StateWalkMaskHand.picture(p, "yellow", StateWalkMaskHand.YELLOW, OTHER, 0.72f, 0.2f, 1, 0, 4000);
            StateWalkMaskHand.picture(p, "turned", StateWalkMaskHand.GREEN, X, 0.78f, 0.2f, 5, 0, 4000).setRotationDeg(30);
            h.open(p);
            base = h.steps();
            for (boolean chosen : new boolean[]{true, false}) {
                String as = chosen ? "chosen" : "unchosen";
                h.look.step("1-" + as + "-the-middle-catches", () -> caught("red", chosen, BY_MIDDLE, 0.5f));
                h.look.step("1-" + as + "-another-object-catches", () -> caught("red", chosen, BY_OTHER, OTHER));
                h.look.step("1-" + as + "-a-turned-one-is-caught", () -> caught("turned", chosen, BY_MIDDLE, 0.5f));
            }
            h.look.shot("caught");
            h.look.step("2-both-ways-reach-as-far", () -> {
                StringBuilder s = new StringBuilder();
                boolean alike = true;
                for (float to : new float[]{0.51f, 0.525f, 0.535f, 0.55f}) {
                    boolean a = Math.abs(drag("red", true, to, FREE)[0] - 0.5f) < 0.0015f, b = Math.abs(drag("red", false, to, FREE)[0] - 0.5f) < 0.0015f;
                    s.append(String.format(Locale.US, " %.3f: %s / %s;", to, a ? "caught" : "free", b ? "caught" : "free"));
                    alike &= a == b;
                }
                h.look.info("caught by the middle, chosen / not chosen:" + s);
                if (!alike) throw new AssertionError("a chosen object and one not chosen are not caught alike:" + s);
            });

            h.undoTo(base);
            h.letGo();
            h.look.step("3-objects-off", () -> row("Other objects", false));
            for (boolean chosen : new boolean[]{true, false}) {
                String as = chosen ? "chosen" : "unchosen";
                h.look.step("3-" + as + "-no-object-catches", () -> free("red", chosen, BY_OTHER, OTHER));
                h.look.step("3-" + as + "-the-middle-still-does", () -> caught("red", chosen, BY_MIDDLE, 0.5f));
            }
            h.undoTo(base);
            h.letGo();
            h.look.step("4-objects-on-the-canvas-off", () -> {
                row("Other objects", true);
                row("Canvas centre & edges", false);
            });
            for (boolean chosen : new boolean[]{true, false}) {
                String as = chosen ? "chosen" : "unchosen";
                h.look.step("4-" + as + "-the-middle-does-not-catch", () -> free("red", chosen, BY_MIDDLE, 0.5f));
                h.look.step("4-" + as + "-another-object-still-does", () -> caught("red", chosen, BY_OTHER, OTHER));
            }
            h.undoTo(base);
            h.letGo();
            h.look.step("5-the-magnet-off", () -> {
                row("Canvas centre & edges", true);
                h.look.tap(h.a.findViewById(R.id.btn_soft_snap));
                Look.sleep(900);
            });
            for (boolean chosen : new boolean[]{true, false}) {
                String as = chosen ? "chosen" : "unchosen";
                h.look.step("5-" + as + "-nothing-catches", () -> {
                    free("red", chosen, BY_MIDDLE, 0.5f);
                    free("red", chosen, BY_OTHER, OTHER);
                });
            }
            h.end();
        } finally { plainSettings(); }
    }

    // on the timeline

    private EditorTimelineView strip() { return (EditorTimelineView) Look.get(h.a, "editorTimeline"); }

    private float pxPerMs() { return ((Float) Look.call(strip(), "timeToX", 1000L) - (Float) Look.call(strip(), "timeToX", 0L)) / 1000f; }

    private static float dp() { return Look.app().getResources().getDisplayMetrics().density; }

    private RectF bar(String name) {
        RectF r = (RectF) Look.call(strip(), "layerItemRectInView", h.item(name).getId());
        if (r == null) throw new AssertionError(name + " has no bar on the timeline");
        RectF on = new RectF(r);
        android.graphics.Rect v = Look.placeNow(strip());
        on.offset(v.left, v.top);
        return on;
    }

    /** The red bar held, carried to this start and 4 dp more, and let go. Gives where it starts. */
    private long carry(long start) {
        h.undoTo(base);
        long was = h.item("red").getStartMs();
        RectF r = bar("red");
        finger(r.centerX(), r.centerY(), (start - was) * pxPerMs() + 4 * dp(), 1000);
        long is = h.item("red").getStartMs();
        h.look.info("red carried from " + was + " to " + start + " and " + Math.round(4 * dp() / pxPerMs()) + " ms more, starts at " + is);
        if (is == was) throw new AssertionError("the bar did not go along");
        return is;
    }

    private static void finger(float x, float y, float by, long held) {
        long t = SystemClock.uptimeMillis();
        Look.touch(t, MotionEvent.ACTION_DOWN, x, y);
        Look.sleep(held);
        for (int i = 1; i <= 30; i++) {
            Look.touch(t, MotionEvent.ACTION_MOVE, x + by * i / 30, y);
            Look.sleep(20);
        }
        Look.sleep(300);
        Look.touch(t, MotionEvent.ACTION_UP, x + by, y);
        Look.sleep(1500);
    }

    private void starts(long at) {
        long is = carry(at);
        if (is != at) throw new AssertionError("it starts at " + is + ", not caught by " + at);
    }

    @Test public void onTheTimeline() throws Exception {
        plainSettings();
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-snap-timeline")) {
            h = hand;
            FaditorProject p = StateWalkShapeHand.films("snap timeline", "A2000 B2000");
            StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, 0.3f, 0.3f, 0.2f, 3, 300, 1100);
            StateWalkMaskHand.picture(p, "yellow", StateWalkMaskHand.YELLOW, 0.7f, 0.7f, 0.2f, 1, 2600, 3400);
            h.open(p);
            h.letGo();
            h.playhead(1500);
            h.look.shot("timeline");
            h.look.info("one second is " + pxPerMs() * 1000 + " px, " + dp() + " px to a dp");
            base = h.steps();
            h.look.step("1-another-bar-catches", () -> starts(2600));
            h.look.step("2-the-playhead-catches", () -> starts(1500));
            h.look.step("3-a-cut-of-the-film-catches", () -> starts(2000));
            h.look.step("4-a-trimmed-end-is-caught-by-the-playhead", () -> {
                h.undoTo(base);
                Look.main(() -> strip().selectLayerItemById(h.item("red").getId()));
                Look.sleep(900);
                RectF r = bar("red");
                finger(r.right - 4 * dp(), r.centerY(), 400 * pxPerMs() + 4 * dp(), 60);
                long start = h.item("red").getStartMs(), end = h.item("red").getEndMs();
                h.look.info("the end drawn to 1500 and a little more: " + start + " to " + end);
                if (start != 300 || end == 1100) throw new AssertionError("the end did not go along: " + start + " to " + end);
                if (end != 1500) throw new AssertionError("it ends at " + end + ", not caught by 1500");
            });
            h.look.step("5-zoomed-in-another-bar-catches", () -> {
                h.undoTo(base);
                h.letGo();
                android.graphics.Rect v = Look.placeNow(strip());
                float was = pxPerMs();
                Look.pinch(v.exactCenterX(), v.exactCenterY(), 60 * dp(), 90 * dp());
                Look.sleep(1200);
                h.look.shot("zoomed");
                h.look.info("one second was " + was * 1000 + " px, is " + pxPerMs() * 1000);
                starts(2600);
            });
            h.look.step("6-the-magnet-off-nothing-catches", () -> {
                h.undoTo(base);
                h.look.tap(h.a.findViewById(R.id.btn_soft_snap));
                Look.sleep(900);
                long is = carry(2600), more = Math.round(4 * dp() / pxPerMs());
                if (is == 2600 || Math.abs(is - 2600 - more) > Math.max(20, more / 2)) throw new AssertionError("it starts at " + is + ", led to " + (2600 + more));
            });
            h.end();
        } finally { plainSettings(); }
    }
}