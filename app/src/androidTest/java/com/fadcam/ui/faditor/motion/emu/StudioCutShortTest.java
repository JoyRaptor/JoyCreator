package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The phone rings, or turns, while a finger is still dragging something on the timeline. What was under way is then either
 * done as one step or not done at all; what is saved is what is on screen; one Undo puts it back; and the finger, still
 * down, changes nothing more when it goes on and lifts. The next drag works as ever.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioCutShortTest {
    private static final int CALL = 0, TURN = 1, LEAVE = 2, NOTHING = 3, PINCH = 4, OTHER = 5;

    @Test public void aCallComesIn() throws Exception { walk("call", CALL); }
    @Test public void thePhoneTurns() throws Exception { walk("turn", TURN); }
    @Test public void studioIsLeft() throws Exception { walk("leave", LEAVE); }

    /** A second finger lands and the two zoom the timeline. */
    @Test public void twoFingersZoom() throws Exception { walk("pinch", PINCH); }
    /** A second finger lands close by, the first one lifts, and the second moves on. */
    @Test public void theOtherFingerStays() throws Exception { walk("other", OTHER); }

    /** The bin, Split and Copy, tapped with the other hand while a clip's end is still held. */
    @Test public void aButtonMeanwhile() throws Exception {
        name = "button";
        p = new FaditorProject("TEST-cut-button");
        for (int i = 0; i < 4; i++) {
            Clip c = StudioMessyFilmTest.still(i);
            c.setInPointMs(0);
            c.setOutPointMs(3000);
            p.getTimeline().addClip(c);
        }
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            ready(sc);
            for (String button : new String[]{"deleteSelectedSegment", "splitAtPlayhead", "duplicateSelectedSegment"}) {
                String id = timeline(a).getClip(1).getId(), next = timeline(a).getClip(2).getId();
                onMain(() -> { clear(); choose(id); });
                seek(5000);
                Map<String, String> was = StudioMessyFilmTest.state(a);
                int steps = undos();
                RectF b = bar(id);
                float[] at = onScreen(b.right - 5 * d, b.centerY());
                long down = SystemClock.uptimeMillis();
                put(down, MotionEvent.ACTION_DOWN, at[0], at[1]);
                Thread.sleep(400);
                for (int i = 1; i <= 12; i++) { put(down, MotionEvent.ACTION_MOVE, at[0] - 3 * i * d, at[1]); Thread.sleep(25); }
                check(button + ": the end is held", held().contains("activeDrag"), held());
                onMain(() -> invoke(a, button, new Class<?>[0]));
                Thread.sleep(900);
                put(down, MotionEvent.ACTION_MOVE, at[0] - 50 * d, at[1]);
                put(down, MotionEvent.ACTION_UP, at[0] - 50 * d, at[1]);
                Thread.sleep(900);
                Clip after = timeline(a).getClip(index(next));
                check(button + ": the next clip is as long as it was", after.getInPointMs() == 0 && after.getOutPointMs() == 3000,
                        after.getInPointMs() + " to " + after.getOutPointMs());
                check(button + ": the trim and the button, a step each", undos() - steps == 2, "" + (undos() - steps));
                check(button + ": nothing is held any more", held().isEmpty(), held());
                shot(button);
                while (undos() > steps) { onMain(() -> invoke(a, "performUndo", new Class<?>[0])); Thread.sleep(700); }
                List<String> left = StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a));
                check(button + ": Undo puts it back", left.isEmpty(), StudioMessyFilmTest.few(left));
            }
        }
        done();
    }

    /** A title and a layer dragged about on the picture itself: a call, leaving, and Undo with the other hand. */
    @Test public void draggedOnThePicture() throws Exception {
        name = "picture";
        p = StudioMessyFilmTest.film(false, false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            ready(sc);
            String title = null, layer = timeline(a).getOverlayClips().get(0).getId();   // the film one: a still on a layer is not drawn yet
            for (TextOverlayItem o : timeline(a).getTextOverlays()) if ("THREE".equals(o.getText())) title = o.getId();
            for (String id : new String[]{title, layer}) {
                String what = id == title ? "a title" : "a layer";
                long head = id == title ? 8200 : 4000;
                go(sc, NOTHING, what + ", to the end", middle(id, head), new float[][]{{35, -20}}, 60, null, null, false);
                if (id == title) go(sc, CALL, what + ", a call", middle(id, head), new float[][]{{35, -20}}, 60, null, null, false);
                else go(sc, LEAVE, what + ", leaving", middle(id, head), new float[][]{{35, -20}}, 60, null, null, false);

                // Undo while it is held: what is under way is the step Undo takes back.
                float[] at = middle(id, head);
                Map<String, String> was = StudioMessyFilmTest.state(a);
                int steps = undos();
                long down = SystemClock.uptimeMillis();
                put(down, MotionEvent.ACTION_DOWN, at[0], at[1]);
                Thread.sleep(100);
                for (int i = 1; i <= 12; i++) { put(down, MotionEvent.ACTION_MOVE, at[0] + 3 * i * d, at[1] - 2 * i * d); Thread.sleep(25); }
                Thread.sleep(200);
                List<String> held = StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a));
                for (int i = 0; i < 20 && held.isEmpty(); i++) {   // a slow phone is behind the finger
                    Thread.sleep(200);
                    held = StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a));
                }
                check(what + ", Undo meanwhile: it is being moved", !held.isEmpty(), "nothing changed");
                onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
                Thread.sleep(700);
                put(down, MotionEvent.ACTION_MOVE, at[0] + 60 * d, at[1]);
                put(down, MotionEvent.ACTION_UP, at[0] + 60 * d, at[1]);
                Thread.sleep(700);
                shot("undo-meanwhile");
                List<String> left = StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a));
                check(what + ", Undo meanwhile: it is back and stays", left.isEmpty() && undos() == steps, undos() - steps + " steps, " + StudioMessyFilmTest.few(left));
                onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
                Thread.sleep(700);
                check(what + ", Undo meanwhile: Redo moves it again", !StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a)).isEmpty(), "nothing changed");
                onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
                Thread.sleep(700);
            }
        }
        done();
    }

    /** Selects a thing and says where its middle is on the screen. */
    private float[] middle(String id, long headMs) throws Exception {
        onMain(() -> { clear(); choose(id); });
        seek(headMs);
        com.fadcam.ui.faditor.transform.TransformOverlayView box = (com.fadcam.ui.faditor.transform.TransformOverlayView) field(a, "transformOverlay");
        float[] xy = new float[2];
        int[] at = new int[2];
        onMain(() -> {
            if (box == null || box.host() == null) throw new AssertionError(name + ": there is no box around it");
            box.host().readPivot(xy);
            box.getLocationOnScreen(at);
        });
        return new float[]{at[0] + xy[0], at[1] + xy[1]};
    }

    /** Something added just inside a very slow clip, too near its start to cut it: one Undo takes that away and nothing else. */
    @Test public void addedIntoASlowClip() throws Exception {
        name = "slow";
        p = new FaditorProject("TEST-cut-slow");
        FaditorProject messy = StudioMessyFilmTest.film(false, false);
        for (int i = 0; i < 3; i++) {
            Clip c = i == 0 ? new Clip(messy.getTimeline().getClip(1)) : StudioMessyFilmTest.still(i);
            c.setInPointMs(0);
            c.setOutPointMs(i == 0 ? 2000 : 3000);
            c.setSpeedMultiplier(i == 0 ? 0.25f : 1f);
            p.getTimeline().addClip(c);
        }
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            ready(sc);
            for (long head : new long[]{300, 7700, 4000}) {
                seek(head);
                Map<String, String> was = StudioMessyFilmTest.state(a);
                int n = timeline(a).getClipCount(), steps = undos();
                onMain(() -> invoke(a, "insertAssetAtPlayhead", new Class<?>[]{com.fadcam.ui.faditor.assetbrowser.AssetItem.class},
                        new com.fadcam.ui.faditor.assetbrowser.AssetItem(messy.getTimeline().getClip(3).getSourceUri(), "extra",
                                com.fadcam.ui.faditor.assetbrowser.AssetItem.Type.IMAGE, "image/png")));
                Thread.sleep(1200);
                String at = "at " + head;
                int more = timeline(a).getClipCount() - n;
                check(at + ": it is added", more == (head == 4000 ? 2 : 1), more + " more clips");
                check(at + ": one step", undos() - steps == 1, "" + (undos() - steps));
                Map<String, String> with = StudioMessyFilmTest.state(a);
                onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
                Thread.sleep(900);
                List<String> left = StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a));
                check(at + ": Undo puts it back", left.isEmpty(), StudioMessyFilmTest.few(left));
                onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
                Thread.sleep(900);
                left = StudioMessyFilmTest.differ(with, StudioMessyFilmTest.state(a));
                check(at + ": Redo adds it again", left.isEmpty(), StudioMessyFilmTest.few(left));
                onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
                Thread.sleep(900);
            }
        }
        done();
    }

    private void ready(ActivityScenario<FaditorEditorActivity> sc) throws Exception {
        a = activity(sc);
        onMain(() -> a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
        Thread.sleep(6000);
        t = (EditorTimelineView) field(a, "editorTimeline");
        d = a.getResources().getDisplayMetrics().density;
    }

    private void done() {
        MotionEmu.log("INFO  " + name + ": " + wrong.size() + " wrong");
        assertTrue(name + ": " + wrong, wrong.isEmpty());
    }

    /** What the end under the finger belongs to, while one is pulled; null while something is moved. */
    private String pulled;

    private FaditorEditorActivity a;
    private EditorTimelineView t;
    private FaditorProject p;
    private String name;
    private float d;
    private boolean sideways;
    private int shots;
    private final List<String> wrong = new ArrayList<>();

    private void walk(String called, int how) throws Exception {
        name = called;
        p = StudioMessyFilmTest.film(false, false);
        // Cells of three pictures, one after the other: a sprite whose length is its speed.
        com.fadcam.ui.faditor.sprite.SpriteSheet sheet = new com.fadcam.ui.faditor.sprite.SpriteSheet("cells", "cells", p.getTimeline().getClip(0).getSourceUri().toString());
        sheet.setGrid(3, 1);
        p.getSpriteSheets().add(sheet);
        com.fadcam.ui.faditor.sprite.SpriteOverlayItem cells = com.fadcam.ui.faditor.sprite.SpriteOverlayItem.create(sheet.getId());
        cells.setLayerId(p.getTimeline().createLayerTrack(com.fadcam.ui.faditor.layers.TrackKind.SPRITE, "Sprite"));
        cells.setTimeRange(8500, 11_500);
        p.getTimeline().addSpriteOverlay(cells);
        String effect = p.getTimeline().getAdjustmentLayers().get(1).getId();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            ready(sc);
            String film = timeline(a).getClip(2).getId(), title = null, voice = null, layer = timeline(a).getOverlayClips().get(1).getId();
            for (TextOverlayItem o : timeline(a).getTextOverlays()) if ("THREE".equals(o.getText())) title = o.getId();
            for (AudioClip c : timeline(a).getAudioClips()) if ("voice".equals(c.getLabel())) voice = c.getId();
            long start = timeline(a).getClipStartMs(2), end = start + timeline(a).getClipSpanMs(2);
            cut(sc, how, "trimming a clip", film, end - 60, -45, 0, false);   // at its end the next clip would be the selected one
            cut(sc, how, "trimming a clip's start", film, start, 45, 0, true);
            cut(sc, how, "trimming a title", title, 9500, -30, 0, false);
            cut(sc, how, "trimming a sound", voice, 10_000, -40, 0, false);
            trim(sc, how, "trimming an effect", effect, 12_000, -40, false);
            trim(sc, how, "trimming an effect's start", effect, 9000, 40, true);
            trim(sc, how, "pulling an effect's start out", effect, 9000, -30, true);
            trim(sc, how, "trimming a sprite", cells.getId(), 11_500, -40, false);
            trim(sc, how, "trimming a sprite's start", cells.getId(), 8500, 40, true);
            hold(sc, how, "moving a title", title, 8200, 60, 0);
            hold(sc, how, "moving a title to another lane", title, 8200, 20, -46);
            hold(sc, how, "moving a layer", layer, 12_500, -60, 0);
            hold(sc, how, "lifting a clip out", film, (start + end) / 2, 0, -90);
            hold(sc, how, "sliding a held clip sideways", film, (start + end) / 2, 120, 0);
            carry(sc, NOTHING, "putting a clip elsewhere, to the end", film, (start + end) / 2);
            carry(sc, how, "putting a clip elsewhere", film, (start + end) / 2);
            window(sc, NOTHING, "the Reorder window, to the end", 2);
            window(sc, how, "a drag in the Reorder window", 2);
            hold(sc, how, "moving a sound", voice, 9000, 50, 0);
        }
        done();
    }

    private void cut(ActivityScenario<FaditorEditorActivity> sc, int how, String what, String id, long headMs, float dx, float dy, boolean left) throws Exception {
        onMain(() -> { clear(); choose(id); });
        seek(headMs);
        RectF b = bar(id);
        pulled = id;
        go(sc, how, what, onScreen(left ? b.left + 5 * d : b.right - 5 * d, b.centerY()), dx, dy, 60);
        pulled = null;
    }

    /** As {@link #cut}, of an effect or a sprite; while it is held it has another length. */
    private void trim(ActivityScenario<FaditorEditorActivity> sc, int how, String what, String id, long headMs, float dx, boolean left) throws Exception {
        onMain(() -> { clear(); choose(id); });
        seek(headMs);
        RectF b = bar(id);
        float width = b.width();
        pulled = id;
        go(sc, how, what, onScreen(left ? b.left + 5 * d : b.right - 5 * d, b.centerY()), new float[][]{{dx, 0}}, 60,
                () -> check(what + ": it is being trimmed", Math.abs(barNow(id).width() - width) > 10 * d, width + " to " + barNow(id).width()), null, false);
        pulled = null;
    }

    /** Held first, as one takes hold of a thing to move it. */
    private void hold(ActivityScenario<FaditorEditorActivity> sc, int how, String what, String id, long headMs, float dx, float dy) throws Exception {
        onMain(this::clear);
        seek(headMs);
        RectF b = bar(id);
        float x = (Float) field(t, "scrollOffsetPx") + t.getWidth() / 2f + 10 * d;
        go(sc, how, what, onScreen(Math.max(b.left + 20 * d, Math.min(b.right - 20 * d, x)), b.centerY()), dx, dy, 900);
    }

    /** Lifted off the film, carried over its neighbours and brought down between two others. */
    private void carry(ActivityScenario<FaditorEditorActivity> sc, int how, String what, String id, long headMs) throws Exception {
        onMain(this::clear);
        seek(headMs);
        RectF b = bar(id);
        float x = (Float) field(t, "scrollOffsetPx") + t.getWidth() / 2f;
        float from = Math.max(b.left + 20 * d, Math.min(b.right - 20 * d, x)) - (Float) field(t, "scrollOffsetPx");
        float[] to = {-1};
        int[] seam = {-1};
        int seg = index(id);
        onMain(() -> {
            for (float at = t.getWidth() - 50 * d; at > 50 * d; at -= 8 * d) {
                int s = seam(at);
                if (s != seg && s != seg + 1) { to[0] = at; seam[0] = s; break; }
            }
        });
        if (seam[0] < 0) { check(what + ": there is another place on the screen", false, "clip " + seg); return; }
        float across = (to[0] - from) / d;
        go(sc, how, what, onScreen(from + (Float) field(t, "scrollOffsetPx"), b.centerY()), new float[][]{{0, -60}, {across, -60}, {across, 0}}, 900, () -> {
            check(what + ": the clip is held over its new place", (Boolean) field(t, "carryActive") && (Integer) field(t, "carryDropSeam") == seam[0],
                    "held " + field(t, "carryActive") + " over " + field(t, "carryDropSeam") + ", should be " + seam[0]);
        }, null, how == NOTHING);
        if (how == NOTHING) check(what + ": it is where it was", index(id) == seg, "clip " + index(id));
    }

    /** The Reorder window: a block dragged three places on; with nothing in the way, Done. */
    private void window(ActivityScenario<FaditorEditorActivity> sc, int how, String what, int seg) throws Exception {
        onMain(() -> { clear(); t.openReorderWindow(seg); });
        Thread.sleep(1200);
        float step = ((Float) field(t, "reorderBlockSize") + (Float) field(t, "reorderGapPx"));
        float x = (Float) field(t, "reorderRowStartX") + seg * step + step / 3 - (Float) field(t, "reorderScrollPx"), y = (Float) field(t, "reorderRowCenterY");
        int[] at = new int[2];
        t.getLocationOnScreen(at);
        float far = Math.min(3.3f * step, t.getWidth() - 40 * d - x) / d;
        go(sc, how, what, new float[]{at[0] + x, at[1] + y}, new float[][]{{far, 0}}, 200, () ->
                check(what + ": a clip is held", (Integer) field(t, "reorderDragIdx") == seg, "" + field(t, "reorderDragIdx")),
                () -> {
                    check(what + ": no clip is held", (Integer) field(t, "reorderDragIdx") < 0, "" + field(t, "reorderDragIdx"));
                    if (t.isReorderMode()) try {
                        Method m = EditorTimelineView.class.getDeclaredMethod("exitReorderMode", boolean.class);
                        m.setAccessible(true);
                        m.invoke(t, how == NOTHING);
                    } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
                }, how == NOTHING);
    }

    private int index(String id) {
        for (int i = 0; i < timeline(a).getClipCount(); i++) if (timeline(a).getClip(i).getId().equals(id)) return i;
        return -1;
    }

    private int seam(float x) { return t.getInsertIndexAtX(x); }

    private void go(ActivityScenario<FaditorEditorActivity> sc, int how, String what, float[] at, float dx, float dy, long still) throws Exception {
        go(sc, how, what, at, new float[][]{{dx, dy}}, still, null, null, false);
    }

    /** @param legs where the finger goes, dp from where it landed; {@code must}: this has to change the film, in one step */
    private void go(ActivityScenario<FaditorEditorActivity> sc, int how, String what, float[] at, float[][] legs, long still,
                    Runnable whileHeld, Runnable lifted, boolean must) throws Exception {
        onMain(() -> invoke(a, "saveProjectNow", new Class<?>[0]));
        Thread.sleep(700);
        Map<String, String> was = StudioMessyFilmTest.state(a);
        float dx = legs[legs.length - 1][0], dy = legs[legs.length - 1][1];
        int steps = undos();
        long down = SystemClock.uptimeMillis();
        put(down, MotionEvent.ACTION_DOWN, at[0], at[1]);
        Thread.sleep(still);
        float fx = 0, fy = 0;
        for (float[] leg : legs) {
            for (int i = 1; i <= 12; i++) {
                put(down, MotionEvent.ACTION_MOVE, at[0] + (fx + (leg[0] - fx) * i / 12) * d, at[1] + (fy + (leg[1] - fy) * i / 12) * d);
                Thread.sleep(25);
            }
            fx = leg[0];
            fy = leg[1];
        }
        Thread.sleep(300);
        shot(what.replace(' ', '-').replace(",", ""));
        if (whileHeld != null) {
            onMain(whileHeld);
            Thread.sleep(2500);       // longer than Studio waits before it saves by itself
            List<String> half = StudioMessyFilmTest.differ(was, StudioMessyFilmTest.saved(p.getId()));
            check(what + ": killed now, the film would open as it was", half.isEmpty(), StudioMessyFilmTest.few(half));
        }
        if (how == TURN) {
            sideways = !sideways;
            onMain(() -> a.setRequestedOrientation(sideways ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
        } else if (how == CALL) {
            // Another app's screen over this one, as a call has.
            MotionEmu.ins().getTargetContext().startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (how == LEAVE) {
            MotionEmu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        }
        if (how == PINCH || how == OTHER) {
            float x = at[0] + dx * d, y = at[1] + dy * d;
            twoFingers(down, x, y, how == PINCH);
            Thread.sleep(700);
            onMain(() -> {      // as near as it was, for the next one: from far off a clip is all ends
                try {
                    java.lang.reflect.Field zoom = EditorTimelineView.class.getDeclaredField("zoomLevel");
                    zoom.setAccessible(true);
                    zoom.setFloat(t, 1f);
                } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
                t.invalidate();
            });
        } else {
            float on = how == NOTHING ? dx : dx + 30;
            if (how != NOTHING) Thread.sleep(2500);
            put(down, MotionEvent.ACTION_MOVE, at[0] + on * d, at[1] + dy * d);
            put(down, MotionEvent.ACTION_UP, at[0] + on * d, at[1] + dy * d);
            Thread.sleep(700);
        }
        if (how == CALL || how == LEAVE) {
            Map<String, String> disk = StudioMessyFilmTest.saved(p.getId()), live = StudioMessyFilmTest.state(a);
            List<String> off = StudioMessyFilmTest.differ(live, disk);
            check(what + ": what is saved is what there is", off.isEmpty(), StudioMessyFilmTest.few(off));
            MotionEmu.ins().getTargetContext().startActivity(new Intent(MotionEmu.ins().getTargetContext(), FaditorEditorActivity.class)
                    .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            Thread.sleep(3500);
            FaditorEditorActivity now = activity(sc);
            if (now != a) { MotionEmu.log("INFO  " + name + ": a new Studio screen"); a = now; t = (EditorTimelineView) field(a, "editorTimeline"); }
        }
        if (lifted != null) {
            onMain(lifted);
            Thread.sleep(900);
        }
        Map<String, String> after = StudioMessyFilmTest.state(a);
        int made = undos() - steps;
        List<String> changed = StudioMessyFilmTest.differ(was, after);
        MotionEmu.log("ACT   " + name + " " + what + ": " + made + " steps, " + changed.size() + " values");
        if (must) check(what + ": it moved", changed.stream().anyMatch(c -> c.contains("/clips/ORDER")), StudioMessyFilmTest.few(changed));
        check(what + ": done as one step or not at all", made == (changed.isEmpty() ? 0 : 1), made + " steps, " + StudioMessyFilmTest.few(changed));
        String held = held();
        check(what + ": nothing is held any more", held.isEmpty(), held);
        shot("after");
        for (int i = 0; i < made; i++) {
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(700);
        }
        List<String> left = StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a));
        check(what + ": Undo puts it back", left.isEmpty(), StudioMessyFilmTest.few(left));
        if (sideways) {
            sideways = false;
            onMain(() -> a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            Thread.sleep(2500);
        }
    }

    /** The second finger beside the first: apart and together again, or only there when the first one lifts. */
    private void twoFingers(long down, float x, float y, boolean zoom) throws Exception {
        int second = MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT;
        float side = x > t.getWidth() / 2f ? -1 : 1, room = (side < 0 ? x : t.getWidth() - x) - 6 * d, gap = zoom ? 172 * d : 45 * d;   // Android takes 27 mm and up for a zoom
        put(down, second, new int[]{0, 1}, x, y, x + side * gap, y);
        Thread.sleep(60);
        if (zoom) {
            for (int i = 1; i <= 24; i++) {
                float more = (i <= 12 ? i : 24 - i) * (room - gap) / 12;
                put(down, MotionEvent.ACTION_MOVE, new int[]{0, 1}, x, y, x + side * (gap + more), y);
                Thread.sleep(25);
            }
            if (!t.isReorderMode()) check("two fingers: it zooms", (Boolean) field(t, "isScaling"), (room - gap) / d + " dp of spreading");
            put(down, MotionEvent.ACTION_POINTER_UP | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, new int[]{0, 1}, x, y, x + side * gap, y);
            put(down, MotionEvent.ACTION_UP, new int[]{0}, x, y);
            return;
        }
        float[] width = new float[2];
        if (pulled != null) onMain(() -> width[0] = wide(pulled));
        put(down, MotionEvent.ACTION_POINTER_UP, new int[]{0, 1}, x, y, x + side * gap, y);
        for (int i = 1; i <= 8; i++) {
            put(down, MotionEvent.ACTION_MOVE, new int[]{1}, x + side * (gap + 4 * i * d), y);
            Thread.sleep(25);
        }
        put(down, MotionEvent.ACTION_UP, new int[]{1}, x + side * (gap + 32 * d), y);
        Thread.sleep(500);
        if (pulled == null) return;
        onMain(() -> width[1] = wide(pulled));
        check("the other finger: the end is where the first one left it", Math.abs(width[1] - width[0]) < 4 * d, width[0] + " to " + width[1]);
    }

    /** How long a thing is on the timeline, px. A film clip's bar shows its new start only after the lift. */
    private float wide(String id) {
        int i = index(id);
        if (i < 0) return barNow(id).width();
        Clip c = timeline(a).getClip(i);
        return (c.getOutPointMs() - c.getInPointMs()) * d / 20f;
    }

    private void put(long down, int action, int[] ids, float... xy) {
        MotionEvent.PointerProperties[] who = new MotionEvent.PointerProperties[ids.length];
        MotionEvent.PointerCoords[] where = new MotionEvent.PointerCoords[ids.length];
        for (int i = 0; i < ids.length; i++) {
            who[i] = new MotionEvent.PointerProperties();
            who[i].id = ids[i];
            who[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            where[i] = new MotionEvent.PointerCoords();
            where[i].x = xy[2 * i];
            where[i].y = xy[2 * i + 1];
            where[i].pressure = 0.6f;
            where[i].size = 0.1f;
        }
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, ids.length, who, where, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        if (!MotionEmu.ins().getUiAutomation().injectInputEvent(e, true)) MotionEmu.log("INFO  " + name + ": a touch was not taken, " + e);
        e.recycle();
    }

    /** Any "is being dragged" the timeline still believes in. */
    private String held() {
        StringBuilder b = new StringBuilder();
        onMain(() -> {
            if (!"NONE".equals("" + field(t, "activeDrag"))) b.append("activeDrag ").append(field(t, "activeDrag")).append(' ');
            for (java.lang.reflect.Field f : EditorTimelineView.class.getDeclaredFields()) {
                String n = f.getName().toLowerCase(java.util.Locale.US);
                if (f.getType() != boolean.class || !(n.startsWith("dragging") || n.contains("isdragging") || n.endsWith("dragging") || n.endsWith("dragactive") || n.equals("carryactive"))) continue;
                f.setAccessible(true);
                try { if (f.getBoolean(t)) b.append(f.getName()).append(' '); } catch (IllegalAccessException e) { throw new AssertionError(e); }
            }
        });
        return b.toString().trim();
    }

    private void check(String what, boolean ok, String got) {
        MotionEmu.log((ok ? "PASS  " : "FAIL  ") + name + ": " + what + (ok ? "" : " [" + got + "]"));
        if (!ok) wrong.add(what + " [" + got + "]");
    }

    private void clear() {
        t.picked().clear();
        t.picked().setPicking(false);
        t.selectLayerItemById(null);
    }

    private void choose(String id) {
        List<Clip> film = timeline(a).getClips();
        for (int i = 0; i < film.size(); i++) {
            if (film.get(i).getId().equals(id)) { invoke(a, "selectSegment", new Class<?>[]{int.class}, i); return; }
        }
        t.selectLayerItemById(id);
    }

    private int undos() { return ((UndoManager) field(a, "undoManager")).getUndoCount(); }

    private void seek(long ms) throws Exception {
        onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, ms));
        Thread.sleep(900);
    }

    @SuppressWarnings("unchecked")
    private RectF bar(String id) {
        RectF[] r = new RectF[1];
        onMain(() -> r[0] = barNow(id));
        return r[0];
    }

    /** On the app's own thread. */
    private RectF barNow(String id) {
        RectF r;
        boolean snd = false;
        for (AudioClip c : timeline(a).getAudioClips()) snd |= id.equals(c.getId());
        if (snd) r = ((Function<String, RectF>) field(t, "soundBody")).apply(id);
        else try {
            Method m = EditorTimelineView.class.getDeclaredMethod("barOf", String.class);
            m.setAccessible(true);
            r = (RectF) m.invoke(t, id);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        if (r == null) throw new AssertionError(name + ": " + id + " has no bar on the timeline");
        return new RectF(r);
    }

    private float[] onScreen(float contentX, float y) {
        int[] at = new int[2];
        t.getLocationOnScreen(at);
        return new float[]{at[0] + contentX - (Float) field(t, "scrollOffsetPx"), at[1] + y};
    }

    private void put(long down, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        if (!MotionEmu.ins().getUiAutomation().injectInputEvent(e, true)) MotionEmu.log("INFO  " + name + ": a touch was not taken");
        e.recycle();
    }

    private void shot(String what) {
        try {
            StudioSoundOnlyTest.shot(p, String.format(java.util.Locale.US, "%s-%02d-%s", name, ++shots, what));
        } catch (Exception e) { MotionEmu.log("INFO  no picture: " + e); }
    }
}
