package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.MotionOrderParityTest.*;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * {@link MotionOrderParityTest}, continued: videos on top, masked and blended too, and visualizers over, under and between them.
 * The paused preview must draw what the export draws, in the true layer order. A class of its own because one
 * class on the cloud emulator has fifteen minutes.
 */
@RunWith(AndroidJUnit4.class)
public final class MotionOrderLayersTest {

    /**
     * STU-7f, two PiPs: the order project's pictures and Invert layer, plus two PiPs of the film in the same
     * box, one beneath the layer (lane 2, from 0 s) and one above it (lane 6, from 0.5 s into the film). True
     * order inverts the green picture and the lower PiP but shows the upper PiP plain in the box.
     *
     * <p>Fails first on the rule that refused true order for a second PiP ("PiP ... stacked"): the true-order
     * export then equalled the old one.</p>
     */
    @Test public void twoPipsDrawInTrueOrder() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-two-pips");
        FaditorProject p = twoPipProject(film, green, magenta, true);
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, MS));
        Bitmap old = small(MotionFootageTransitionTest.render(app, twoPipProject(film, green, magenta, false), MS));
        Bitmap preview = pausedPreview(app, p, MS);
        MotionEmu.save(export, new File(dir, "export-true.png"));
        MotionEmu.save(old, new File(dir, "export-legacy.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double orders = MotionFootageTransitionTest.differs(export, old);
        double off = MotionFootageTransitionTest.differs(preview, export);
        double box = differsInBox(preview, export);
        String line = "order-parity-two-pips at " + MS + " ms: true vs old export differ on " + pct(orders)
                + "%; preview vs true export " + pct(off) + "%, in the PiP box " + pct(box) + "% (fault "
                + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("two PiPs: the export draws true order (it differs from the old order): " + line, orders > 0.03);
        assertTrue("two PiPs: the paused preview draws the true-order export: " + line, off < 0.03 && box < 0.03);
    }

    /**
     * 12-13 (owner report: "Old layer order here" on any masked or blended PiP, and the PiP gone from
     * the preview once masked): the two-PiP project with the LOWER PiP masked to a box inside its
     * picture and the UPPER one in Screen. Both draw in true order now: the true-order export differs
     * from the old one, and the paused preview draws the true-order export, in the PiP box too (so the
     * masked PiP is on screen, where the export has it).
     *
     * <p>Fails first on the rule that refused true order for a masked or blended PiP ("PiP ..."): the
     * true-order export then equalled the old one.</p>
     */
    @Test public void aMaskedAndABlendedPipDrawInTrueOrder() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-mask-blend");
        FaditorProject p = maskBlendProject(film, green, magenta, true);
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, MS));
        Bitmap old = small(MotionFootageTransitionTest.render(app, maskBlendProject(film, green, magenta, false), MS));
        Bitmap preview = pausedPreview(app, p, MS);
        MotionEmu.save(export, new File(dir, "export-true.png"));
        MotionEmu.save(old, new File(dir, "export-legacy.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double orders = MotionFootageTransitionTest.differs(export, old);
        double off = MotionFootageTransitionTest.differs(preview, export);
        double box = differsInBox(preview, export);
        String line = "order-parity-mask-blend at " + MS + " ms: true vs old export differ on " + pct(orders)
                + "%; preview vs true export " + pct(off) + "%, in the PiP box " + pct(box) + "% (fault "
                + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("masked and blended PiPs: the export draws true order (it differs from the old order): " + line,
                orders > 0.03);
        assertTrue("masked and blended PiPs: the paused preview draws the true-order export: " + line,
                off < 0.03 && box < 0.03);
    }

    /**
     * STU-8o, a visualizer under a PiP: the PiP project (film, a PiP of it on lane 3, Invert on lane 5) with a VisLab
     * visualizer on lane 1, beneath the PiP. The export draws it (it differs from the project without it), and the
     * paused preview draws what the export draws.
     */
    @Test public void aVisualizerUnderAPipDrawsInTheExport() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir("order-parity-viz-under-pip");
        FaditorProject p = vizUnderPip(film, true);
        Bitmap export = small(within("under a PiP: export", () -> MotionFootageTransitionTest.render(app, p, MS)));
        Bitmap bare = small(within("under a PiP: export without the visualizer",
                () -> MotionFootageTransitionTest.render(app, vizUnderPip(film, false), MS)));
        Bitmap preview = within("under a PiP: paused preview", () -> pausedPreview(app, p, MS));
        MotionEmu.save(export, new File(dir, "export.png"));
        MotionEmu.save(bare, new File(dir, "export-without.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double drawn = MotionFootageTransitionTest.differs(quarter(export), quarter(bare));
        double off = MotionFootageTransitionTest.differs(quarter(preview), quarter(export));
        String line = "order-parity-viz-under-pip at " + MS + " ms: with vs without the visualizer " + pct(drawn)
                + "%; preview vs export " + pct(off) + "% at quarter size (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a visualizer under a PiP: the export draws it: " + line, drawn > 0.03);
        assertTrue("a visualizer under a PiP: the paused preview draws what the export draws: " + line, off < 0.06);
    }

    /**
     * STU-8n, a visualizer stacks like any lane (owner 12-13): the visualizer project with the visualizer's row moved
     * above the Invert layer (z 7: between the effect layer's 5 and the top lane's 9), as Move up does. The effect layer
     * no longer changes it, so the export differs from the same project with the row at the bottom, and the paused
     * preview draws what the export draws.
     *
     * <p>Fails first on the rule before 12-13 (every visualizer at the very bottom, whatever its row said): the moved and
     * the unmoved exports were the same.</p>
     */
    @Test public void aVisualizerMovedAboveTheEffectLayerDrawsThere() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-visualizer-moved");
        FaditorProject moved = visualizerProject(film, green, magenta, true);
        moved.setName("motion-emu-order-visualizer-moved");
        moved.getTimeline().getOrCreateTrackFlags("viz:motion-emu-viz").zIndex = 7;
        Bitmap export = small(within("moved visualizer: export",
                () -> MotionFootageTransitionTest.render(app, moved, MS)));
        Bitmap bottom = small(within("moved visualizer: the same project with the row at the bottom",
                () -> MotionFootageTransitionTest.render(app, visualizerProject(film, green, magenta, true), MS)));
        Bitmap preview = within("moved visualizer: paused preview", () -> pausedPreview(app, moved, MS));
        MotionEmu.save(export, new File(dir, "export-moved.png"));
        MotionEmu.save(bottom, new File(dir, "export-bottom.png"));
        MotionEmu.save(preview, new File(dir, "preview-moved.png"));
        // Quarter size, as aVisualizerDrawsInTrueOrder: the VisLab look's moving rings speckle at full size.
        double rows = MotionFootageTransitionTest.differs(quarter(export), quarter(bottom));
        double off = MotionFootageTransitionTest.differs(quarter(preview), quarter(export));
        String line = "order-parity-visualizer-moved at " + MS + " ms: moved vs bottom export differ on " + pct(rows)
                + "%; preview vs moved export " + pct(off) + "% at quarter size (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a visualizer moved above the effect layer: the export draws it there (it differs from the row at the bottom): "
                + line, rows > 0.03);
        assertTrue("a visualizer moved above the effect layer: the paused preview draws what the export draws: " + line, off < 0.06);
    }

    /**
     * STU-8o, a visualizer over two clips (owner 12-15, Lyric Flight missing from the film): two film clips one after
     * the other and a VisLab visualizer hearing the FIRST, stretched over both. At 2.9 s (the second clip) the export
     * must draw it (it differs from the same project without it) and the paused preview must draw what the export
     * draws.
     *
     * <p>Fails first on the export rule before STU-8m: a visualizer rode only the pieces of the film clip it hears, so
     * the export at 2.9 s equalled the project without it, while the preview drew it.</p>
     */
    @Test public void aVisualizerOverTwoClipsDrawsInTheSecond() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir("order-parity-viz-two-clips");
        long at = 2900;
        FaditorProject p = twoClipVizProject(film, true);
        Bitmap export = small(within("two clips: export", () -> MotionFootageTransitionTest.render(app, p, at)));
        Bitmap bare = small(within("two clips: export without the visualizer",
                () -> MotionFootageTransitionTest.render(app, twoClipVizProject(film, false), at)));
        Bitmap preview = within("two clips: paused preview", () -> pausedPreview(app, p, at));
        MotionEmu.save(export, new File(dir, "export.png"));
        MotionEmu.save(bare, new File(dir, "export-without.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double drawn = MotionFootageTransitionTest.differs(quarter(export), quarter(bare));
        double off = MotionFootageTransitionTest.differs(quarter(preview), quarter(export));
        String line = "order-parity-viz-two-clips at " + at + " ms: with vs without the visualizer " + pct(drawn)
                + "%; preview vs export " + pct(off) + "% at quarter size (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a visualizer over two clips: the export draws it on the second clip: " + line, drawn > 0.03);
        assertTrue("a visualizer over two clips: the paused preview draws what the export draws: " + line, off < 0.06);
    }

    /**
     * STU-5n: a classic (non-VisLab) visualizer on a clip with no sound (the test film is silent).
     * The editor used to show its loading bars for good while the export left it out (4.91% apart
     * in run 48613252572); both now draw its silent frame.
     */
    @Test public void aClassicVisualizerOnSilenceMatches() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-visualizer-silent");
        FaditorProject p = visualizerProject(film, green, magenta, true, null);
        Bitmap export = small(within("silent visualizer: export", () -> MotionFootageTransitionTest.render(app, p, MS)));
        Bitmap preview = within("silent visualizer: paused preview", () -> pausedPreview(app, p, MS));
        MotionEmu.save(export, new File(dir, "export.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double off = MotionFootageTransitionTest.differs(preview, export);
        String line = "order-parity-visualizer-silent at " + MS + " ms: preview vs export " + pct(off)
                + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        // Tighter than the order cases: the stale loading bars were faint, 1.2% of the frame
        // (run 48665710441); the fixed build draws the same nothing on both sides (0.0% on the
        // emulator, 0.53% on the Note 9 12-11, its decoder's floor: every plain order case there
        // reads 0.53%, and the two pictures show the same nothing).
        assertTrue("a classic visualizer on a silent clip: preview and export draw the same: " + line,
                off < 0.01);
    }
}
