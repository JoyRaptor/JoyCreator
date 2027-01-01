package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.compositor.FxPreviewTextureView;
import com.fadcam.ui.faditor.compositor.MotionPreviewReadback;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.motion.MotionShutter;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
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
 * Pictures: files/motion-emu/footage-trail/.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class MotionFootageTrailTest {
    private static final int CW = 320, CH = 180;
    private static final long CAPTURE_US = 1_200_000;
    /** Eight frames, trailing: the block's last 64 px of travel. */
    private static final int TRAIL = 8 * 360;

    /** How the warm-up's export and its preview ended: null when they got through. */
    private static Throwable warmExport, warmPreview;

    /**
     * 01-01: one short trail export and one short trail preview before anything is measured. In two of the cloud's runs
     * the first trail export of a just started emulator broke off: its software encoder gave up waiting for a picture the
     * emulator was still drawing ("Timed out waiting on input fence"). And the first preview read back was often the one with
     * the fewest earlier frames. Neither is counted, but neither is hidden: {@link #theWarmUpGetsThrough} fails by name.
     */
    @BeforeClass public static void warmUp() {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-trail-slide.mp4");
        warmExport = warmPreview = null;
        try {
            MotionFootageTransitionTest.film(film);
            MotionFootageTransitionTest.render(app, project(film, TRAIL, true), 401);
        } catch (Throwable t) { warmExport = t; }
        MotionEmu.log("footage-trail warm-up export: " + (warmExport == null ? "got through" : "BROKE OFF: " + warmExport));
        try {
            playedFrame(app, project(film, TRAIL, true), 300, 500_000);
        } catch (Throwable t) { warmPreview = t; }
        MotionEmu.log("footage-trail warm-up preview: " + (warmPreview == null ? "got through" : "BROKE OFF: " + warmPreview));
    }

    /** The warm-up is not measured, but an export that breaks off in it is a broken export. */
    @Test public void theWarmUpGetsThrough() {
        if (warmExport != null) throw new AssertionError("the warm-up's own trail export broke off: " + warmExport, warmExport);
        if (warmPreview != null) throw new AssertionError("the warm-up's own trail preview broke off: " + warmPreview, warmPreview);
    }

    @Test public void aFootageTrailReachesItsEarlierFramesInPreviewAndExport() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-trail-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir("footage-trail");

        long ms = CAPTURE_US / 1000 + 1;
        Bitmap trail = MotionFootageTransitionTest.render(app, project(film, TRAIL, true), ms);
        Bitmap one = MotionFootageTransitionTest.render(app, project(film, 360, true), ms);
        Bitmap sharp = MotionFootageTransitionTest.render(app, project(film, 360, false), ms);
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

    /**
     * A cropped clip (4:3 out of the 16:9 film): the trail is gathered on the whole frame and
     * cropped after, in both routes, so the preview still matches the export.
     */
    @Test public void aCroppedFootageTrailMatchesItsExport() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-trail-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir("footage-trail-crop");
        java.util.function.Consumer<Clip> crop = c -> c.setCropPreset("4:3");
        exportHasTrail(app, dir, film, crop, CAPTURE_US / 1000 + 1);
        previewParity(app, dir, "crop ", film, crop, 300, CAPTURE_US);
    }

    /**
     * A NORMAL loop after the clip: its second pass replays the film with its own clock and
     * fences, so the trail restarts at the loop seam and, 1.2 s into the pass, reaches its
     * eight frames again, in the preview as in the export.
     */
    @Test public void aLoopedFootageTrailMatchesItsExport() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-trail-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir("footage-trail-loop");
        java.util.function.Consumer<Clip> loop = c -> {
            c.setLoopMode(Clip.LOOP_MODE_NORMAL);
            c.setLoopAfterMs(1900);
        };
        long passUs = 1_900_000 + CAPTURE_US;   // 1.2 s into the loop's second pass
        exportHasTrail(app, dir, film, loop, passUs / 1000 + 1);
        previewParity(app, dir, "loop ", film, loop, 1_900 + 300, passUs);
    }

    /**
     * STU-7o: a PING-PONG loop after the clip. Its leg after the clip plays the clip's reversed
     * copy (the block slides back), and 1.2 s into that leg the trail reaches its eight frames
     * on that copy, in the preview as in the export. Before 12-16 every leg of a ping-pong loop
     * stayed sharp, so the export check fails on that code (trail and one frame both sharp).
     */
    @Test public void aPingPongBackwardLegTrailMatchesItsExport() throws Exception {
        org.junit.Assume.assumeFalse("SKIPPED: reverse bakes need an arm64 device",
                android.os.Build.SUPPORTED_ABIS[0].startsWith("x86"));
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-trail-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir("footage-trail-pingpong");
        java.util.function.Consumer<Clip> pingPong = c -> {
            c.setLoopMode(Clip.LOOP_MODE_PING_PONG);
            c.setLoopAfterMs(1900);
        };
        Clip c = project(film, TRAIL, true, pingPong).getTimeline().getClips().get(0);
        assertNotNull("the reversed copy bakes", new com.fadcam.ui.faditor.export.ReversedSegmentCache(app)
                .bakeSync(c.getSourceUri(), film, c.getInPointMs(), c.getOutPointMs()));
        long legUs = 1_900_000 + CAPTURE_US;   // 1.2 s into the backward leg
        Bitmap sharp = MotionFootageTransitionTest.render(app, project(film, 360, false, pingPong), legUs / 1000 + 1);
        Bitmap one = MotionFootageTransitionTest.render(app, project(film, 360, true, pingPong), legUs / 1000 + 1);
        double oneVsSharp = MotionFootageTransitionTest.differs(one, sharp);
        MotionEmu.log("footage-trail-pingpong export at " + (legUs / 1000 + 1) + " ms: one frame vs sharp " + pct(oneVsSharp) + "%");
        assertTrue("the backward leg's export blurs at all: one frame vs sharp " + pct(oneVsSharp) + "%",
                oneVsSharp > 0.005);
        exportHasTrail(app, dir, film, pingPong, legUs / 1000 + 1);
        previewParity(app, dir, "ping-pong ", film, pingPong, 1_900 + 300, legUs);
    }

    /** The export of {@code variant} at {@code ms} has a trail longer than one frame. */
    private static void exportHasTrail(Context app, File dir, File film, java.util.function.Consumer<Clip> variant,
                                       long ms) throws Exception {
        Bitmap trail = MotionFootageTransitionTest.render(app, project(film, TRAIL, true, variant), ms);
        Bitmap one = MotionFootageTransitionTest.render(app, project(film, 360, true, variant), ms);
        MotionEmu.save(trail, new File(dir, "export-trail.png"));
        MotionEmu.save(one, new File(dir, "export-one-frame.png"));
        double trailVsOne = MotionFootageTransitionTest.differs(trail, one);
        String line = dir.getName() + " export at " + ms + " ms: trail vs one frame differ on " + pct(trailVsOne) + "%";
        MotionEmu.log(line);
        assertTrue("the export draws the long trail: " + line, trailVsOne > 0.005);
    }

    /**
     * Plays {@code variant} in the real editor from {@code seekMs} and reads back the first
     * playing preview frame at or after {@code captureUs}; it must match the trail export at
     * that editor time (under 3%) and be nearer it than the one-frame export.
     */
    private static void previewParity(Context app, File dir, String label, File film,
                                      java.util.function.Consumer<Clip> variant, long seekMs, long captureUs)
            throws Exception {
        File captured = playedFrame(app, project(film, TRAIL, true, variant), seekMs, captureUs);
        long previewUs = Long.parseLong(captured.getName().replace("motion_preview_", "").replace(".png", ""));
        Bitmap preview = small(BitmapFactory.decodeFile(captured.getPath()));
        long at = previewUs / 1000 + 1;
        Bitmap trailAt = small(MotionFootageTransitionTest.render(app, project(film, TRAIL, true, variant), at));
        Bitmap oneAt = small(MotionFootageTransitionTest.render(app, project(film, 360, true, variant), at));
        MotionEmu.save(preview, new File(dir, "preview-playing.png"));
        MotionEmu.save(trailAt, new File(dir, "export-trail-at-preview.png"));
        MotionEmu.save(oneAt, new File(dir, "export-one-frame-at-preview.png"));
        double mismatch = MotionFootageTransitionTest.differs(preview, trailAt);
        double againstOne = MotionFootageTransitionTest.differs(preview, oneAt);
        String parity = "footage-trail " + label + "preview at " + previewUs + " us: vs trail export " + pct(mismatch)
                + "%, vs one-frame export " + pct(againstOne) + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(parity);
        assertTrue("the playing preview draws the trail the export draws: " + parity,
                mismatch < 0.03 && mismatch < againstOne);
    }

    /** Plays {@code p} in the real editor from {@code seekMs}: the first playing preview frame at or after {@code captureUs}. */
    private static File playedFrame(Context app, FaditorProject p, long seekMs, long captureUs) throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        for (File old : app.getCacheDir().listFiles((d, n) -> n.startsWith("motion_preview_"))) old.delete();
        // The readback is armed after a warm-up play (below), not from the intent: on the cloud
        // emulator's software GPU the first trail frame (program and frame stores) took longer
        // than the 1.5 s of playback, so the only frame read back was the paused one at the end.
        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        if ("trail-preview".equals(MotionEmu.fault())) it.putExtra("studio_debug_footage_trail_off", true);
        File captured = null;
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            Thread.sleep(4000);
            MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed.get(), 0));
            Thread.sleep(2000);
            MotionEmu.ins().runOnMainSync(() -> ed.get().findViewById(R.id.btn_play_pause).performClick());
            Thread.sleep(6000);   // warm-up: plays to the end, so every trail program is built
            MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed.get(), seekMs));
            Thread.sleep(3000);
            MotionEmu.ins().runOnMainSync(() -> {
                FxPreviewTextureView v = ed.get().findViewById(R.id.fx_preview_view);
                v.requestMotionReadback(new MotionPreviewReadback(app, captureUs));
                ed.get().findViewById(R.id.btn_play_pause).performClick();
                slowPlayback(ed.get());
            });
            for (int i = 0; i < 400 && captured == null; i++) {
                Thread.sleep(500);
                MotionEmu.ins().runOnMainSync(() -> slowPlayback(ed.get()));   // a loop wrap may reset it
                File[] found = app.getCacheDir().listFiles((d, n) -> n.startsWith("motion_preview_") && n.endsWith(".png"));
                if (found != null && found.length > 0) captured = found[0];
            }
            Thread.sleep(500);   // the PNG is written on its own thread; let it finish
        }
        assertNotNull("the playing preview was read back at or after " + captureUs + " us", captured);
        return captured;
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

    private static FaditorProject project(File film, int angle, boolean blur,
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

    private static double pct(double share) { return Math.round(share * 10000) / 100.0; }
}
