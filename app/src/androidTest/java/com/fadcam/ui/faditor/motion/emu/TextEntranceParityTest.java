package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STU-1g: a text box with a per-letter Neon flicker entrance, paused at its own start, draws the
 * entrance state in the editor preview exactly as the export does (most letters faint), and again
 * partway through the entrance. Found on the Note 9 (12-09): the text "hello 2" (rotated, corner
 * pinned, bent) was fully lit in the paused preview at 0 s and faint in the exported frame.
 *
 * <p>Judged inside the text's box: preview vs export must be much closer than the export with the
 * entrance vs the same export with no entrance (the "fully lit" picture the bug drew).</p>
 */
@RunWith(AndroidJUnit4.class)
public final class TextEntranceParityTest {
    private static final long SPAN = 1900;
    private static final long[] TIMES = {0, 300};
    private static final int CW = 320, CH = 180;

    @Test public void aPlainBoxDrawsItsEntranceAsTheExportDoes() throws Exception {
        parity("entrance-plain", false, false, false);
    }

    @Test public void aPinnedBoxDrawsItsEntranceAsTheExportDoes() throws Exception {
        parity("entrance-pinned", true, false, false);
    }

    @Test public void aBentPinnedBoxDrawsItsEntranceAsTheExportDoes() throws Exception {
        parity("entrance-bent", true, true, false);
    }

    @Test public void aPinnedBoxUnderAnAdjustmentLayerDrawsItsEntranceAsTheExportDoes() throws Exception {
        parity("entrance-adjusted", true, false, true);
    }

    private static void parity(String name, boolean pin, boolean bend, boolean adjust) throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir(name);
        StringBuilder log = new StringBuilder(name + ":");
        boolean ok = true;
        for (long ms : TIMES) {
            FaditorProject p = project(name, film, pin, bend, adjust, true);
            Bitmap export = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, p, ms));
            Bitmap lit = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app,
                    project(name + "-lit", film, pin, bend, adjust, false), ms));
            Bitmap preview = MotionOrderParityTest.pausedPreview(app, p, ms);
            MotionEmu.save(export, new File(dir, "export-" + ms + ".png"));
            MotionEmu.save(lit, new File(dir, "export-no-entrance-" + ms + ".png"));
            MotionEmu.save(preview, new File(dir, "preview-" + ms + ".png"));
            double entrance = inBox(export, lit);
            double off = inBox(preview, export);
            double offLit = inBox(preview, lit);
            log.append(" at ").append(ms).append(" ms: entrance vs none ").append(pct(entrance))
                    .append("%, preview vs export ").append(pct(off)).append("%, preview vs no entrance ")
                    .append(pct(offLit)).append("%;");
            ok &= entrance > 0.02 && off < 0.4 * entrance;
        }
        MotionEmu.log(log.toString());
        assertTrue("the paused preview draws the text's entrance as the export does: " + log, ok);
    }

    /** {@link MotionFootageTransitionTest#differs} inside the text's box (lower middle). */
    private static double inBox(Bitmap a, Bitmap b) {
        int left = Math.round(CW * 0.12f), top = Math.round(CH * 0.48f);
        int w = Math.round(CW * 0.76f), h = Math.round(CH * 0.48f);
        return MotionFootageTransitionTest.differs(Bitmap.createBitmap(a, left, top, w, h),
                Bitmap.createBitmap(b, left, top, w, h));
    }

    /** The film, "hello 2" over it (Neon flicker per letter when {@code entrance}), optionally pinned, bent, adjusted. */
    private static FaditorProject project(String name, File film, boolean pin, boolean bend, boolean adjust,
                                          boolean entrance) {
        FaditorProject p = new FaditorProject("motion-emu-" + name);
        Clip c = new Clip(Uri.fromFile(film), 2000);
        c.setOutPointMs(SPAN);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);
        TextOverlayItem t = new TextOverlayItem("hello 2", Color.rgb(255, 230, 40), 0.5f, 0.72f, 0.24f,
                pin ? 6f : 0f);
        t.setLayerId("words");
        t.setTimeRange(0, SPAN);
        if (entrance) {
            t.setTextAnimPreset("NEON_FLICKER");
            t.setTextAnimGranularity("LETTER");
            t.setTextAnimZonePct(0.5f, 0f);
        }
        if (pin) t.setCornerPin(new float[] {0.08f, 0.06f, 0f, 0f, 0f, 0f, -0.05f, 0f});
        if (bend) {
            MeshWarpSpec m = MeshWarpSpec.lattice(2);
            m.handles()[3] += 0.12f;
            t.setMesh(m);
        }
        p.getTimeline().addTextOverlay(t);
        p.getTimeline().getOrCreateTrackFlags("words").zIndex = 1;
        if (adjust) {
            AdjustmentLayer layer = new AdjustmentLayer();
            layer.setLayerId("adjustment");
            layer.setStartMs(0);
            layer.setDurationMs(SPAN);
            layer.getFx().add("invert");
            p.getTimeline().addAdjustmentLayer(layer);
            p.getTimeline().getOrCreateTrackFlags("adjustment").zIndex = 5;
        }
        return p;
    }

    private static double pct(double share) { return Math.round(share * 10000) / 100.0; }
}
