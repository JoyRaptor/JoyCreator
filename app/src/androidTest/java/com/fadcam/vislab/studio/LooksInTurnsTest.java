package com.fadcam.vislab.studio;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.vislab.room.VisLabSession;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Two music looks in one film are drawn in turns on one GL thread, and each keeps its own clock and sound. Until 01-02 the
 * look made last lent its clock and sound to all the others (found by NorthernLightsTest: a drive 100 ms behind itself).
 */
@RunWith(AndroidJUnit4.class)
public class LooksInTurnsTest {
    private static final int W = 480, H = 270;
    private static final VisControls AS_MADE = new VisControls(1f, 1f, 0f, 1f, 1f);

    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();

    private Bitmap draw(String key, String json, long ms) {
        Bitmap b = StudioVis.get(app).renderBlocking(StudioVis.exportKey(key), json, null, ms, ms, W, H, AS_MADE, null, null);
        assertNotNull(key + " draws at " + ms + " ms", b);
        Bitmap seen = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        seen.eraseColor(Color.BLACK);
        new Canvas(seen).drawBitmap(b, 0, 0, null);
        return seen;
    }

    private static double apart(Bitmap a, Bitmap b) {
        double sum = 0;
        for (int y = 0; y < H; y += 2) {
            for (int x = 0; x < W; x += 2) {
                int p = a.getPixel(x, y), q = b.getPixel(x, y);
                sum += Math.abs(Color.red(p) - Color.red(q)) + Math.abs(Color.green(p) - Color.green(q)) + Math.abs(Color.blue(p) - Color.blue(q));
            }
        }
        return sum / (3.0 * (W / 2) * (H / 2));
    }

    @Test public void eachKeepsItsOwnClock() throws Exception {
        CountDownLatch loaded = new CountDownLatch(1);
        VisLabSession session = VisLabSession.get(app);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> session.whenLoaded(loaded::countDown));
        assertTrue("the looks load", loaded.await(60, TimeUnit.SECONDS));
        List<String> wrong = new ArrayList<>();
        for (String look : new String[]{"northern-drive", "aurora-parts", "northern-lights"}) {
            String json = session.lookJson(look);
            Bitmap alone = draw("turns-a-" + look, json, 10_000);
            Bitmap later = draw("turns-b-" + look, json, 50_000);
            double again = apart(alone, draw("turns-a-" + look, json, 10_000)), moved = apart(alone, later);
            String line = String.format(Locale.US, "%s: the same moment %.2f apart once another look has drawn; 40 s on %.2f", look, again, moved);
            Log.i("MotionEmu", "TURNS " + line);
            if (again > 0.5 || moved < 1.5) wrong.add(line);
        }
        assertTrue(wrong.toString(), wrong.isEmpty());
    }
}
