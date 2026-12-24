package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.tap;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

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
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.player.TransitionPreviewCardView;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** A transition answers a finger as every other object does; a linked clip asks in gap mode too; an editor left alone rests. */
@RunWith(AndroidJUnit4.class)
public final class StudioTransitionTapTest {
    private FaditorProject p;
    private FaditorEditorActivity a;
    private EditorTimelineView t;
    private float dp;
    private final List<String> wrong = new ArrayList<>();

    private interface Walk { void go() throws Exception; }

    @Test public void tapSelectsDoubleTapOpens() throws Exception { on("transition", this::taps); }
    @Test public void aLinkedClipAsksInGapMode() throws Exception { on("gap-pair", this::linked); }
    @Test public void leftAloneItRests() throws Exception { on("rest", this::rests); }

    private void on(String name, Walk walk) throws Exception {
        p = new FaditorProject("TEST-transition-" + name);
        Timeline tl = p.getTimeline();
        for (int i = 0; i < 3; i++) tl.addClip(still(i));
        tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 600, 0));
        TextOverlayItem o = new TextOverlayItem("TITLE", 0xFFFFFFFF, 0.5f, 0.4f, 0.09f, 0f);
        o.setTimeRange(500, 5000);
        o.setLayerId("L1");
        tl.addTextOverlay(o);
        Clip over = still(3);
        over.setLayerId(tl.createLayerTrack(TrackKind.LAYER, "Layer"));
        over.setOverlayStartMs(3200);
        tl.addOverlayClip(over);
        if (name.equals("gap-pair")) {
            tl.setRippleMode("gap");
            Timeline.linkClips(tl.getClip(1), over);
        }
        moving(name.equals("rest"));
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            t = (EditorTimelineView) field(a, "editorTimeline");
            dp = a.getResources().getDisplayMetrics().density;
            Thread.sleep(6000);
            walk.go();
        } finally {
            moving(false);
        }
        MotionEmu.log("INFO  " + name + ": " + wrong.size() + " wrong");
        assertTrue("" + wrong, wrong.isEmpty());
    }

    /** The emulator runs with animations off; a phone does not, and at rest they are the question. */
    private static void moving(boolean on) throws Exception {
        MotionEmu.ins().getUiAutomation().executeShellCommand("settings put global animator_duration_scale " + (on ? 1 : 0)).close();
        Thread.sleep(1500);
    }

    // ── the transition ───────────────────────────────────────────────────

    private void taps() throws Exception {
        String title = timeline(a).getTextOverlays().get(0).getId();
        seek(3000);
        int steps = undos();
        onMain(() -> t.selectLayerItemById(title));
        Thread.sleep(700);
        shot("before-title-selected");
        press(blend(), 1);
        check("a tap selects it", chosen() == 0, "" + chosen());
        check("and lets go of the title", t.getSelectedLayerItemId() == null, "" + t.getSelectedLayerItemId());
        check("no clip stays selected", clipChosen() < 0, "" + clipChosen());
        check("a tap opens nothing", !card() && !drawer(), "card " + card() + " drawer " + drawer());
        shot("tapped");
        press(blend(), 1);
        check("another slow tap keeps it", chosen() == 0 && !card(), chosen() + " " + card());

        press(blend(), 2);
        check("a double-tap opens its card", card(), "");
        String[] length = new String[1];
        onMain(() -> length[0] = "" + ((android.widget.TextView) a.findViewById(R.id.transition_inspector_duration)).getText());
        check("the card says how long it is", length[0].startsWith("0.6 s"), length[0]);
        shot("card");
        press(blend(), 2);
        check("and closes it again", !card() && chosen() == 0, card() + " " + chosen());

        // the clip that starts under it: its own drawer, and back
        press(clipAt(1, 0.6f), 2);
        check("the clip under it is a clip as ever", !card() && clipChosen() == 1 && chosen() < 0, card() + " " + clipChosen() + " " + chosen());
        onMain(() -> t.selectLayerItemById(title));
        onMain(() -> invoke(a, "showTextOverlayEditor", new Class<?>[]{TextOverlayItem.class}, timeline(a).getTextOverlays().get(0)));
        Thread.sleep(1200);
        check("the title's drawer is open", drawer(), "");
        press(blend(), 1);
        check("an open drawer follows to the transition", card() && !drawer() && chosen() == 0, card() + " " + drawer() + " " + chosen());
        press(clipAt(1, 0.6f), 1);
        check("and back to the clip", drawer() && !card() && clipChosen() == 1, drawer() + " " + card() + " " + clipChosen());
        press(blend(), 1);
        onMain(() -> t.selectLayerItemById(title));
        Thread.sleep(700);
        check("and to a title", drawer() && !card() && chosen() < 0, drawer() + " " + card() + " " + chosen());
        press(blend(), 1);
        check("looking changes nothing", undos() == steps, "" + (undos() - steps));

        // the card: another kind
        onMain(() -> invoke(a, "insertTransitionAtPlayhead", new Class<?>[]{Transition.Type.class, String.class}, Transition.Type.FADE_OUT_TO_BLACK, null));
        Thread.sleep(500);
        check("a kind tapped in its card changes it", kinds().equals("FADE_OUT_TO_BLACK 600 at 0"), kinds());
        check("in one step", undos() == steps + 1, "" + (undos() - steps));
        onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
        Thread.sleep(700);
        check("Undo brings the kind back", kinds().equals("CROSS_DISSOLVE 600 at 0"), kinds());
        press(blend(), 1);
        for (int i = 0; i < 2 && card(); i++) press(blend(), 2);     // it came over by a tap: the first double-tap is the opening one
        check("closed again", !card(), "");

        // not selected: a drag that starts on it looks along the film
        seek(3000);
        onMain(() -> invoke(a, "selectSegment", new Class<?>[]{int.class}, -1));     // a selected clip's own end would answer there
        Thread.sleep(500);
        long at = playhead();
        float[] m = blend();
        drag(m, 90 * dp);
        check("a drag from it looks along the film", kinds().equals("CROSS_DISSOLVE 600 at 0") && playhead() != at && chosen() < 0, kinds() + " " + at + "->" + playhead() + " " + chosen());

        // zoomed right out: easy to hit, and the clips beside it still are
        zoom(0.12f);
        seek(3000);
        RectF r = rect();
        MotionEmu.log("INFO  zoomed out: the transition is " + r.width() / dp + " dp wide, clip 2 " + seg(1).width() / dp + " dp");
        shot("zoomed-out");
        press(clipAt(1, 0.5f), 1);
        check("zoomed out, the clip's middle is the clip's", clipChosen() == 1 && chosen() < 0, clipChosen() + " " + chosen());
        press(blend(), 1);
        check("zoomed out, the transition can be tapped", chosen() == 0, "" + chosen());
        press(clipAt(0, 0.5f), 1);
        check("and the clip before it", clipChosen() == 0 && chosen() < 0, clipChosen() + " " + chosen());
        zoom(0.4f);
        seek(3000);
        float[] beside = blend();
        beside[0] += Math.min(11 * dp, seg(1).width() / 3 - dp);
        press(beside, 1);
        check("a finger just beside the sliver has it", chosen() == 0, chosen() + " " + rect().width() / dp + " dp");
    }

    // ── gap mode ─────────────────────────────────────────────────────────

    private void linked() throws Exception {
        String before = film();
        seek(4000);
        press(clipAt(1, 0.6f), 1);
        int steps = undos();
        onMain(() -> invoke(a, "deleteSelectedSegment", new Class<?>[0]));
        Thread.sleep(1200);
        shot("asks");
        check("nothing goes before the answer", film().equals(before) && undos() == steps, film());
        try { tap("Delete both"); } catch (AssertionError e) { check("the same card as when the film closes up", false, "" + e.getMessage()); return; }
        Thread.sleep(1500);
        Timeline tl = timeline(a);
        check("both go, and black keeps the place", tl.getClipCount() == 3 && tl.getOverlayClips().isEmpty() && "Gap".equals(tl.getClip(1).getDisplayName())
                && tl.getClip(1).getTrimmedDurationMs() == 3000, film());
        String after = film();
        check("one step", undos() == steps + 1, "" + (undos() - steps));
        onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
        Thread.sleep(1000);
        check("one Undo brings back both, linked", film().equals(before), film() + " was " + before);
        onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
        Thread.sleep(1000);
        check("and Redo takes both", film().equals(after), film() + " was " + after);
    }

    // ── at rest ──────────────────────────────────────────────────────────

    private void rests() throws Exception {
        // the sample pictures of the effects are made once after installing: not what an editor at rest costs
        Field left = com.fadcam.ui.faditor.gltransitions.GlTransitionCardBaker.class.getDeclaredField("PENDING");
        left.setAccessible(true);
        for (int i = 0; i < 90 && ((AtomicInteger) left.get(null)).get() > 0; i++) Thread.sleep(1000);
        MotionEmu.log("INFO  sample pictures still to make: " + left.get(null));
        Thread.sleep(8000);
        int[] moving = new int[2];
        onMain(() -> cards(a.getWindow().getDecorView(), moving));
        AtomicInteger draws = new AtomicInteger();
        android.view.ViewTreeObserver.OnDrawListener l = draws::incrementAndGet;
        onMain(() -> a.getWindow().getDecorView().getViewTreeObserver().addOnDrawListener(l));
        long cpu = android.os.Process.getElapsedCpuTime();
        Thread.sleep(5000);
        cpu = android.os.Process.getElapsedCpuTime() - cpu;
        MotionEmu.log("INFO  left alone for 5 s: " + cpu + " ms of processor, " + draws.get() + " frames drawn");
        onMain(() -> a.getWindow().getDecorView().getViewTreeObserver().removeOnDrawListener(l));
        check("no card moves in a closed bar", moving[0] == 0, moving[0] + " of " + moving[1]);
        check("an editor left alone draws next to nothing", draws.get() < 25, draws.get() + " frames in 5 s");
        onMain(() -> invoke(a, "showTransitionPanel", new Class<?>[]{boolean.class}, true));
        Thread.sleep(1500);
        moving[0] = moving[1] = 0;
        onMain(() -> cards(a.getWindow().getDecorView(), moving));
        check("in the open bar they move", moving[0] > 0, moving[0] + " of " + moving[1]);
        onMain(() -> invoke(a, "showTransitionPanel", new Class<?>[]{boolean.class}, false));
        Thread.sleep(1500);
        moving[0] = moving[1] = 0;
        onMain(() -> cards(a.getWindow().getDecorView(), moving));
        check("and stop when it closes", moving[0] == 0, moving[0] + " of " + moving[1]);
    }

    private static void cards(View v, int[] moving) {
        if (v instanceof TransitionPreviewCardView) {
            moving[1]++;
            android.animation.ValueAnimator m = (android.animation.ValueAnimator) maybe(v, "animator");
            if (m != null && m.isStarted()) moving[0]++;
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) cards(((ViewGroup) v).getChildAt(i), moving);
    }

    // ── looking and touching ─────────────────────────────────────────────

    private int chosen() { return t.getSelectedTransitionIndex(); }
    private int clipChosen() { return (Integer) field(t, "selectedIndex"); }
    private int undos() { return ((UndoManager) field(a, "undoManager")).getUndoCount(); }
    private long playhead() { return ((Number) field(t, "playheadPositionMs")).longValue(); }

    private boolean card() {
        boolean[] is = new boolean[1];
        onMain(() -> {
            View v = a.findViewById(R.id.transition_inspector);
            is[0] = (Boolean) field(a, "transitionPanelOpen") && v != null && v.isShown();
        });
        return is[0];
    }

    private boolean drawer() {
        boolean[] is = new boolean[1];
        onMain(() -> { ObjectDrawer d = (ObjectDrawer) maybe(a, "objectDrawer"); is[0] = d != null && d.isShowing(); });
        return is[0];
    }

    private String kinds() {
        StringBuilder s = new StringBuilder();
        for (Transition x : timeline(a).getTransitions()) s.append(s.length() > 0 ? ", " : "").append(x.type).append(' ').append(x.durationMs).append(" at ").append(x.clipIndex);
        return s.toString();
    }

    private String film() {
        StringBuilder s = new StringBuilder();
        for (Clip c : timeline(a).getClips()) s.append(c.getId(), 0, 6).append(' ').append(c.getTrimmedDurationMs()).append(c.getLinkedClipId() != null ? " linked, " : ", ");
        for (Clip c : timeline(a).getOverlayClips()) s.append("over ").append(c.getId(), 0, 6).append(' ').append(c.getOverlayStartMs()).append(c.getLinkedClipId() != null ? " linked, " : ", ");
        for (TextOverlayItem o : timeline(a).getTextOverlays()) s.append(o.getText()).append(' ').append(o.getStartMs()).append('-').append(o.getEndMs());
        return s.append(' ').append(kinds()).toString();
    }

    private static Object maybe(Object o, String name) {
        try {
            Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private RectF rect() {
        RectF[] r = new RectF[1];
        onMain(() -> {
            try {
                Method m = EditorTimelineView.class.getDeclaredMethod("getTransitionRect", int.class, float.class);
                m.setAccessible(true);
                r[0] = new RectF((RectF) m.invoke(t, 0, 6 * dp));
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        });
        return r[0];
    }

    @SuppressWarnings("unchecked")
    private RectF seg(int i) { return new RectF(((List<RectF>) field(t, "segRects")).get(i)); }

    private float[] onScreen(float x, float y) {
        int[] at = new int[2];
        t.getLocationOnScreen(at);
        return new float[]{at[0] + x - (Float) field(t, "scrollOffsetPx"), at[1] + y};
    }

    private float[] blend() { RectF r = rect(); return onScreen(r.centerX(), seg(0).centerY()); }
    private float[] clipAt(int i, float f) { RectF r = seg(i); return onScreen(r.left + r.width() * f, r.centerY()); }

    private void seek(long ms) throws Exception {
        onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, ms));
        Thread.sleep(900);
    }

    private void zoom(float level) throws Exception {
        onMain(() -> {
            try {
                Field z = EditorTimelineView.class.getDeclaredField("zoomLevel");
                z.setAccessible(true);
                z.setFloat(t, level);
                for (String s : new String[]{"updateDpPerSecond", "computeRects", "centerPlayhead"}) {   // as a pinch does
                    Method m = EditorTimelineView.class.getDeclaredMethod(s);
                    m.setAccessible(true);
                    m.invoke(t);
                }
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            t.requestLayout();
            t.invalidate();
        });
        Thread.sleep(700);
    }

    private void press(float[] at, int times) throws Exception {
        long down = SystemClock.uptimeMillis();
        for (int i = 0; i < times; i++, down += 150) {
            put(down, down, MotionEvent.ACTION_DOWN, at[0], at[1]);
            put(down, down + 40, MotionEvent.ACTION_UP, at[0], at[1]);
        }
        Thread.sleep(1200);
    }

    private void drag(float[] at, float by) throws Exception {
        long down = SystemClock.uptimeMillis();
        put(down, down, MotionEvent.ACTION_DOWN, at[0], at[1]);
        for (int i = 1; i <= 12; i++) put(down, down + 25 * i, MotionEvent.ACTION_MOVE, at[0] + by * i / 12, at[1]);
        put(down, down + 500, MotionEvent.ACTION_UP, at[0] + by, at[1]);
        Thread.sleep(1200);
    }

    private static void put(long down, long when, int action, float x, float y) throws Exception {
        long early = when - SystemClock.uptimeMillis();
        if (early > 0) Thread.sleep(early);
        MotionEvent e = MotionEvent.obtain(down, when, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        assertTrue("the touch is taken", MotionEmu.ins().getUiAutomation().injectInputEvent(e, true));
        e.recycle();
    }

    private void check(String what, boolean is, String saw) {
        MotionEmu.log((is ? "OK    " : "FAIL  ") + what + (is ? "" : "  saw " + saw));
        if (!is) wrong.add(what + " saw " + saw);
    }

    private void shot(String name) throws Exception { StudioSoundOnlyTest.shot(p, name); }

    private static Clip still(int i) throws Exception {
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_transition_" + i + ".png");
        Bitmap b = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888);
        b.eraseColor(new int[]{0xFF28963C, 0xFF3C5AB4, 0xFFB45A28, 0xFFB43C96}[i]);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        Clip c = new Clip(Uri.fromFile(f), 3_600_000);
        c.setImageClip(true);
        c.setInPointMs(0);
        c.setOutPointMs(3000);
        return c;
    }
}
