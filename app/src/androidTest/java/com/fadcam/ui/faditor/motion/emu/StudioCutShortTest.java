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
    private static final int CALL = 0, TURN = 1, LEAVE = 2;

    @Test public void aCallComesIn() throws Exception { walk("call", CALL); }
    @Test public void thePhoneTurns() throws Exception { walk("turn", TURN); }
    @Test public void studioIsLeft() throws Exception { walk("leave", LEAVE); }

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
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            onMain(() -> a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            Thread.sleep(6000);
            t = (EditorTimelineView) field(a, "editorTimeline");
            d = a.getResources().getDisplayMetrics().density;
            String film = timeline(a).getClip(2).getId(), title = null, voice = null, layer = timeline(a).getOverlayClips().get(1).getId();
            for (TextOverlayItem o : timeline(a).getTextOverlays()) if ("THREE".equals(o.getText())) title = o.getId();
            for (AudioClip c : timeline(a).getAudioClips()) if ("voice".equals(c.getLabel())) voice = c.getId();
            long start = timeline(a).getClipStartMs(2), end = start + timeline(a).getClipSpanMs(2);
            cut(sc, how, "trimming a clip", film, end, -45, 0, false);
            cut(sc, how, "trimming a clip's start", film, start, 45, 0, true);
            cut(sc, how, "trimming a title", title, 9500, -30, 0, false);
            cut(sc, how, "trimming a sound", voice, 10_000, -40, 0, false);
            hold(sc, how, "moving a title", title, 8200, 60, 0);
            hold(sc, how, "moving a title to another lane", title, 8200, 20, -46);
            hold(sc, how, "moving a layer", layer, 12_500, -60, 0);
            hold(sc, how, "lifting a clip out", film, (start + end) / 2, 0, -90);
            hold(sc, how, "putting a clip elsewhere", film, (start + end) / 2, 120, 0);
            hold(sc, how, "moving a sound", voice, 9000, 50, 0);
        }
        MotionEmu.log("INFO  " + name + ": " + wrong.size() + " wrong");
        assertTrue(name + ": " + wrong, wrong.isEmpty());
    }

    private void cut(ActivityScenario<FaditorEditorActivity> sc, int how, String what, String id, long headMs, float dx, float dy, boolean left) throws Exception {
        onMain(() -> { clear(); choose(id); });
        seek(headMs);
        RectF b = bar(id);
        go(sc, how, what, onScreen(left ? b.left + 5 * d : b.right - 5 * d, b.centerY()), dx, dy, 60);
    }

    /** Held first, as one takes hold of a thing to move it. */
    private void hold(ActivityScenario<FaditorEditorActivity> sc, int how, String what, String id, long headMs, float dx, float dy) throws Exception {
        onMain(this::clear);
        seek(headMs);
        RectF b = bar(id);
        float x = (Float) field(t, "scrollOffsetPx") + t.getWidth() / 2f + 10 * d;
        go(sc, how, what, onScreen(Math.max(b.left + 20 * d, Math.min(b.right - 20 * d, x)), b.centerY()), dx, dy, 900);
    }

    private void go(ActivityScenario<FaditorEditorActivity> sc, int how, String what, float[] at, float dx, float dy, long still) throws Exception {
        Map<String, String> was = StudioMessyFilmTest.state(a);
        int steps = undos();
        long down = SystemClock.uptimeMillis();
        put(down, MotionEvent.ACTION_DOWN, at[0], at[1]);
        Thread.sleep(still);
        for (int i = 1; i <= 12; i++) {
            put(down, MotionEvent.ACTION_MOVE, at[0] + dx * d * i / 12, at[1] + dy * d * i / 12);
            Thread.sleep(25);
        }
        Thread.sleep(300);
        shot(what.replace(' ', '-'));
        if (how == TURN) {
            sideways = !sideways;
            onMain(() -> a.setRequestedOrientation(sideways ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
        } else if (how == CALL) {
            // Another app's screen over this one, as a call has.
            MotionEmu.ins().getTargetContext().startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else {
            MotionEmu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        }
        Thread.sleep(2500);
        put(down, MotionEvent.ACTION_MOVE, at[0] + (dx + 30) * d, at[1] + dy * d);
        put(down, MotionEvent.ACTION_UP, at[0] + (dx + 30) * d, at[1] + dy * d);
        Thread.sleep(700);
        if (how != TURN) {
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
        Map<String, String> after = StudioMessyFilmTest.state(a);
        int made = undos() - steps;
        List<String> changed = StudioMessyFilmTest.differ(was, after);
        MotionEmu.log("ACT   " + name + " " + what + ": " + made + " steps, " + changed.size() + " values");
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

    /** Any "is being dragged" the timeline still believes in. */
    private String held() {
        StringBuilder b = new StringBuilder();
        onMain(() -> {
            for (java.lang.reflect.Field f : EditorTimelineView.class.getDeclaredFields()) {
                String n = f.getName().toLowerCase(java.util.Locale.US);
                if (f.getType() != boolean.class || !(n.startsWith("dragging") || n.contains("isdragging") || n.endsWith("dragging") || n.endsWith("dragactive"))) continue;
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
        onMain(() -> {
            boolean snd = false;
            for (AudioClip c : timeline(a).getAudioClips()) snd |= id.equals(c.getId());
            if (snd) { r[0] = ((Function<String, RectF>) field(t, "soundBody")).apply(id); return; }
            try {
                Method m = EditorTimelineView.class.getDeclaredMethod("barOf", String.class);
                m.setAccessible(true);
                r[0] = (RectF) m.invoke(t, id);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        });
        if (r[0] == null) throw new AssertionError(name + ": " + id + " has no bar on the timeline");
        return new RectF(r[0]);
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
