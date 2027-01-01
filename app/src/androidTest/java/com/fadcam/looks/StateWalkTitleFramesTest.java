package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.Handler;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.BlendModes;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * STATE walk (STU-undotitle): Undo while a title is typed hands it from its own view to the effects chain. In every frame of the app one of the
 * two shows it, never neither and never both for more than one frame, also when the chain stands still just then ({@link #HELD}) and something
 * else is done meanwhile.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTitleFramesTest {
    private static final long AT = 600;
    /** How long the chain draws nothing. */
    private static final int HELD = 4000;

    /** In every frame of the app: is the title's own view seen, and has the chain's picture its words. */
    static final class Frames implements Choreographer.FrameCallback {
        private final List<ViewGroup> layers = new ArrayList<>();
        private final TextureView chain;
        private final String id;
        private final int full;
        private final float top, bottom;
        private final long from = SystemClock.uptimeMillis();
        final StringBuilder said = new StringBuilder();
        int none, both, own, chained, longestNone, longestBoth;
        /** Done once, in the second frame running that only its own view shows it: by then the first is on the screen. */
        Runnable whenOwn;
        /** The last frame that had its own view, in ms from the start. */
        long lastOwn = -1;
        private int run;
        private long since;
        private String was = "";
        private boolean on;

        Frames(StateWalkMaskHand h, String id, int full, float top, float bottom) {
            this.id = id;
            this.full = full;
            this.top = top;
            this.bottom = bottom;
            chain = h.a.findViewById(R.id.fx_preview_view);
            for (String name : new String[]{"overlayLayer", "overlayLayerBelow"}) if (Look.get(h.a, name) instanceof ViewGroup) layers.add((ViewGroup) Look.get(h.a, name));
        }

        Frames start() {
            Look.main(() -> { on = true; Choreographer.getInstance().postFrameCallback(this); });
            return this;
        }

        int words() {
            Bitmap b = chain.isAvailable() && chain.isShown() ? chain.getBitmap(StateWalkTitleHand.W, StateWalkTitleHand.H) : null;
            return b == null ? 0 : StateWalkTitleHand.white(b, top, bottom);
        }

        private boolean own() {
            for (ViewGroup g : layers) for (int i = 0; i < g.getChildCount(); i++) {
                View v = g.getChildAt(i);
                if (v.getTag() instanceof TextOverlayItem && id.equals(((TextOverlayItem) v.getTag()).getId()) && v.isShown() && v.getAlpha() > 0f) return true;
            }
            return false;
        }

        @Override public void doFrame(long ns) {
            if (!on) return;
            long ms = SystemClock.uptimeMillis() - from;
            boolean own = own(), chained = words() > full / 3;
            String is = own ? chained ? "BOTH" : "own" : chained ? "chain" : "NONE";
            if (!is.equals(was)) { end(ms); was = is; since = ms; run = 0; }
            run++;
            if (own) lastOwn = ms;
            if (is.equals("own")) this.own++;
            if (is.equals("own") && run == 2 && whenOwn != null) { Runnable r = whenOwn; whenOwn = null; r.run(); }
            if (is.equals("chain")) this.chained++;
            if (is.equals("NONE")) { none++; longestNone = Math.max(longestNone, run); }
            if (is.equals("BOTH")) { both++; longestBoth = Math.max(longestBoth, run); }
            Choreographer.getInstance().postFrameCallback(this);
        }

        private void end(long ms) {
            if (run > 0) said.append(was).append(' ').append(run).append(" (").append(since).append('-').append(ms).append(" ms), ");
        }

        Frames stop(StateWalkMaskHand h, String name) {
            Look.main(() -> { on = false; end(SystemClock.uptimeMillis() - from); });
            h.look.info(name + ": " + said + "full " + full + "; none " + none + ", longest " + longestNone + "; both " + both + ", longest " + longestBoth);
            return this;
        }
    }

    /** A title typed into with its drawer open, the keyboard up, the chain without it. */
    private static final class Typed implements AutoCloseable {
        final StateWalkMaskHand h;
        final StateWalkTitleHand t;
        final TextOverlayItem o;
        final String id;
        /** The chain's white points when it draws the title. */
        int full;

        Typed(String as, boolean second) throws Exception {
            h = new StateWalkMaskHand("walk-title-frames-" + as);
            t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("title frames " + as, 0.86f, 0.18f, 500, 5500);
            if (second) {       // a blend, so the chain keeps it while the first one is typed
                StateWalkTitleHand.title(p, "Other", 0.15f, 0.1f, 500, 5500);
                for (TextOverlayItem i : p.getTimeline().getTextOverlays()) if ("Other".equals(i.getText())) i.setOverlayBlendMode(BlendModes.SCREEN);
            }
            t.f.ownFilms();
            h.open(p);
            o = t.addTitle(500, "Hill lane");
            id = o.getId();
            h.playhead(AT);
            t.drawer(o, 0.5f, 0.5f, "Text");
            Look.sleep(2500);
            Frames f = frames();
            Look.main(() -> full = f.words());
            h.look.step("the-chain-draws-it", () -> { if (full < 100) throw new AssertionError("NOT TRIED: the chain's picture has " + full + " white points"); });
            h.touchPicture(0.5f, 0.5f);
            Look.sleep(2500);
            Look.main(() -> { EditText e = (EditText) Look.get(Look.get(h.a, "overlayLayer"), "textEditor"); e.setSelection(e.length()); });
            t.type(" My Mill");
            Look.sleep(3000);
            int[] left = {0};
            Look.main(() -> left[0] = frames().words());
            h.look.step("its-own-view-has-it", () -> { if (left[0] > full / 3) throw new AssertionError("NOT TRIED: the chain still has " + left[0] + " white points"); });
        }

        Frames frames() { return new Frames(h, id, full, 0.35f, 0.72f); }

        void press(int button) {
            View b = h.a.findViewById(button);
            Look.main(b::performClick);
            Look.main(() -> { });
        }

        /** The chain's own thread, held: it begins no picture for so long. */
        void hold() { hold(HELD); }

        void hold(int ms) {
            Handler gl = (Handler) Look.get(h.a.findViewById(R.id.fx_preview_view), "glHandler");
            if (gl == null) throw new AssertionError("NOT TRIED: the chain has no thread");
            gl.postAtFrontOfQueue(() -> Look.sleep(ms));
        }

        /** Until the chain has the title, at most so long: slow is not the same as never. */
        void until(Frames f, int seconds) {
            int[] has = {0};
            for (int i = 0; i < seconds * 5 && has[0] < 3; i++) { Look.sleep(200); Look.main(() -> has[0] = f.chained + f.both); }
            Look.sleep(1000);
            Object v = h.a.findViewById(R.id.fx_preview_view);
            h.look.info("the chain: plan " + Look.get(v, "plansSet") + " made, " + Look.get(v, "shownPlan") + " shown, still asked " + (Look.get(v, "takenWait") != null)
                    + ", degraded " + Look.get(v, "degraded") + "; the playhead at " + Look.get(h.a, "lastPlayheadAbsoluteMs"));
        }

        /** One of the two in every frame, the change itself allowed one frame; at the end the chain has it. */
        void one(String name, Frames f) {
            h.look.step(name, () -> {
                if (f.chained == 0) throw new AssertionError("NOT TRIED: the chain never had it");
                if (f.longestNone > 1 || f.longestBoth > 1) throw new AssertionError("nowhere for " + f.longestNone + " frames running, twice for " + f.longestBoth);
            });
        }

        @Override public void close() throws Exception { h.close(); }
    }

    /** Undo; and the same with the chain standing still, where its own view must have the words after the Undo. */
    @Test public void undo() throws Exception {
        try (Typed w = new Typed("undo", false)) {
            Frames f = w.frames().start();
            w.press(R.id.btn_undo);
            Look.sleep(8000);
            w.one("undo", f.stop(w.h, "undo"));
            w.h.end();
        }
    }

    @Test public void undoWhileTheChainStands() throws Exception {
        try (Typed w = new Typed("held", false)) {
            Frames f = w.frames().start();
            w.hold();
            w.press(R.id.btn_undo);
            Look.sleep(1500);
            Bitmap held = w.h.glance();
            w.h.save(held, "held");
            Look.sleep(HELD + 5000);
            f.stop(w.h, "held");
            Bitmap after = w.h.glance();
            w.h.save(after, "after");
            w.h.look.step("one-title-with-the-words-after-undo", () -> {
                RectF a = StateWalkTitleHand.words(held, 0.35f, 0.72f), b = StateWalkTitleHand.words(after, 0.35f, 0.72f);
                w.h.look.info("held: the words stand at " + a + ", afterwards at " + b);
                if (b == null) throw new AssertionError("NOT TRIED: no title afterwards");
                if (a == null) throw new AssertionError("no title while the chain stands");
                if (Math.abs(a.left - b.left) > 0.02f || Math.abs(a.right - b.right) > 0.02f || Math.abs(a.top - b.top) > 0.02f) throw new AssertionError("not the same words at the same place");
            });
            w.one("held", f);
            w.h.end();
        }
    }

    /** A second Undo takes the title itself away, and Redo brings it back. Then its own view goes at once, nothing waits. */
    @Test public void undoTakesItAway() throws Exception {
        try (Typed w = new Typed("away", false)) {
            Frames f = w.frames().start();
            w.hold();
            w.press(R.id.btn_undo);
            Look.sleep(700);
            w.press(R.id.btn_undo);
            long done = SystemClock.uptimeMillis() - f.from;
            Look.sleep(HELD + 5000);
            f.stop(w.h, "away");
            boolean[] there = {false};
            for (TextOverlayItem i : w.h.project().getTimeline().getTextOverlays()) if (w.id.equals(i.getId())) there[0] = true;
            w.h.look.step("gone-at-once", () -> {
                if (there[0]) throw new AssertionError("NOT TRIED: the second Undo left the title");
                w.h.look.info("its own view was last seen at " + f.lastOwn + " ms, the second Undo was done at " + done);
                if (f.lastOwn > done + 300) throw new AssertionError("its own view stood on");
                if (w.full > 0 && StateWalkTitleHand.white(w.h.glance(), 0.35f, 0.72f) > w.full / 3) throw new AssertionError("the title still stands there");
            });
            Frames r = w.frames().start();
            w.press(R.id.btn_redo);
            Look.sleep(8000);
            r.stop(w.h, "back");
            w.h.look.step("back-once", () -> {
                if (r.chained == 0) throw new AssertionError("NOT TRIED: Redo did not bring it back into the chain");
                if (r.longestBoth > 1) throw new AssertionError("twice for " + r.longestBoth + " frames running");
            });
            w.h.end();
        }
    }

    /** The playhead goes off the title while the chain stands, and comes back. */
    @Test public void thePlayheadMoves() throws Exception {
        try (Typed w = new Typed("moved", false)) {
            Frames f = w.frames().start();
            w.hold();
            w.press(R.id.btn_undo);
            Look.sleep(700);
            w.h.playhead(200);
            long off = SystemClock.uptimeMillis() - f.from;
            Look.sleep(HELD + 3000);
            f.stop(w.h, "moved");
            w.h.look.step("none-before-its-time", () -> {
                if (f.lastOwn > off + 300) throw new AssertionError("its own view stood on to " + f.lastOwn + " ms, the playhead left at " + off);
                int n = StateWalkTitleHand.white(w.h.glance(), 0.35f, 0.72f);
                if (n > w.full / 3) throw new AssertionError("it stands there before its time: " + n);
            });
            Frames r = w.frames().start();
            w.h.playhead(1500);
            Look.sleep(5000);
            r.stop(w.h, "on-it-again");
            w.h.look.step("once-in-its-time", () -> {
                if (r.chained == 0 || r.longestBoth > 1) throw new AssertionError("in the chain " + r.chained + " frames, twice for " + r.longestBoth);
            });
            w.h.end();
        }
    }

    /** Play is pressed while the chain stands. */
    @Test public void playIsPressed() throws Exception {
        try (Typed w = new Typed("played", false)) {
            Frames f = w.frames().start();
            w.hold();
            w.press(R.id.btn_undo);
            Look.sleep(700);
            w.press(R.id.btn_play_pause);
            Look.sleep(2500);
            w.press(R.id.btn_play_pause);
            Look.sleep(HELD + 2000);
            w.until(f, 30);
            w.one("played", f.stop(w.h, "played"));
            w.h.end();
        }
    }

    /** Played over the cut and paused right behind it; then the title's words change, and Undo. Never the old words under the new ones. */
    @Test public void pausedOnTheCut() throws Exception {
        try (Typed w = new Typed("cut", false)) {
            Frames f = w.frames().start();
            w.press(R.id.btn_undo);
            w.until(f, 20);
            f.stop(w.h, "before");
            w.h.playhead(3300);
            Frames p = w.frames().start();
            w.press(R.id.btn_play_pause);
            for (int i = 0; i < 400 && (Long) Look.get(w.h.a, "lastPlayheadAbsoluteMs") < 3950; i++) Look.sleep(20);
            w.press(R.id.btn_play_pause);
            Look.sleep(1500);
            w.until(p, 30);
            w.one("played-over", p.stop(w.h, "played-over"));
            w.h.save(w.h.glance(), "on-the-cut");
            long at = (Long) Look.get(w.h.a, "lastPlayheadAbsoluteMs");
            w.h.look.step("on-the-cut", () -> { if (Math.abs(at - 4000) > 120) throw new AssertionError("NOT TRIED: it rests at " + at); });
            Frames r = w.frames().start();
            w.h.touchPicture(0.5f, 0.5f);
            Look.sleep(2500);
            Look.main(() -> { EditText e = (EditText) Look.get(Look.get(w.h.a, "overlayLayer"), "textEditor"); e.setSelection(e.length()); });
            w.t.type(" My Mill");
            Look.sleep(4000);
            r.stop(w.h, "typed-there");
            w.h.save(w.h.glance(), "typed-there");
            w.h.look.step("one-title-while-typed", () -> {
                if (!w.o.getText().endsWith(" My Mill")) throw new AssertionError("NOT TRIED: the title says \"" + w.o.getText() + "\"");
                if (r.own == 0) throw new AssertionError("NOT TRIED: its own view never had it");
                if (r.longestBoth > 1) throw new AssertionError("twice for " + r.longestBoth + " frames running");
            });
            Frames b = w.frames().start();
            w.press(R.id.btn_undo);
            w.until(b, 30);
            w.one("undone-there", b.stop(w.h, "undone-there"));
            w.h.save(w.h.glance(), "undone-there");
            w.h.end();
        }
    }

    /** Another title stands in the chain all the while: it stays there alone, its own view is never seen. */
    @Test public void anotherTitleStands() throws Exception {
        try (Typed w = new Typed("two", true)) {
            String other = null;
            for (TextOverlayItem i : w.h.project().getTimeline().getTextOverlays()) if ("Other".equals(i.getText())) other = i.getId();
            Frames all = new Frames(w.h, other, 0, 0.05f, 0.25f);
            int[] had = {0};
            Look.main(() -> had[0] = all.words());
            Frames o = new Frames(w.h, other, had[0], 0.05f, 0.25f).start(), f = w.frames().start();
            w.hold();
            w.press(R.id.btn_undo);
            Look.sleep(HELD + 6000);
            o.stop(w.h, "the-other");
            w.one("two", f.stop(w.h, "two"));
            w.h.look.step("the-other-stays", () -> {
                if (had[0] < 40) throw new AssertionError("NOT TRIED: the chain did not draw the other title");
                if (o.longestNone > 1 || o.longestBoth > 1) throw new AssertionError("the other title: nowhere for " + o.longestNone + " frames, twice for " + o.longestBoth);
            });
            w.h.end();
        }
    }

    /**
     * A title brought back by Redo is chosen and dragged while the chain stands, so by its own view: never at two places. Nowhere is told only:
     * until the chain's next picture it may be.
     */
    @Test public void aFingerTakesIt() throws Exception {
        try (Typed w = new Typed("dragged", false)) {
            w.press(R.id.btn_undo);
            Look.sleep(2000);
            w.press(R.id.btn_undo);
            Look.sleep(3000);
            Frames f = w.frames().start();
            w.hold(9000);
            w.press(R.id.btn_redo);
            Look.sleep(700);
            // Large, so the finger finds the words and not one of the handles around them.
            Look.main(() -> { for (TextOverlayItem i : w.h.project().getTimeline().getTextOverlays()) if (w.id.equals(i.getId())) i.setSizeFraction(0.25f); });
            Look.call(w.h.a, "refreshOverlayPreview");
            w.h.touchPicture(0.5f, 0.5f);
            Look.sleep(1200);
            w.h.dragPicture(0.42f, 0.5f, 0.54f, 0.53f);
            w.until(f, 30);
            f.stop(w.h, "dragged");
            w.h.save(w.h.glance(), "dragged");
            w.h.look.step("never-at-two-places", () -> {
                if (f.longestBoth > 1) throw new AssertionError("twice for " + f.longestBoth + " frames running");
                float x = 0f;
                for (TextOverlayItem i : w.h.project().getTimeline().getTextOverlays()) if (w.id.equals(i.getId())) x = i.getCenterX();
                if (Math.abs(x - 0.5f) < 0.03f) throw new AssertionError("NOT TRIED: the finger left it at " + x);
                if (f.own == 0) throw new AssertionError("NOT TRIED: its own view never had it");
            });
            w.h.end();
        }
    }
}