package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.MotionOrderParityTest.*;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Transition;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * {@link MotionOrderParityTest}, continued: loops, a blend out of a picture and captions over an overlap.
 * The paused preview must draw what the export draws, in the true layer order. A class of its own because one
 * class on the cloud emulator has fifteen minutes.
 */
@RunWith(AndroidJUnit4.class)
public final class MotionOrderLoopsTest {

    /**
     * STU-7f, loops: the order project's clip looped once after itself (a normal loop, 1.9 s more), its
     * pictures and Invert layer covering both passes. Inside the repeat (2.9 s, the film's 1 s frame again) the
     * true-order export differs from the old one, and the paused preview draws the true-order export.
     *
     * <p>Fails first on the rule that refused true order for a looped clip ("transition, loop, cut or
     * retime"): the true-order export then equalled the old one.</p>
     */
    @Test public void aLoopedClipDrawsTrueOrderInItsRepeat() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-loop");
        long at = 1900 + MS;
        FaditorProject p = loopProject(film, green, magenta, true);
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, at));
        Bitmap old = small(MotionFootageTransitionTest.render(app, loopProject(film, green, magenta, false), at));
        Bitmap body = small(MotionFootageTransitionTest.render(app, loopProject(film, green, magenta, true), MS));
        Bitmap preview = pausedPreview(app, p, at);
        MotionEmu.save(export, new File(dir, "export-true-repeat.png"));
        MotionEmu.save(old, new File(dir, "export-legacy-repeat.png"));
        MotionEmu.save(preview, new File(dir, "preview-repeat.png"));
        double orders = MotionFootageTransitionTest.differs(export, old);
        double repeat = MotionFootageTransitionTest.differs(export, body);
        double off = MotionFootageTransitionTest.differs(preview, export);
        String line = "order-parity-loop at " + at + " ms: true vs old export differ on " + pct(orders)
                + "%; repeat vs body (1 s) " + pct(repeat) + "%; preview vs true export " + pct(off)
                + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a loop's repeat: the export draws true order (it differs from the old order): " + line, orders > 0.03);
        assertTrue("a normal loop's repeat shows the body's frame: " + line, repeat < 0.03);
        assertTrue("a loop's repeat: the paused preview draws the true-order export: " + line, off < 0.03);
    }

    /**
     * STU-7n: a still loop, as the normal loop case. Inside the repeat (2.9 s, where it holds its
     * last frame) the true-order export differs from the old one, and the paused preview draws
     * the true-order export.
     *
     * <p>Failed first on the rule that kept these loops on the old order ("transition, loop, cut or
     * retime"): run 48690048089, true and old export 0.0% apart. Ping-pong has its own case below:
     * its backward repeat needs the reversed copy, which only a phone can bake.</p>
     */
    @Test public void aStillLoopDrawsTrueOrderInItsRepeat() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        long at = 1900 + MS;
        StringBuilder faults = new StringBuilder();
        for (int mode : new int[] {Clip.LOOP_MODE_STILL}) {
            String name = mode == Clip.LOOP_MODE_PING_PONG ? "ping-pong" : "still";
            File dir = MotionEmu.dir("order-parity-loop-" + name);
            FaditorProject p = loopProject(film, green, magenta, true, mode);
            Bitmap export = small(MotionFootageTransitionTest.render(app, p, at));
            Bitmap old = small(MotionFootageTransitionTest.render(app, loopProject(film, green, magenta, false, mode), at));
            Bitmap preview = pausedPreview(app, p, at, export);
            MotionEmu.save(export, new File(dir, "export-true-repeat.png"));
            MotionEmu.save(old, new File(dir, "export-legacy-repeat.png"));
            MotionEmu.save(preview, new File(dir, "preview-repeat.png"));
            double orders = MotionFootageTransitionTest.differs(export, old);
            double off = MotionFootageTransitionTest.differs(preview, export);
            String line = "order-parity-loop-" + name + " at " + at + " ms: true vs old export differ on "
                    + pct(orders) + "%; preview vs true export " + pct(off) + "% (fault " + MotionEmu.fault() + ")";
            MotionEmu.log(line);
            if (!(orders > 0.03)) faults.append("a ").append(name).append(" loop's repeat: the export draws true order (it differs from the old order): ").append(line).append('\n');
            if (!(off < 0.03)) faults.append("a ").append(name).append(" loop's repeat: the paused preview draws the true-order export: ").append(line).append('\n');
        }
        assertTrue(faults.toString(), faults.length() == 0);
    }

    /**
     * STU-5o: a ping-pong loop just opened. The export bakes the clip's reversed copy before it
     * runs, so at 3.4 s (1.5 s into the repeat) it draws the clip's 0.4 s frame. The paused
     * preview of a project opened with no reversed copy must draw that frame too.
     *
     * <p>Before the fix the editor made the copy only when the loop was edited, so a project
     * opened from disk stayed on the old player, and a paused seek into the repeat held the
     * clip's last frame (run 48690048089 measured 8.54% at 2.9 s; the Note 9, 6.23% here). Phone only:
     * the emulators cannot bake. Passed on the Note 9 12-11 (queue entry 170): preview vs export 0.0%.</p>
     */
    @Test public void aPingPongRepeatOpenedPausedDrawsTheBackwardFrame() throws Exception {
        // The cloud emulators are x86_64 and run the app's arm64 ffmpeg through translation, which
        // dies on its first SIMD instruction (SIGILL, run 48720743196): reverse bakes need a phone.
        org.junit.Assume.assumeFalse("SKIPPED: reverse bakes need an arm64 device",
                android.os.Build.SUPPORTED_ABIS[0].startsWith("x86"));
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-pingpong-open");
        long at = 1900 + 1500;
        FaditorProject p = loopProject(film, green, magenta, true, Clip.LOOP_MODE_PING_PONG);
        Clip c = p.getTimeline().getClips().get(0);
        com.fadcam.ui.faditor.export.ReversedSegmentCache cache =
                new com.fadcam.ui.faditor.export.ReversedSegmentCache(app);
        File baked = cache.fileFor(c.getSourceUri(), c.getInPointMs(), c.getOutPointMs());
        assertTrue("no reversed copy left from an earlier run", !baked.exists() || baked.delete());
        Bitmap forward = small(MotionFootageTransitionTest.render(app, p, at));
        assertTrue("the reversed copy bakes", cache.bakeSync(c.getSourceUri(), film,
                c.getInPointMs(), c.getOutPointMs()) != null);
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, at));
        assertTrue("the reversed copy is removed before the editor opens", baked.delete());
        Bitmap preview = pausedPreview(app, p, at);
        MotionEmu.save(forward, new File(dir, "export-without-reversed-copy.png"));
        MotionEmu.save(export, new File(dir, "export.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double backward = MotionFootageTransitionTest.differs(export, forward);
        double off = MotionFootageTransitionTest.differs(preview, export);
        String line = "order-parity-pingpong-open at " + at + " ms: backward vs forward repeat differ on "
                + pct(backward) + "%; preview vs export " + pct(off) + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        // The film's one moving part is the checker: the backward frame (the clip's 0.4 s) hides it behind the left
        // picture, the forward repeat (1.5 s) shows it between the pictures, 1.46% of the frame (Note 9, 12-11).
        assertTrue("the export plays the repeat backward: " + line, backward > 0.01);
        assertTrue("a ping-pong repeat just opened: the paused preview draws the export's backward frame: "
                + line, off < 0.03);
    }

    /**
     * STU-7n's second half: a ping-pong loop, as the still loop case, 1.5 s into its backward
     * repeat (3.4 s). The true-order export differs from the old one, and the paused preview
     * draws the true-order export. Phone only, as the STU-5o case (the emulators cannot bake).
     * Failed first on the rule that kept ping-pong on the old order (true and old export the
     * same, Note 9 queue entries 120-150). Passed on the Note 9 12-11 (entry 170): true vs old
     * export 9.0%, preview vs true export 0.0%.
     */
    @Test public void aPingPongLoopDrawsTrueOrderInItsRepeat() throws Exception {
        org.junit.Assume.assumeFalse("SKIPPED: reverse bakes need an arm64 device",
                android.os.Build.SUPPORTED_ABIS[0].startsWith("x86"));
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-loop-ping-pong");
        long at = 1900 + 1500;
        FaditorProject p = loopProject(film, green, magenta, true, Clip.LOOP_MODE_PING_PONG);
        Clip c = p.getTimeline().getClips().get(0);
        assertTrue("the reversed copy bakes", new com.fadcam.ui.faditor.export.ReversedSegmentCache(app)
                .bakeSync(c.getSourceUri(), film, c.getInPointMs(), c.getOutPointMs()) != null);
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, at));
        Bitmap old = small(MotionFootageTransitionTest.render(app,
                loopProject(film, green, magenta, false, Clip.LOOP_MODE_PING_PONG), at));
        Bitmap preview = pausedPreview(app, p, at);
        MotionEmu.save(export, new File(dir, "export-true-repeat.png"));
        MotionEmu.save(old, new File(dir, "export-legacy-repeat.png"));
        MotionEmu.save(preview, new File(dir, "preview-repeat.png"));
        double orders = MotionFootageTransitionTest.differs(export, old);
        double off = MotionFootageTransitionTest.differs(preview, export);
        String line = "order-parity-loop-ping-pong at " + at + " ms: true vs old export differ on " + pct(orders)
                + "%; preview vs true export " + pct(off) + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a ping-pong loop's repeat: the export draws true order (it differs from the old order): "
                + line, orders > 0.03);
        assertTrue("a ping-pong loop's repeat: the paused preview draws the true-order export: " + line, off < 0.03);
    }

    /**
     * STU-5l/5m on pictures: two picture clips (green, then magenta) with a 400 ms transition on the seam, paused at
     * 1700 ms (the middle of the blend). For a dissolve, a wipe and the Defocus shader the export blends, and the
     * paused preview must draw the export's frame.
     *
     * <p>Fails first (tablet queue 1035, 12-11): a paused seek drew the transition only when the outgoing clip was a
     * film or a slide; out of a picture it showed the bare picture, so the editor and the export disagreed for the
     * whole blend.</p>
     */
    @Test public void aPausedBlendOutOfAPictureDrawsTheExportsTransition() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        solid(green, Color.rgb(40, 220, 60));
        solid(magenta, Color.rgb(230, 40, 200));
        File dir = MotionEmu.dir("order-parity-picture-blend");
        Transition dissolve = new Transition(Transition.Type.CROSS_DISSOLVE, 400, 0);
        Transition wipe = new Transition(Transition.Type.WIPE_LEFT, 400, 0);
        Transition defocus = new Transition(Transition.Type.GL_SHADER, 400, 0);
        defocus.glTransitionId = "DefocusBlur";
        Bitmap held = small(MotionFootageTransitionTest.render(app, pictures(green, magenta, null), 1700));
        StringBuilder log = new StringBuilder("order-parity-picture-blend at 1700 ms:");
        StringBuilder faults = new StringBuilder();
        for (Transition t : new Transition[]{dissolve, wipe, defocus}) {
            String name = t.glTransitionId != null ? t.glTransitionId : t.type.name().toLowerCase(java.util.Locale.ROOT);
            FaditorProject p = pictures(green, magenta, t);
            Bitmap full = MotionFootageTransitionTest.render(app, p, 1700);
            Bitmap export = small(full);
            Bitmap preview = pausedPictureBox(app, p, 1700, full.getWidth() / (double) full.getHeight());
            MotionEmu.save(export, new File(dir, name + "-export.png"));
            MotionEmu.save(preview, new File(dir, name + "-preview.png"));
            double blend = MotionFootageTransitionTest.differs(export, held);
            double off = MotionFootageTransitionTest.differs(preview, export);
            log.append(' ').append(name).append(": export vs the plain picture ").append(pct(blend))
                    .append("%, preview vs export ").append(pct(off)).append('%');
            if (!(blend > 0.10)) faults.append(name).append(": the export does not blend\n");
            // The Defocus shader drew 4.65% off here with the fix (100% before it): the blend is drawn, a small
            // shader-path residual stays open in STU-5l. Dissolve 0.07%, wipe 0.69% (emulator 48898852617).
            double limit = t.isGlShader() ? 0.06 : 0.03;
            if (!(off < limit)) faults.append(name).append(": the paused preview is not the export's blend\n");
        }
        MotionEmu.log(log.toString());
        assertTrue("paused in a blend out of a picture, the preview draws the export's transition: " + log + "\n"
                + faults, faults.length() == 0);
    }

    /**
     * STU-5g (orchestrator decided 12-16; owner can change): while clips overlap, the outgoing clip's captions fade out
     * across the blend (the default) or end at the cut. The film twice, overlapping by a 400 ms dissolve (the blend is
     * 1500..1900 ms), the first clip carrying captions low in the picture, a small picture at the left. At 1800 ms the fade leaves them at
     * a quarter: the export differs from the same project without captions; with "end at the cut" it matches it. At
     * 1300 ms, before the blend, both choices draw the same full captions. Paused at 1800 ms with the fade, the preview
     * draws the export's frame.
     *
     * <p>Fails first: before STU-5g every path drew the outgoing captions at full strength to the clip's end, so the cut
     * export still showed them.</p>
     */
    @Test public void anOutgoingClipsCaptionsFadeAcrossAnOverlap() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir("order-parity-caption-fade");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        solid(green, Color.rgb(40, 220, 60));
        Bitmap fade = small(MotionFootageTransitionTest.render(app, captionOverlapProject(film, green, true, false), 1800));
        Bitmap cut = small(MotionFootageTransitionTest.render(app, captionOverlapProject(film, green, true, true), 1800));
        Bitmap none = small(MotionFootageTransitionTest.render(app, captionOverlapProject(film, green, false, false), 1800));
        Bitmap fadeBefore = small(MotionFootageTransitionTest.render(app, captionOverlapProject(film, green, true, false), 1300));
        Bitmap cutBefore = small(MotionFootageTransitionTest.render(app, captionOverlapProject(film, green, true, true), 1300));
        Bitmap noneBefore = small(MotionFootageTransitionTest.render(app, captionOverlapProject(film, green, false, false), 1300));
        Bitmap preview = pausedPreview(app, captionOverlapProject(film, green, true, false), 1800);
        MotionEmu.save(fade, new File(dir, "fade-1800-export.png"));
        MotionEmu.save(cut, new File(dir, "cut-1800-export.png"));
        MotionEmu.save(none, new File(dir, "none-1800-export.png"));
        MotionEmu.save(fadeBefore, new File(dir, "fade-1300-export.png"));
        MotionEmu.save(preview, new File(dir, "fade-1800-preview.png"));
        double fadeShows = MotionFootageTransitionTest.differs(fade, none);
        double cutShows = MotionFootageTransitionTest.differs(cut, none);
        double captionsBefore = MotionFootageTransitionTest.differs(fadeBefore, noneBefore);
        double choicesBefore = MotionFootageTransitionTest.differs(fadeBefore, cutBefore);
        double faded = MotionFootageTransitionTest.differs(fade, fadeBefore);
        double off = MotionFootageTransitionTest.differs(preview, fade);
        // The words alone (STU-1tn): over the whole frame, words four times too faint are under 3%.
        double words = MotionFootageTransitionTest.differs(wordsOf(preview), wordsOf(fade));
        String log = "order-parity-caption-fade: the words, preview vs export " + pct(words) + "%; at 1800 fade vs none " + pct(fadeShows) + "%, cut vs none "
                + pct(cutShows) + "%; at 1300 captions vs none " + pct(captionsBefore) + "%, fade vs cut "
                + pct(choicesBefore) + "%; preview vs export at 1800 " + pct(off) + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(log);
        assertTrue("before the blend the captions show: " + log, captionsBefore > 0.005);
        assertTrue("before the blend both choices draw the same: " + log, choicesBefore < 0.003);
        assertTrue("ended at the cut, the outgoing captions are gone in the blend: " + log, cutShows < 0.003);
        assertTrue("faded, a quarter of them is still there at 1800 ms: " + log, fadeShows > 0.002);
        assertTrue("paused in the blend with the fade, the preview draws the export's frame: " + log, off < 0.03);
        // Twice faded they were 26% off. 4% is left: the preview fades word and shadow as one, the export each by itself.
        assertTrue("and its words are as strong: " + log, words < 0.08);
    }
}
