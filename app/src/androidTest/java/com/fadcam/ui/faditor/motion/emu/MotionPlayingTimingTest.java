package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.motion.MotionShutter;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-7k: what a PLAYING motion-blurred 1080p clip costs the editor's preview on this phone, now
 * that a playing shutter frame works at the plan's gate size (720p, STU-7j). Films four seconds of
 * 1920x1080 video (the sliding block), plays it once in the real editor at full speed with a
 * one-frame blur, and reads the debug build's own per-frame log ({@code MotionPreviewBench}: draw
 * and swap on the GL thread, switched on by {@code studio_debug_motion_preview_timing}). The log
 * keeps one line per editor time, so a second pass over the same times writes nothing: the frames
 * are the first pass's from 1 s on (its first second builds the programs). Logs the count, median,
 * p95 and the share over the film's 33.3 ms. No pass mark: the §8 gate (5 ms P95 added at 720p) is
 * read by a person; MotionTimingTest times the added cost alone. A sharp clip never engages the GL
 * chain, so it has no line to compare. Phone only: the emulators' software GPU says nothing about a
 * phone. Note 9 12-11 (queue entry 210): 80 frames, median 2.23 ms, p95 7.57 ms, 1% over.
 */
@RunWith(AndroidJUnit4.class)
public final class MotionPlayingTimingTest {

    private static final int W = 1920, H = 1080, FRAMES = 120;

    @Test public void aPlayingBlurred1080pClipTimesItsFrames() throws Exception {
        Assume.assumeFalse("SKIPPED: timing needs a phone's GPU",
                android.os.Build.SUPPORTED_ABIS[0].startsWith("x86"));
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-timing-1080p.mp4");
        if (!film.exists() || film.length() < 1024) MotionFootageTransitionTest.film(film, W, H, FRAMES);
        String blur = play(app, project(film, true), "blur");
        String line = "STU-7k playing 1920x1080: " + blur;
        MotionEmu.log(line);
        assertTrue("the blurred clip drew playing frames: " + line, !blur.contains(" 0 frames"));
    }

    private static FaditorProject project(File film, boolean blur) {
        FaditorProject p = new FaditorProject("motion-emu-timing-" + (blur ? "blur" : "sharp"));
        Clip c = new Clip(Uri.fromFile(film), FRAMES * 1000L / 30);
        c.setOutPointMs(FRAMES * 1000L / 30 - 100);
        c.setAudioMuted(true);
        c.setRigidMotionBlurEnabled(blur);
        c.setRigidMotionShutter(new MotionShutter.Controls(360, MotionShutter.Timing.TRAILING, 0, 100));
        p.getTimeline().addClip(c);
        p.setMotionBlurEnabled(blur);
        return p;
    }

    /** Plays the project once through and sums its frames from 1 s on. */
    private static String play(Context app, FaditorProject p, String label) throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId())
                .putExtra("studio_debug_motion_preview_timing", true);   // the debug frame-time log
        String mark;
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            Thread.sleep(4000);
            MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed.get(), 0));
            Thread.sleep(1500);
            MotionEmu.log("STU-7k mark " + label);
            MotionEmu.ins().runOnMainSync(() -> ed.get().findViewById(R.id.btn_play_pause).performClick());
            Thread.sleep(FRAMES * 1000L / 30 + 500);
            MotionEmu.ins().runOnMainSync(() -> {
                com.fadcam.ui.faditor.player.FaditorPlayerManager m = manager(ed.get());
                if (m != null && m.isPlaying()) ed.get().findViewById(R.id.btn_play_pause).performClick();
            });
            mark = "STU-7k mark " + label;
        }
        List<Double> ms = frames(mark);
        return summary(label, ms);
    }

    private static com.fadcam.ui.faditor.player.FaditorPlayerManager manager(FaditorEditorActivity a) {
        try {
            java.lang.reflect.Field f = FaditorEditorActivity.class.getDeclaredField("playerManager");
            f.setAccessible(true);
            return (com.fadcam.ui.faditor.player.FaditorPlayerManager) f.get(a);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** The shutter frame times (ms) this app logged after the last {@code mark}, editor time 1 s on. */
    private static List<Double> frames(String mark) throws Exception {
        Process proc = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-v", "raw",
                "-s", "MotionPreviewBench:I", "MotionEmu:I"});
        List<Double> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
            for (String l; (l = r.readLine()) != null; ) {
                if (l.contains(mark)) { out.clear(); continue; }
                if (l.startsWith("STU-7k mark")) continue;
                int i = l.indexOf("drawAndSwapNs=");
                if (i < 0 || !l.startsWith("editorUs=")) continue;
                if (Long.parseLong(l.substring(9, l.indexOf(' '))) < 1_000_000L) continue;
                out.add(Long.parseLong(l.substring(i + 14).trim()) / 1e6);
            }
        }
        return out;
    }

    private static String summary(String label, List<Double> ms) {
        if (ms.isEmpty()) return label + " 0 frames";
        Collections.sort(ms);
        int over = 0;
        for (double v : ms) if (v > 33.3) over++;
        return String.format(java.util.Locale.ROOT, "%s %d frames median %.2f ms p95 %.2f ms max %.2f ms, %d%% over 33.3 ms",
                label, ms.size(), ms.get(ms.size() / 2), ms.get(Math.min(ms.size() - 1, ms.size() * 95 / 100)),
                ms.get(ms.size() - 1), Math.round(100.0 * over / ms.size()));
    }
}
