package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.sound;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * An hour of film in 300 clips under 20 full lanes, every clip with its words as captions. Opening, scrolling, zooming,
 * dragging and Undo: how long the screen stood still each time, and what it was doing then. On a phone the presses have
 * a limit; an emulator's times say nothing, so there it only has to come through.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioFullFilmTest {
    private static final int CLIPS = 300, LEN = 12_000;
    private static final boolean PHONE = !Build.HARDWARE.contains("ranchu") && !Build.HARDWARE.contains("goldfish");

    private interface Act { void run() throws Exception; }

    private FaditorEditorActivity a;
    private EditorTimelineView t;
    private FaditorProject p;
    private float d;
    private final List<String> slow = new ArrayList<>();

    @Test public void anHourOfFilmStaysQuick() throws Exception {
        p = film();
        String id = p.getId();
        ProjectStorage storage = new ProjectStorage(MotionEmu.ins().getTargetContext());
        assertTrue("the project saves", storage.save(p));
        MotionEmu.log("INFO  " + about(p));
        ActivityScenario<FaditorEditorActivity> sc = null;
        try {
            Watch w = new Watch();
            long from = SystemClock.elapsedRealtime();
            sc = StudioMessyFilmTest.openAgain(id);
            a = activity(sc);
            t = (EditorTimelineView) field(a, "editorTimeline");
            long shown = -1;
            for (int i = 0; i < 600 && shown < 0; i++) {
                boolean[] there = {false};
                onMain(() -> { Timeline tl = timeline(a); there[0] = tl != null && tl.getClipCount() >= CLIPS && t.getWidth() > 0 && a.hasWindowFocus(); });
                if (there[0]) shown = SystemClock.elapsedRealtime() - from; else Thread.sleep(50);
            }
            assertTrue("the film opens", shown >= 0);
            MotionEmu.log("FULL  open: the film is there after " + shown + " ms");
            Thread.sleep(PHONE ? 12_000 : 25_000);
            w.end("open, and the 12 s after", 1500);
            d = a.getResources().getDisplayMetrics().density;
            shot("0-open");
            long mid = LEN * 150L + 3000;
            act("a jump to the middle", 400, () -> seek(mid));
            act("nothing at all", 100, () -> { });
            float cx = t.getWidth() / 2f, ruler = (Float) field(t, "rulerHeightPx") - 6 * d;
            act("scrolling along", 150, () -> { for (int i = 0; i < 4; i++) swipe(cx + 120 * d, ruler, -240 * d, 0, 16); });
            act("scrolling back", 150, () -> { for (int i = 0; i < 4; i++) swipe(cx - 120 * d, ruler, 240 * d, 0, 16); });
            act("scrolling the lanes", 150, () -> { swipe(cx, t.getHeight() * 0.7f, 0, -120 * d, 16); swipe(cx, t.getHeight() * 0.4f, 0, 120 * d, 16); });
            shot("1-scrolled");
            act("zooming out", 200, () -> pinch(140, 30));
            shot("2-out");
            act("scrolling zoomed out", 200, () -> { for (int i = 0; i < 3; i++) swipe(cx + 120 * d, ruler, -240 * d, 0, 16); });
            act("zooming in", 200, () -> pinch(30, 140));
            act("a jump back", 400, () -> seek(mid));

            String clip = timeline(a).getClip(150).getId(), title = null;
            for (TextOverlayItem o : timeline(a).getTextOverlays()) if (o.getStartMs() <= mid && o.getEndMs() > mid) { title = o.getId(); break; }
            String word = title;
            act("choosing a title", 300, () -> onMain(() -> t.selectLayerItemById(word)));
            RectF b = bar(word);
            shot("3-title");
            act("dragging a title", 200, () -> drag(b.centerX(), b.centerY(), 60 * d, 0, 600));
            undoRedo("the drag");
            act("choosing a clip", 300, () -> onMain(() -> { t.selectLayerItemById(null); invoke(a, "selectSegment", new Class<?>[]{int.class}, 150); }));
            RectF c = bar(clip);
            act("holding a clip and moving it", 250, () -> drag(c.centerX(), c.centerY(), 90 * d, 0, 700));
            undoRedo("the clip's move");
            onMain(() -> seek0(timeline(a).getClipStartMs(150) + 6000));
            Thread.sleep(1500);
            act("splitting a clip", 400, () -> onMain(() -> StudioMessyFilmTest.hand(a).split(timeline(a).getClip(150).getId())));
            undoRedo("the split");
            act("deleting a clip", 400, () -> onMain(() -> StudioMessyFilmTest.hand(a).delete(timeline(a).getClip(151).getId())));
            answer();
            undoRedo("the delete");
            act("trimming a clip", 400, () -> onMain(() -> StudioMessyFilmTest.hand(a).trim(timeline(a).getClip(150).getId(), false, -1, (ms, others, along) -> { })));
            undoRedo("the trim");
            act("saving", 100, () -> onMain(() -> invoke(a, "saveProjectNow", new Class<?>[0])));
            act("playing", 200, () -> { onMain(() -> ((View) field(a, "btnPlayPause")).performClick()); Thread.sleep(5000); onMain(() -> ((View) field(a, "btnPlayPause")).performClick()); });
            act("the captions drawer", 400, () -> onMain(() -> invoke(a, "showCaptionDrawer", new Class<?>[]{boolean.class}, true)));
            shot("4-captions");
            act("the captions drawer closes", 300, () -> onMain(() -> invoke(a, "showCaptionDrawer", new Class<?>[]{boolean.class}, false)));
            act("the transcript", 400, () -> onMain(() -> invoke(a, "openTranscriptPanel", new Class<?>[0])));
            shot("5-transcript");
            act("the transcript closes", 300, () -> onMain(() -> invoke(a, "showTranscriptPanel", new Class<?>[]{boolean.class}, false)));
            act("going Home", 400, () -> MotionEmu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME));
        } finally {
            if (sc != null) sc.close();
            storage.delete(id);
        }
        MotionEmu.log("FULL  " + slow.size() + " too slow: " + slow);
        if (PHONE) assertTrue("too slow: " + slow, slow.isEmpty());
    }

    private void undoRedo(String what) throws Exception {
        act("Undo of " + what, 400, () -> onMain(() -> invoke(a, "performUndo", new Class<?>[0])));
        act("Redo of " + what, 400, () -> onMain(() -> invoke(a, "performRedo", new Class<?>[0])));
    }

    /** @param most how long the screen may stand still, ms */
    private void act(String what, int most, Act it) throws Exception {
        Watch w = new Watch();
        it.run();
        Thread.sleep(PHONE ? 2000 : 4000);     // what it sets off comes after: the save, the sounds, the captions
        w.end(what, most);
    }

    // ── what the app's one thread was doing ─────────────────────────────────

    private final class Watch extends Thread {
        private final Thread main = Looper.getMainLooper().getThread();
        private volatile long since;
        private volatile boolean on = true;
        private long worst, sum;
        private int slow32, slow100, n;
        private final Map<String, Integer> seen = new HashMap<>();
        private final long began = SystemClock.uptimeMillis();

        Watch() {
            onMain(() -> Looper.getMainLooper().setMessageLogging(s -> {
                long now = SystemClock.uptimeMillis();
                if (s.charAt(0) == '>') { since = now; return; }
                if (since == 0) return;
                long took = now - since;
                since = 0;
                n++;
                sum += took;
                if (took > 32) slow32++;
                if (took > 100) slow100++;
                worst = Math.max(worst, took);
            }));
            start();
        }

        @Override public void run() {
            while (on) {
                long s = since;
                if (s != 0 && SystemClock.uptimeMillis() - s > 20) {
                    StringBuilder k = new StringBuilder();
                    int of = 0;
                    String last = "";
                    for (StackTraceElement e : main.getStackTrace()) {
                        String cls = e.getClassName();
                        boolean ours = cls.startsWith("com.fadcam") && !cls.contains(".emu.");
                        if (!ours && of == 0) { last = cls.substring(cls.lastIndexOf('.') + 1) + "." + e.getMethodName(); continue; }
                        if (!ours) continue;
                        if (of == 0) k.append(last).append(" < ");
                        k.append(cls.substring(cls.lastIndexOf('.') + 1)).append('.').append(e.getMethodName()).append(':').append(e.getLineNumber()).append(" < ");
                        if (++of == 5) break;
                    }
                    if (of == 0) k.append("not ours: ").append(last);
                    seen.merge(k.toString(), 1, Integer::sum);
                }
                SystemClock.sleep(12);
            }
        }

        void end(String what, int most) throws Exception {
            on = false;
            join();
            onMain(() -> Looper.getMainLooper().setMessageLogging(null));
            MotionEmu.log(String.format(Locale.US, "FULL  %-32s worst %5d ms, over 100: %3d, over 32: %3d, busy %d of %d ms",
                    what, worst, slow100, slow32, sum, SystemClock.uptimeMillis() - began));
            List<Map.Entry<String, Integer>> top = new ArrayList<>(seen.entrySet());
            top.sort((x, y) -> y.getValue() - x.getValue());
            for (int i = 0; i < Math.min(6, top.size()); i++) MotionEmu.log("WHERE   " + top.get(i).getValue() + "x " + top.get(i).getKey());
            if (worst > most) slow.add(what + " " + worst + " ms (at most " + most + ")");
        }
    }

    // ── fingers ─────────────────────────────────────────────────────────────

    private void swipe(float x, float y, float dx, float dy, int steps) throws Exception {
        long down = SystemClock.uptimeMillis();
        put(down, MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= steps; i++) { Thread.sleep(12); put(down, MotionEvent.ACTION_MOVE, x + dx * i / steps, y + dy * i / steps); }
        put(down, MotionEvent.ACTION_UP, x + dx, y + dy);
        Thread.sleep(250);
    }

    private void drag(float x, float y, float dx, float dy, long still) throws Exception {
        long down = SystemClock.uptimeMillis();
        put(down, MotionEvent.ACTION_DOWN, x, y);
        Thread.sleep(still);
        for (int i = 1; i <= 40; i++) { Thread.sleep(16); put(down, MotionEvent.ACTION_MOVE, x + dx * i / 40, y + dy * i / 40); }
        put(down, MotionEvent.ACTION_UP, x + dx, y + dy);
    }

    private void pinch(float fromDp, float toDp) throws Exception {
        long down = SystemClock.uptimeMillis();
        float x = t.getWidth() / 2f, y = t.getHeight() * 0.6f;
        two(down, MotionEvent.ACTION_DOWN, 1, x, y, fromDp * d);
        two(down, MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, 2, x, y, fromDp * d);
        for (int i = 1; i <= 30; i++) { Thread.sleep(16); two(down, MotionEvent.ACTION_MOVE, 2, x, y, (fromDp + (toDp - fromDp) * i / 30) * d); }
        two(down, MotionEvent.ACTION_POINTER_UP | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, 2, x, y, toDp * d);
        two(down, MotionEvent.ACTION_UP, 1, x, y, toDp * d);
    }

    private void two(long down, int action, int n, float x, float y, float half) {
        int[] at = new int[2];
        t.getLocationOnScreen(at);
        MotionEvent.PointerProperties[] who = new MotionEvent.PointerProperties[n];
        MotionEvent.PointerCoords[] where = new MotionEvent.PointerCoords[n];
        for (int i = 0; i < n; i++) {
            who[i] = new MotionEvent.PointerProperties();
            who[i].id = i;
            who[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            where[i] = new MotionEvent.PointerCoords();
            where[i].x = at[0] + x + (i == 0 ? -half : half);
            where[i].y = at[1] + y;
            where[i].pressure = 1;
            where[i].size = 1;
        }
        send(MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, n, who, where, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0));
    }

    /** x and y on the timeline. */
    private void put(long down, int action, float x, float y) {
        int[] at = new int[2];
        t.getLocationOnScreen(at);
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at[0] + x, at[1] + y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        send(e);
    }

    private void send(MotionEvent e) {
        if (!MotionEmu.ins().getUiAutomation().injectInputEvent(e, true)) MotionEmu.log("INFO  a touch was not taken");
        e.recycle();
    }

    /** Where its bar is on the timeline's own screen. */
    private RectF bar(String id) {
        RectF[] r = new RectF[1];
        onMain(() -> {
            try {
                Method m = EditorTimelineView.class.getDeclaredMethod("barOf", String.class);
                m.setAccessible(true);
                r[0] = new RectF((RectF) m.invoke(t, id));
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            r[0].offset(-(Float) field(t, "scrollOffsetPx"), 0);
            r[0].intersect(0, r[0].top, t.getWidth(), r[0].bottom);
        });
        MotionEmu.log("INFO  bar " + r[0] + " of " + t.getWidth() + " x " + t.getHeight());
        return r[0];
    }

    private void seek(long ms) { onMain(() -> seek0(ms)); }
    private void seek0(long ms) { invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, ms); }

    /** A question in the way is closed. */
    private void answer() throws Exception {
        for (int i = 0; i < 3 && !a.hasWindowFocus(); i++) {
            MotionEmu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            Thread.sleep(700);
        }
    }

    private void shot(String what) throws Exception { StudioSoundOnlyTest.shot(p, what); }

    // ── the film ────────────────────────────────────────────────────────────

    private static String about(FaditorProject p) {
        Timeline tl = p.getTimeline();
        return tl.getClipCount() + " clips, " + tl.getTotalDurationMs() / 1000 + " s, " + tl.getLayers().size() + " + " + tl.getAudioTracks().size()
                + " lanes, " + tl.getTextOverlays().size() + " titles, " + tl.getOverlayClips().size() + " layers, " + tl.getAudioClips().size() + " sounds";
    }

    static FaditorProject film() throws Exception {
        FaditorProject p = new FaditorProject("TEST-full");
        Timeline tl = p.getTimeline();
        File cache = MotionEmu.ins().getTargetContext().getCacheDir();
        File[] shots = new File[4];
        for (int i = 0; i < 4; i++) {
            shots[i] = new File(cache, "TEST_full_" + i + ".mp4");
            if (!shots[i].isFile()) MotionFootageTransitionTest.film(shots[i], 640, 360, 390 + i);
        }
        File[] stills = new File[4];
        for (int i = 0; i < 4; i++) {
            stills[i] = new File(cache, "TEST_full_" + i + ".png");
            Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
            b.eraseColor(0xFF000000 | (0x3355AA * (i + 1) & 0xFFFFFF));
            try (FileOutputStream o = new FileOutputStream(stills[i])) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        }
        String[] say = {"so", "this", "is", "where", "we", "went", "after", "the", "long", "rain", "stopped", "today"};
        for (int i = 0; i < CLIPS; i++) {
            Clip c;
            if (i % 5 == 4) c = still(stills[i / 5 % 4]);
            else c = new Clip(Uri.fromFile(shots[i % 4]), 13_000);
            c.setInPointMs(0);
            c.setOutPointMs(LEN);
            Transcript words = new Transcript();
            for (int k = 0; k < 36; k++) words.words.add(new TranscriptWord(say[(i + k) % say.length], k * 330L, k * 330L + 300));
            NamedTranscript nt = c.addTranscript(new NamedTranscript("words", "vosk", words));
            c.addCaptionBinding(new Clip.CaptionBinding(nt.id, "pop", true, 0.5f, 0.82f, 0.06f, "Captions"));
            tl.addClip(c);
        }
        tl.setClipsOverlapAtTransitions(true);
        for (int i = 0; i < CLIPS - 1; i += 3) tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 600, i));
        long all = (long) CLIPS * LEN;
        for (int lane = 0; lane < 8; lane++) {
            String l = tl.createLayerTrack(TrackKind.TEXT, "Titles " + lane);
            for (int i = 0; i < 40; i++) {
                TextOverlayItem o = new TextOverlayItem("Title " + lane + "." + i, 0xFFFFFFFF, 0.2f + 0.08f * lane, 0.1f + 0.1f * lane, 0.05f, 0f);
                long at = all / 40 * i + 1000L * lane;
                o.setTimeRange(at, at + 60_000);
                o.setLayerId(l);
                tl.addTextOverlay(o);
            }
        }
        for (int lane = 0; lane < 4; lane++) {
            String l = tl.createLayerTrack(TrackKind.LAYER, "Pictures " + lane);
            for (int i = 0; i < 30; i++) {
                Clip c = lane == 0 ? new Clip(Uri.fromFile(shots[i % 4]), 13_000) : still(stills[i % 4]);
                c.setInPointMs(0);
                c.setOutPointMs(LEN);
                c.setLayerId(l);
                c.setOverlayStartMs(all / 30 * i + 2000L * lane);
                tl.addOverlayClip(c);
            }
        }
        for (int lane = 0; lane < 2; lane++) {
            String l = tl.createLayerTrack(TrackKind.ADJUSTMENT, "Effects " + lane);
            for (int i = 0; i < 15; i++) {
                AdjustmentLayer e = new AdjustmentLayer();
                e.setLayerId(l);
                e.setStartMs(all / 15 * i + 30_000);
                e.setDurationMs(20_000);
                e.getFx().add("invert");
                tl.addAdjustmentLayer(e);
            }
        }
        AudioClip first = sound("full", "S0", 0, 20_000, true);
        for (int lane = 0; lane < 6; lane++) {
            for (int i = 0; i < 40; i++) {
                AudioClip s = new AudioClip(first.getSourceUri(), 20_000);
                s.setLabel("Sound " + lane + "." + i);
                s.setLayerId("S" + lane);
                s.setOffsetMs(all / 40 * i + 3000L * lane);
                tl.addAudioClip(s, false);
            }
        }
        return p;
    }

    private static Clip still(File f) {
        Clip c = new Clip(Uri.fromFile(f), 3_600_000);
        c.setImageClip(true);
        return c;
    }
}
