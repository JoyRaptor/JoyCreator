package com.fadcam.looks;

import android.app.UiAutomation;
import android.graphics.Rect;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, STU-reorderstrip: while the Reorder window lies over the timeline the tools under it are out of sight and take no tap; they
 * are back after every way out of it (Cancel, Done, Android's Back, an Undo that leaves one clip, the phone turned meanwhile). The timeline
 * keeps its height, so nothing jumps. And the Move drawer's buttons say what can be done after Undo and Redo too.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkReorderStripTest {
    private static final int[] MOVES = {R.id.move_clip_start, R.id.move_clip_left, R.id.move_clip_right, R.id.move_clip_end};

    @Test public void goneWhileOpenAndBackAfterCancelAndDone() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-reorder-strip")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            h.open(StateWalkFilmHand.project("reorder strip"));
            for (boolean done : new boolean[] {false, true}) {
                String way = done ? "done" : "cancel";
                h.look.step(way, () -> {
                    int high = f.strip().getHeight();
                    window(h, f);
                    h.look.shot(way + "-open");
                    tools(h, false, "the window is open");
                    if (f.strip().getHeight() != high) throw new AssertionError("the timeline jumped from " + high + " to " + f.strip().getHeight() + " px");
                    bar(f, done);
                    h.look.shot(way + "-after");
                    shut(h, f, way);
                });
            }
            h.end();
        }
    }

    /** One Back closes the window as Cancel does, a tile already moved: the order as it was, no Undo step, Studio and the drawer still there. */
    @Test public void backClosesIt() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-reorder-strip-back")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            h.open(StateWalkFilmHand.project("reorder strip back"));
            h.look.step("back", () -> {
                int steps = h.steps();
                window(h, f);
                Rect on = Look.placeNow(f.strip());
                float[] last = f.strip().reorderTile(1), first = f.strip().reorderTile(0);
                Look.swipe(on.left + last[0], on.top + last[1], on.left + first[0] - 0.3f * first[2], on.top + first[1], 900);
                Look.sleep(900);
                String[] order = {null};
                Look.main(() -> order[0] = String.valueOf(Look.get(Look.get(f.strip(), "reorder"), "order")));
                if (!"[1, 0]".equals(order[0])) throw new AssertionError("NOTHING PROVEN: the tiles stand " + order[0] + " after the move");
                h.look.shot("moved");
                Look.back();
                Look.sleep(1500);
                h.look.shot("after-back");
                if (h.a.isFinishing()) throw new AssertionError("Back left Studio");
                shut(h, f, "Back");
                f.order("after Back", "AB");
                if (h.steps() != steps) throw new AssertionError("Back left " + (h.steps() - steps) + " Undo steps");
                if (!shown(h.a.findViewById(R.id.move_clip_reorder_all))) throw new AssertionError("the same Back closed the Move drawer too");
            });
            h.end();
        }
    }

    /** Undo leaves one clip: the window goes, the tools are back, and the drawer's four buttons have nothing to do. Redo: they have again. */
    @Test public void undoLeavesOneClip() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-reorder-strip-one")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            FaditorProject p = StateWalkFilmHand.project("reorder strip one");
            p.getTimeline().removeClip(1);
            h.open(p);
            int none = h.steps();
            f.split(2000, 0);
            int cut = h.steps();
            h.look.step("undo", () -> {
                window(h, f);
                tools(h, false, "the window is open");
                h.undoTo(none);
                Look.sleep(1000);
                h.look.shot("one-left");
                shut(h, f, "Undo");
                if (usable(h) != 0) throw new AssertionError(usable(h) + " of the four Move buttons look usable with one clip");
            });
            h.look.step("redo", () -> {
                h.redoTo(cut);
                Look.sleep(1000);
                h.look.shot("two-again");
                if (usable(h) != 2) throw new AssertionError(usable(h) + " of the four Move buttons are usable with two clips, not 2");
            });
            h.end();
        }
    }

    /** One clip: the button for all clips is grey and says why, held and tapped. With a second clip, by Redo, it is as it was; Undo: grey. */
    @Test public void oneClipIsGreyAndSaysWhy() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-reorder-strip-grey")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            FaditorProject p = StateWalkFilmHand.project("reorder strip grey");
            p.getTimeline().removeClip(1);
            h.open(p);
            int none = h.steps();
            f.split(2000, 0);
            int cut = h.steps();
            String all = h.a.getString(R.string.studio_reorder_all_clips), why = h.a.getString(R.string.studio_toast_reorder_needs_two_clips);
            f.tapClip(0, 700);
            Look.sleep(1500);
            h.press(h.a.findViewById(R.id.tool_move));
            Look.sleep(900);
            h.look.step("two-clips", () -> { h.look.shot("two"); reorderAll(h, false, all); });
            h.look.step("one-clip", () -> { h.undoTo(none); Look.sleep(1000); h.look.shot("one"); reorderAll(h, true, why); });
            h.look.step("held", () -> h.look.hold(h.a.findViewById(R.id.move_clip_reorder_all), 1200, () -> {
                h.look.shot("held");
                if (!written(why)) throw new AssertionError("the held button does not say '" + why + "'");
            }));
            h.look.step("tapped", () -> {
                Look.sleep(4000);   // the held button's words are gone again
                if (written(why)) throw new AssertionError("NOTHING PROVEN: the words of the held button are still there");
                h.look.tap(h.a.findViewById(R.id.move_clip_reorder_all));
                h.look.shot("tapped");
                if (open(f)) throw new AssertionError("the Reorder window opened with one clip");
                if (!written(why)) throw new AssertionError("the tapped button does not say '" + why + "'");
            });
            h.look.step("two-again", () -> { h.redoTo(cut); Look.sleep(1000); h.look.shot("two-again"); reorderAll(h, false, all); });
            h.look.step("one-again", () -> { h.undoTo(none); Look.sleep(1000); reorderAll(h, true, why); });
            h.end();
        }
    }

    /** The drawer stays open while another clip is tapped, and while its own arrow lifts one of two clips to a layer: its buttons follow. */
    @Test public void theOpenDrawerFollowsTheClips() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-reorder-strip-follows")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            h.open(StateWalkFilmHand.project("reorder strip follows"));
            int none = h.steps();
            String all = h.a.getString(R.string.studio_reorder_all_clips), why = h.a.getString(R.string.studio_toast_reorder_needs_two_clips);
            f.tapClip(0, 700);
            Look.sleep(1500);
            h.press(h.a.findViewById(R.id.tool_move));
            Look.sleep(900);
            h.look.step("the-first", () -> { h.look.shot("first"); arrows(h, false, true); });
            h.look.step("the-other-tapped", () -> {
                f.tapClip(1, 700);
                h.look.shot("other");
                drawerStays(h);
                arrows(h, true, false);
            });
            h.look.step("lifted", () -> {
                h.look.tap(h.a.findViewById(R.id.move_layer_up));
                Look.sleep(2000);
                h.look.shot("lifted");
                f.order("the other on a layer", "A");
                drawerStays(h);
                arrows(h, false, false);
                reorderAll(h, true, why);
            });
            h.look.step("undone", () -> { h.undoTo(none); Look.sleep(1000); h.look.shot("undone"); f.order("undone", "AB"); reorderAll(h, false, all); });
            h.end();
        }
    }

    /** No layer in the film: a clip held and moved along on the track, the finger never leaving it, changes its place there and is not lifted. */
    @Test public void aSmallDragOnTheTrackReorders() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-reorder-strip-small-drag")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            h.open(StateWalkShapeHand.films("reorder strip small drag", "A4000 B3000"));
            if (!((java.util.List<?>) Look.get(f.strip(), "layerTracks")).isEmpty()) throw new AssertionError("NOTHING PROVEN: the film has a layer");
            int none = h.steps();
            float tall = f.bar(0).height() / h.a.getResources().getDisplayMetrics().density, under = tall / 2 - 4, high = Math.min(30, tall - 8);
            h.look.info("the track is " + tall + " dp high; held " + under + " dp under its middle and moved " + high + " dp up");
            if (high <= 25) throw new AssertionError("NOTHING PROVEN: a clip is picked up after 24 dp, and the track has no room for that");
            h.look.step("back-to-its-place", () -> {
                f.carry(1, 2, under, high);
                f.order("let go at its own place", "AB");
                noLayer(f);
                if (h.steps() != none) throw new AssertionError("it took " + (h.steps() - none) + " steps");
            });
            h.look.step("to-the-front", () -> {
                f.carry(1, 0, under, high);
                h.look.shot("front");
                f.order("moved to the front", "BA");
                noLayer(f);
                if (h.steps() != none + 1) throw new AssertionError("it took " + (h.steps() - none) + " steps");
            });
            h.look.step("undone", () -> { h.undoTo(none); Look.sleep(1000); f.order("undone", "AB"); noLayer(f); });
            h.end();
        }
    }

    private static void noLayer(StateWalkFilmHand f) {
        if (!f.timeline().getOverlayClips().isEmpty() || !f.timeline().getSpriteOverlays().isEmpty()) throw new AssertionError("the clip was lifted to a layer: " + f.told());
    }

    /** The playhead dragged to and fro over a cut, one finger: the open drawer is not written again with every step of it, only as clips change. */
    @Test public void aDragCostsNothing() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-reorder-strip-drag")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            h.open(StateWalkFilmHand.project("reorder strip drag"));
            long cut = f.timeline().getClipStartMs(1);
            f.tapClip(0, 700);
            h.look.step("closed", () -> { int[] n = drag(h, f, cut); h.look.info("drag, drawer closed: " + told(n) + "; " + cost(h)); });
            h.look.step("open", () -> {
                h.press(h.a.findViewById(R.id.tool_move));
                Look.sleep(900);
                drawerStays(h);
                int[] n = drag(h, f, cut);
                h.look.shot("dragged");
                drawerStays(h);
                h.look.info("drag, drawer open: " + told(n) + "; " + cost(h));
                if (n[1] > n[4] + 1) throw new AssertionError("the drawer was written " + n[1] + " times while the finger was down, over " + n[4] + " changes of clip");
            });
            h.end();
        }
    }

    /** {places the playhead was seen at, drawer written and tool tiles written while the finger was down, both after the lift} and the changes of clip. */
    private static int[] drag(StateWalkMaskHand h, StateWalkFilmHand f, long cut) {
        h.playhead(cut);
        android.widget.TextView drawer = h.a.findViewById(R.id.move_position_timestamp), tile = h.a.findViewById(R.id.tool_speed_label);
        int[] now = {0, 0};
        android.text.TextWatcher[] w = {counts(now, 0), counts(now, 1)};
        Look.main(() -> { drawer.addTextChangedListener(w[0]); tile.addTextChangedListener(w[1]); });
        Rect on = Look.placeNow(f.strip());
        float y = on.top + ((Float) Look.get(f.strip(), "minimapHeightPx") + (Float) Look.get(f.strip(), "rulerHeightPx")) / 2f;
        java.util.Set<Long> places = new java.util.HashSet<>();
        int[] clip = {-1}, changes = {0}, held = {0, 0};
        long t = android.os.SystemClock.uptimeMillis();
        float x = on.exactCenterX();
        Look.touch(t, android.view.MotionEvent.ACTION_DOWN, x, y);
        try {
            for (int i = 1; i <= 120; i++) {
                x = on.exactCenterX() + on.width() * (0.2f + 0.1f * i / 120) * (float) Math.sin(i * Math.PI / 40);   // there, over to the other side, and back, one time and a half, no place twice
                Look.touch(t, android.view.MotionEvent.ACTION_MOVE, x, y);
                Look.sleep(20);   // a step of the finger for each picture of the screen
                Look.main(() -> {
                    places.add(f.strip().getPlayheadPositionMs());
                    int is = f.strip().getSegmentAtPlayhead();
                    if (clip[0] >= 0 && is != clip[0]) changes[0]++;
                    clip[0] = is;
                });
            }
            Look.sleep(400);   // so the lift throws nothing on
            Look.main(() -> { held[0] = now[0]; held[1] = now[1]; });
        } finally { Look.touch(t, android.view.MotionEvent.ACTION_UP, x, y); }
        Look.sleep(1500);
        Look.main(() -> { drawer.removeTextChangedListener(w[0]); tile.removeTextChangedListener(w[1]); });
        if (places.size() < 20 || changes[0] == 0)
            throw new AssertionError("NOTHING PROVEN: the drag showed " + places.size() + " places and " + changes[0] + " changes of clip");
        return new int[] {places.size(), held[0], held[1], now[0] - held[0], changes[0], now[1] - held[1]};
    }

    private static String told(int[] n) {
        return n[0] + " places, " + n[4] + " changes of clip; finger down: drawer written " + n[1] + " times, tool tiles " + n[2]
                + "; after the lift: drawer " + n[3] + ", tool tiles " + n[5];
    }

    private static android.text.TextWatcher counts(int[] n, int which) {
        return new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { n[which]++; }
            @Override public void afterTextChanged(android.text.Editable s) { }
        };
    }

    /** What one call takes on the main thread, of 200; the drawing after it is not in it. */
    private static String cost(StateWalkMaskHand h) throws Exception {
        StringBuilder s = new StringBuilder("one call takes");
        for (String name : new String[] {"refreshMoveDrawer", "refreshToolRow"}) {
            java.lang.reflect.Method m = com.fadcam.ui.faditor.FaditorEditorActivity.class.getDeclaredMethod(name);
            m.setAccessible(true);
            long[] ns = {0};
            Throwable[] bad = {null};
            Look.main(() -> {
                long t0 = System.nanoTime();
                try { for (int i = 0; i < 200; i++) m.invoke(h.a); } catch (Exception e) { bad[0] = e; }
                ns[0] = System.nanoTime() - t0;
            });
            if (bad[0] != null) throw new AssertionError(name + " failed", bad[0]);
            s.append(' ').append(name).append(' ').append(ns[0] / 200_000).append(" us");
        }
        return s.toString();
    }

    /** A GIF is made ready before it goes to the layer, so the clip leaves the track later than the tap: the open drawer follows then too. */
    @Test public void aGifLiftedLeavesOneClip() throws Exception {
        java.io.File gif = StateWalkGifLiftTest.gif("walk-reorder-strip-gif", 320, 180, 3, 400);
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-reorder-strip-gif")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            h.open(StateWalkShapeHand.films("reorder strip gif", "B4000"));
            h.playhead(0);
            Look.call(h.a, "onImageAssetPicked", android.net.Uri.fromFile(gif));
            for (int i = 0; i < 120 && f.timeline().getClipCount() == 1; i++) Look.sleep(500);
            if (f.timeline().getClipCount() != 2) throw new AssertionError("NOTHING PROVEN: the GIF is not on the track");
            Look.sleep(3000);
            String all = h.a.getString(R.string.studio_reorder_all_clips), why = h.a.getString(R.string.studio_toast_reorder_needs_two_clips);
            f.tapClip(0, 700);
            h.press(h.a.findViewById(R.id.tool_move));
            Look.sleep(900);
            h.look.step("gif-and-film", () -> { h.look.shot("two"); reorderAll(h, false, all); });
            int steps = h.steps();
            h.look.step("gif-lifted", () -> {
                h.look.tap(h.a.findViewById(R.id.move_layer_up));
                for (int i = 0; i < 60 && f.timeline().getClipCount() == 2; i++) Look.sleep(500);
                Look.sleep(2000);
                h.look.shot("lifted");
                if (f.timeline().getClipCount() != 1) throw new AssertionError("NOTHING PROVEN: the GIF is still on the track");
                drawerStays(h);
                arrows(h, false, false);
                reorderAll(h, true, why);
            });
            h.look.step("undone", () -> { h.undoTo(steps); Look.sleep(1000); h.look.shot("undone"); reorderAll(h, false, all); });
            h.end();
        } finally { gif.delete(); }
    }

    /** The phone turned while the window is open, and the window opened on a turned phone. */
    @Test public void turned() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-reorder-strip-turned")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            h.open(StateWalkFilmHand.project("reorder strip turned"));
            try {
                h.look.step("turned-while-open", () -> {
                    window(h, f);
                    turn(UiAutomation.ROTATION_FREEZE_90);
                    h.look.shot("turned");
                    tools(h, !open(f), "the phone was turned, the window " + (open(f) ? "stayed" : "went"));
                    if (open(f)) bar(f, false);
                    h.look.shot("turned-after");
                    shut(h, f, "Cancel on the turned phone");
                });
                h.look.step("opened-while-turned", () -> {
                    window(h, f);
                    h.look.shot("turned-open");
                    tools(h, false, "the window is open on a turned phone");
                    turn(UiAutomation.ROTATION_FREEZE_0);
                    tools(h, !open(f), "turned back");
                    if (open(f)) bar(f, true);
                    h.look.shot("turned-back");
                    shut(h, f, "Done after turning back");
                });
            } finally { Look.ins().getUiAutomation().setRotation(UiAutomation.ROTATION_UNFREEZE); }
            h.end();
        }
    }

    // ── the hand ─────────────────────────────────────────────────────────

    private static void turn(int how) {
        Look.ins().getUiAutomation().setRotation(how);
        Look.sleep(4000);
    }

    /** The Move drawer (still open from before, or by its tool) and its button for all clips. */
    private static void window(StateWalkMaskHand h, StateWalkFilmHand f) {
        View all = h.a.findViewById(R.id.move_clip_reorder_all);
        if (!shown(all)) {
            f.tapClip(0, 700);
            Look.sleep(1500);
            h.press(h.a.findViewById(R.id.tool_move));
            Look.sleep(900);
        }
        h.look.tap(all);
        Look.sleep(900);
        if (!open(f)) throw new AssertionError("NOTHING PROVEN: the Reorder window did not open");
    }

    /** Cancel or Done, in the window's own bar. */
    private static void bar(StateWalkFilmHand f, boolean done) {
        Rect on = Look.placeNow(f.strip());
        float dp = f.strip().getResources().getDisplayMetrics().density;
        Look.tapAt(done ? on.right - 28 * dp : on.left + 28 * dp, on.top + 18 * dp);
        Look.sleep(2000);
    }

    // ── the eye ──────────────────────────────────────────────────────────

    private static boolean shown(View v) {
        boolean[] is = {false};
        Look.main(() -> is[0] = v != null && v.isShown());
        return is[0];
    }

    private static boolean open(StateWalkFilmHand f) {
        boolean[] is = {false};
        Look.main(() -> is[0] = f.strip().isReorderMode());
        return is[0];
    }

    private static void tools(StateWalkMaskHand h, boolean there, String when) {
        if (shown(h.a.findViewById(R.id.faditor_tools_overlay)) != there)
            throw new AssertionError("the tools under the timeline are " + (there ? "gone" : "in sight") + ": " + when);
    }

    private static void shut(StateWalkMaskHand h, StateWalkFilmHand f, String way) {
        if (open(f)) throw new AssertionError("the Reorder window is still open after " + way);
        tools(h, true, "after " + way);
    }

    private static void drawerStays(StateWalkMaskHand h) {
        if (!shown(h.a.findViewById(R.id.move_clip_reorder_all))) throw new AssertionError("NOTHING PROVEN: the Move drawer is closed");
    }

    /** The four arrows: the two to the front and the two to the end can be used, or not. */
    private static void arrows(StateWalkMaskHand h, boolean front, boolean end) {
        boolean[] is = new boolean[MOVES.length];
        Look.main(() -> { for (int i = 0; i < MOVES.length; i++) is[i] = h.a.findViewById(MOVES[i]).isEnabled(); });
        if (is[0] != front || is[1] != front || is[2] != end || is[3] != end)
            throw new AssertionError("the arrows that can be used are " + java.util.Arrays.toString(is) + ", not to the front " + front + ", to the end " + end);
    }

    /** The button for all clips: grey or not, and what it is called on hold and by a screen reader. */
    private static void reorderAll(StateWalkMaskHand h, boolean grey, String name) {
        View all = h.a.findViewById(R.id.move_clip_reorder_all);
        String[] is = {null, null};
        float[] alpha = {0};
        Look.main(() -> { is[0] = String.valueOf(all.getTooltipText()); is[1] = String.valueOf(all.getContentDescription()); alpha[0] = all.getAlpha(); });
        if (alpha[0] < 0.5f != grey) throw new AssertionError("the button for all clips is " + (grey ? "not grey" : "grey") + ", alpha " + alpha[0]);
        if (!name.equals(is[0]) || !name.equals(is[1]))
            throw new AssertionError("the button for all clips is called '" + is[0] + "' on hold and '" + is[1] + "' by a screen reader, not '" + name + "'");
    }

    /** Words in sight, not a button's spoken name. */
    private static boolean written(String words) {
        View[] hit = {null};
        Look.main(() -> hit[0] = Look.first(v -> v instanceof android.widget.TextView && words.contentEquals(((android.widget.TextView) v).getText())));
        return hit[0] != null;
    }

    private static int usable(StateWalkMaskHand h) {
        int[] n = {0};
        Look.main(() -> { for (int id : MOVES) if (h.a.findViewById(id).isEnabled()) n[0]++; });
        return n[0];
    }
}