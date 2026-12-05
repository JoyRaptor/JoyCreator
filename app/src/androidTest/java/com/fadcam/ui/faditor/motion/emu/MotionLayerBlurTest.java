package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.motion.MotionBlurItem;
import com.fadcam.ui.faditor.motion.MotionBlurModes;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

/**
 * STU-7 plan step 3 (owner, 11-28): Motion Blur on an effect layer, through the real export.
 *
 * <p>The same project three ways: a filmed clip (a block sliding over still stripes) and a
 * picture moving across the frame, under an effect layer.</p>
 * <ul>
 *   <li><b>layer</b>: the effect layer carries the Motion Blur card, the objects carry none;</li>
 *   <li><b>own</b>: no layer card, each object carries its own card with the same settings;</li>
 *   <li><b>sharp</b>: no card anywhere.</li>
 * </ul>
 * <p>The layer's blur must reach both the footage and the picture (layer differs from sharp),
 * and must be exactly each object's own blur (layer matches own): the layer lends its settings to
 * the producers that already blur each object. Before 12-05 an effect layer had no Motion Blur at
 * all, so "layer" was "sharp". Pictures: files/motion-emu/layer-blur/.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class MotionLayerBlurTest {

    @Test public void anEffectLayersBlurIsEachObjectsOwnBlur() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-layer-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File picture = new File(app.getCacheDir(), "motion-emu-layer-picture.png");
        checker(picture);
        File dir = MotionEmu.dir("layer-blur");

        for (long ms : new long[]{700, 1300}) {
            FaditorProject layered = project(film, picture, "layer");
            TextOverlayItem pic = layered.getTimeline().getTextOverlays().get(0);
            com.fadcam.ui.faditor.motion.MotionLayers.resolve(layered.getTimeline());
            String plan = com.fadcam.ui.faditor.compositor.lane.LanePlan.of(layered.getTimeline()).entries().toString();
            assertTrue("the picture beneath the layer borrows its blur before export (plan " + plan + ")",
                    pic.blurOn());
            Bitmap layer = MotionFootageTransitionTest.render(app, layered, ms);
            assertTrue("the picture still borrows after export (plan " + plan + ")", pic.blurOn());
            Bitmap own = MotionFootageTransitionTest.render(app, project(film, picture, "own"), ms);
            Bitmap ownAgain = MotionFootageTransitionTest.render(app, project(film, picture, "own"), ms);
            Bitmap sharp = MotionFootageTransitionTest.render(app, project(film, picture, "sharp"), ms);
            MotionEmu.save(layer, new File(dir, ms + "-layer.png"));
            MotionEmu.save(own, new File(dir, ms + "-own.png"));
            MotionEmu.save(sharp, new File(dir, ms + "-sharp.png"));
            double blurred = MotionFootageTransitionTest.differs(layer, sharp);
            double same = MotionFootageTransitionTest.differs(layer, own);
            double repeat = MotionFootageTransitionTest.differs(own, ownAgain);
            String line = "layer-blur at " + ms + " ms: layer differs from sharp on "
                    + pct(blurred) + "%, from own cards on " + pct(same) + "% of pixels (own twice: "
                    + pct(repeat) + "%); by band, layer vs own " + bands(layer, own)
                    + ", own vs sharp " + bands(own, sharp) + ", layer vs sharp " + bands(layer, sharp)
                    + "; plan " + plan;
            MotionEmu.log(line);
            assertTrue("the effect layer's Motion Blur changes the picture: " + line, blurred > 0.002);
            assertTrue("the effect layer's blur is each object's own blur: " + line, same < 0.0005);
        }
    }

    private static FaditorProject project(File film, File picture, String mode) {
        FaditorProject p = new FaditorProject("motion-emu-layer-" + mode);
        Clip c = new Clip(Uri.fromFile(film), 2000);
        c.setOutPointMs(1900);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);

        TextOverlayItem pic = TextOverlayItem.createImage(Uri.fromFile(picture).toString(), 0.2f, 0.3f, 0.25f);
        pic.setLayerId("text");
        pic.setTimeRange(0, 1900);
        pic.setCenter(0.2f, 0.3f);
        pic.addKeyframeAt(0);
        pic.setCenter(0.8f, 0.3f);
        pic.addKeyframeAt(1900);
        p.getTimeline().addTextOverlay(pic);

        AdjustmentLayer layer = new AdjustmentLayer();
        layer.setLayerId("adjustment");
        layer.setStartMs(0);
        p.getTimeline().addAdjustmentLayer(layer);
        p.getTimeline().getOrCreateTrackFlags("text").zIndex = 1;
        p.getTimeline().getOrCreateTrackFlags("adjustment").zIndex = 9;

        switch (mode) {
            case "layer" -> MotionBlurModes.LIVE.applyTo(layer);
            case "own" -> {
                for (MotionBlurItem item : new MotionBlurItem[]{c, pic}) MotionBlurModes.LIVE.applyTo(item);
            }
            default -> { }
        }
        p.setMotionBlurEnabled(true);
        return p;
    }

    private static double pct(double share) { return Math.round(share * 10000) / 100.0; }

    /** Differing share in four horizontal bands (the picture moves in the second). */
    private static String bands(Bitmap a, Bitmap b) {
        int w = a.getWidth(), h = a.getHeight();
        StringBuilder s = new StringBuilder("[");
        for (int band = 0; band < 4; band++) {
            int y0 = h * band / 4, rows = h * (band + 1) / 4 - y0;
            double d = MotionFootageTransitionTest.differs(Bitmap.createBitmap(a, 0, y0, w, rows),
                    Bitmap.createBitmap(b, 0, y0, w, rows));
            s.append(band == 0 ? "" : " ").append(pct(d));
        }
        return s.append("]").toString();
    }

    /** A 256 px checkerboard with a frame: plenty of edges for a blur to smear. */
    private static void checker(File out) throws Exception {
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint paint = new Paint();
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                paint.setColor(((x + y) & 1) == 0 ? Color.rgb(250, 60, 40) : Color.rgb(20, 230, 240));
                c.drawRect(x * 32, y * 32, x * 32 + 32, y * 32 + 32, paint);
            }
        }
        try (FileOutputStream s = new FileOutputStream(out)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, s);
        }
    }
}
