package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.sound;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.net.Uri;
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
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STF-b: a flick along the film that happens to begin on the end of a clip, a title or a sound takes no time off it; a
 * trim starts at once, shows the new length and is one Undo. Real touches at the speed of a hand, by finger and by pen,
 * where the ends lie close together: a clip of 0.7 s, and two titles 50 ms apart.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioFlickTest {
    private interface Way { float at(float part); }
    private static final Way EVEN = p -> p, GATHERING = p -> p * p, PLACED = p -> p * p * p * (10 - 15 * p + 6 * p * p);

    @Test public void byFinger() throws Exception { walk("finger", false); }
    @Test public void byPen() throws Exception { walk("pen", true); }

    private FaditorEditorActivity a;
    private FaditorProject p;
    private EditorTimelineView t;
    private String name, start, titleId, nextId, songId;
    private boolean pen;
    private int shots;
    private float d;
    private final List<String> wrong = new ArrayList<>();

    private void walk(String called, boolean byPen) throws Exception {
        name = called;
        pen = byPen;
        project();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            onMain(() -> a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            Thread.sleep(5000);
            t = (EditorTimelineView) field(a, "editorTimeline");
            d = a.getResources().getDisplayMetrics().density;
            start = state();
            MotionEmu.log("INFO  " + name + " starts as " + start + ", " + perMs() * 1000 / d + " dp a second");
            end("a clip's end, with the song picked", clipId(0), false, 2700, songId);
            end("the short clip's end", clipId(1), false, 3350, null);
            end("the short clip's start", clipId(1), true, 3350, null);
            end("the start of the clip after it", clipId(2), true, 4100, null);
            end("a title's end", titleId, false, 2500, titleId);
            end("the next title's start", nextId, true, 2800, nextId);
            end("the song's end", songId, false, 4800, songId);
            seam();
        }
        assertTrue(name + ": " + wrong, wrong.isEmpty());
    }

    private void end(String what, String id, boolean left, long headMs, String pick) throws Exception {
        // Looking along: nothing may change, and the film moves.
        look(what + ", a flick on", id, left, headMs, pick, -230, 0, 160, 0, EVEN);
        look(what + ", a flick back", id, left, headMs, pick, 230, 0, 160, 0, EVEN);
        look(what + ", a flick gathering speed", id, left, headMs, pick, -180, 15, 140, 0, GATHERING);
        look(what + ", a gentle flick", id, left, headMs, pick, -100, 0, 180, 0, GATHERING);
        look(what + ", a quick sweep that stops", id, left, headMs, pick, -200, 0, 330, 200, EVEN);
        tap(what, id, left, headMs, pick);
        // Trimming, always towards the inside.
        int in = left ? 1 : -1;
        trim(what + ", a slow drag", id, left, headMs, pick, in * 30, 0, 1100, 200, EVEN, true);
        trim(what + ", an ordinary drag", id, left, headMs, pick, in * 45, 0, 450, 80, PLACED, false);
        trim(what + ", a pro's quick one", id, left, headMs, pick, in * 45, 100, 130, 70, PLACED, false);
    }

    private void look(String what, String id, boolean left, long headMs, String pick,
                      float dp, long still, long move, long stop, Way way) throws Exception {
        float[] at = ready(id, left, headMs, pick);
        int steps = undos();
        long head = t.getPlayheadPositionMs();
        hand(at, dp * d, still, move, stop, way, null);
        Thread.sleep(1500);
        String now = state();
        check(what + " changes nothing", now.equals(start) && undos() == steps, (undos() - steps) + " steps, " + now);
        long went = t.getPlayheadPositionMs() - head;
        check(what + " looks along the film", dp < 0 ? went > 300 : went < -300, went + " ms");
        back(steps);
    }

    private void tap(String what, String id, boolean left, long headMs, String pick) throws Exception {
        float[] at = ready(id, left, headMs, pick);
        int steps = undos();
        hand(at, 1.5f * d, 0, 120, 0, EVEN, null);
        Thread.sleep(900);
        String now = state();
        check(what + ", a wavering tap changes nothing", now.equals(start) && undos() == steps, (undos() - steps) + " steps, " + now);
        back(steps);
    }

    private void trim(String what, String id, boolean left, long headMs, String pick,
                      float dp, long still, long move, long stop, Way way, boolean watch) throws Exception {
        float[] at = ready(id, left, headMs, pick);
        int steps = undos();
        long was = length(id);
        String[] pill = new String[1];
        hand(at, dp * d, still, move, stop, way, watch ? () -> {
            pill[0] = pill();
            if (id.equals(clipId(0)) || id.equals(titleId)) shot("held");
        } : null);
        if (!watch) pill[0] = pill();
        if (dp == -45 && id.equals(clipId(0))) shot("let-go");
        Thread.sleep(1500);
        long took = was - length(id), want = Math.round((Math.abs(dp) + 5) * d / perMs());
        boolean tiny = id.equals(clipId(1));        // 0.2 s is all it can give
        check(what + " trims where the finger went", tiny ? took > 100 : Math.abs(took - want) < 12 * d / perMs(), took + " ms, not " + want);
        String says = String.format(Locale.US, "%d.%02d s", length(id) / 1000, length(id) % 1000 / 10);
        check(what + " shows the new length", pill[0] != null && pill[0].contains("s  (\u2212") && (watch || near(pill[0], says)), pill[0] + ", is " + says);
        check(what + " is one step", undos() == steps + 1, (undos() - steps) + " steps");
        invokeUndo();
        check(what + ", one Undo puts it back", start.equals(state()), state());
        back(steps);
    }

    private static boolean near(String pill, String says) {
        return Math.abs(Double.parseDouble(pill.substring(0, pill.indexOf(' '))) - Double.parseDouble(says.substring(0, says.indexOf(' ')))) < 0.03;
    }

    /** The transition between the last two clips: its end stays where it was let go, and a flick leaves it alone. */
    private void seam() throws Exception {
        for (boolean flick : new boolean[]{true, false}) {
            seek(6000);
            RectF[] r = new RectF[1];
            onMain(() -> {
                RectF c = barOf(clipId(3));
                float half = 500 * perMs();
                try {
                    Method m = EditorTimelineView.class.getDeclaredMethod("hitTestTransition", float.class, float.class);
                    m.setAccessible(true);
                    float x = c.left;
                    float y = c.centerY();
                    while (x < c.left + 3 * half && (Integer) m.invoke(t, x, y) >= 0) x += d;
                    r[0] = new RectF(c.left, y, x, y);
                } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            });
            if (r[0].width() < 4 * d) { MotionEmu.log("INFO  " + name + ": no transition end to take hold of, " + r[0]); return; }
            float[] at = onScreen(r[0].right - 5 * d, r[0].top);
            int steps = undos();
            long was = timeline(a).getTransitions().get(0).durationMs;
            hand(at, (flick ? -230 : 14) * d, 0, flick ? 160 : 700, flick ? 0 : 100, EVEN, null);
            Thread.sleep(1500);
            long now = timeline(a).getTransitions().get(0).durationMs;
            if (flick) check("a flick from a transition's end leaves it alone", now == was && undos() == steps, was + " became " + now + ", " + (undos() - steps) + " steps");
            else {
                check("a transition's end stays where it was let go", now != was, was + " became " + now);
                check("and is one step", undos() == steps + 1, (undos() - steps) + " steps");
                shot("seam");
            }
            back(steps);
        }
    }

    // ── what is so ───────────────────────────────────────────────────────────────────────────────────────────────

    private void check(String what, boolean ok, String got) {
        MotionEmu.log((ok ? "PASS  " : "FAIL  ") + name + ": " + what + (ok ? "" : " [" + got + "]"));
        if (ok) return;
        wrong.add(what + " [" + got + "]");
        if (wrong.size() < 12) shot("wrong-" + wrong.size());
    }

    private String state() {
        StringBuilder b = new StringBuilder();
        onMain(() -> {
            Timeline tl = timeline(a);
            for (Clip c : tl.getClips()) b.append(com.fadcam.ui.faditor.model.SpineTail.isAutoBlank(c) ? "tail" : c.getId().substring(0, 4)).append(':').append(c.getInPointMs()).append('-').append(c.getOutPointMs()).append(' ');
            for (TextOverlayItem o : tl.getTextOverlays()) b.append(o.getText()).append('=').append(o.getStartMs()).append('-').append(o.getEndMs()).append(' ');
            for (AudioClip c : tl.getAudioClips()) b.append(c.getLabel()).append('=').append(c.getOffsetMs()).append(':').append(c.getInPointMs()).append('-').append(c.getOutPointMs()).append(' ');
            for (Transition x : tl.getTransitions()) b.append("seam ").append(x.durationMs).append(' ');
        });
        return b.toString();
    }

    private long length(String id) {
        for (Clip c : timeline(a).getClips()) if (id.equals(c.getId())) return c.getOutPointMs() - c.getInPointMs();
        for (TextOverlayItem o : timeline(a).getTextOverlays()) if (id.equals(o.getId())) return o.getEndMs() - o.getStartMs();
        for (AudioClip c : timeline(a).getAudioClips()) if (id.equals(c.getId())) return c.getOutPointMs() - c.getInPointMs();
        throw new AssertionError("gone: " + id);
    }

    private String pill() {
        String[] s = new String[1];
        onMain(() -> {
            try {
                java.lang.reflect.Field f = EditorTimelineView.class.getDeclaredField("lengthPill");
                f.setAccessible(true);
                s[0] = (String) f.get(t);
            } catch (ReflectiveOperationException e) { s[0] = null; }
        });
        return s[0];
    }

    private int undos() { return ((UndoManager) field(a, "undoManager")).getUndoCount(); }

    private void invokeUndo() throws Exception {
        onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
        Thread.sleep(1500);
    }

    /** Whatever went wrong, the next one starts from the same film. */
    private void back(int steps) throws Exception {
        for (int i = 0; i < 4 && undos() > steps; i++) invokeUndo();
        if (!start.equals(state())) {
            check("the film is as it was", false, state());
            start = state();
        }
    }

    private String clipId(int i) { return timeline(a).getClip(i).getId(); }
    private float perMs() { return (Float) field(t, "dpPerSecondPx") / 1000f; }

    private void seek(long ms) throws Exception {
        onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, ms));
        Thread.sleep(700);
    }

    /** The playhead near the end, so the end lies near the middle of the screen. Where the end is, on the screen. */
    private float[] ready(String id, boolean left, long headMs, String pick) throws Exception {
        seek(headMs);
        onMain(() -> { if (pick != null) t.selectLayerItemById(pick); });
        Thread.sleep(400);
        RectF[] r = new RectF[1];
        onMain(() -> r[0] = barOf(id));
        RectF b = r[0];
        return onScreen(left ? b.left + 5 * d : b.right - 5 * d, b.centerY());
    }

    private RectF barOf(String id) {
        try {
            Method m = EditorTimelineView.class.getDeclaredMethod("barOf", String.class);
            m.setAccessible(true);
            RectF r = (RectF) m.invoke(t, id);
            if (r == null) throw new AssertionError(name + ": " + id + " has no bar on the timeline");
            return new RectF(r);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private float[] onScreen(float contentX, float y) {
        int[] at = new int[2];
        t.getLocationOnScreen(at);
        return new float[]{at[0] + contentX - (Float) field(t, "scrollOffsetPx"), at[1] + y};
    }

    // ── the hand ─────────────────────────────────────────────────────────────────────────────────────────────────

    /** Down, still, across, stopped, up; the events carry the times of a real hand, however busy the machine is. */
    private void hand(float[] from, float dx, long still, long move, long stop, Way way, Runnable beforeUp) throws Exception {
        long down = SystemClock.uptimeMillis();
        put(down, down, MotionEvent.ACTION_DOWN, from[0], from[1], true);
        for (long ms = 8; ms <= move; ms += 8) {
            float part = Math.min(1f, (float) ms / move);
            put(down, down + still + ms, MotionEvent.ACTION_MOVE, from[0] + dx * way.at(part), from[1], false);
        }
        put(down, down + still + move, MotionEvent.ACTION_MOVE, from[0] + dx, from[1], false);
        if (beforeUp != null) { Thread.sleep(500); beforeUp.run(); }
        put(down, beforeUp != null ? SystemClock.uptimeMillis() : down + still + move + stop, MotionEvent.ACTION_UP, from[0] + dx, from[1], true);
    }

    private void put(long down, long at, int action, float x, float y, boolean wait) throws Exception {
        long early = at - SystemClock.uptimeMillis();
        if (early > 0) Thread.sleep(early);
        MotionEvent.PointerProperties who = new MotionEvent.PointerProperties();
        who.id = 0;
        who.toolType = pen ? MotionEvent.TOOL_TYPE_STYLUS : MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords where = new MotionEvent.PointerCoords();
        where.x = x;
        where.y = y;
        where.pressure = 0.6f;
        where.size = 0.1f;
        MotionEvent e = MotionEvent.obtain(down, at, action, 1, new MotionEvent.PointerProperties[]{who},
                new MotionEvent.PointerCoords[]{where}, 0, 0, 1f, 1f, 0, 0,
                pen ? InputDevice.SOURCE_STYLUS | InputDevice.SOURCE_TOUCHSCREEN : InputDevice.SOURCE_TOUCHSCREEN, 0);
        if (!MotionEmu.ins().getUiAutomation().injectInputEvent(e, wait)) MotionEmu.log("INFO  " + name + ": a touch was not taken, " + e);
        e.recycle();
    }

    private void shot(String what) {
        try {
            StudioSoundOnlyTest.shot(p, String.format(Locale.US, "%02d-%s", ++shots, what));
        } catch (Exception e) { MotionEmu.log("INFO  no picture: " + e); }
    }

    // ── the project ──────────────────────────────────────────────────────────────────────────────────────────────

    private void project() throws Exception {
        p = new FaditorProject("TEST-flick-" + name);
        Timeline tl = p.getTimeline();
        int[] colours = {0xFFC82828, 0xFF28963C, 0xFF2846C8, 0xFFC8A028};
        long[] lengths = {3000, 700, 3000, 3000};
        for (int i = 0; i < 4; i++) {
            File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_flick_" + i + ".png");
            Bitmap b = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888);
            b.eraseColor(colours[i]);
            try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
            Clip c = new Clip(Uri.fromFile(f), 3_600_000);
            c.setImageClip(true);
            c.setInPointMs(0);
            c.setOutPointMs(lengths[i]);
            tl.addClip(c);
        }
        tl.addTransition(new Transition(Transition.Type.values()[1], 1000, 2));
        titleId = title(tl, "FIRST", 0.3f, 500, 2600);
        nextId = title(tl, "NEXT", 0.6f, 2650, 4600);
        AudioClip s = sound("song", "s", 0, 5000, true);
        songId = s.getId();
        tl.addAudioClip(s, false);
    }

    private static String title(Timeline tl, String text, float y, long from, long to) {
        TextOverlayItem o = new TextOverlayItem(text, 0xFFFFFFFF, 0.5f, y, 0.09f, 0f);
        o.setTimeRange(from, to);
        o.setLayerId("L1");
        tl.addTextOverlay(o);
        return o.getId();
    }
}
