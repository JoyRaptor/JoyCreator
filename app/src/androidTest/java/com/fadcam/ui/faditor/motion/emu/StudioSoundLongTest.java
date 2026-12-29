package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.clip;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.places;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.shot;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.FrameMetrics;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.sound.CloseUpView;
import com.fadcam.ui.faditor.sound.SoundDesk;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * W1-P014 on a long talk: how long each step takes, and how long the screen stands still while it does ("held"). The
 * talk and its words are put on the phone by the queue script: files/TEST_p014_long/talk.m4a and talk.tsv.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioSoundLongTest {

    private static final long LEN = 1_199_000;

    private static FaditorProject talk(String name) throws Exception {
        File dir = new File(MotionEmu.ins().getTargetContext().getFilesDir(), "TEST_p014_long");
        File talk = new File(dir, "talk.m4a"), said = new File(dir, "talk.tsv");
        if (!talk.exists() || !said.exists()) made(dir, talk = new File(dir, "talk.wav"), said);
        AudioClip v = new AudioClip(Uri.fromFile(talk), LEN);
        v.setLabel("voice");
        v.setLayerId("v");
        Transcript words = new Transcript();
        try (BufferedReader r = new BufferedReader(new FileReader(said))) {
            for (String l; (l = r.readLine()) != null; ) {
                String[] p = l.split("\t");
                if (Long.parseLong(p[1]) < LEN) words.words.add(new TranscriptWord(p[2], Long.parseLong(p[0]), Long.parseLong(p[1])));
            }
        }
        v.addTranscript(new NamedTranscript("TEST", "test", words));
        // The wave an added sound gets, as the editor's own import does it.
        java.util.concurrent.CountDownLatch in = new java.util.concurrent.CountDownLatch(1);
        new com.fadcam.ui.faditor.util.AudioExtractor(MotionEmu.ins().getTargetContext()).generateWaveform(v.getSourceUri(),
                new com.fadcam.ui.faditor.util.AudioExtractor.WaveformCallback() {
                    @Override public void onWaveformReady(int[] w) { v.setWaveform(w); in.countDown(); }
                    @Override public void onError(Exception e) { in.countDown(); }
                });
        assertTrue("its wave", in.await(10, java.util.concurrent.TimeUnit.MINUTES) && v.getWaveform() != null);
        FaditorProject p = new FaditorProject(name);
        p.getTimeline().addAudioClip(v, false);
        return p;
    }

    /** Where no talk was put: 20 minutes of a voice that says ten words and is quiet for a second, again and again. */
    private static void made(File dir, File talk, File said) throws Exception {
        dir.mkdirs();
        int rate = 16_000;
        try (java.io.DataOutputStream o = new java.io.DataOutputStream(new java.io.BufferedOutputStream(new java.io.FileOutputStream(talk), 1 << 16));
             java.io.PrintWriter w = new java.io.PrintWriter(said, "UTF-8")) {
            int n = (int) (LEN * rate / 1000);
            java.nio.ByteBuffer h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            h.put("RIFF".getBytes("US-ASCII")).putInt(36 + n * 2).put("WAVEfmt ".getBytes("US-ASCII")).putInt(16).putShort((short) 1).putShort((short) 1)
                    .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes("US-ASCII")).putInt(n * 2);
            o.write(h.array());
            for (int i = 0; i < n; i++) {
                long ms = i * 1000L / rate;
                boolean says = ms % 4000 < 3000;
                short v = (short) ((says ? 9000 + 4000 * Math.sin(ms / 60.0) : 30) * Math.sin(2 * Math.PI * 180 * i / rate));
                o.writeByte(v & 255);
                o.writeByte(v >> 8);
            }
            for (long at = 0; at + 300 < LEN; at += 300) {
                if (at % 4000 < 2800) w.println(at + "\t" + (at + 280) + "\t" + (at % 24_000 < 300 ? "um" : "word" + at / 300));
            }
        }
    }

    /** Fifty cuts by hand, each its own Undo step, and all of them taken back. */
    @Test public void fifty() throws Exception {
        FaditorProject p = talk("p014-long-fifty");
        Held held = new Held();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            onMain(() -> ((EditorTimelineView) field(a, "editorTimeline")).selectLayerItemById(clip(a, "voice").getId()));
            until("the close-up is there", 60_000, () -> desk(a).isShown());
            SoundDesk.Host host = (SoundDesk.Host) field(desk(a), "host");
            until("the wave is read", 600_000, () -> host.tape(clip(a, "voice")) != null);
            held.take();
            memory("before the fifty");
            for (int i = 0; i < 50; i++) {
                long at = 15_000 + i * 20_000L;
                String[] was = new String[1];
                onMain(() -> { was[0] = places(a, "voice"); invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, at); });
                Thread.sleep(900);
                CloseUpView w = closeUp(a);
                sweep(w, w.getWidth() * 0.55f, w.getWidth() * 0.75f, w.getHeight() * 0.3f);
                Thread.sleep(300);
                long t0 = SystemClock.uptimeMillis();
                press(a, "Cut");
                until("cut " + i, 60_000, () -> !places(a, "voice").equals(was[0]));
                settle();
                if (i % 10 == 9) { step("hand cut " + (i + 1), t0, held); memory("after " + (i + 1) + " cuts"); }
            }
            shot(p, "9-fifty");
            long t0 = SystemClock.uptimeMillis();
            for (int i = 0; i < 50; i++) {
                onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
                Thread.sleep(250);
            }
            settle();
            step("fifty Undos", t0, held);
            memory("after fifty Undos");
            onMain(() -> assertEquals("whole again", "0:0-" + LEN, places(a, "voice")));
        } finally {
            held.stop();
        }
    }

    @Test public void editing() throws Exception {
        FaditorProject p = talk("p014-long");
        memory("before");
        long t0 = SystemClock.uptimeMillis();
        Held held = new Held();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            step("open: the editor stands", t0, held);
            t0 = SystemClock.uptimeMillis();
            onMain(() -> ((EditorTimelineView) field(a, "editorTimeline")).selectLayerItemById(clip(a, "voice").getId()));
            until("the close-up is there", 60_000, () -> desk(a).isShown());
            SoundDesk.Host host = (SoundDesk.Host) field(desk(a), "host");
            until("the wave is read", 600_000, () -> host.tape(clip(a, "voice")) != null);
            step("the wave is read and drawn", t0, held);
            shot(p, "1-open");
            memory("open");

            scroll(a, "scrolling the close-up, whole");
            held.take();
            t0 = SystemClock.uptimeMillis();
            press(a, "Ums, gaps");
            step("the button Ums, gaps itself", t0, held);
            until("the marks", 300_000, () -> desk(a).focus().count(com.fadcam.ui.faditor.sound.SoundMarks.Kind.GAP) > 20);
            step("finding the ums and gaps", t0, held);
            int[] n = new int[1];
            onMain(() -> n[0] = desk(a).focus().going().size());
            Thread.sleep(600);
            shot(p, "2-marked");
            held.take();
            t0 = SystemClock.uptimeMillis();
            onMain(() -> find(a.getWindow().getDecorView(), "Cut " + n[0]).performClick());
            until("the cuts", 120_000, () -> timeline(a).getAudioClips().size() > 50);
            settle();
            step("cutting " + n[0] + " at once", t0, held);
            String[] cut = new String[1];
            int[] pieces = new int[1];
            onMain(() -> { cut[0] = places(a, "voice"); pieces[0] = timeline(a).getAudioClips().size(); });
            MotionEmu.log("P014 long pieces " + pieces[0]);
            Thread.sleep(3000);
            shot(p, "3-cut");
            memory("cut");

            scroll(a, "scrolling the close-up, in pieces");
            held.take();
            t0 = SystemClock.uptimeMillis();
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            settle();
            step("Undo of them all", t0, held);
            memory("undone");
            onMain(() -> assertEquals("one Undo", "0:0-" + LEN, places(a, "voice")));
            Thread.sleep(2500);
            held.take();
            t0 = SystemClock.uptimeMillis();
            onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
            settle();
            step("Redo", t0, held);
            memory("redone");
            onMain(() -> assertEquals("Redo", cut[0], places(a, "voice")));
            Thread.sleep(2500);

            // One cut more, by hand, in a talk of many pieces; and the way back.
            CloseUpView w = closeUp(a);
            onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, 300_000L));
            Thread.sleep(1500);
            held.take();
            sweep(w, w.getWidth() * 0.55f, w.getWidth() * 0.8f, w.getHeight() * 0.3f);
            Thread.sleep(400);
            step("a stretch swept", SystemClock.uptimeMillis(), held);
            String[] now = {""};
            t0 = SystemClock.uptimeMillis();
            press(a, "Cut");
            until("one more cut", 60_000, () -> !places(a, "voice").equals(cut[0]));
            settle();
            step("one cut among the pieces", t0, held);
            Thread.sleep(2500);
            shot(p, "4-one-more");
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(2500);
            held.take();
            t0 = SystemClock.uptimeMillis();
            press(a, "Words");
            Thread.sleep(300);
            settle();
            step("the words beside it", t0, held);
            Thread.sleep(1500);
            shot(p, "5-words");
            onMain(() -> a.getOnBackPressedDispatcher().onBackPressed());
            Thread.sleep(1500);
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(3000);
            onMain(() -> now[0] = places(a, "voice"));
            assertEquals("whole again", "0:0-" + LEN, now[0]);
        } finally {
            held.stop();
        }
    }

    @Test public void tidying() throws Exception {
        FaditorProject p = talk("p014-long-tidy");
        Held held = new Held();
        long t0;
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            FaditorEditorActivity a = activity(sc);
            Thread.sleep(4000);
            onMain(() -> ((EditorTimelineView) field(a, "editorTimeline")).selectLayerItemById(clip(a, "voice").getId()));
            until("the close-up is there", 60_000, () -> desk(a).isShown());
            SoundDesk.Host host = (SoundDesk.Host) field(desk(a), "host");
            until("the wave is read", 600_000, () -> host.tape(clip(a, "voice")) != null);
            t0 = SystemClock.uptimeMillis();
            press(a, "Tidy");
            Thread.sleep(1500);
            shot(p, "6-tidy");
            until("listened to", 300_000, () -> find(a.getWindow().getDecorView(), "Do it").isEnabled());
            step("Tidy has listened", t0, held);
            shot(p, "6-tidy-listened");
            held.take();
            t0 = SystemClock.uptimeMillis();
            press(a, "Do it");
            Thread.sleep(20_000);
            shot(p, "7-cleaning");
            memory("cleaning");
            until("tidied", 1_500_000, () -> timeline(a).getAudioClips().size() > 30);
            settle();
            step("Tidy with Clean the voice", t0, held);
            Thread.sleep(4000);
            shot(p, "8-tidied");
            memory("tidied");
            onMain(() -> { for (AudioClip c : timeline(a).getAudioClips()) assertTrue("clean", c.isBakedSource()); });
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(3000);
            onMain(() -> assertEquals("one Undo for both", "0:0-" + LEN, places(a, "voice")));
        } finally {
            held.stop();
        }
    }

    // ── the clocks ───────────────────────────────────────────────────────────────────────────────────────────────

    /** Asks the main thread to answer, over and over: the longest it took is how long the screen stood still. */
    private static final class Held {
        private final Handler main = new Handler(Looper.getMainLooper());
        private volatile boolean on = true;
        private long worst;

        Held() {
            Thread t = new Thread(() -> {
                while (on) {
                    PEAK = Math.max(PEAK, heap());
                    long at = SystemClock.uptimeMillis();
                    java.util.concurrent.CountDownLatch in = new java.util.concurrent.CountDownLatch(1);
                    main.post(() -> { synchronized (this) { worst = Math.max(worst, SystemClock.uptimeMillis() - at); } in.countDown(); });
                    try {
                        // What it was doing, when it takes long.
                        for (int k = 0; k < 4 && !in.await(400, java.util.concurrent.TimeUnit.MILLISECONDS); k++) busyWith(SystemClock.uptimeMillis() - at);
                        in.await();
                    } catch (InterruptedException e) { return; }
                    SystemClock.sleep(20);
                }
            });
            t.start();
        }

        private static void busyWith(long ms) {
            StringBuilder b = new StringBuilder("P014 long standing still " + ms + " ms in");
            int n = 0;
            for (StackTraceElement s : Looper.getMainLooper().getThread().getStackTrace()) {
                if (n < 4 || s.getClassName().contains("fadcam")) b.append(" < ").append(s.getClassName().replaceAll(".*\\.", "")).append('.').append(s.getMethodName()).append(':').append(s.getLineNumber());
                if (++n > 60) break;
            }
            MotionEmu.log(b.substring(0, Math.min(900, b.length())));
        }

        synchronized long take() { long w = worst; worst = 0; return w; }
        void stop() { on = false; }
    }

    private static void step(String what, long since, Held held) {
        MotionEmu.log("P014 long " + what + ": " + (SystemClock.uptimeMillis() - since) + " ms, held " + held.take() + " ms");
    }

    private static volatile long PEAK;

    private static long heap() { return (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576; }

    private static void memory(String when) {
        android.os.Debug.MemoryInfo m = new android.os.Debug.MemoryInfo();
        android.os.Debug.getMemoryInfo(m);
        long peak = PEAK;
        Runtime.getRuntime().gc();
        SystemClock.sleep(300);
        MotionEmu.log("P014 long memory " + when + ": " + m.getTotalPss() / 1024 + " MB; the app's own " + heap() + " MB, at most " + peak
                + " since the last, of " + Runtime.getRuntime().maxMemory() / 1048576);
        PEAK = 0;
    }

    /** The main thread has done all it was asked to. */
    private static void settle() { for (int i = 0; i < 3; i++) onMain(() -> { }); }

    private static void until(String what, long ms, BooleanSupplier yes) throws Exception {
        long end = SystemClock.uptimeMillis() + ms;
        boolean[] ok = new boolean[1];
        while (true) {
            onMain(() -> ok[0] = yes.getAsBoolean());
            if (ok[0]) return;
            assertTrue("in time: " + what, SystemClock.uptimeMillis() < end);
            Thread.sleep(50);
        }
    }

    /** Drags the close-up to and fro for some seconds and logs what the window's frames took. */
    private static void scroll(FaditorEditorActivity a, String what) throws Exception {
        onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, 200_000L));
        Thread.sleep(2000);
        List<Long> took = Collections.synchronizedList(new ArrayList<>());
        int[] parts = {FrameMetrics.INPUT_HANDLING_DURATION, FrameMetrics.ANIMATION_DURATION, FrameMetrics.LAYOUT_MEASURE_DURATION,
                FrameMetrics.DRAW_DURATION, FrameMetrics.SYNC_DURATION, FrameMetrics.COMMAND_ISSUE_DURATION};
        List<Long> began = Collections.synchronizedList(new ArrayList<>());
        long[] spent = new long[parts.length];   // touched on the main thread only
        Window.OnFrameMetricsAvailableListener l = (win, m, lost) -> {
            took.add(m.getMetric(FrameMetrics.TOTAL_DURATION) / 1_000_000);
            began.add(m.getMetric(FrameMetrics.VSYNC_TIMESTAMP));
            for (int i = 0; i < parts.length; i++) spent[i] += m.getMetric(parts[i]);
        };
        onMain(() -> a.getWindow().addOnFrameMetricsAvailableListener(l, new Handler(Looper.getMainLooper())));
        CloseUpView w = closeUp(a);
        swipes(w);
        onMain(() -> a.getWindow().removeOnFrameMetricsAvailableListener(l));
        Where where = new Where();   // a second time, watched: looking at the main thread slows it, so the frames above are not these
        swipes(w);
        where.log(what);
        long n = Math.max(1, took.size()) * 1000L;
        MotionEmu.log("P014 long " + what + ", us a frame: touch " + spent[0] / n + ", animation " + spent[1] / n + ", layout " + spent[2] / n
                + ", draw " + spent[3] / n + ", sync " + spent[4] / n + ", issue " + spent[5] / n);
        // A frame's length holds its wait for the screen too: 24 ms can still be 60 a second. What the eye sees is a screen beat with no new frame.
        long beat = Math.round(1e9 / a.getWindowManager().getDefaultDisplay().getRefreshRate()), moving = 0, missed = 0, longest = 0;
        List<Long> b = new ArrayList<>(began);
        Collections.sort(b);
        for (int i = 1; i < b.size(); i++) {
            long gap = b.get(i) - b.get(i - 1);
            if (gap > 140_000_000L) continue;   // the finger was up between two swipes
            moving += gap;
            missed += Math.max(0, Math.round((double) gap / beat) - 1);
            longest = Math.max(longest, gap);
        }
        MotionEmu.log("P014 long " + what + ", beats of the screen: " + Math.round((double) moving / beat) + ", without a new frame " + missed
                + ", longest stand " + longest / 1_000_000 + " ms");
        List<Long> s = new ArrayList<>(took);
        Collections.sort(s);
        int late = 0;
        for (long f : s) if (f > 33) late++;
        MotionEmu.log("P014 long " + what + ": " + s.size() + " frames, middle " + (s.isEmpty() ? -1 : s.get(s.size() / 2)) + " ms, slowest tenth "
                + (s.isEmpty() ? -1 : s.get(s.size() * 9 / 10)) + " ms, worst " + (s.isEmpty() ? -1 : s.get(s.size() - 1)) + " ms, over 33 ms: " + late);
    }

    private static void swipes(CloseUpView w) throws Exception {
        for (int k = 0; k < 6; k++) {
            long t = SystemClock.uptimeMillis();
            float x0 = k % 3 == 2 ? w.getWidth() * 0.1f : w.getWidth() * 0.9f, x1 = w.getWidth() - x0, y = w.getHeight() * 0.3f;
            send(w, t, MotionEvent.ACTION_DOWN, x0, y);
            for (int i = 1; i <= 50; i++) {
                send(w, t, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 50f, y);
                Thread.sleep(12);
            }
            send(w, t, MotionEvent.ACTION_UP, x1, y);
            Thread.sleep(150);
        }
    }

    /** What the main thread is doing, looked at every other millisecond: for each of our methods, in how many looks it was running. */
    private static final class Where extends Thread {
        private final java.util.Map<String, Integer> in = new java.util.HashMap<>();
        private volatile boolean on = true;
        private int looks, busy;

        Where() { super("where"); start(); }

        @Override public void run() {
            Thread main = Looper.getMainLooper().getThread();
            while (on) {
                StackTraceElement[] st = main.getStackTrace();
                looks++;
                java.util.Set<String> seen = new java.util.HashSet<>();
                for (int i = 0; i < st.length; i++) {
                    String c = st[i].getClassName();
                    if (!c.startsWith("com.fadcam") || c.contains(".emu.")) continue;
                    seen.add(c.substring(c.lastIndexOf('.') + 1) + "." + st[i].getMethodName());
                }
                if (st.length > 0 && !"nativePollOnce".equals(st[0].getMethodName())) busy++;
                for (String m : seen) in.merge(m, 1, Integer::sum);
                SystemClock.sleep(2);
            }
        }

        void log(String what) throws InterruptedException {
            on = false;
            join();
            List<java.util.Map.Entry<String, Integer>> e = new ArrayList<>(in.entrySet());
            e.sort((x, y) -> y.getValue() - x.getValue());
            MotionEmu.log("P014 where " + what + ": " + looks + " looks, busy " + busy);
            for (int i = 0; i < Math.min(45, e.size()); i++) MotionEmu.log("P014 where " + e.get(i).getValue() + " " + e.get(i).getKey());
        }
    }

    private static SoundDesk desk(FaditorEditorActivity a) { return (SoundDesk) field(a, "soundDesk"); }

    private static CloseUpView closeUp(FaditorEditorActivity a) {
        return (CloseUpView) field(desk(a), "wave");
    }

    /** Presses the button that is on show and says this; no asking of the accessibility service, whose own time would count. */
    private static void press(FaditorEditorActivity a, String says) {
        onMain(() -> {
            View v = find(a.getWindow().getDecorView(), says);
            assertTrue("a button says " + says, v != null && v.isEnabled());
            while (!v.hasOnClickListeners()) v = (View) v.getParent();
            v.performClick();
        });
    }

    private static View find(View in, String starts) {
        if (!in.isShown()) return null;
        if (in instanceof android.widget.TextView && String.valueOf(((android.widget.TextView) in).getText()).startsWith(starts)) return in;
        if (in instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++) {
                View t = find(((ViewGroup) in).getChildAt(i), starts);
                if (t != null) return t;
            }
        }
        return null;
    }

    private static void send(View v, long down, int act, float x, float y) {
        onMain(() -> {
            MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), act, x, y, 0);
            v.dispatchTouchEvent(e);
            e.recycle();
        });
    }

    private static void sweep(View v, float x0, float x1, float y) throws Exception {
        long t = SystemClock.uptimeMillis();
        send(v, t, MotionEvent.ACTION_DOWN, x0, y);
        Thread.sleep(800);
        for (int i = 1; i <= 8; i++) {
            send(v, t, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 8f, y);
            Thread.sleep(30);
        }
        send(v, t, MotionEvent.ACTION_UP, x1, y);
    }
}
