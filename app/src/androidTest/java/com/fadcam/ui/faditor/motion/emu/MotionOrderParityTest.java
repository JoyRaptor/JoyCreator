package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.compositor.FxLivePreviewController;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-7 S8: in true layer order, Studio's live preview draws what the export writes.
 *
 * <p>Filmed video, a green picture BELOW an Invert effect layer and a magenta picture ABOVE it.
 * In true layer order the green picture is inverted with the video and the magenta one is not;
 * the old order inverts the video alone. The project is opened in the real editor, paused at a
 * frame, and the screen under the preview ({@code fx_preview_view}) is compared with the export's
 * own frame at that time.</p>
 *
 * <p>Sanity: the export in the old order must differ from the export in true order, or the
 * project would not test the order at all. {@code -e fault legacy} draws the preview in the old
 * order (the debug lane-order extra) and the test must then fail.</p>
 *
 * <p>First run (12-05, before the fix): both exports were identical, because a single-frame
 * export never asked for the project's layer order (only ExportService did); the preview was
 * already right. The pictures are large so the order changes far more than the 3% limit.</p>
 *
 * <p>More cases in {@link MotionOrderLayersTest}, {@link MotionOrderLoopsTest}, {@link MotionOrderTransitionsTest} and
 * {@link MotionOrderTitlesTest}: one class on the cloud emulator has fifteen minutes. What they share is here.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class MotionOrderParityTest {
    static final long MS = 1000;
    static final int CW = 320, CH = 180;

    @Test public void thePreviewDrawsTrueLayerOrderAsTheExportDoes() throws Exception {
        parity("order-parity", 1f, MS, false);
    }

    /**
     * A paused playhead between two film frames (1017 ms: the 30 fps frames sit at 1000 and
     * 1033.3) shows the same frame as the still the export makes there (Export frame, paint on a
     * frame and Joybot's view all render through {@code ExportManager.renderFrame}). The film's
     * block moves 8 px a frame, so a frame apart shows as a block-wide mismatch. Logs which export
     * frame the preview matches.
     */
    @Test public void aPausedPlayheadBetweenFramesShowsTheExportsStill() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        solid(green, Color.rgb(40, 220, 60));
        solid(magenta, Color.rgb(230, 40, 200));
        File dir = MotionEmu.dir("offgrid-still");
        FaditorProject p = project(film, green, magenta, true, 1f, false);
        long at = 1017;
        Bitmap still = small(MotionFootageTransitionTest.render(app, p, at));
        Bitmap before = small(MotionFootageTransitionTest.render(app, p, 1000));
        Bitmap after = small(MotionFootageTransitionTest.render(app, p, 1034));
        Bitmap preview = pausedPreview(app, p, at);
        MotionEmu.save(still, new File(dir, "export-1017.png"));
        MotionEmu.save(before, new File(dir, "export-1000.png"));
        MotionEmu.save(after, new File(dir, "export-1034.png"));
        MotionEmu.save(preview, new File(dir, "preview-1017.png"));
        double vsStill = MotionFootageTransitionTest.differs(preview, still);
        double vsBefore = MotionFootageTransitionTest.differs(preview, before);
        double vsAfter = MotionFootageTransitionTest.differs(preview, after);
        double frameApart = MotionFootageTransitionTest.differs(before, after);
        String line = "offgrid paused at " + at + " ms: preview vs the export's still " + pct(vsStill)
                + "%, vs the 1000 ms frame " + pct(vsBefore) + "%, vs the 1033 ms frame " + pct(vsAfter)
                + "% (the two frames differ on " + pct(frameApart) + "%; still vs 1000 "
                + pct(MotionFootageTransitionTest.differs(still, before)) + "%, still vs 1033 "
                + pct(MotionFootageTransitionTest.differs(still, after)) + "%)";
        MotionEmu.log(line);
        assertTrue("the film moves a frame apart: " + line, frameApart > 0.005);
        assertTrue("the paused preview and the still show the same frame: " + line,
                vsStill <= Math.min(vsBefore, vsAfter) + 0.002);
    }

    /** The part of the frame the captions are in ({@link #captionOverlapProject}). */
    static Bitmap wordsOf(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        return Bitmap.createBitmap(b, w * 3 / 10, h * 3 / 4, w * 4 / 10, h / 5);
    }

    /** The film twice, overlapping by a 400 ms dissolve; the first clip carries words, captioned when {@code captions}. */
    static FaditorProject captionOverlapProject(File film, File green, boolean captions, boolean endAtCut) {
        FaditorProject p = new FaditorProject("motion-emu-caption-fade" + (captions ? (endAtCut ? "-cut" : "-fade") : "-none"));
        p.getTimeline().setClipsOverlapAtTransitions(true);
        p.getTimeline().setCaptionsEndAtCut(endAtCut);
        for (int i = 0; i < 2; i++) {
            Clip c = new Clip(Uri.fromFile(film), 2000);
            c.setOutPointMs(1900);
            c.setAudioMuted(true);
            p.getTimeline().addClip(c);
        }
        if (captions) {
            Clip c = p.getTimeline().getClip(0);
            com.fadcam.ui.faditor.transcript.Transcript t = new com.fadcam.ui.faditor.transcript.Transcript();
            for (int i = 0; i < 8; i++) {
                t.words.add(new com.fadcam.ui.faditor.transcript.TranscriptWord("WORDS", i * 250L, i * 250L + 240));
            }
            com.fadcam.ui.faditor.transcript.NamedTranscript nt = c.addTranscript(
                    new com.fadcam.ui.faditor.transcript.NamedTranscript("test words", "vosk", t));
            c.addCaptionBinding(new Clip.CaptionBinding(nt.id, "pop", true, 0.5f, 0.85f, 0.15f, "Captions"));
            c.setCaptionsEnabled(true);
        }
        p.getTimeline().addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 400, 0));
        // A picture at the left, in every variant: it switches the GL preview on (the paused preview is read off it)
        p.getTimeline().addTextOverlay(picture(green, 0.12f, "above", 3400));
        p.setTrueLayerOrder(true);
        return p;
    }

    /**
     * {@link #pausedPreview} for a project of pictures only: no GL chain is laid out there, so the picture is read
     * from image_preview's box (the transition layers fill the same box), cut to the export's shape as fitCenter
     * places it, and scaled like {@link #small}.
     */
    static Bitmap pausedPictureBox(Context app, FaditorProject p, long ms, double aspect) throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        Intent it = new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            Thread.sleep(4000);
            MotionEmu.ins().runOnMainSync(() -> seek(ed.get(), ms));
            Thread.sleep(3000);
            MotionEmu.ins().runOnMainSync(() -> seek(ed.get(), ms));
            Bitmap last = null;
            for (int i = 0; i < 8; i++) {
                Thread.sleep(1500);
                int[] at = new int[2], size = new int[2];
                MotionEmu.ins().runOnMainSync(() -> {
                    View v = ed.get().findViewById(R.id.image_preview);
                    v.getLocationOnScreen(at);
                    size[0] = v.getWidth();
                    size[1] = v.getHeight();
                });
                assertTrue("the picture preview is on screen (" + size[0] + "x" + size[1] + ")", size[0] > 16 && size[1] > 16);
                int w = size[0], h = size[1];
                if (w / (double) h > aspect) w = (int) Math.round(h * aspect); else h = (int) Math.round(w / aspect);
                int x = at[0] + (size[0] - w) / 2, y = at[1] + (size[1] - h) / 2;
                Bitmap screen = MotionEmu.ins().getUiAutomation().takeScreenshot();
                Bitmap now = small(Bitmap.createBitmap(screen, x, y, w, h));
                if (last != null && MotionFootageTransitionTest.differs(now, last) < 0.002) return now;
                last = now;
            }
            return last;
        }
    }

    /** A green picture clip, then a magenta one (1900 ms each), with {@code seam} between them; green alone when null. */
    static FaditorProject pictures(File green, File magenta, Transition seam) {
        FaditorProject p = new FaditorProject("motion-emu-pictures-" + (seam == null ? "plain"
                : seam.type.name().toLowerCase(java.util.Locale.ROOT)
                + (seam.glTransitionId != null ? "-" + seam.glTransitionId : "")));
        File[] files = seam == null ? new File[]{green} : new File[]{green, magenta};
        for (File f : files) {
            Clip c = new Clip(Uri.fromFile(f), seam == null ? 3800 : 1900);
            c.setSourceDurationMs(60_000L);
            c.setImageClip(true);
            c.setAudioMuted(true);
            p.getTimeline().addClip(c);
        }
        if (seam != null) p.getTimeline().addTransition(seam);
        p.setTrueLayerOrder(true);
        return p;
    }

    /** {@code p} without its adjustment layers, renamed with {@code suffix} so it saves as its own project. */
    static FaditorProject withoutLayers(FaditorProject p, String suffix) {
        p.setName(p.getName() + suffix);
        for (AdjustmentLayer l : new java.util.ArrayList<>(p.getTimeline().getAdjustmentLayers())) {
            p.getTimeline().removeAdjustmentLayer(l);
        }
        return p;
    }

    /** {@link MotionFootageTransitionTest#differs} inside the picture centred at {@code x} (inset from its edges). */
    static double differsIn(Bitmap a, Bitmap b, float x) {
        int cx = Math.round(x * CW), cy = CH / 2, half = Math.round(CW * 0.08f); // the picture is ~72 px wide
        int left = Math.max(0, cx - half), top = Math.max(0, cy - half);
        int w = Math.min(CW - left, 2 * half), h = Math.min(CH - top, 2 * half);
        return MotionFootageTransitionTest.differs(Bitmap.createBitmap(a, left, top, w, h),
                Bitmap.createBitmap(b, left, top, w, h));
    }

    /**
     * STU-7 step 2, speed: the filmed clip plays at 2x. The export retimes it before the lanes
     * draw (SpeedChangeEffect, then the lane composite on editor time), the preview draws the
     * player's frame at the playhead, so true order must hold here too, on the right frame:
     * 0.5 s into the 2x clip shows the film's 1 s frame, as the 1x project does at 1 s.
     *
     * <p>Fails first on the code that refused any retimed clip ("transition, loop, cut or
     * retime"): the true-order export fell back to the old order, so it equalled the old one.</p>
     */
    @Test public void aSpedClipDrawsTrueLayerOrderAsTheExportDoes() throws Exception {
        Bitmap sped = parity("order-parity-speed", 2f, MS / 2, false);
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        Bitmap plain = small(MotionFootageTransitionTest.render(app, project(film, green, magenta, true, 1f, false), MS));
        MotionEmu.save(plain, new File(MotionEmu.dir("order-parity-speed"), "export-true-1x-at-1s.png"));
        double frame = MotionFootageTransitionTest.differs(sped, plain);
        String line = "order-parity-speed: 2x export at 0.5 s vs 1x export at 1 s differ on " + pct(frame) + "%";
        MotionEmu.log(line);
        assertTrue("the sped clip shows the film's frame for its editor time: " + line, frame < 0.03);
    }

    /**
     * STU-7 step 2, sped PiP: a picture-in-picture of the film at 2x (its default box, top right) over
     * the film. Its sound already played at 2x; its PICTURE must too: 0.5 s in, the PiP's box shows the
     * film's 1 s frame, as a 1x PiP does at 1 s. Judged inside the PiP's box (the spine plays its own
     * time), in the true-order and the old-order export.
     *
     * <p>The paused editor preview must show the PiP's exact frame too (STU-5j, 12-09): it used to seek
     * a paused PiP to the nearest keyframe and showed an earlier frame (18.3% off here, 2.2% on the
     * Note 9); fails first on that code.</p>
     *
     * <p>Fails first: every PiP picture path mapped editor time to source time at 1x
     * ({@code inPoint + (t - start)}), so the 2x PiP showed the film's 0.5 s frame.</p>
     */
    @Test public void aSpedPipShowsItsFilmAtItsSpeed() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir("order-parity-sped-pip");
        Bitmap plain = small(MotionFootageTransitionTest.render(app, pipProject(film, true, 1f), MS));
        MotionEmu.save(plain, new File(dir, "export-1x-at-1s.png"));
        StringBuilder log = new StringBuilder("order-parity-sped-pip:");
        double worst = 0;
        for (boolean trueOrder : new boolean[] {true, false}) {
            Bitmap sped = small(MotionFootageTransitionTest.render(app, pipProject(film, trueOrder, 2f), MS / 2));
            String order = trueOrder ? "true" : "old";
            MotionEmu.save(sped, new File(dir, "export-" + order + "-2x-at-0.5s.png"));
            double d = differsInBox(sped, plain);
            worst = Math.max(worst, d);
            log.append(" ").append(order).append("-order export 2x@0.5 s vs 1x@1 s ").append(pct(d)).append("%;");
        }
        MotionEmu.log(log.toString());
        assertTrue("the sped PiP's picture plays at its speed in the export: " + log, worst < 0.03);
        FaditorProject p = pipProject(film, true, 2f);
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, MS / 2));
        Bitmap preview = pausedPreview(app, p, MS / 2);
        MotionEmu.save(preview, new File(dir, "preview-2x-at-0.5s.png"));
        double previewOff = differsInBox(preview, export);
        log.append(" paused preview vs export in the PiP box ").append(pct(previewOff))
                .append("% (fault ").append(MotionEmu.fault()).append(")");
        MotionEmu.log(log.toString());
        assertTrue("the paused preview shows the PiP's exact frame, as the export does: " + log, previewOff < 0.03);
    }

    static FaditorProject maskBlendProject(File film, File green, File magenta, boolean trueOrder) {
        FaditorProject p = twoPipProject(film, green, magenta, trueOrder);
        p.setName("motion-emu-order-mask-blend-" + (trueOrder ? "true" : "old"));
        Clip low = p.getTimeline().getOverlayClips().get(0);
        com.fadcam.ui.faditor.model.CompositingSpec spec = new com.fadcam.ui.faditor.model.CompositingSpec();
        com.fadcam.ui.faditor.model.CompositingSpec.MaskShape box = spec.addShape();
        // Canvas fractions: the left part of the default PiP box (top right).
        box.cx = 0.66f;
        box.cy = 0.22f;
        box.w = 0.16f;
        box.h = 0.3f;
        low.setCompositing(spec);
        p.getTimeline().getOverlayClips().get(1).setOverlayBlendMode(com.fadcam.ui.faditor.model.BlendModes.SCREEN);
        return p;
    }

    static FaditorProject loopProject(File film, File green, File magenta, boolean trueOrder) {
        return loopProject(film, green, magenta, trueOrder, Clip.LOOP_MODE_NORMAL);
    }

    static FaditorProject loopProject(File film, File green, File magenta, boolean trueOrder, int mode) {
        FaditorProject p = project(film, green, magenta, trueOrder, 1f, false);
        p.setName("motion-emu-order-loop-" + (trueOrder ? "true" : "old")
                + (mode == Clip.LOOP_MODE_NORMAL ? "" : mode == Clip.LOOP_MODE_PING_PONG ? "-pingpong" : "-still"));
        Clip c = p.getTimeline().getClips().get(0);
        c.setLoopMode(mode);
        c.setLoopAfterMs(1900);
        for (TextOverlayItem t : p.getTimeline().getTextOverlays()) t.setTimeRange(0, 3800);
        for (AdjustmentLayer l : p.getTimeline().getAdjustmentLayers()) l.setDurationMs(3800);
        return p;
    }

    static FaditorProject twoPipProject(File film, File green, File magenta, boolean trueOrder) {
        FaditorProject p = project(film, green, magenta, trueOrder, 1f, false);
        p.setName("motion-emu-order-two-pips-" + (trueOrder ? "true" : "old"));
        String[] lanes = {"pipLow", "pipHigh"};
        int[] z = {2, 6};
        for (int i = 0; i < 2; i++) {
            Clip pip = new Clip(Uri.fromFile(film), 2000);
            pip.setInPointMs(i == 0 ? 0 : 500);
            pip.setOutPointMs(1900);
            pip.setAudioMuted(true);
            pip.setLayerId(lanes[i]);
            pip.setOverlayStartMs(0);
            p.getTimeline().addOverlayClip(pip);
            p.getTimeline().getOrCreateTrackFlags(lanes[i]).zIndex = z[i];
        }
        return p;
    }

    /** {@link MotionFootageTransitionTest#differs} inside the default PiP box (top right, inset from its edges). */
    static double differsInBox(Bitmap a, Bitmap b) {
        int left = Math.round(CW * 0.59f), top = Math.round(CH * 0.09f);
        int w = Math.round(CW * 0.26f), h = Math.round(CH * 0.25f);
        return MotionFootageTransitionTest.differs(Bitmap.createBitmap(a, left, top, w, h),
                Bitmap.createBitmap(b, left, top, w, h));
    }

    /**
     * The film, over it the same film as a full-frame PiP at {@code speed} for the PiP's whole length, and an
     * Invert effect layer above both (it routes the editor through the GL preview the test reads).
     */
    static FaditorProject pipProject(File film, boolean trueOrder, float speed) {
        FaditorProject p = new FaditorProject("motion-emu-order-pip-" + (trueOrder ? "true" : "old") + "-x" + speed);
        Clip spine = new Clip(Uri.fromFile(film), 2000);
        spine.setOutPointMs(1900);
        spine.setAudioMuted(true);
        p.getTimeline().addClip(spine);
        Clip pip = new Clip(Uri.fromFile(film), 2000);
        pip.setOutPointMs(1900);
        pip.setAudioMuted(true);
        pip.setLayerId("pip");
        pip.setOverlayStartMs(0);
        pip.setSpeedMultiplier(speed);
        p.getTimeline().addOverlayClip(pip);
        p.getTimeline().getOrCreateTrackFlags("pip").zIndex = 3;
        AdjustmentLayer layer = new AdjustmentLayer();
        layer.setLayerId("adjustment");
        layer.setStartMs(0);
        layer.setDurationMs(1900);
        layer.getFx().add("invert");
        p.getTimeline().addAdjustmentLayer(layer);
        p.getTimeline().getOrCreateTrackFlags("adjustment").zIndex = 5;
        p.setTrueLayerOrder(trueOrder);
        return p;
    }

    /**
     * Opens the project (clip at {@code speed}) in the real editor paused at {@code ms}, checks
     * the preview against the true-order export there, and returns that export.
     */
    static Bitmap parity(String name, float speed, long ms, boolean transition) throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        solid(green, Color.rgb(40, 220, 60));
        solid(magenta, Color.rgb(230, 40, 200));
        File dir = MotionEmu.dir(name);

        FaditorProject p = project(film, green, magenta, true, speed, transition);
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, ms));
        Bitmap legacyExport = small(MotionFootageTransitionTest.render(app,
                project(film, green, magenta, false, speed, transition), ms));
        MotionEmu.save(export, new File(dir, "export-true.png"));
        MotionEmu.save(legacyExport, new File(dir, "export-legacy.png"));
        double orderMatters = MotionFootageTransitionTest.differs(export, legacyExport);

        Bitmap preview = pausedPreview(app, p, ms);
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double mismatch = MotionFootageTransitionTest.differs(preview, export);
        double againstLegacy = MotionFootageTransitionTest.differs(preview, legacyExport);
        String line = name + " at " + ms + " ms: true vs old export differ on " + pct(orderMatters)
                + "%; preview vs true export " + pct(mismatch) + "%, vs old export " + pct(againstLegacy)
                + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("the project tests the order (true and old exports differ): " + line, orderMatters > 0.05);
        assertTrue("the preview draws true layer order as the export does: " + line, mismatch < 0.03);
        return export;
    }

    /** Saves {@code p}, opens it in the real editor paused at {@code ms}; the preview once it holds still. */
    static Bitmap pausedPreview(Context app, FaditorProject p, long ms) throws Exception {
        return pausedPreview(app, p, ms, null);
    }

    /**
     * The paused preview at {@code ms}. Two equal looks may both be old ones while a slow emulator still draws (the still
     * loop's film came in after 4 s once, and the test took the black before it for the answer), so with {@code film} a
     * preview that is not the film's is watched for half a minute more; how long it took is logged.
     */
    static Bitmap pausedPreview(Context app, FaditorProject p, long ms, Bitmap film) throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        if ("legacy".equals(MotionEmu.fault())) {
            it.putExtra(FxLivePreviewController.EXTRA_DEBUG_LANE_ORDER, "legacy");
        }
        Bitmap preview;
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            Thread.sleep(4000);
            MotionEmu.ins().runOnMainSync(() -> seek(ed.get(), ms));
            Thread.sleep(3000);
            MotionEmu.ins().runOnMainSync(() -> seek(ed.get(), ms));
            Bitmap last = null;
            preview = null;
            for (int i = 0; i < 8 && preview == null; i++) {
                Thread.sleep(1500);
                Bitmap now = small(previewOnScreen(ed.get()));
                if (last != null && MotionFootageTransitionTest.differs(now, last) < 0.002) preview = now;
                last = now;
            }
            if (preview == null) preview = last;
            for (int k = 1; k <= 30 && film != null && MotionFootageTransitionTest.differs(preview, film) >= 0.03; k++) {
                Thread.sleep(1000);
                preview = small(previewOnScreen(ed.get()));
                if (MotionFootageTransitionTest.differs(preview, film) < 0.03) MotionEmu.log(p.getName() + ": LATE, right after " + k + " more looks");
            }
        }
        return preview;
    }

    /**
     * The film at {@code speed} (twice, with a 400 ms dissolve on the seam, when {@code transition}),
     * its pictures and the Invert layer covering the clips' editor span.
     */
    static FaditorProject project(File film, File green, File magenta, boolean trueOrder, float speed,
                                          boolean transition) {
        return project(film, green, magenta, trueOrder, speed,
                transition ? new Transition(Transition.Type.CROSS_DISSOLVE, 400, 0) : null);
    }

    /** {@link #project} with this transition on the seam of two clips, or one clip when null. */
    static FaditorProject project(File film, File green, File magenta, boolean trueOrder, float speed,
                                          Transition seam) {
        boolean transition = seam != null;
        FaditorProject p = new FaditorProject("motion-emu-order-" + (trueOrder ? "true" : "old")
                + (speed == 1f ? "" : "-x" + speed) + (transition ? "-" + seam.type.name().toLowerCase(java.util.Locale.ROOT)
                + (seam.glTransitionId != null ? "-" + seam.glTransitionId : "") : ""));
        int clips = transition ? 2 : 1;
        for (int i = 0; i < clips; i++) {
            Clip c = new Clip(Uri.fromFile(film), 2000);
            c.setOutPointMs(1900);
            c.setAudioMuted(true);
            c.setSpeedMultiplier(speed);
            p.getTimeline().addClip(c);
        }
        if (transition) p.getTimeline().addTransition(seam);
        long span = clips * Math.round(1900 / speed);
        p.getTimeline().addTextOverlay(picture(green, 0.25f, "below", span));
        p.getTimeline().addTextOverlay(picture(magenta, 0.75f, "above", span));
        AdjustmentLayer layer = new AdjustmentLayer();
        layer.setLayerId("adjustment");
        layer.setStartMs(0);
        layer.setDurationMs(span);
        layer.getFx().add("invert");
        p.getTimeline().addAdjustmentLayer(layer);
        p.getTimeline().getOrCreateTrackFlags("below").zIndex = 1;
        p.getTimeline().getOrCreateTrackFlags("adjustment").zIndex = 5;
        p.getTimeline().getOrCreateTrackFlags("above").zIndex = 9;
        p.setTrueLayerOrder(trueOrder);
        return p;
    }

    static TextOverlayItem picture(File f, float x, String lane, long span) {
        TextOverlayItem pic = TextOverlayItem.createImage(Uri.fromFile(f).toString(), x, 0.5f, 0.4f);
        pic.setLayerId(lane);
        pic.setTimeRange(0, span);
        pic.setCenter(x, 0.5f);
        return pic;
    }

    /** Pause the editor at {@code ms}, as a bookmark tap does. */
    static void seek(FaditorEditorActivity a, long ms) {
        try {
            Method m = FaditorEditorActivity.class.getDeclaredMethod("seekMarkerPosition", long.class);
            m.setAccessible(true);
            m.invoke(a, ms);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not seek the editor", e);
        }
    }

    /** What the user sees under the preview: the screen cut to {@code fx_preview_view}'s box. */
    static Bitmap previewOnScreen(FaditorEditorActivity a) {
        int[] at = new int[2], size = new int[2];
        MotionEmu.ins().runOnMainSync(() -> {
            View v = a.findViewById(R.id.fx_preview_view);
            v.getLocationOnScreen(at);
            size[0] = v.getWidth();
            size[1] = v.getHeight();
        });
        Bitmap screen = MotionEmu.ins().getUiAutomation().takeScreenshot();
        assertTrue("the preview is on screen (" + size[0] + "x" + size[1] + " at " + at[0] + "," + at[1] + ")",
                size[0] > 16 && size[1] > 16 && at[0] >= 0 && at[1] >= 0
                        && at[0] + size[0] <= screen.getWidth() && at[1] + size[1] <= screen.getHeight());
        double aspect = size[0] / (double) size[1];
        assertTrue("the preview has the canvas's shape (" + size[0] + "x" + size[1] + ")",
                Math.abs(aspect - CW / (double) CH) < 0.03 * CW / CH);
        return Bitmap.createBitmap(screen, at[0], at[1], size[0], size[1]);
    }

    static Bitmap small(Bitmap b) {
        return Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), CW, CH, true);
    }

    static double pct(double share) { return Math.round(share * 10000) / 100.0; }

    static FaditorProject presetSpriteProject(File film, File green, File magenta, File cells,
                                                      boolean trueOrder) {
        FaditorProject p = project(film, green, magenta, trueOrder, 1f, false);
        p.setName("motion-emu-order-preset-sprite-" + (trueOrder ? "true" : "old"));
        com.fadcam.ui.faditor.sprite.SpriteSheet sheet = new com.fadcam.ui.faditor.sprite.SpriteSheet(
                "motion-emu-cells", "Cells", Uri.fromFile(cells).toString());
        sheet.setGrid(2, 1);
        com.fadcam.ui.faditor.sprite.SpriteSheet.Preset blink =
                new com.fadcam.ui.faditor.sprite.SpriteSheet.Preset("blink", "Blink");
        blink.fps = 1f;
        blink.frames.add(0);
        blink.frames.add(1);
        sheet.getPresets().add(blink);
        p.getSpriteSheets().add(sheet);
        com.fadcam.ui.faditor.sprite.SpriteOverlayItem s =
                com.fadcam.ui.faditor.sprite.SpriteOverlayItem.create(sheet.getId());
        s.getFrameTrack().put(com.fadcam.ui.faditor.sprite.FrameTrack.Key.ofPreset(0, "blink"));
        s.setTimeRange(0, 1900);
        s.setSizeFraction(0.3f);
        s.setCenter(0.5f, 0.8f);
        s.setLayerId("below");
        p.getTimeline().addSpriteOverlay(s);
        return p;
    }

    /**
     * STU-7g, visualizers: the order project plus a large visualizer. Its row sits below every
     * lane, so in true order the Invert layer above changes it; the old order drew it over the
     * effect layers. The paused preview must match the true-order export.
     *
     * <p>Fails first on the rule that sent any project with a visualizer to the old order
     * ("waveforms"): the true-order export then equalled the old one.</p>
     */
    @Test public void aVisualizerDrawsInTrueOrder() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-visualizer");
        FaditorProject p = visualizerProject(film, green, magenta, true);
        // Each step has a time limit, so a stuck one names itself in the log instead of the whole
        // run hanging to the job's timeout (run 48623791649 lost its log that way).
        Bitmap export = small(within("visualizer: true-order export",
                () -> MotionFootageTransitionTest.render(app, p, MS)));
        Bitmap old = small(within("visualizer: old-order export",
                () -> MotionFootageTransitionTest.render(app, visualizerProject(film, green, magenta, false), MS)));
        Bitmap preview = within("visualizer: paused preview", () -> pausedPreview(app, p, MS));
        MotionEmu.save(export, new File(dir, "export-true.png"));
        MotionEmu.save(old, new File(dir, "export-legacy.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double orders = MotionFootageTransitionTest.differs(export, old);
        double fine = MotionFootageTransitionTest.differs(preview, export);
        // Judged at quarter size: the editor draws a VisLab look at its preview size and a hair
        // apart in its animation, so the moving rings speckle at full size (5.47% with the old
        // order on both sides, run 48623779117; 6.89% in true order, run 48673809990, where the
        // pictures match in place, order, colour and strength). The order gap stays ~36%.
        double off = MotionFootageTransitionTest.differs(quarter(preview), quarter(export));
        String line = "order-parity-visualizer at " + MS + " ms: true vs old export differ on " + pct(orders)
                + "%; preview vs true export " + pct(off) + "% at quarter size (" + pct(fine)
                + "% full size) (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a visualizer: the export draws true order (it differs from the old order): " + line,
                orders > 0.03);
        // 6%: run 48679796131 measured 2.81% on the device (its scaling is not PIL's), too near 3%;
        // the faint-alpha bug was ~26% and the old order ~39% at this size.
        assertTrue("a visualizer: the paused preview draws the true-order export: " + line, off < 0.06);
    }

    // ---------------------------------------------------------------- STU-8o (D-7): visualizers in every route

    /**
     * STU-8o, a lyric look after a SEEK sequence (owner 12-15: Lyric Flight "great while scrubbing, thin playing,
     * missing in the export"): a black picture, a song (a steady tone) and Lyric Flight hearing it (8000 stars with
     * zoom trails, the song's words flying in) over the whole film. The editor is moved to 1.6 s, then back to 1.0 s, and rests there; a one-frame export at
     * 1.0 s must show the look (stars, trails and words: its pixels differ from the project without it) as strongly
     * as the paused preview does.
     *
     * <p>Measured as the share of the frame the look changes, preview against export, not pixel for pixel: a sky of
     * particles reached by different routes is the same sky, not the same stars. Fails first on the rule before
     * STU-8m: the export's fresh renderer showed one tick of stars and no trail, and the resting preview piled its
     * trails up with every redraw.</p>
     */
    @Test public void aLyricLookAfterASeekShowsAsInItsExport() throws Exception {
        lyricParity("order-parity-lyric-seek", ed -> {
            MotionEmu.ins().runOnMainSync(() -> seek(ed, 1600));
            sleepQuietly(1500);
            MotionEmu.ins().runOnMainSync(() -> seek(ed, MS));
        }, MS);
    }

    /**
     * STU-8o, a lyric look after PLAYING: the Lyric Flight project played from 0.3 s for about a second, then paused.
     * The one-frame export at the paused playhead shows the look as strongly as the paused preview does (see
     * {@link #aLyricLookAfterASeekShowsAsInItsExport}).
     *
     * <p>Fails first on the rule before STU-8m, as the seek case: the paused preview piles its trails up with every
     * redraw, the export's first frame has one tick of stars.</p>
     */
    @Test public void aLyricLookAfterPlayingShowsAsInItsExport() throws Exception {
        lyricParity("order-parity-lyric-play", ed -> {
            MotionEmu.ins().runOnMainSync(() -> seek(ed, 300));
            sleepQuietly(2000);
            MotionEmu.ins().runOnMainSync(() -> ed.findViewById(R.id.btn_play_pause).performClick());
            sleepQuietly(1100);
            MotionEmu.ins().runOnMainSync(() -> ed.findViewById(R.id.btn_play_pause).performClick());
        }, -1);
    }

    /**
     * Opens the Lyric Flight project, runs {@code steps} in the editor, lets the preview settle, and checks the look's
     * strength in the preview against a one-frame export at {@code ms} (-1: where the editor's playhead rests).
     */
    static void lyricParity(String name, java.util.function.Consumer<FaditorEditorActivity> steps, long ms)
            throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        // Black, so every lit pixel is the look (on the striped film its additive stars vanish and only the words
        // counted); a steady tone, because the stars' speed and streaks follow the music.
        File black = new File(app.getCacheDir(), "motion-emu-lyric-black.png");
        File song = new File(app.getCacheDir(), "motion-emu-lyric-tone.wav");
        // 16:9, the shape the preview grab expects, and the size of a real film: a 320 x 180 one is too small for the
        // stars' thin streaks, so it had none where the preview had them (12-24, Note 9 1449b and the emulator).
        // The emulator's encoder fails at that size ("Error in extractGraphicBuffer"); at 640 the streaks are there too.
        boolean emulator = android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.HARDWARE.contains("goldfish");
        solid(black, Color.BLACK, emulator ? 640 : 1280, emulator ? 360 : 720);
        tone(song, 6);
        File dir = MotionEmu.dir(name);
        FaditorProject p = lyricProject(black, song, true);
        long[] rest = new long[1];
        Bitmap preview = within(name + ": preview", () -> previewAfter(app, p, steps, rest));
        long at = ms >= 0 ? ms : rest[0];
        Bitmap export = halved(within(name + ": export", () -> MotionFootageTransitionTest.render(app, p, at)));
        Bitmap bare = halved(within(name + ": export without the look",
                () -> MotionFootageTransitionTest.render(app, lyricProject(black, song, false), at)));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        MotionEmu.save(export, new File(dir, "export.png"));
        MotionEmu.save(bare, new File(dir, "export-without.png"));
        double inExport = MotionFootageTransitionTest.differs(export, bare);
        double inPreview = MotionFootageTransitionTest.differs(preview, bare);
        double pixels = MotionFootageTransitionTest.differs(quarter(preview), quarter(export));
        String line = name + " at " + at + " ms (playhead " + rest[0] + "): the look changes " + pct(inExport)
                + "% of the export and " + pct(inPreview) + "% of the paused preview; preview vs export "
                + pct(pixels) + "% at quarter size; streaks around the words " + pct(streaks(export)) + "% of the export, "
                + pct(streaks(preview)) + "% of the preview (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a lyric look: the export has its streaks, about as many as the preview: " + line, streaks(export) > 0.003
                && streaks(export) < 2.5 * streaks(preview) && streaks(preview) < 2.5 * streaks(export));
        assertTrue("a lyric look: the export shows it: " + line, inExport > 0.03);
        assertTrue("a lyric look: the paused preview shows it as strongly as the export: " + line,
                Math.abs(inPreview - inExport) <= Math.max(0.03, 0.35 * inExport));
    }

    /**
     * STU-1tp: the same moment of a lyric look shows the same stars, reached by a jump (a paused preview, a scrub) or
     * played up to (a film). Until 12-24 a jump numbered its stars from 0 and flew them all at the landing moment's
     * loudness, so the paused preview had other, more and longer streaks than the film.
     */
    @Test public void aLyricLookJumpedToHasTheStarsOfThePlayedOne() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File black = new File(app.getCacheDir(), "motion-emu-lyric-black.png");
        File song = new File(app.getCacheDir(), "motion-emu-lyric-tone.wav");
        solid(black, Color.BLACK, 640, 360);
        tone(song, 6);
        FaditorProject p = lyricProject(black, song, true);
        com.fadcam.ui.faditor.model.WaveformOverlayInstance o = p.getTimeline().getWaveformOverlays().get(0);
        String json = com.fadcam.vislab.room.VisLabSession.get(app).lookJson(o.visLookAt(MS));
        com.fadcam.vislab.studio.StudioWords words = com.fadcam.vislab.studio.StudioWords.of(
                p.getTimeline().getAudioClips().get(0).getTranscript());
        com.fadcam.vislab.studio.StudioVis v = com.fadcam.vislab.studio.StudioVis.get(app);
        File dir = MotionEmu.dir("lyric-jump-or-played");
        // The song's sound copy is made on the first ask: wait for it, or both hear silence.
        com.fadcam.vislab.studio.VisControls ctl = com.fadcam.vislab.studio.VisControls.at(o, MS, 16f / 9);
        v.renderBlocking("lyric-warm", json, Uri.fromFile(song), o.mapToSourceMs(MS), MS, 640, 360, ctl, words, null).recycle();
        for (int i = 0; i < 100 && !com.fadcam.ui.faditor.waveform.PcmSidecar.isBaked(app, Uri.fromFile(song)); i++) Thread.sleep(100);
        assertTrue("the song can be heard", com.fadcam.ui.faditor.waveform.PcmSidecar.isBaked(app, Uri.fromFile(song)));
        Bitmap[] at = new Bitmap[2];
        for (int route = 0; route < 2; route++) {
            for (int i = route == 0 ? 0 : 30; i >= 0; i--) {
                long ms = MS - Math.round(i * 1000.0 / 30);
                if (at[route] != null) at[route].recycle();
                at[route] = v.renderBlocking("lyric-route-" + route, json, Uri.fromFile(song), o.mapToSourceMs(ms), ms, 640, 360,
                        com.fadcam.vislab.studio.VisControls.at(o, ms, 16f / 9), words, null);
            }
            MotionEmu.save(at[route], new File(dir, route == 0 ? "jumped.png" : "played.png"));
        }
        double off = MotionFootageTransitionTest.differs(at[0], at[1]);
        String line = "lyric-jump-or-played at " + MS + " ms: " + pct(off) + "% of the picture differs; streaks "
                + pct(streaks(at[0])) + "% jumped to, " + pct(streaks(at[1])) + "% played";
        MotionEmu.log(line);
        assertTrue("a lyric look: its streaks are there: " + line, streaks(at[1]) > 0.01);
        assertTrue("a lyric look: a jump shows the stars of the film: " + line, off < 0.03);
    }

    /**
     * STU-1tp: a paused look drawn before its song's sound copy was made (a project's first opening) is drawn again when
     * the copy is there, as the film draws it. Until 12-24 it stayed as in silence until the playhead moved, and even
     * then its stars had flown their first seconds deaf.
     */
    @Test public void aPausedLookHearsItsSongOnceTheSoundIsReady() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File black = new File(app.getCacheDir(), "motion-emu-lyric-black.png");
        File song = new File(app.getCacheDir(), "motion-emu-lyric-new-tone.wav");
        solid(black, Color.BLACK, 640, 360);
        tone(song, 6);
        Uri u = Uri.fromFile(song);
        com.fadcam.ui.faditor.waveform.PcmSidecar.forget(app, u);
        assertFalse("no sound copy yet", com.fadcam.ui.faditor.waveform.PcmSidecar.isBaked(app, u));
        FaditorProject p = lyricProject(black, song, true);
        com.fadcam.ui.faditor.model.WaveformOverlayInstance o = p.getTimeline().getWaveformOverlays().get(0);
        String json = com.fadcam.vislab.room.VisLabSession.get(app).lookJson(o.visLookAt(MS));
        com.fadcam.vislab.studio.StudioWords words = com.fadcam.vislab.studio.StudioWords.of(
                p.getTimeline().getAudioClips().get(0).getTranscript());
        com.fadcam.vislab.studio.StudioVis v = com.fadcam.vislab.studio.StudioVis.get(app);
        com.fadcam.vislab.studio.VisControls ctl = com.fadcam.vislab.studio.VisControls.at(o, MS, 16f / 9);
        String key = com.fadcam.vislab.studio.StudioVis.previewKey("motion-emu-deaf");
        // As the editor's view does: it asks again each time it is told a picture is ready.
        Runnable[] ask = new Runnable[1];
        Bitmap[] shown = new Bitmap[1];
        ask[0] = () -> shown[0] = v.previewFrame(key, json, u, o.mapToSourceMs(MS), MS, 640, 360, ctl, words, ask[0]);
        MotionEmu.ins().runOnMainSync(ask[0]);
        for (int i = 0; i < 200 && !com.fadcam.ui.faditor.waveform.PcmSidecar.isBaked(app, u); i++) Thread.sleep(100);
        assertTrue("the song can be heard", com.fadcam.ui.faditor.waveform.PcmSidecar.isBaked(app, u));
        Thread.sleep(15_000);
        Bitmap[] paused = new Bitmap[1];
        MotionEmu.ins().runOnMainSync(() -> paused[0] = shown[0] == null ? null : shown[0].copy(Bitmap.Config.ARGB_8888, false));
        assertNotNull("the preview has a picture", paused[0]);
        Bitmap film = v.renderBlocking("lyric-deaf-film", json, u, o.mapToSourceMs(MS), MS, 640, 360, ctl, words, null);
        File dir = MotionEmu.dir("lyric-sound-ready");
        MotionEmu.save(paused[0], new File(dir, "paused.png"));
        MotionEmu.save(film, new File(dir, "film.png"));
        double off = MotionFootageTransitionTest.differs(paused[0], film);
        String line = "lyric-sound-ready at " + MS + " ms: " + pct(off) + "% of the picture differs; streaks "
                + pct(streaks(paused[0])) + "% paused, " + pct(streaks(film)) + "% in the film";
        MotionEmu.log(line);
        assertTrue("a lyric look: the paused picture hears the song too: " + line, off < 0.03);
    }

    /** The share of coloured points away from the words in the middle: the stars' streaks (the dust is grey). */
    static double streaks(Bitmap b) {
        int hit = 0, of = 0;
        for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
            if (Math.abs(x / (double) b.getWidth() - 0.5) < 0.22 && Math.abs(y / (double) b.getHeight() - 0.5) < 0.22) continue;
            int c = b.getPixel(x, y), hi = Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c)));
            of++;
            if (hi - Math.min(Color.red(c), Math.min(Color.green(c), Color.blue(c))) > 24) hit++;
        }
        return hit / (double) of;
    }

    /** {@link #small}, by halves first: a 1280 px frame taken straight down to 320 skips every other line, and thin streaks with it. */
    static Bitmap halved(Bitmap b) {
        Bitmap at = b.copy(Bitmap.Config.ARGB_8888, false);
        while (at.getWidth() >= 2 * CW) at = Bitmap.createScaledBitmap(at, at.getWidth() / 2, at.getHeight() / 2, true);
        return small(at);
    }

    /** Saves {@code p}, opens it in the real editor, runs {@code steps}; the preview once it holds still. */
    static Bitmap previewAfter(Context app, FaditorProject p,
                                       java.util.function.Consumer<FaditorEditorActivity> steps, long[] rest)
            throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            Thread.sleep(4000);
            steps.accept(ed.get());
            Bitmap last = null, preview = null;
            for (int i = 0; i < (last == null || dark(last) ? 30 : 8) && preview == null; i++) {   // all black: nothing drawn yet
                Thread.sleep(1500);
                Bitmap now = halved(previewOnScreen(ed.get()));
                if (last != null && !dark(now) && MotionFootageTransitionTest.differs(now, last) < 0.002) preview = now;
                last = now;
            }
            MotionEmu.ins().runOnMainSync(() -> {
                try {
                    java.lang.reflect.Field f = FaditorEditorActivity.class.getDeclaredField("lastPlayheadAbsoluteMs");
                    f.setAccessible(true);
                    rest[0] = f.getLong(ed.get());
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError("could not read the playhead", e);
                }
            });
            return preview != null ? preview : last;
        }
    }

    static boolean dark(Bitmap b) {
        for (int y = 0; y < b.getHeight(); y++) {
            for (int x = 0; x < b.getWidth(); x++) {
                int c = b.getPixel(x, y);
                if (Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c))) > 40) return false;
            }
        }
        return true;
    }

    static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Two film clips one after the other; with {@code viz}, a VisLab visualizer hearing the first over both. */
    static FaditorProject twoClipVizProject(File film, boolean viz) {
        FaditorProject p = new FaditorProject("motion-emu-viz-two-clips" + (viz ? "" : "-without"));
        for (int i = 0; i < 2; i++) {
            Clip c = new Clip(Uri.fromFile(film), 2000);
            c.setOutPointMs(1900);
            c.setAudioMuted(true);
            p.getTimeline().addClip(c);
        }
        if (viz) p.getTimeline().addWaveformOverlay(vizOn(p.getTimeline().getClips().get(0).getId(), 3800, "hypno"));
        p.setTrueLayerOrder(true);
        return p;
    }

    /** {@link #pipProject} with, when {@code viz}, a VisLab visualizer on lane 1 beneath the PiP's lane 3. */
    static FaditorProject vizUnderPip(File film, boolean viz) {
        FaditorProject p = pipProject(film, true, 1f);
        p.setName("motion-emu-viz-under-pip" + (viz ? "" : "-without"));
        if (viz) {
            p.getTimeline().addWaveformOverlay(vizOn(p.getTimeline().getClips().get(0).getId(), 1900, "hypno"));
            p.getTimeline().getOrCreateTrackFlags("viz:motion-emu-viz").zIndex = 1;
        }
        return p;
    }

    /**
     * A black picture (1900 ms) and a song, a steady tone used from 2.5 s in (the look hears 2.2 s before a jump, all
     * tone), with its words (one every 250 ms on the song's own clock) and, when {@code look}, Lyric Flight over the
     * whole film hearing the song.
     */
    static FaditorProject lyricProject(File black, File song, boolean look) {
        FaditorProject p = new FaditorProject("motion-emu-lyric" + (look ? "" : "-without"));
        Clip c = new Clip(Uri.fromFile(black), 1900);
        c.setSourceDurationMs(60_000L);
        c.setImageClip(true);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);
        com.fadcam.ui.faditor.model.AudioClip a = new com.fadcam.ui.faditor.model.AudioClip(Uri.fromFile(song), 6000);
        a.setSourceDurationMs(6000);
        a.setInPointMs(2500);
        a.setOutPointMs(4400);
        a.setOffsetMs(0);
        com.fadcam.ui.faditor.transcript.Transcript t = new com.fadcam.ui.faditor.transcript.Transcript();
        String[] words = {"LIGHT", "YEARS", "AWAY", "WE", "FLY", "PAST", "THE", "STARS"};
        for (int i = 0; i < 24; i++) {
            t.words.add(new com.fadcam.ui.faditor.transcript.TranscriptWord(words[i % words.length], i * 250L,
                    i * 250L + 240));
        }
        a.addTranscript(new com.fadcam.ui.faditor.transcript.NamedTranscript("test words", "vosk", t));
        p.getTimeline().addAudioClip(a);
        if (look) p.getTimeline().addWaveformOverlay(vizOn(a.getId(), 1900, "lyric-flight"));
        p.setTrueLayerOrder(true);
        return p;
    }

    /** A plain 16-bit mono 48 kHz 440 Hz tone, {@code seconds} long. */
    static void tone(File f, int seconds) throws Exception {
        int rate = 48000, n = rate * seconds;
        java.nio.ByteBuffer o = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        o.put("RIFF".getBytes("US-ASCII")).putInt(36 + n * 2).put("WAVE".getBytes("US-ASCII"));
        o.put("fmt ".getBytes("US-ASCII")).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16);
        o.put("data".getBytes("US-ASCII")).putInt(n * 2);
        for (int i = 0; i < n; i++) o.putShort((short) (12000 * Math.sin(2 * Math.PI * 440 * i / rate)));
        try (FileOutputStream s = new FileOutputStream(f)) { s.write(o.array()); }
    }

    static com.fadcam.ui.faditor.model.WaveformOverlayInstance vizOn(String clipId, long endMs, String look) {
        com.fadcam.ui.faditor.model.WaveformOverlayInstance wf =
                new com.fadcam.ui.faditor.model.WaveformOverlayInstance("motion-emu-viz", "joy_retro_grid");
        wf.setAudioSourceRef(clipId);
        wf.setTimeRange(0, endMs);
        wf.setCenter(0.5f, 0.5f);
        wf.setSize(0.9f, 0.6f);
        wf.setVisLook(look);
        return wf;
    }

    static Bitmap quarter(Bitmap b) {
        return Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() / 4), Math.max(1, b.getHeight() / 4), true);
    }

    /** {@code step} within 4 minutes, or a failure that names it (logged before the assert). */
    static <T> T within(String step, java.util.concurrent.Callable<T> work) throws Exception {
        java.util.concurrent.ExecutorService one = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            return one.submit(work).get(240, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            MotionEmu.log(step + ": STUCK (no result in 240 s)");
            throw new AssertionError(step + ": stuck, no result in 240 s");
        } finally {
            one.shutdownNow();
        }
    }

    static FaditorProject visualizerProject(File film, File green, File magenta, boolean trueOrder) {
        // A VisLab look draws on silence (its own sound clock), so the order shows on the silent film.
        return visualizerProject(film, green, magenta, trueOrder, "hypno");
    }

    static FaditorProject visualizerProject(File film, File green, File magenta, boolean trueOrder,
                                                    @androidx.annotation.Nullable String visLook) {
        FaditorProject p = project(film, green, magenta, trueOrder, 1f, false);
        p.setName("motion-emu-order-visualizer-" + (trueOrder ? "true" : "old") + (visLook == null ? "-classic" : ""));
        com.fadcam.ui.faditor.model.WaveformOverlayInstance wf =
                new com.fadcam.ui.faditor.model.WaveformOverlayInstance("motion-emu-viz", "joy_retro_grid");
        wf.setAudioSourceRef(p.getTimeline().getClips().get(0).getId());
        wf.setTimeRange(0, 1900);
        wf.setCenter(0.5f, 0.5f);
        wf.setSize(0.9f, 0.6f);
        if (visLook != null) wf.setVisLook(visLook);
        p.getTimeline().addWaveformOverlay(wf);
        return p;
    }

    /** The order project plus a big "Hi" on the lane beneath the Invert layer, in a TextLab look (null: plain words). */
    static FaditorProject textLabTitleProject(File film, File green, File magenta, String lookJson) {
        FaditorProject p = project(film, green, magenta, true, 1f, false);
        p.setName("motion-emu-order-textlab-title-" + (lookJson != null ? "look" : "plain"));
        TextOverlayItem title = new TextOverlayItem("Hi", Color.WHITE, 0.5f, 0.5f, 0.3f, 0f);
        title.setLayerId("below");
        title.setTimeRange(0, 1900);
        if (lookJson != null) title.setTextLook(cc.joycreator.textlab.TitleLook.of("asset:candy", "candy", lookJson));
        p.getTimeline().addTextOverlay(title);
        return p;
    }

    static FaditorProject styledTitleProject(File film, File green, File magenta, boolean trueOrder) {
        FaditorProject p = project(film, green, magenta, trueOrder, 1f, false);
        p.setName("motion-emu-order-styled-title-" + (trueOrder ? "true" : "old"));
        TextOverlayItem title = new TextOverlayItem("Hi", Color.WHITE, 0.5f, 0.78f, 0.14f, 0f);
        title.setLayerId("below");
        title.setTimeRange(0, 1900);
        title.setStrokeWidthPx(8f);
        title.setGlowRadiusPx(20f);
        title.setShadowRadiusPx(10f);
        title.setShadowDistancePx(15f);
        p.getTimeline().addTextOverlay(title);
        return p;
    }

    static FaditorProject letterTitleProject(File film, File green, File magenta, boolean trueOrder) {
        FaditorProject p = project(film, green, magenta, trueOrder, 1f, false);
        p.setName("motion-emu-order-letter-title-" + (trueOrder ? "true" : "old"));
        TextOverlayItem title = new TextOverlayItem("HELLO", Color.WHITE, 0.5f, 0.78f, 0.2f, 0f);
        title.setLayerId("below");
        title.setTimeRange(0, 1900);
        title.setTextAnimPreset("UNSCRAMBLE");
        title.setTextAnimGranularity("LETTER");
        title.setTextAnimZonePct(0.5f, 0f);
        p.getTimeline().addTextOverlay(title);
        return p;
    }

    /** {@link MotionFootageTransitionTest#differs} in the band the lower titles sit in (y 0.6 to 0.95). */
    static double differsInTitleBand(Bitmap a, Bitmap b) {
        int top = Math.round(CH * 0.6f), h = Math.round(CH * 0.35f);
        return MotionFootageTransitionTest.differs(Bitmap.createBitmap(a, 0, top, CW, h),
                Bitmap.createBitmap(b, 0, top, CW, h));
    }

    static void solid(File out, int colour) throws Exception {
        solid(out, colour, 128, 128);
    }

    static void solid(File out, int colour, int w, int h) throws Exception {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawColor(colour);
        try (FileOutputStream s = new FileOutputStream(out)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, s);
        }
    }
}
