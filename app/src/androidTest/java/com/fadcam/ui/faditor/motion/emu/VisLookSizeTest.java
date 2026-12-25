package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.waveform.PcmSidecar;
import com.fadcam.vislab.room.VisLabSession;
import com.fadcam.vislab.studio.StudioVis;
import com.fadcam.vislab.studio.VisControls;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * A look keeps its glow, scanlines and trails at any picture size: a small preview, a 720 film and a large one are
 * one picture once shrunk alike (12-24).
 */
@RunWith(AndroidJUnit4.class)
public class VisLookSizeTest {

    private static final String[] LOOKS = {"outrun", "phosphor", "sound-city", "outrun-parts", "hypno"};
    private static final int[] HEIGHTS = {270, 720, 1080};

    @Test public void aLookIsOnePictureAtAnySize() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File tone = new File(app.getCacheDir(), "look-size-tone.wav");
        MotionOrderParityTest.tone(tone, 4);
        Uri uri = Uri.fromFile(tone);
        CountDownLatch baked = new CountDownLatch(1);
        PcmSidecar.bakeAsync(app, uri, new PcmSidecar.BakeCallback() {
            @Override public void onBaked(File f) { baked.countDown(); }
            @Override public void onFailed(String m) { baked.countDown(); }
        });
        assertTrue("the sound can be heard", baked.await(60, TimeUnit.SECONDS) && PcmSidecar.isBaked(app, uri));
        CountDownLatch loaded = new CountDownLatch(1);
        VisLabSession session = VisLabSession.get(app);
        MotionEmu.ins().runOnMainSync(() -> session.whenLoaded(loaded::countDown));
        assertTrue("the looks load", loaded.await(30, TimeUnit.SECONDS));
        File dir = MotionEmu.dir("look-size");
        List<String> wrong = new ArrayList<>();
        for (String look : LOOKS) {
            double[][] seen = new double[HEIGHTS.length][];
            for (int i = 0; i < HEIGHTS.length; i++) {
                int h = HEIGHTS[i], w = h * 8 / 3;
                Bitmap b = null;
                for (int f = 0; f < 4; f++) {   // the last of a few frames in a row, as a film draws them
                    if (b != null) b.recycle();
                    b = StudioVis.get(app).renderBlocking(StudioVis.exportKey("size-" + look + h), session.lookJson(look),
                            uri, 1500 + f * 33, 1500 + f * 33, w, h, new VisControls(1f, 1f, 0f, 1f, 1f), null, null);
                }
                assertNotNull(look + " draws at " + w + "x" + h, b);
                MotionEmu.save(b, new File(dir, look + "-" + h + ".png"));
                seen[i] = blocks(b);
                b.recycle();
            }
            for (int i = 0; i < HEIGHTS.length; i += 2) {
                double sum = 0, most = 0;
                for (int k = 0; k < seen[1].length; k++) {
                    double d = Math.abs(seen[i][k] - seen[1][k]);
                    sum += d;
                    most = Math.max(most, d);
                }
                double mean = sum / seen[1].length;
                String line = String.format(Locale.US, "%s at %d against 720: %.2f levels apart, %.1f at most", look, HEIGHTS[i], mean, most);
                MotionEmu.log("SIZE " + line);
                if (mean > 2.5 || most > 28) wrong.add(line);
            }
        }
        assertTrue(wrong.toString(), wrong.isEmpty());
    }

    /** Every look of the twenty-look film, at the size and the moment that film draws it, against 720 lines. */
    @Test public void aSmallPictureHasTheLooksLight() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File tone = new File(app.getCacheDir(), "look-size-long.wav");
        MotionOrderParityTest.tone(tone, 25);
        Uri uri = Uri.fromFile(tone);
        CountDownLatch baked = new CountDownLatch(1);
        PcmSidecar.bakeAsync(app, uri, new PcmSidecar.BakeCallback() {
            @Override public void onBaked(File f) { baked.countDown(); }
            @Override public void onFailed(String m) { baked.countDown(); }
        });
        assertTrue("the sound can be heard", baked.await(60, TimeUnit.SECONDS) && PcmSidecar.isBaked(app, uri));
        CountDownLatch loaded = new CountDownLatch(1);
        VisLabSession session = VisLabSession.get(app);
        MotionEmu.ins().runOnMainSync(() -> session.whenLoaded(loaded::countDown));
        assertTrue("the looks load", loaded.await(30, TimeUnit.SECONDS));
        File dir = MotionEmu.dir("look-size");
        List<String> wrong = new ArrayList<>();
        for (int n = 0; n < StudioManyLooksTest.LOOKS.length; n++) {
            String look = StudioManyLooksTest.LOOKS[n];
            double[] light = new double[2];
            for (int i = 0; i < 2; i++) {
                int h = i == 0 ? 216 : 720;
                Bitmap b = null;
                for (int f = 0; f < 3; f++) {
                    if (b != null) b.recycle();
                    long ms = n * 1000L + 400 + f * 33;
                    b = StudioVis.get(app).renderBlocking(StudioVis.exportKey("dark-" + look + h), session.lookJson(look),
                            uri, 2500 + ms, ms, h * 8 / 3, h, new VisControls(1f, 1f, 0f, 1f, 1f), null, null);
                }
                assertNotNull(look + " draws at " + h, b);
                MotionEmu.save(b, new File(dir, "all-" + look + "-" + h + ".png"));
                for (double d : blocks(b)) light[i] += d / (32 * 12 * 3);
                b.recycle();
            }
            String line = String.format(Locale.US, "%s: light %.2f at 216 lines, %.2f at 720", look, light[0], light[1]);
            MotionEmu.log("DARK " + line);
            // Lyric Flight's hair-thin streaks, spread over a small picture's pixels, are 0.3 of a level fainter (31%).
            if (light[1] > 0.5 && Math.abs(light[0] - light[1]) > light[1] * 0.4) wrong.add(line);
        }
        // Layers made larger, smaller and softened: their pixels are not the picture's.
        for (String look : new String[]{"outrun", "phosphor", "sound-city", "neon-bars", "lyric-flight"}) {
            for (String how : new String[]{"\"size\":2.5", "\"size\":0.4", "\"soft\":0.2"}) {
                com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(session.lookJson(look)).getAsJsonObject();
                com.google.gson.JsonObject add = com.google.gson.JsonParser.parseString("{" + how + "}").getAsJsonObject();
                String key = add.keySet().iterator().next();
                for (com.google.gson.JsonElement l : o.getAsJsonArray("layers")) l.getAsJsonObject().add(key, add.get(key));
                String name = look + "-" + how.replaceAll("[\":.]", "");
                double[] light = new double[2];
                for (int i = 0; i < 2; i++) {
                    int h = i == 0 ? 216 : 720;
                    Bitmap b = null;
                    for (int f = 0; f < 3; f++) {
                        if (b != null) b.recycle();
                        b = StudioVis.get(app).renderBlocking(StudioVis.exportKey("placed-" + name + h), o.toString(),
                                uri, 2500 + f * 33, f * 33, h * 8 / 3, h, new VisControls(1f, 1f, 0f, 1f, 1f), null, null);
                    }
                    assertNotNull(name + " draws at " + h, b);
                    MotionEmu.save(b, new File(dir, "placed-" + name + "-" + h + ".png"));
                    for (double d : blocks(b)) light[i] += d / (32 * 12 * 3);
                    b.recycle();
                }
                String line = String.format(Locale.US, "%s: light %.2f at 216 lines, %.2f at 720", name, light[0], light[1]);
                MotionEmu.log("PLACED " + line);
                if (light[1] > 0.5 && Math.abs(light[0] - light[1]) > light[1] * 0.4) wrong.add(line);
            }
        }
        assertTrue(wrong.toString(), wrong.isEmpty());
    }

    /** The mean light of each of 32 x 12 blocks, per channel, 0..255, over black. */
    private static double[] blocks(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        double[] out = new double[32 * 12 * 3];
        int[] n = new int[32 * 12];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int k = (y * 12 / h) * 32 + x * 32 / w, c = px[y * w + x], a = c >>> 24;
            n[k]++;
            out[k * 3] += ((c >> 16) & 255) * a / 255.0;
            out[k * 3 + 1] += ((c >> 8) & 255) * a / 255.0;
            out[k * 3 + 2] += (c & 255) * a / 255.0;
        }
        for (int k = 0; k < out.length; k++) out[k] /= n[k / 3];
        return out;
    }
}
