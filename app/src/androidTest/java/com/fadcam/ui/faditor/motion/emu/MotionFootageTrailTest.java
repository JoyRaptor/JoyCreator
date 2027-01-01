package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import androidx.test.core.app.ActivityScenario;
import androidx.media3.transformer.ExportException;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.compositor.FxPreviewTextureView;
import com.fadcam.ui.faditor.compositor.MotionPreviewReadback;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.motion.MotionShutter;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestName;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-7 video trails: a long trail on filmed video, from its real earlier frames, drawn the same
 * by the playing preview and the export.
 *
 * <p>Films the sliding checkered block (8 px a frame), gives the clip an eight-frame trailing
 * Smear, and renders the export's own frame ({@link ExportManager#renderFrame}) with that trail,
 * with a one-frame blur and sharp. The trail must reach further back than the one-frame blur:
 * the column 40 px behind the block is untouched by one frame (8 px) and streaked by eight (64 px).
 * Then the project plays in the real editor and the debug readback keeps the first playing preview
 * frame at or after {@link #CAPTURE_US}; it is compared with the export's frame at that same editor
 * time, and must be nearer to it than to the one-frame export.</p>
 *
 * <p>Before the trails were built, filmed video took one frame at most: a clip with a longer
 * shutter stayed sharp, so the first check fails on that code. {@code -e fault trail-preview}
 * makes the playing preview draw the one-frame blur under the trail (the debug extra
 * {@code studio_debug_footage_trail_off}), and the test must then fail.
 * Pictures: files/motion-emu/footage-trail/. A cropped and a looped clip: {@link MotionFootageTrailKindsTest}.</p>
 *
 * <p>01-01: a preview that kept 5 or 6 of the trail's eight frames read 2.2 to 4.6 % off the export, by luck on either side of
 * the 3 % allowed; with 7 or 8 it read 0 to 2.2 %. So a picture is judged only with {@link #ENOUGH} frames, in {@link #TRIES}
 * tries. The count decides before the difference is looked at, and every try is written down. Without enough in any of them the
 * test is not passed but left out, with the words "the emulator dropped frames".</p>
 */
@RunWith(AndroidJUnit4.class)
public final class MotionFootageTrailTest {
    private static final int CW = 320, CH = 180;
    static final long CAPTURE_US = 1_200_000;
    /** Eight frames, trailing: the block's last 64 px of travel. */
    static final int TRAIL = 8 * 360;
    /** Of those eight, how many the preview must have reached for its picture to be judged, and how often it may try. */
    private static final int ENOUGH = 7, TRIES = 3;

    /** How the warm-up's export and its preview ended: null when they got through. */
    private static Throwable warmExport, warmPreview;

    /**
     * 01-01: one short trail export and one short trail preview before anything is measured. In three of the cloud's runs
     * the first trail export of a just started emulator broke off: its software encoder gave up waiting for a picture the
     * emulator was still drawing ("Timed out waiting on input fence"). And the first preview read back was often the one with
     * the fewest earlier frames. Neither is counted, but neither is hidden: {@link #theWarmUpGetsThrough} fails by name.
     */
    @BeforeClass public static void warmUp() {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-trail-slide.mp4");
        warmExport = warmPreview = null;
        cases.clear();
        again.clear();
        now = "the warm-up";
        try {
            MotionFootageTransitionTest.film(film);
            render(app, project(film, TRAIL, true), 401);
        } catch (Throwable t) { warmExport = t; }
        MotionEmu.log("footage-trail warm-up export: " + (warmExport == null ? "got through" : "BROKE OFF: " + warmExport));
        try {
            played(app, project(film, TRAIL, true), 300, 500_000, 1);
        } catch (Throwable t) { warmPreview = t; }
        MotionEmu.log("footage-trail warm-up preview: " + (warmPreview == null ? "got through" : "BROKE OFF: " + warmPreview));
    }

    /** The warm-up is not measured, but an export that breaks off in it is a broken export. */
    @Test public void theWarmUpGetsThrough() { warmedUp(); }

    /** Named before each case, so that {@link #render} can say whose export it was. */
    @Rule public final TestName name = new TestName();

    @Before public void begins() { begins(name.getMethodName()); }

    @AfterClass public static void notAllBySecondTries() { secondTries(); }

    private static String now = "";
    private static final Set<String> cases = new TreeSet<>(), again = new TreeSet<>();

    static void begins(String test) { now = test; }

    /**
     * A frame by the export, once more when the video encoder stopped, as the app does it for a whole film (ExportService; this way
     * goes past it). 01-01: the emulator's encoder stopped in its own code ("SoftAVCEnc: Error in extractGraphicBuffer").
     */
    static Bitmap render(Context app, FaditorProject p, long ms) throws Exception {
        cases.add(now);
        try {
            return MotionFootageTransitionTest.render(app, p, ms);
        } catch (ExportException e) {
            if (e.errorCode != ExportException.ERROR_CODE_ENCODING_FAILED || e.codecInfo == null || !e.codecInfo.isVideo || e.codecInfo.isDecoder) throw e;
            again.add(now);
            MotionEmu.log("footage-trail SECOND TRY in " + now + ": the encoder stopped: " + e.getMessage());
            return MotionFootageTransitionTest.render(app, p, ms);
        }
    }

    /** Second tries are counted, and a class in which every case needed one is not green. */
    static void secondTries() {
        String said = "a second try in " + again.size() + " of " + cases.size() + " cases " + again;
        MotionEmu.log("footage-trail " + said);
        if (!again.isEmpty() && again.size() == cases.size()) throw new AssertionError("no export got through at the first try: " + said);
    }

    static void warmedUp() {
        if (warmExport != null) throw new AssertionError("the warm-up's own trail export broke off: " + warmExport, warmExport);
        if (warmPreview != null) throw new AssertionError("the warm-up's own trail preview broke off: " + warmPreview, warmPreview);
    }

    @Test public void aFootageTrailReachesItsEarlierFramesInPreviewAndExport() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-trail-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir("footage-trail");

        long ms = CAPTURE_US / 1000 + 1;
        Bitmap trail = render(app, project(film, TRAIL, true), ms);
        Bitmap one = render(app, project(film, 360, true), ms);
        Bitmap sharp = render(app, project(film, 360, false), ms);
        MotionEmu.save(trail, new File(dir, "export-trail.png"));
        MotionEmu.save(one, new File(dir, "export-one-frame.png"));
        MotionEmu.save(sharp, new File(dir, "export-sharp.png"));

        // Frame 36 (1200 ms): the block's left edge is at 20 + 8 * 36 = 308 px, rows 120..240.
        int behind = column(trail, sharp, 268), oneBehind = column(one, sharp, 268);
        double trailVsOne = MotionFootageTransitionTest.differs(trail, one);
        String line = "footage-trail export at " + ms + " ms: trail vs one frame differ on " + pct(trailVsOne)
                + "%; 40 px behind the block the trail changes " + behind + " rows, one frame " + oneBehind;
        MotionEmu.log(line);
        assertTrue("the export's trail reaches 40 px behind the block (one frame does not): " + line,
                behind >= 40 && oneBehind <= 4);
        assertTrue("the export's eight-frame trail is not the one-frame blur: " + line, trailVsOne > 0.005);

        // The playing preview at the same editor time.
        previewParity(app, dir, "", film, c -> { }, 300, CAPTURE_US);
    }

    /** The export of {@code variant} at {@code ms} has a trail longer than one frame. */
    static void exportHasTrail(Context app, File dir, File film, java.util.function.Consumer<Clip> variant,
                                       long ms) throws Exception {
        Bitmap trail = render(app, project(film, TRAIL, true, variant), ms);
        Bitmap one = render(app, project(film, 360, true, variant), ms);
        MotionEmu.save(trail, new File(dir, "export-trail.png"));
        MotionEmu.save(one, new File(dir, "export-one-frame.png"));
        double trailVsOne = MotionFootageTransitionTest.differs(trail, one);
        String line = dir.getName() + " export at " + ms + " ms: trail vs one frame differ on " + pct(trailVsOne) + "%";
        MotionEmu.log(line);
        assertTrue("the export draws the long trail: " + line, trailVsOne > 0.005);
    }

    /**
     * Plays {@code variant} in the real editor from {@code seekMs} and reads back the first
     * playing preview frame at or after {@code captureUs}, again while too few of the trail's frames were reached; the
     * last one must match the trail export at that editor time (under 3%) and be nearer it than the one-frame export.
     */
    static void previewParity(Context app, File dir, String label, File film,
                                      java.util.function.Consumer<Clip> variant, long seekMs, long captureUs)
            throws Exception {
        List<Try> tries = played(app, project(film, TRAIL, true, variant), seekMs, captureUs, TRIES);
        StringBuilder all = new StringBuilder();
        Map<Long, Bitmap> exports = new HashMap<>();
        for (int i = 0; i < tries.size(); i++) {
            Try t = tries.get(i);
            long at = t.us / 1000 + 1;
            if (!exports.containsKey(at)) {
                exports.put(at, small(render(app, project(film, TRAIL, true, variant), at)));
            }
            t.mismatch = MotionFootageTransitionTest.differs(t.picture, exports.get(at));
            String said = "try " + (i + 1) + " " + t.reached() + " at " + t.us + " us, " + pct(t.mismatch) + "%";
            all.append(all.length() == 0 ? "" : "; ").append(said);
            MotionEmu.log("footage-trail " + label + said + (t.judged() ? " (judged)" : " (not judged: too few frames)"));
            MotionEmu.save(t.picture, new File(dir, "preview-try-" + (i + 1) + ".png"));
        }
        Try last = tries.get(tries.size() - 1);
        long at = last.us / 1000 + 1;
        MotionEmu.save(last.picture, new File(dir, "preview-playing.png"));
        MotionEmu.save(exports.get(at), new File(dir, "export-trail-at-preview.png"));
        org.junit.Assume.assumeTrue("SKIPPED: the emulator dropped frames: " + label + all, last.judged());
        Bitmap oneAt = small(render(app, project(film, 360, true, variant), at));
        MotionEmu.save(oneAt, new File(dir, "export-one-frame-at-preview.png"));
        double againstOne = MotionFootageTransitionTest.differs(last.picture, oneAt);
        String parity = "footage-trail " + label + "preview at " + last.us + " us: vs trail export " + pct(last.mismatch)
                + "%, vs one-frame export " + pct(againstOne) + "% (fault " + MotionEmu.fault() + "; " + all + ")";
        MotionEmu.log(parity);
        assertTrue("the playing preview draws the trail the export draws: " + parity,
                last.mismatch < 0.03 && last.mismatch < againstOne);
    }

    /** One playing preview frame that was read back. */
    private static final class Try {
        final long us;
        final Bitmap picture;
        /** How many frames back its trail reached; -1 when the preview drew no long trail at all. */
        final int oldest;
        double mismatch;

        Try(long us, Bitmap picture, int oldest) {
            this.us = us;
            this.picture = picture;
            this.oldest = oldest;
        }

        /** Too few frames is the emulator's doing. No trail at all is not, nor is anything on a real phone: that is judged. */
        boolean judged() { return oldest < 0 || oldest >= ENOUGH || !onEmulator(); }

        String reached() { return oldest < 0 ? "no long trail" : oldest + " of " + TRAIL / 360 + " frames"; }
    }

    /**
     * Plays {@code p} in the real editor from {@code seekMs}: the first playing preview frame at or after {@code captureUs}.
     * Once more from half a second before it, up to {@code most} times in all, until one may be judged: that one is the last.
     */
    private static List<Try> played(Context app, FaditorProject p, long seekMs, long captureUs, int most) throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        List<Try> tries = new ArrayList<>();
        // The readback is armed after a warm-up play (below), not from the intent: on the cloud
        // emulator's software GPU the first trail frame (program and frame stores) took longer
        // than the 1.5 s of playback, so the only frame read back was the paused one at the end.
        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        if ("trail-preview".equals(MotionEmu.fault())) it.putExtra("studio_debug_footage_trail_off", true);
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            Thread.sleep(4000);
            MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed.get(), 0));
            Thread.sleep(2000);
            MotionEmu.ins().runOnMainSync(() -> ed.get().findViewById(R.id.btn_play_pause).performClick());
            Thread.sleep(6000);   // warm-up: plays to the end, so every trail program is built
            while (tries.size() < most && (tries.isEmpty() || !tries.get(tries.size() - 1).judged())) {
                long from = tries.isEmpty() ? seekMs : captureUs / 1000 - 500;
                for (File old : app.getCacheDir().listFiles((d, n) -> n.startsWith("motion_preview_"))) old.delete();
                MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed.get(), from));
                Thread.sleep(3000);
                MotionEmu.ins().runOnMainSync(() -> {
                    FxPreviewTextureView v = ed.get().findViewById(R.id.fx_preview_view);
                    v.requestMotionReadback(new MotionPreviewReadback(app, captureUs));
                    ed.get().findViewById(R.id.btn_play_pause).performClick();
                    slowPlayback(ed.get());
                });
                File captured = null;
                for (int i = 0; i < 400 && captured == null; i++) {
                    Thread.sleep(500);
                    MotionEmu.ins().runOnMainSync(() -> slowPlayback(ed.get()));   // a loop wrap may reset it
                    File[] found = app.getCacheDir().listFiles((d, n) -> n.startsWith("motion_preview_") && n.endsWith(".png"));
                    if (found != null && found.length > 0) captured = found[0];
                }
                assertNotNull("the playing preview was read back at or after " + captureUs + " us", captured);
                Thread.sleep(500);   // the PNG is written on its own thread; let it finish
                long us = Long.parseLong(captured.getName().replace("motion_preview_", "").replace(".png", ""));
                tries.add(new Try(us, small(BitmapFactory.decodeFile(captured.getPath())), oldest(us)));
                MotionEmu.ins().runOnMainSync(() -> ed.get().findViewById(R.id.btn_play_pause).performClick());   // paused again
            }
        } finally {
            new ProjectStorage(app).delete(p.getId());   // this test's own: on a phone it would stay in the person's list
        }
        return tries;
    }

    /** How far back the trail of the picture read back at {@code us} reached, by the preview's own line; -1: it had none. */
    private static int oldest(long us) throws Exception {
        String line = null;
        Process log = new ProcessBuilder("logcat", "-d", "-s", "FxPreviewGl:I").redirectErrorStream(true).start();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(log.getInputStream()))) {
            for (String l; (l = in.readLine()) != null; ) if (l.contains("MOTION_READBACK editorUs=" + us + " ")) line = l;
        }
        assertNotNull("the preview's log line for the picture at " + us + " us", line);
        int k = line.indexOf(" oldest=");
        return k < 0 ? -1 : Integer.parseInt(line.substring(k + 8).split("[^0-9]", 2)[0]);
    }

    /**
     * Plays the preview at 1/80 of real time (the player only; editor time is unchanged).
     * The emulator's software GPU draws about one frame a second while playing, so at full
     * speed the preview keeps frames far apart and a trail has nothing to reach back to (12-07
     * runs: "oldest=0 kept=3" at full speed, two sharp copies at a fifth). Slowed, it draws each
     * frame with its flow ready, as a real phone's GPU does at full speed; the Note 9 check
     * plays at full speed.
     */
    private static void slowPlayback(FaditorEditorActivity a) {
        if (!onEmulator()) return;   // a real phone's GPU draws every frame at full speed
        try {
            java.lang.reflect.Field f = FaditorEditorActivity.class.getDeclaredField("playerManager");
            f.setAccessible(true);
            ((com.fadcam.ui.faditor.player.FaditorPlayerManager) f.get(a)).setPlaybackSpeed(0.0125f, true);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not slow the preview", e);
        }
    }

    private static boolean onEmulator() {
        return android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.HARDWARE.contains("goldfish")
                || android.os.Build.FINGERPRINT.contains("generic");
    }

    private static FaditorProject project(File film, int angle, boolean blur) {
        return project(film, angle, blur, c -> { });
    }

    static FaditorProject project(File film, int angle, boolean blur,
                                          java.util.function.Consumer<Clip> variant) {
        FaditorProject p = new FaditorProject("motion-emu-trail-" + angle + (blur ? "" : "-sharp"));
        Clip c = new Clip(Uri.fromFile(film), 2000);
        c.setOutPointMs(1900);
        c.setAudioMuted(true);
        c.setRigidMotionBlurEnabled(true);
        c.setRigidMotionShutter(new MotionShutter.Controls(angle, MotionShutter.Timing.TRAILING, 0, 100));
        variant.accept(c);
        p.getTimeline().addClip(c);
        p.setMotionBlurEnabled(blur);
        return p;
    }

    /**
     * Rows 100..260 of the 640 x 360 film where its column {@code x} differs from sharp by more
     * than 24 levels, read at whatever size the export wrote (counted in film rows).
     */
    private static int column(Bitmap a, Bitmap sharp, int x) {
        int hit = 0;
        int px = Math.round(x * a.getWidth() / 640f);
        for (int y = 100; y < 260; y++) {
            int py = Math.round(y * a.getHeight() / 360f);
            int pa = a.getPixel(px, py), pb = sharp.getPixel(px, py), d = 0;
            for (int s = 0; s < 24; s += 8) d = Math.max(d, Math.abs(((pa >>> s) & 255) - ((pb >>> s) & 255)));
            if (d > 24) hit++;
        }
        return hit;
    }

    /**
     * Scaled down and laid on black, as the screen shows it: the preview's own buffer keeps a
     * crop's side bars transparent (the present draws them black), the export writes them black.
     * Compared with their transparency, a 4:3 crop read 19% apart where the picture was ~3%.
     */
    private static Bitmap small(Bitmap b) {
        Bitmap scaled = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), CW, CH, true);
        Bitmap shown = Bitmap.createBitmap(CW, CH, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(shown);
        canvas.drawColor(android.graphics.Color.BLACK);
        canvas.drawBitmap(scaled, 0, 0, null);
        return shown;
    }

    static double pct(double share) { return Math.round(share * 10000) / 100.0; }
}
