package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.MotionOrderParityTest.*;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Transition;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * {@link MotionOrderParityTest}, continued: transitions.
 * The paused preview must draw what the export draws, in the true layer order. A class of its own because one
 * class on the cloud emulator has fifteen minutes.
 */
@RunWith(AndroidJUnit4.class)
public final class MotionOrderTransitionsTest {

    /**
     * STU-7 step 2, transitions per piece: two clips with a 400 ms dissolve on the seam. Only the
     * blend itself (editor [1500, 1900): the export's transition piece) keeps the old order; the
     * rest of the project draws in true order in both hosts. Past the blend (3000 ms, clip 2's
     * body) the preview matches the true-order export where the old order differs; inside it
     * (1700 ms) preview and export both draw the old order, so the two PICTURES (green not inverted)
     * agree, and so does the whole frame (STU-5i, 12-09): the paused dissolve used to paint the
     * incoming clip raw over the GL chain, outside the adjustment layer (64.55% off here, 60.65% on
     * the Note 9).
     *
     * <p>Fails first on the rule that refused true order for the whole project once it had any
     * transition: the true-order export at 3000 ms equalled the old one; and, for the whole frame,
     * on the code before STU-5i.</p>
     */
    @Test public void aProjectWithATransitionDrawsTrueOrderOutsideTheBlend() throws Exception {
        parity("order-parity-transition", 1f, 3000, true);
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-transition");
        FaditorProject p = project(film, green, magenta, true, 1f, true);
        Bitmap inBlend = small(MotionFootageTransitionTest.render(app, p, 1700));
        Bitmap inBlendOld = small(MotionFootageTransitionTest.render(app,
                project(film, green, magenta, false, 1f, true), 1700));
        MotionEmu.save(inBlend, new File(dir, "blend-export-true.png"));
        MotionEmu.save(inBlendOld, new File(dir, "blend-export-legacy.png"));
        Bitmap preview = pausedPreview(app, p, 1700);
        MotionEmu.save(preview, new File(dir, "blend-preview.png"));
        double exports = MotionFootageTransitionTest.differs(inBlend, inBlendOld);
        double previewOff = Math.max(differsIn(preview, inBlend, 0.25f), differsIn(preview, inBlend, 0.75f));
        double wholeFrame = MotionFootageTransitionTest.differs(preview, inBlend);
        String line = "order-parity-transition in the blend at 1700 ms: true vs old export differ on " + pct(exports)
                + "%; pictures, preview vs export " + pct(previewOff) + "%; whole frame, the dissolve too, "
                + pct(wholeFrame) + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("inside the blend the export keeps the old order (its transition piece): " + line, exports < 0.03);
        assertTrue("inside the blend the preview draws the pictures in the export's order: " + line, previewOff < 0.03);
        assertTrue("inside the blend the paused preview draws the export's dissolve: " + line, wholeFrame < 0.03);
    }

    /**
     * STU-5k: the other transitions under an adjustment layer, paused in the blend. A typed wipe used to be
     * painted raw by the overlay view and a shader transition (Defocus, which has a parameter) by its own GL
     * view, both over the GL chain, so the incoming clip skipped the Invert layer. Now the chain runs the
     * export's own shader for each. Fails first on the code before STU-5k.
     *
     * <p>STU-5m (12-10): the wipe without the layer must match the export by itself too. The editor painted Wipe
     * Left's new clip unsqueezed on the left half, the export's shader squeezes it into the right half (both are
     * halfway at 1700 ms, the blend is 1500-1900 in each): 13.9% off, with and without the layer, which the
     * layer-minus-control check could not see. Fails first on the painter before STU-5m.</p>
     */
    @Test public void otherTransitionsUnderALayerDrawTheExportsBlend() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-transition-types");
        Transition wipe = new Transition(Transition.Type.WIPE_LEFT, 400, 0);
        Transition defocus = new Transition(Transition.Type.GL_SHADER, 400, 0);
        defocus.glTransitionId = "DefocusBlur";
        StringBuilder log = new StringBuilder("order-parity-transition-types at 1700 ms:");
        double worst = 0, wipeBare = 1;
        for (Transition t : new Transition[] {wipe, defocus}) {
            String name = t.isGlShader() ? t.glTransitionId : t.type.name();
            FaditorProject p = project(film, green, magenta, true, 1f, t);
            Bitmap export = small(MotionFootageTransitionTest.render(app, p, 1700));
            Bitmap preview = pausedPreview(app, p, 1700);
            MotionEmu.save(export, new File(dir, name + "-export.png"));
            MotionEmu.save(preview, new File(dir, name + "-preview.png"));
            double off = MotionFootageTransitionTest.differs(preview, export);
            // Control: the same project without the layer, drawn by the editor's own transition views. The
            // layer must add no difference of its own: what the routed blend misses, the plain one misses too.
            FaditorProject bare = project(film, green, magenta, true, 1f, t);
            bare.setName(bare.getName() + "-bare");
            for (AdjustmentLayer l : new java.util.ArrayList<>(bare.getTimeline().getAdjustmentLayers())) {
                bare.getTimeline().removeAdjustmentLayer(l);
            }
            Bitmap bareExport = small(MotionFootageTransitionTest.render(app, bare, 1700));
            Bitmap barePreview = pausedPreview(app, bare, 1700);
            MotionEmu.save(bareExport, new File(dir, name + "-bare-export.png"));
            MotionEmu.save(barePreview, new File(dir, name + "-bare-preview.png"));
            double bareOff = MotionFootageTransitionTest.differs(barePreview, bareExport);
            worst = Math.max(worst, off - bareOff);
            if (t.isWipe()) wipeBare = bareOff;
            log.append(' ').append(name).append(" preview vs export ").append(pct(off))
                    .append("%, without the layer ").append(pct(bareOff)).append('%');
        }
        log.append(" (fault ").append(MotionEmu.fault()).append(')');
        MotionEmu.log(log.toString());
        assertTrue("paused in a wipe or a shader transition under a layer, the preview is as close to the export"
                + " as without the layer: " + log, worst < 0.03);
        assertTrue("paused in a wipe without a layer, the editor shows the export's wipe (the new clip on the side"
                + " and squeezed as the export's shader draws it): " + log, wipeBare < 0.03);
    }

    /**
     * STU-1m: Push and Wipe slide / reveal in place (new transitions) or squeeze (older projects). The film twice with a
     * 400 ms transition on the seam, no layer, paused at 1700 ms (half way). For a sliding Push Left, a squeezing Push
     * Left and a revealing Wipe Right, the paused preview must draw the export's frame; the slide must differ from the
     * squeeze (the choice changes the picture).
     *
     * <p>Fails first on the editor before STU-1m: its one-picture painter drew a Push's incoming clip sliding over the
     * outgoing one held still, where the export squeezes both into their strips.</p>
     */
    @Test public void aSlidingPushShowsAsInItsExport() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        solid(green, Color.rgb(40, 220, 60));
        solid(magenta, Color.rgb(230, 40, 200));
        File dir = MotionEmu.dir("order-parity-push-slide");
        Transition slide = new Transition(Transition.Type.PUSH_LEFT, 400, 0);
        Transition squeeze = new Transition(Transition.Type.PUSH_LEFT, 400, 0);
        squeeze.squeeze = true;
        Transition reveal = new Transition(Transition.Type.WIPE_RIGHT, 400, 0);
        StringBuilder log = new StringBuilder("order-parity-push-slide at 1700 ms, no layer:");
        double worst = 0;
        Bitmap[] exports = new Bitmap[3];
        Transition[] all = {slide, squeeze, reveal};
        String[] names = {"push-slide", "push-squeeze", "wipe-reveal"};
        for (int i = 0; i < all.length; i++) {
            FaditorProject p = withoutLayers(project(film, green, magenta, true, 1f, all[i]), "-" + names[i]);
            exports[i] = small(MotionFootageTransitionTest.render(app, p, 1700));
            Bitmap preview = pausedPreview(app, p, 1700);
            MotionEmu.save(exports[i], new File(dir, names[i] + "-export.png"));
            MotionEmu.save(preview, new File(dir, names[i] + "-preview.png"));
            double off = MotionFootageTransitionTest.differs(preview, exports[i]);
            worst = Math.max(worst, off);
            log.append(' ').append(names[i]).append(" preview vs export ").append(pct(off)).append('%');
        }
        double choice = MotionFootageTransitionTest.differs(exports[0], exports[1]);
        log.append("; slide vs squeeze export ").append(pct(choice)).append("% (fault ").append(MotionEmu.fault()).append(')');
        MotionEmu.log(log.toString());
        assertTrue("a sliding push differs from a squeezing one: " + log, choice > 0.02);
        assertTrue("paused in a push or wipe, slide or squeeze, the preview draws the export's frame: " + log, worst < 0.03);
    }

    /**
     * STU-5l: a one-frame export inside a shader transition draws the blend. No layer: the film twice with a
     * 400 ms Defocus on the seam, paused at 1700 ms (the middle of the blend, where Defocus blurs hardest). The
     * export must differ from the same pictures over the film with no transition (one clip), and the paused
     * preview must draw the export's frame.
     *
     * <p>Fails first (12-10): the one-frame export built its covering transition piece with the cursor of the
     * truncated composition (0) while the piece's frames carry their full-export times (the lead filler pads
     * them), so the shader read progress 1700/400, held at 1: no blur, the blend already over. The preview
     * blurred (52% off on the emulator, STU-5k).</p>
     */
    @Test public void aShaderTransitionsOneFrameExportDrawsTheBlend() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        solid(green, Color.rgb(40, 220, 60));
        solid(magenta, Color.rgb(230, 40, 200));
        File dir = MotionEmu.dir("order-parity-defocus-frame");
        Transition defocus = new Transition(Transition.Type.GL_SHADER, 400, 0);
        defocus.glTransitionId = "DefocusBlur";
        FaditorProject p = withoutLayers(project(film, green, magenta, true, 1f, defocus), "-nolayer");
        FaditorProject plainProject = withoutLayers(project(film, green, magenta, true, 1f, (Transition) null),
                "-nolayer");
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, 1700));
        Bitmap plain = small(MotionFootageTransitionTest.render(app, plainProject, 1700));
        MotionEmu.save(export, new File(dir, "defocus-export.png"));
        MotionEmu.save(plain, new File(dir, "plain-export.png"));
        double blend = MotionFootageTransitionTest.differs(export, plain);
        String line = "order-parity-defocus-frame at 1700 ms, no layer: Defocus export vs no-transition export differ on "
                + pct(blend) + "%";
        MotionEmu.log(line);
        Bitmap preview = pausedPreview(app, p, 1700);
        MotionEmu.save(preview, new File(dir, "defocus-preview.png"));
        double off = MotionFootageTransitionTest.differs(preview, export);
        line += "; preview vs export " + pct(off) + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("the one-frame export inside a Defocus draws the blend (it differs from no transition): " + line,
                blend > 0.10);
        assertTrue("the paused preview inside a Defocus draws the export's frame: " + line, off < 0.03);
    }
}
