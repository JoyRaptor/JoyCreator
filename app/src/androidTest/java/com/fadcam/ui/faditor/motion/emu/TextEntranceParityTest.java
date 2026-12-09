package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.RectF;
import android.net.Uri;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-1g: a text box with a per-letter Neon flicker entrance, paused at its own start, draws the
 * entrance state in the editor preview exactly as the export does (most letters faint), and again
 * partway through the entrance. Found on the Note 9 (12-09): the text "hello 2" (rotated, corner
 * pinned, bent) was fully lit in the paused preview at 0 s and faint in the exported frame.
 *
 * <p>Judged inside the text's box: preview vs export must be much closer than the export with the
 * entrance vs the same export with no entrance (the "fully lit" picture).</p>
 *
 * <p>First run (12-09, before the fix): both surfaces drew the same letters lit, but the export's
 * faint letters and glow came out nearly black where the preview's were the text's own colour,
 * light. The export's GL text route mixed the Canvas's premultiplied colour in by alpha a second
 * time; at 18% alpha that is a dark smudge, which reads as "the export is faint, the preview
 * bright". Plain 7.05% off (entrance 8.74%), pinned 6.64%, bent 6.01%, adjusted 9.0%.</p>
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

    /**
     * At 0 ms only: on the emulator the single-frame export of this project at 300 ms draws no film under
     * the Invert layer (white), with or without the entrance - a separate fault, not this one.
     */
    @Test public void aPinnedBoxUnderAnAdjustmentLayerDrawsItsEntranceAsTheExportDoes() throws Exception {
        parity("entrance-adjusted", true, false, true, 0);
    }

    private static void parity(String name, boolean pin, boolean bend, boolean adjust) throws Exception {
        parity(name, pin, bend, adjust, TIMES);
    }

    private static void parity(String name, boolean pin, boolean bend, boolean adjust, long... times)
            throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir(name);
        StringBuilder log = new StringBuilder(name + ":");
        boolean ok = true;
        for (long ms : times) {
            FaditorProject p = project(name, film, pin, bend, adjust, true);
            Bitmap export = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, p, ms));
            Bitmap lit = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app,
                    project(name + "-lit", film, pin, bend, adjust, false), ms));
            Bitmap preview = pausedPreview(app, p, ms);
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

    /**
     * {@link MotionOrderParityTest#pausedPreview}, read from the canvas the text layer draws on
     * (the GL view is 0x0 when no effect routes the editor through it).
     */
    private static Bitmap pausedPreview(Context app, FaditorProject p, long ms) throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        Bitmap preview = null;
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            Thread.sleep(4000);
            MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed.get(), ms));
            Thread.sleep(3000);
            MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed.get(), ms));
            Bitmap last = null;
            for (int i = 0; i < 8 && preview == null; i++) {
                Thread.sleep(1500);
                Bitmap now = MotionOrderParityTest.small(canvasOnScreen(ed.get()));
                if (last != null && MotionFootageTransitionTest.differs(now, last) < 0.002) preview = now;
                last = now;
            }
            if (preview == null) preview = last;
        }
        return preview;
    }

    /** The screen cut to the editor's canvas rect (the box text overlays are laid out in). */
    private static Bitmap canvasOnScreen(FaditorEditorActivity a) {
        int[] at = new int[2];
        RectF[] rect = new RectF[1];
        MotionEmu.ins().runOnMainSync(() -> {
            try {
                Field f = FaditorEditorActivity.class.getDeclaredField("overlayLayer");
                f.setAccessible(true);
                View layer = (View) f.get(a);
                Method m = FaditorEditorActivity.class.getDeclaredMethod("computeCanvasRect");
                m.setAccessible(true);
                rect[0] = (RectF) m.invoke(a);
                layer.getLocationOnScreen(at);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not read the canvas rect", e);
            }
        });
        Bitmap screen = MotionEmu.ins().getUiAutomation().takeScreenshot();
        int left = at[0] + Math.round(rect[0].left), top = at[1] + Math.round(rect[0].top);
        int w = Math.round(rect[0].width()), h = Math.round(rect[0].height());
        assertTrue("the canvas is on screen (" + w + "x" + h + " at " + left + "," + top + ")",
                w > 16 && h > 16 && left >= 0 && top >= 0
                        && left + w <= screen.getWidth() && top + h <= screen.getHeight());
        return Bitmap.createBitmap(screen, left, top, w, h);
    }

    /** {@link MotionFootageTransitionTest#differs} inside the text's box (lower middle). */
    private static double inBox(Bitmap a, Bitmap b) {
        // Below the film's sliding block (y 60..120 here), which a one-frame offset would move.
        int left = Math.round(CW * 0.12f), top = Math.round(CH * 0.69f);
        int w = Math.round(CW * 0.76f), h = Math.round(CH * 0.30f);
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
        TextOverlayItem t = new TextOverlayItem("hello 2", Color.rgb(255, 230, 40), 0.5f, 0.84f, 0.22f,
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
