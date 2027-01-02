package com.fadcam.vislab.studio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.ui.faditor.waveform.PcmSidecar;
import com.fadcam.vislab.room.VisLabSession;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Northern Lights (01-02): land rolling past that the song made. A moment of the film is one picture however it was
 * reached, a loud song and no song make different land, and the look this one took its name from is still there.
 */
@RunWith(AndroidJUnit4.class)
public class NorthernLightsTest {
    private static final String TAG = "MotionEmu", LOOK = "northern-drive";
    private static final int W = 640, H = 360;
    private static final VisControls AS_MADE = new VisControls(1f, 1f, 0f, 1f, 1f);

    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final File dir = new File(app.getFilesDir(), "motion-emu/northern-lights");
    private VisLabSession session;
    private Uri song;

    @Before public void listen() throws Exception {
        dir.mkdirs();
        File wav = new File(app.getCacheDir(), "northern-song.wav");
        write(wav, 60);
        song = Uri.fromFile(wav);
        CountDownLatch baked = new CountDownLatch(1);
        PcmSidecar.bakeAsync(app, song, new PcmSidecar.BakeCallback() {
            @Override public void onBaked(File f) { baked.countDown(); }
            @Override public void onFailed(String m) { baked.countDown(); }
        });
        assertTrue("the song can be heard", baked.await(60, TimeUnit.SECONDS) && PcmSidecar.isBaked(app, song));
        SoundHits.await(app, song, 120_000);
        assertTrue("all of the song is known", SoundHits.ready(song));
        CountDownLatch loaded = new CountDownLatch(1);
        session = VisLabSession.get(app);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> session.whenLoaded(loaded::countDown));
        assertTrue("the looks load", loaded.await(60, TimeUnit.SECONDS));
    }

    /** Loud for five seconds, then nearly nothing for five: 120 bpm thumps, a hum and a bright tone. */
    private static void write(File f, int seconds) throws Exception {
        int rate = 22050, n = rate * seconds;
        byte[] pcm = new byte[n * 2];
        for (int i = 0; i < n; i++) {
            double t = i / (double) rate, beat = t % 0.5, loud = t % 10 < 5 ? 1 : 0.06;
            double v = loud * (0.6 * Math.exp(-beat * 16) * Math.sin(2 * Math.PI * 62 * t) + 0.18 * Math.sin(2 * Math.PI * 440 * t)
                    + 0.1 * Math.sin(2 * Math.PI * 3300 * t));
            int s = (int) Math.max(-32767, Math.min(32767, v * 30000));
            pcm[i * 2] = (byte) s;
            pcm[i * 2 + 1] = (byte) (s >> 8);
        }
        try (DataOutputStream o = new DataOutputStream(new FileOutputStream(f))) {
            o.writeBytes("RIFF");
            o.writeInt(Integer.reverseBytes(36 + pcm.length));
            o.writeBytes("WAVEfmt ");
            o.writeInt(Integer.reverseBytes(16));
            o.writeShort(Short.reverseBytes((short) 1));
            o.writeShort(Short.reverseBytes((short) 1));
            o.writeInt(Integer.reverseBytes(rate));
            o.writeInt(Integer.reverseBytes(rate * 2));
            o.writeShort(Short.reverseBytes((short) 2));
            o.writeShort(Short.reverseBytes((short) 16));
            o.writeBytes("data");
            o.writeInt(Integer.reverseBytes(pcm.length));
            o.write(pcm);
        }
    }

    private Bitmap draw(String key, String look, Uri sound, long ms, int w, int h) throws Exception {
        return drawJson(key, session.lookJson(look), sound, ms, w, h);
    }

    /** The picture as it is seen over black: a look's light adds to what is under it, which its own see-through picture does not show. */
    private Bitmap drawJson(String key, String json, Uri sound, long ms, int w, int h) throws Exception {
        Bitmap b = StudioVis.get(app).renderBlocking(StudioVis.exportKey(key), json, sound, ms, ms, w, h, AS_MADE, null, null);
        assertNotNull(key + " draws at " + ms + " ms", b);
        Bitmap seen = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        seen.eraseColor(Color.BLACK);
        new Canvas(seen).drawBitmap(b, 0, 0, null);
        return seen;
    }

    /** The look's mountains and trees alone, without what follows the sound of the moment: what the song made of the land. */
    private String landAlone() throws Exception {
        JSONObject look = new JSONObject(session.lookJson(LOOK));
        JSONArray all = look.getJSONArray("layers"), land = new JSONArray();
        for (int i = 0; i < all.length(); i++) {
            JSONObject l = all.getJSONObject(i);
            if (!"range".equals(l.getString("type")) && !"spruce".equals(l.getString("type"))) continue;
            l.getJSONObject("p").put("live", 0).put("pulse", 0);
            land.put(l);
        }
        assertEquals("mountains and trees", 2, land.length());
        return look.put("layers", land).toString();
    }

    private Bitmap keep(Bitmap b, String name) throws Exception {
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        return b;
    }

    /** How far apart two pictures are, in levels of 255: the mean over the rows from {@code top} to {@code foot} (0..1). */
    private static double apart(Bitmap a, Bitmap b, double top, double foot) {
        double sum = 0;
        int n = 0;
        for (int y = (int) (a.getHeight() * top); y < a.getHeight() * foot; y += 2) {
            for (int x = 0; x < a.getWidth(); x += 2) {
                int p = a.getPixel(x, y), q = b.getPixel(x, y);
                sum += Math.abs(Color.red(p) - Color.red(q)) + Math.abs(Color.green(p) - Color.green(q)) + Math.abs(Color.blue(p) - Color.blue(q));
                n += 3;
            }
        }
        return sum / n;
    }

    private static double light(Bitmap b, double top, double foot) {
        Bitmap dark = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        dark.eraseColor(Color.BLACK);
        return apart(b, dark, top, foot);
    }

    /**
     * The land is one land, played to or jumped to. What sways with the sound of the moment is a little apart after a jump
     * in every look (the sound's automatic level settles slower than the 2.2 s SoundClock replays), so that is only logged.
     */
    @Test public void aMomentIsOnePictureHoweverItWasReached() throws Exception {
        String land = landAlone();
        Bitmap played = null, rolled = null;
        for (long ms = 30_000; ms <= 32_000; ms += 100) {
            played = draw("played", LOOK, song, ms, W, H);
            rolled = drawJson("rolled", land, song, ms, W, H);
        }
        Bitmap jumped = draw("jumped", LOOK, song, 32_000, W, H), leapt = drawJson("leapt", land, song, 32_000, W, H);
        Bitmap back = null;
        for (long ms : new long[]{50_000, 8_000, 32_000}) back = draw("back", LOOK, song, ms, W, H);
        keep(played, "played-32s");
        keep(jumped, "jumped-32s");
        keep(back, "back-32s");
        keep(rolled, "land-played-32s");
        keep(leapt, "land-jumped-32s");
        Bitmap other = keep(draw("other", LOOK, song, 36_000, W, H), "jumped-36s");
        double sky = light(jumped, 0, 0.5), ground = light(jumped, 0.55, 1), a = apart(rolled, leapt, 0, 1), b = apart(back, jumped, 0, 1),
                moved = apart(other, jumped, 0, 1);
        String line = String.format(Locale.US, "sky %.1f and land %.1f of 255; the land played to %.2f apart (the whole look %.2f), jumping about %.2f; four seconds on %.2f",
                sky, ground, a, apart(played, jumped, 0, 1), b, moved);
        Log.i(TAG, "NORTH " + line);
        assertTrue("it is drawn: " + line, sky > 3 && ground > 5);
        assertTrue("one land: " + line, a < 0.5 && b < 0.5);
        assertTrue("and it rolls on: " + line, moved > 3 * Math.max(a, b) && moved > 1.5);
    }

    @Test public void theSongMakesTheLand() throws Exception {
        Bitmap loud = keep(draw("loud", LOOK, song, 40_000, W, H), "song-40s");
        Bitmap none = keep(draw("none", LOOK, null, 40_000, W, H), "silence-40s");
        double d = apart(loud, none, 0.35, 0.75);
        Log.i(TAG, "NORTH mountains with a song and without: " + d);
        assertTrue("the mountains are the song's: " + d, d > 3);
    }

    /** Upright, and the looks whose parts it grew from. */
    @Test public void theOthersAreStillThere() throws Exception {
        List<String> wrong = new ArrayList<>();
        assertTrue("upright", light(keep(draw("tall", LOOK, song, 32_000, H, W), "upright-32s"), 0, 1) > 4);
        for (String look : new String[]{"northern-lights", "aurora-parts"}) {
            if (light(keep(draw("old-" + look, look, song, 32_000, W, H), look + "-32s"), 0, 1) < 2) wrong.add(look);
        }
        assertTrue("drawn dark: " + wrong, wrong.isEmpty());
        assertTrue("the old one says so", session.lookJson("northern-lights").contains("Northern Lights Classic"));
    }
}
