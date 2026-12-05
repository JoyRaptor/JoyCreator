package com.fadcam.ui.faditor.motion.emu;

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
 */
@RunWith(AndroidJUnit4.class)
public final class MotionOrderParityTest {
    private static final long MS = 1000;
    private static final int CW = 320, CH = 180;

    @Test public void thePreviewDrawsTrueLayerOrderAsTheExportDoes() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        solid(green, Color.rgb(40, 220, 60));
        solid(magenta, Color.rgb(230, 40, 200));
        File dir = MotionEmu.dir("order-parity");

        FaditorProject p = project(film, green, magenta, true);
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, MS));
        Bitmap legacyExport = small(MotionFootageTransitionTest.render(app,
                project(film, green, magenta, false), MS));
        MotionEmu.save(export, new File(dir, "export-true.png"));
        MotionEmu.save(legacyExport, new File(dir, "export-legacy.png"));
        double orderMatters = MotionFootageTransitionTest.differs(export, legacyExport);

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
            MotionEmu.ins().runOnMainSync(() -> seek(ed.get(), MS));
            Thread.sleep(3000);
            MotionEmu.ins().runOnMainSync(() -> seek(ed.get(), MS));
            Bitmap last = null;
            preview = null;
            for (int i = 0; i < 8 && preview == null; i++) {
                Thread.sleep(1500);
                Bitmap now = small(previewOnScreen(ed.get()));
                if (last != null && MotionFootageTransitionTest.differs(now, last) < 0.002) preview = now;
                last = now;
            }
            if (preview == null) preview = last;
        }
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double mismatch = MotionFootageTransitionTest.differs(preview, export);
        double againstLegacy = MotionFootageTransitionTest.differs(preview, legacyExport);
        String line = "order-parity at " + MS + " ms: true vs old export differ on " + pct(orderMatters)
                + "%; preview vs true export " + pct(mismatch) + "%, vs old export " + pct(againstLegacy)
                + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("the project tests the order (true and old exports differ): " + line, orderMatters > 0.05);
        assertTrue("the preview draws true layer order as the export does: " + line, mismatch < 0.03);
    }

    private static FaditorProject project(File film, File green, File magenta, boolean trueOrder) {
        FaditorProject p = new FaditorProject("motion-emu-order-" + (trueOrder ? "true" : "old"));
        Clip c = new Clip(Uri.fromFile(film), 2000);
        c.setOutPointMs(1900);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);
        p.getTimeline().addTextOverlay(picture(green, 0.25f, "below"));
        p.getTimeline().addTextOverlay(picture(magenta, 0.75f, "above"));
        AdjustmentLayer layer = new AdjustmentLayer();
        layer.setLayerId("adjustment");
        layer.setStartMs(0);
        layer.setDurationMs(1900);
        layer.getFx().add("invert");
        p.getTimeline().addAdjustmentLayer(layer);
        p.getTimeline().getOrCreateTrackFlags("below").zIndex = 1;
        p.getTimeline().getOrCreateTrackFlags("adjustment").zIndex = 5;
        p.getTimeline().getOrCreateTrackFlags("above").zIndex = 9;
        p.setTrueLayerOrder(trueOrder);
        return p;
    }

    private static TextOverlayItem picture(File f, float x, String lane) {
        TextOverlayItem pic = TextOverlayItem.createImage(Uri.fromFile(f).toString(), x, 0.5f, 0.4f);
        pic.setLayerId(lane);
        pic.setTimeRange(0, 1900);
        pic.setCenter(x, 0.5f);
        return pic;
    }

    /** Pause the editor at {@code ms}, as a bookmark tap does. */
    private static void seek(FaditorEditorActivity a, long ms) {
        try {
            Method m = FaditorEditorActivity.class.getDeclaredMethod("seekMarkerPosition", long.class);
            m.setAccessible(true);
            m.invoke(a, ms);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not seek the editor", e);
        }
    }

    /** What the user sees under the preview: the screen cut to {@code fx_preview_view}'s box. */
    private static Bitmap previewOnScreen(FaditorEditorActivity a) {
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

    private static Bitmap small(Bitmap b) {
        return Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), CW, CH, true);
    }

    private static double pct(double share) { return Math.round(share * 10000) / 100.0; }

    private static void solid(File out, int colour) throws Exception {
        Bitmap b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawColor(colour);
        try (FileOutputStream s = new FileOutputStream(out)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, s);
        }
    }
}
