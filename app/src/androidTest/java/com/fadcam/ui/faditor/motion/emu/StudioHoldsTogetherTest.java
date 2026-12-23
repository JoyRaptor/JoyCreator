package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.clip;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.sound;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.tap;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.net.Uri;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.pick.Together;
import com.fadcam.ui.faditor.sound.CloseUpView;
import com.fadcam.ui.faditor.sound.SoundDesk;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptPanelView;
import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

/**
 * UX-GRP and W1-P014 in one room: the same hold and sweep picks things on the timeline and a stretch of a sound in the
 * close-up and the words. One hold must do one thing, whatever was picked before it, and Undo takes back one act.
 *
 * <p>Real touches, sent through the window, by finger and by pen, upright and sideways. The film is three pictures of 3 s;
 * title ONE is kept together with the voice, title TWO with a second sound whose stitch to the film is open.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioHoldsTogetherTest {
    private static final float CLOSE_UP_DP_PER_S = 112f;

    @Test public void uprightByFinger() throws Exception { walk("upright-finger", false, false); }
    @Test public void uprightByPen() throws Exception { walk("upright-pen", false, true); }
    @Test public void sidewaysByFinger() throws Exception { walk("sideways-finger", true, false); }
    @Test public void sidewaysByPen() throws Exception { walk("sideways-pen", true, true); }

    private FaditorEditorActivity a;
    private FaditorProject p;
    private EditorTimelineView t;
    private String name;
    private boolean pen;
    private int shots;
    private float d;
    private String oneId, twoId, start;
    private final List<String> wrong = new ArrayList<>();

    private void walk(String called, boolean sideways, boolean byPen) throws Exception {
        name = called;
        pen = byPen;
        project();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            // The app's own request, not the phone's rotation setting.
            onMain(() -> a.setRequestedOrientation(sideways ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            Thread.sleep(5000);
            t = (EditorTimelineView) field(a, "editorTimeline");
            d = a.getResources().getDisplayMetrics().density;
            onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, 4500L));
            Thread.sleep(1500);
            start = state();
            MotionEmu.log("INFO  " + name + " starts as " + start);
            shot("open");
            timelineHolds();
            stretchAndPicking();
            words();
            cutInAGroup();
            twoFingers();
            if (pen) unsteadyPen();
        }
        assertTrue(name + ": " + wrong, wrong.isEmpty());
    }

    // ── the walk ─────────────────────────────────────────────────────────────────────────────────────────────────

    private void timelineHolds() throws Exception {
        String b = clipId(1), voice = id("voice"), guest = id("guest");
        int steps = undos();
        hold(mid(b));
        look("a hold on a clip picks that clip", 1, false, steps);
        clear();

        // Held and carried up without lifting, the clip becomes a layer; the rest of the film closes up behind it.
        float[] up = mid(b);
        sweep(up, new float[]{up[0], up[1] - 64 * d});
        check("a clip held and lifted out leaves the film", timeline(a).getOverlayClips().size() == 1, state());
        oneUndo("lifting a clip out", steps);
        clear();

        // Hold, let go, and sweep on from ONE to TWO: each brings the sound it is kept together with.
        hold(mid(b));
        slide(mid(oneId), mid(twoId));
        check("a sweep from a picked clip over two titles takes their groups too",
                pickedIds().containsAll(Arrays.asList(b, oneId, voice, twoId, guest)), "" + pickedIds().size());
        look("and moves nothing", -1, false, steps);
        shot("swept");
        clear();

        boxOverOne();
        check("a box from an empty spot takes what it touches", pickedIds().contains(oneId), "" + pickedIds().size());
        look("and moves nothing (box)", -1, false, steps);
        clear();

        hold(mid(twoId));
        check("a hold on one of a group picks the group", pickedIds().size() == 2 && pickedIds().contains(guest), "" + pickedIds().size());
        long[] was = {titleStart(twoId), clip(a, "guest").getOffsetMs()};
        drag(mid(twoId), -40 * d, 0);
        long[] now = {titleStart(twoId), clip(a, "guest").getOffsetMs()};
        check("dragging it moves both by the same", now[0] != was[0] && now[0] - was[0] == now[1] - was[1],
                (now[0] - was[0]) + " and " + (now[1] - was[1]));
        oneUndo("dragging a group", steps);
        clear();
    }

    /** Holds an empty spot of ONE's lane and slides over it: from its left on a wide screen, from its right on a narrow one. */
    private void boxOverOne() throws Exception {
        boolean wide = t.getWidth() > 600 * d;
        float y = mid(oneId)[1];
        sweep(new float[]{xOf(wide ? 1500 : 5900), y}, new float[]{xOf(wide ? 4000 : 4600), y + 2 * d});
    }

    /** Things picked and a stretch picked take turns, whichever came first. */
    private void stretchAndPicking() throws Exception {
        int steps = undos();
        hold(mid(clipId(1)));
        closeUp();
        CloseUpView w = wave();
        sweep(onWave(w, 3520), onWave(w, 4350));
        look("a sweep on the wave picks a stretch and lets the clips go", 0, true, steps);
        shot("stretch");

        hold(mid(clipId(1)));
        look("a hold on a clip then lets the stretch go", 1, false, steps);
        shot("clip-after-stretch");
        clear();

        closeUp();
        sweep(onWave(w, 3520), onWave(w, 4350));
        hold(mid(id("voice")));
        look("a hold on the very sound picks it, not the stretch", 2, false, steps);
        clear();

        closeUp();
        sweep(onWave(w, 3520), onWave(w, 4350));
        boxOverOne();
        check("a box with a stretch picked takes the title", pickedIds().contains(oneId), "" + pickedIds().size());
        look("and lets the stretch go", -1, false, steps);
        clear();
    }

    private void words() throws Exception {
        int steps = undos();
        closeUp();
        tap("Words");
        Thread.sleep(2500);
        TranscriptPanelView v = a.findViewById(R.id.transcript_view);
        sweep(word(v, 5), word(v, 6));
        look("a sweep on the words picks a stretch", 0, true, steps);
        shot("words");
        check("the words' stretch is the two words", Math.abs(desk().focus().from() - 3470) < 60 && Math.abs(desk().focus().to() - 4430) < 60,
                desk().focus().from() + "-" + desk().focus().to());
        check("no word is struck out", !v.getTranscript().words.get(5).struck, "");
        View bar = t;
        float[] on = mid(clipId(1));
        if (reachable(bar, on)) {
            hold(on);
            look("with the words open, a hold on a clip lets the stretch go", 1, false, steps);
        } else MotionEmu.log("INFO  " + name + ": the words cover the clips, no hold there");
        clear();
        onMain(() -> invoke(a, "showTranscriptPanel", new Class<?>[]{boolean.class}, false));
        Thread.sleep(1200);
    }

    /** A stretch cut out of a sound that is kept together with a title: one Undo, and its pieces stay in the group. */
    private void cutInAGroup() throws Exception {
        int steps = undos();
        closeUp();
        CloseUpView w = wave();
        sweep(onWave(w, 3520), onWave(w, 4350));
        tap("Cut");
        Thread.sleep(3500);
        shot("cut");
        check("the voice is in two pieces", pieces("voice") == 2, "" + pieces("voice"));
        check("TWO and its sound stay in step", titleStart(twoId) - clip(a, "guest").getOffsetMs() == 300,
                "" + (titleStart(twoId) - clip(a, "guest").getOffsetMs()));
        int cut = undos();
        String after = state();
        hold(mid(oneId));
        check("a hold on its title picks both pieces with it", pickedIds().size() == 3, "" + pickedIds().size());
        check("and changes nothing", after.equals(state()) && undos() == cut, state());
        shot("group-after-cut");
        drag(mid(oneId), 30 * d, 0);
        check("one drag is one act", undos() == cut + 1, (undos() - cut) + " steps");
        invokeUndo();
        check("Undo takes back the drag only", after.equals(state()), state());
        oneUndo("cutting a stretch", steps);
        clear();
    }

    private void twoFingers() throws Exception {
        int steps = undos();
        closeUp();
        CloseUpView w = wave();
        // A second finger comes down on the wave, the first lifts: the stretch stays where the first one left it.
        float[] from = onWave(w, 3520), to = onWave(w, 4350), other = onWave(w, 5500);
        long at = SystemClock.uptimeMillis();
        send(at, MotionEvent.ACTION_DOWN, from);
        Thread.sleep(800);
        for (int i = 1; i <= 6; i++) { send(at, MotionEvent.ACTION_MOVE, between(from, to, i / 6f)); Thread.sleep(30); }
        long was = desk().focus().to();
        send(at, MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, to, other);
        Thread.sleep(100);
        send(at, MotionEvent.ACTION_MOVE, to, other);
        send(at, MotionEvent.ACTION_POINTER_UP, to, other);
        Thread.sleep(50);
        sendOnly(at, MotionEvent.ACTION_MOVE, 1, other);
        Thread.sleep(50);
        sendOnly(at, MotionEvent.ACTION_UP, 1, other);
        Thread.sleep(700);
        check("a second finger on the wave does not take the stretch over", Math.abs(desk().focus().to() - was) < 300,
                was + " became " + desk().focus().to());
        look("two fingers on the wave", 0, true, steps);

        // The first finger still sweeps the wave when a second one is held on a clip.
        float[] film = mid(clipId(1));
        at = SystemClock.uptimeMillis();
        clear();
        closeUp();
        send(at, MotionEvent.ACTION_DOWN, from);
        Thread.sleep(800);
        send(at, MotionEvent.ACTION_MOVE, between(from, to, 0.6f));
        send(at, MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, between(from, to, 0.6f), film);
        Thread.sleep(900);
        send(at, MotionEvent.ACTION_MOVE, to, film);
        Thread.sleep(200);
        check("never both at once", !(t.picked().isPicking() && desk().focus().picked()),
                t.picked().size() + " picked, a stretch " + desk().focus().picked());
        shot("two-fingers");
        send(at, MotionEvent.ACTION_POINTER_UP | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, to, film);
        send(at, MotionEvent.ACTION_UP, to);
        Thread.sleep(700);
        check("two holds at once move nothing", start.equals(state()) && undos() == steps, state());
        clear();
    }

    /** A pen point drifts while it is held still: 11 dp is still a hold, as on the timeline. */
    private void unsteadyPen() throws Exception {
        int steps = undos();
        shaky(mid(clipId(1)));
        look("a drifting pen still picks a clip", 1, false, steps);
        clear();
        closeUp();
        shaky(onWave(wave(), 3520));
        look("a drifting pen still picks on the wave", 0, true, steps);
        clear();
        closeUp();
        tap("Words");
        Thread.sleep(2500);
        shaky(word(a.findViewById(R.id.transcript_view), 5));
        look("a drifting pen still picks a word", 0, true, steps);
        clear();
    }

    // ── what is so ───────────────────────────────────────────────────────────────────────────────────────────────

    /** @param things how many are picked on the timeline, -1 = any but none */
    private void look(String what, int things, boolean stretch, int steps) {
        int[] n = new int[1];
        boolean[] s = new boolean[1];
        onMain(() -> {
            n[0] = t.picked().isPicking() ? t.picked().size() : 0;
            s[0] = desk().focus().picked();
        });
        String now = state();
        boolean ok = (things < 0 ? n[0] > 0 : n[0] == things) && s[0] == stretch && undos() == steps && now.equals(start);
        check(what, ok, n[0] + " picked, stretch " + s[0] + ", " + (undos() - steps) + " steps" + (now.equals(start) ? "" : ", now " + now));
    }

    private void oneUndo(String what, int steps) throws Exception {
        check(what + " is one step", undos() == steps + 1, (undos() - steps) + " steps");
        invokeUndo();
        check("one Undo takes back " + what, start.equals(state()), state());
        for (int i = 0; i < 4 && !start.equals(state()) && undos() > steps; i++) invokeUndo();
    }

    private void check(String what, boolean ok, String got) {
        MotionEmu.log((ok ? "PASS  " : "FAIL  ") + name + ": " + what + (ok ? "" : " [" + got + "]"));
        if (ok) return;
        wrong.add(what + " [" + got + "]");
        try { shot("wrong-" + wrong.size()); } catch (Exception e) { MotionEmu.log("INFO  no picture: " + e); }
    }

    private String state() {
        StringBuilder b = new StringBuilder();
        onMain(() -> {
            Timeline tl = timeline(a);
            for (Clip c : tl.getClips()) b.append(com.fadcam.ui.faditor.model.SpineTail.isAutoBlank(c) ? "tail" : c.getId().substring(0, 4)).append(':').append(c.getInPointMs()).append('-').append(c.getOutPointMs()).append(' ');
            for (Clip c : tl.getOverlayClips()) b.append("layer ").append(c.getId(), 0, 4).append(' ');
            for (TextOverlayItem o : tl.getTextOverlays()) b.append(o.getText()).append('=').append(o.getStartMs()).append('-').append(o.getEndMs()).append(' ');
            for (AudioClip c : tl.getAudioClips()) {
                b.append(c.getLabel()).append('=').append(c.getOffsetMs()).append(':').append(c.getInPointMs()).append('-').append(c.getOutPointMs())
                        .append(c.isFreeOfFilm() ? "o " : " ");
            }
            b.append(tl.getLinkGroups().size()).append(" groups");
        });
        return b.toString();
    }

    private int undos() { return ((UndoManager) field(a, "undoManager")).getUndoCount(); }

    private void invokeUndo() throws Exception {
        onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
        Thread.sleep(1800);
    }

    private int pieces(String label) {
        int n = 0;
        for (AudioClip c : timeline(a).getAudioClips()) if (label.equals(c.getLabel())) n++;
        return n;
    }

    private long titleStart(String id) {
        for (TextOverlayItem o : timeline(a).getTextOverlays()) if (id.equals(o.getId())) return o.getStartMs();
        throw new AssertionError("no title " + id);
    }

    private List<String> pickedIds() {
        List<String> out = new ArrayList<>();
        onMain(() -> out.addAll(t.picked().ids()));
        return out;
    }

    private void clear() throws Exception {
        onMain(() -> {
            t.picked().clear();
            t.picked().setPicking(false);
            desk().show(false);
        });
        Thread.sleep(700);
    }

    private void closeUp() throws Exception {
        onMain(() -> {
            t.selectLayerItemById(id("voice"));
            desk().look();
            desk().show(true);
        });
        Thread.sleep(1500);
    }

    // ── where things are, on the screen ──────────────────────────────────────────────────────────────────────────

    private SoundDesk desk() { return (SoundDesk) field(a, "soundDesk"); }
    private CloseUpView wave() { return find(desk().closeUp(), CloseUpView.class); }
    private String id(String label) { return clip(a, label).getId(); }
    private String clipId(int i) { return timeline(a).getClip(i).getId(); }

    private float[] on(View v, float x, float y) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return new float[]{at[0] + x, at[1] + y};
    }

    @SuppressWarnings("unchecked")
    private RectF bar(String id) {
        RectF[] r = new RectF[1];
        onMain(() -> {
            boolean snd = false;
            for (AudioClip c : timeline(a).getAudioClips()) snd |= id.equals(c.getId());
            if (snd) r[0] = ((Function<String, RectF>) field(t, "soundBody")).apply(id);
            else {
                try {
                    Method m = EditorTimelineView.class.getDeclaredMethod("barOf", String.class);
                    m.setAccessible(true);
                    r[0] = (RectF) m.invoke(t, id);
                } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            }
            if (r[0] == null) return;
            r[0] = new RectF(r[0]);
            r[0].offset(-(Float) field(t, "scrollOffsetPx"), 0);
        });
        if (r[0] == null) throw new AssertionError(name + ": " + id + " has no bar on the timeline");
        return r[0];
    }

    /** The middle of what shows of a thing's bar. */
    private float[] mid(String id) {
        RectF r = bar(id);
        float l = Math.max(r.left, 60 * d), g = Math.min(r.right, freeUpTo());
        if (l > g - 24 * d) {
            // Beside the small picture the close-up covers this one: one puts it away first, as a person would.
            MotionEmu.log("INFO  " + name + ": the close-up lies over that one");
            onMain(() -> desk().show(false));
            SystemClock.sleep(700);
            g = Math.min(r.right, freeUpTo());
        }
        if (l > g || r.centerY() < 0 || r.centerY() > t.getHeight()) {
            MotionEmu.log("INFO  " + name + ": out of sight at " + r + " of " + t.getWidth() + "x" + t.getHeight());
        }
        return on(t, Math.min(g - 6 * d, (l + g) / 2 + 14 * d), r.centerY());
    }

    /** How far right the timeline is free: the small picture and the close-up beside it lie over the rest. */
    private float freeUpTo() {
        float[] free = {t.getWidth() - 24 * d};
        int[] o = new int[2], c = new int[2];
        onMain(() -> {
            t.getLocationOnScreen(o);
            View small = ((com.fadcam.ui.faditor.player.PreviewPipController) field(a, "previewPip")).floatingWindow();
            for (View v : new View[]{small, small == null ? null : desk().closeUp()}) {
                if (v == null || !v.isShown()) continue;
                v.getLocationOnScreen(c);
                free[0] = Math.min(free[0], c[0] - o[0] - 8 * d);
            }
        });
        return free[0];
    }

    /** Where a time is on the timeline, by ONE's bar (3.5 to 5.5 s). */
    private float xOf(long ms) {
        RectF r = bar(oneId);
        return on(t, r.left + (ms - 3500) * r.width() / 2000f, 0)[0];
    }

    private float[] onWave(CloseUpView w, long ms) {
        return on(w, w.getWidth() / 2f + (ms - t.getPlayheadPositionMs()) / 1000f * CLOSE_UP_DP_PER_S * d, w.getHeight() * 0.3f);
    }

    private float[] word(TranscriptPanelView v, int i) {
        return on(v, ((float[]) field(v, "wordX"))[i] + ((float[]) field(v, "wordW"))[i] / 2,
                ((float[]) field(v, "wordY"))[i] + (Float) field(v, "lineHeight") / 2 - (Integer) field(v, "scrollY"));
    }

    /** Nothing lies over this spot of the timeline. */
    private boolean reachable(View v, float[] at) {
        boolean[] ok = new boolean[1];
        onMain(() -> {
            View panel = a.findViewById(R.id.transcript_view);
            int[] o = new int[2];
            panel.getLocationOnScreen(o);
            ok[0] = v.isShown() && !(panel.isShown() && at[0] >= o[0] && at[0] <= o[0] + panel.getWidth() && at[1] >= o[1] && at[1] <= o[1] + panel.getHeight());
        });
        return ok[0];
    }

    private static <T extends View> T find(View in, Class<T> kind) {
        if (kind.isInstance(in)) return kind.cast(in);
        if (in instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++) {
                T v = find(((ViewGroup) in).getChildAt(i), kind);
                if (v != null) return v;
            }
        }
        return null;
    }

    // ── the hand ─────────────────────────────────────────────────────────────────────────────────────────────────

    private static float[] between(float[] a, float[] b, float f) { return new float[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f}; }

    private void hold(float[] at) throws Exception { sweep(at, at); }

    /** Hold, then slide there and lift. */
    private void sweep(float[] from, float[] to) throws Exception {
        long down = SystemClock.uptimeMillis();
        send(down, MotionEvent.ACTION_DOWN, from);
        Thread.sleep(900);
        for (int i = 1; i <= 10 && from != to; i++) {
            send(down, MotionEvent.ACTION_MOVE, between(from, to, i / 10f));
            Thread.sleep(30);
        }
        Thread.sleep(150);
        send(down, MotionEvent.ACTION_UP, to);
        Thread.sleep(900);
    }

    /** A slide that starts at once, as one moves what is picked. */
    private void drag(float[] from, float dx, float dy) throws Exception { slide(from, new float[]{from[0] + dx, from[1] + dy}); }

    private void slide(float[] from, float[] to) throws Exception {
        float dx = to[0] - from[0], dy = to[1] - from[1];
        long down = SystemClock.uptimeMillis();
        send(down, MotionEvent.ACTION_DOWN, from);
        for (int i = 1; i <= 12; i++) {
            Thread.sleep(30);
            send(down, MotionEvent.ACTION_MOVE, new float[]{from[0] + dx * i / 12f, from[1] + dy * i / 12f});
        }
        Thread.sleep(200);
        send(down, MotionEvent.ACTION_UP, new float[]{from[0] + dx, from[1] + dy});
        Thread.sleep(1500);
    }

    private void shaky(float[] at) throws Exception {
        long down = SystemClock.uptimeMillis();
        send(down, MotionEvent.ACTION_DOWN, at);
        for (int i = 1; i <= 5; i++) {
            Thread.sleep(50);
            send(down, MotionEvent.ACTION_MOVE, new float[]{at[0] + 11 * d * i / 5f, at[1]});
        }
        Thread.sleep(700);
        send(down, MotionEvent.ACTION_UP, new float[]{at[0] + 11 * d, at[1]});
        Thread.sleep(900);
    }

    private void send(long down, int action, float[]... at) {
        int[] ids = new int[at.length];
        for (int i = 0; i < ids.length; i++) ids[i] = i;
        put(down, action, ids, at);
    }

    private void sendOnly(long down, int action, int finger, float[] at) { put(down, action, new int[]{finger}, new float[][]{at}); }

    private void put(long down, int action, int[] ids, float[][] at) {
        MotionEvent.PointerProperties[] who = new MotionEvent.PointerProperties[at.length];
        MotionEvent.PointerCoords[] where = new MotionEvent.PointerCoords[at.length];
        for (int i = 0; i < at.length; i++) {
            who[i] = new MotionEvent.PointerProperties();
            who[i].id = ids[i];
            who[i].toolType = pen && ids[i] == 0 ? MotionEvent.TOOL_TYPE_STYLUS : MotionEvent.TOOL_TYPE_FINGER;
            where[i] = new MotionEvent.PointerCoords();
            where[i].x = at[i][0];
            where[i].y = at[i][1];
            where[i].pressure = 0.6f;
            where[i].size = 0.1f;
        }
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.length, who, where, 0, 0, 1f, 1f, 0, 0,
                pen ? InputDevice.SOURCE_STYLUS | InputDevice.SOURCE_TOUCHSCREEN : InputDevice.SOURCE_TOUCHSCREEN, 0);
        if (!MotionEmu.ins().getUiAutomation().injectInputEvent(e, true)) MotionEmu.log("INFO  " + name + ": a touch was not taken, " + e);
        e.recycle();
    }

    private void shot(String what) throws Exception { StudioSoundOnlyTest.shot(p, String.format(java.util.Locale.US, "%02d-%s", ++shots, what)); }

    // ── the project ──────────────────────────────────────────────────────────────────────────────────────────────

    private void project() throws Exception {
        p = new FaditorProject("TEST-holds-" + name);
        Timeline tl = p.getTimeline();
        int[] colours = {0xFFC82828, 0xFF28963C, 0xFF2846C8};
        for (int i = 0; i < 3; i++) {
            File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_holds_" + i + ".png");
            Bitmap b = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888);
            b.eraseColor(colours[i]);
            try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
            Clip c = new Clip(Uri.fromFile(f), 3_600_000);
            c.setImageClip(true);
            c.setInPointMs(0);
            c.setOutPointMs(3000);
            tl.addClip(c);
        }
        oneId = title(tl, "ONE", 0.3f, 3500, 5500);
        twoId = title(tl, "TWO", 0.6f, 6500, 8000);
        AudioClip v = sound("voice", "v", 0, 10_000, false);
        Transcript said = new Transcript();
        String[] w = {"um", "this", "is", "it.", "We", "over", "the", "over", "the", "wide", "lake", "today", "Then", "right"};
        long[] at = {0, 600, 1000, 1500, 3000, 3500, 4000, 4500, 5000, 5300, 5600, 5850, 8100, 9000};
        long[] end = {400, 900, 1300, 1950, 3400, 3900, 4400, 4900, 5250, 5550, 5830, 6000, 8800, 9800};
        for (int i = 0; i < w.length; i++) said.words.add(new TranscriptWord(w[i], at[i], end[i]));
        v.addTranscript(new NamedTranscript("TEST", "test", said));
        tl.addAudioClip(v, false);
        AudioClip g = sound("guest", "g", 6200, 1500, true);
        g.setFreeOfFilm(true);
        tl.addAudioClip(g, false);
        Together.join(tl, Arrays.asList(oneId, v.getId()));
        Together.join(tl, Arrays.asList(twoId, g.getId()));
    }

    private static String title(Timeline tl, String text, float y, long from, long to) {
        TextOverlayItem o = new TextOverlayItem(text, 0xFFFFFFFF, 0.5f, y, 0.09f, 0f);
        o.setTimeRange(from, to);
        o.setLayerId("L1");
        tl.addTextOverlay(o);
        return o.getId();
    }
}
