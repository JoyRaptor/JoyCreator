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
import com.fadcam.vislab.VisLab;
import com.fadcam.vislab.audio.Features;
import com.fadcam.vislab.audio.PcmRing;
import com.fadcam.vislab.audio.SongMap;
import com.fadcam.vislab.audio.SongMaps;
import com.fadcam.vislab.audio.SongPlayer;
import com.fadcam.vislab.gl.VisRenderer;
import com.fadcam.vislab.model.VisScene;
import com.fadcam.vislab.room.VisLabSession;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Northern Highway (01-02): a road through a land that is the song. Everything by the road is one of its sounds, so a
 * moment is one picture however it was reached, what is still to come is already in view, and no sound is an empty plain.
 */
@RunWith(AndroidJUnit4.class)
public class NorthernHighwayTest {
    private static final String TAG = "MotionEmu", LOOK = "northern-highway";
    private static final int W = 640, H = 360;
    private static final VisControls AS_MADE = new VisControls(1f, 1f, 0f, 1f, 1f), DEAF = new VisControls(0f, 1f, 0f, 1f, 1f);

    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final File dir = new File(app.getFilesDir(), "motion-emu/northern-highway");
    private VisLabSession session;
    /** Nearly nothing for twenty seconds, then a full band. */
    private Uri song;

    @Before public void listen() throws Exception {
        dir.mkdirs();
        File wav = new File(app.getCacheDir(), "highway-song.wav");
        write(wav, 50);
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

    private static void write(File f, int seconds) throws Exception {
        int rate = 22050, n = rate * seconds;
        byte[] pcm = new byte[n * 2];
        for (int i = 0; i < n; i++) {
            double t = i / (double) rate, beat = t % 0.5, loud = t < 20 ? 0.004 : 1;
            double v = loud * (0.6 * Math.exp(-beat * 16) * Math.sin(2 * Math.PI * 62 * t) + 0.12 * Math.sin(2 * Math.PI * (330 + 110 * Math.floor(t * 2 % 4)) * t)
                    + 0.1 * Math.exp(-((t + 0.25) % 0.5) * 40) * Math.sin(2 * Math.PI * 9300 * t));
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

    private Bitmap draw(String key, String json, Uri sound, long ms, VisControls how, int w, int h) throws Exception {
        Bitmap b = StudioVis.get(app).renderBlocking(StudioVis.exportKey(key), json, sound, ms, ms, w, h, how, null, null);
        assertNotNull(key + " draws at " + ms + " ms", b);
        return overBlack(b);
    }

    private static Bitmap overBlack(Bitmap b) {
        Bitmap seen = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        seen.eraseColor(Color.BLACK);
        new Canvas(seen).drawBitmap(b, 0, 0, null);
        return seen;
    }

    /** The look with only these layers, and nothing in them that sways with the sound of the moment. */
    private String only(String... types) throws Exception {
        List<String> want = Arrays.asList(types);
        JSONObject look = new JSONObject(session.lookJson(LOOK));
        JSONArray all = look.getJSONArray("layers"), some = new JSONArray();
        for (int i = 0; i < all.length(); i++) {
            JSONObject l = all.getJSONObject(i);
            if (!want.contains(l.getString("type"))) continue;
            l.getJSONObject("p").put("live", 0).put("pulse", 0).put("glint", 0);
            some.put(l);
        }
        assertEquals("the look has them", types.length, some.length());
        return look.put("layers", some).toString();
    }

    private Bitmap keep(Bitmap b, String name) throws Exception {
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        return b;
    }

    /** How far apart two pictures are, in levels of 255: the mean from {@code left} to {@code right} and {@code top} to {@code foot} (0..1). */
    private static double apart(Bitmap a, Bitmap b, double left, double top, double right, double foot) {
        double sum = 0;
        int n = 0;
        for (int y = (int) (a.getHeight() * top); y < a.getHeight() * foot; y += 2) {
            for (int x = (int) (a.getWidth() * left); x < a.getWidth() * right; x += 2) {
                int p = a.getPixel(x, y), q = b.getPixel(x, y);
                sum += Math.abs(Color.red(p) - Color.red(q)) + Math.abs(Color.green(p) - Color.green(q)) + Math.abs(Color.blue(p) - Color.blue(q));
                n += 3;
            }
        }
        return sum / n;
    }

    private static double light(Bitmap b) {
        Bitmap dark = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        dark.eraseColor(Color.BLACK);
        return apart(b, dark, 0, 0, 1, 1);
    }

    @Test public void aMomentIsOnePictureHoweverItWasReached() throws Exception {
        String land = only("range", "roadside", "wires"), whole = session.lookJson(LOOK);
        Bitmap rolled = null;
        for (long ms = 30_000; ms <= 32_000; ms += 100) rolled = draw("rolled", land, song, ms, AS_MADE, W, H);
        Bitmap leapt = draw("leapt", land, song, 32_000, AS_MADE, W, H), back = null;
        for (long ms : new long[]{45_000, 8_000, 32_000}) back = draw("back", land, song, ms, AS_MADE, W, H);
        keep(rolled, "land-played-32s");
        keep(leapt, "land-jumped-32s");
        keep(draw("all", whole, song, 32_000, AS_MADE, W, H), "whole-32s");
        keep(draw("tall", whole, song, 32_000, AS_MADE, H, W), "upright-32s");
        double a = apart(rolled, leapt, 0, 0, 1, 1), b = apart(back, leapt, 0, 0, 1, 1), moved = apart(draw("on", land, song, 32_400, AS_MADE, W, H), leapt, 0, 0, 1, 1);
        String line = String.format(Locale.US, "light %.1f; played to %.3f apart, jumping about %.3f, four tenths on %.2f", light(leapt), a, b, moved);
        Log.i(TAG, "HIGHWAY " + line);
        assertTrue("it is drawn: " + line, light(leapt) > 5);
        assertTrue("one picture: " + line, a < 0.3 && b < 0.3);
        assertTrue("and the road goes on: " + line, moved > 3);
    }

    /** At 19.2 s the song is still all but silent; its first trees are already coming on the right, and none have passed. */
    @Test public void whatIsToComeStandsAhead() throws Exception {
        String trees = only("roadside");
        Bitmap before = keep(draw("before", trees, song, 19_200, AS_MADE, W, H), "trees-19s");
        Bitmap none = keep(draw("none", trees, null, 19_200, AS_MADE, W, H), "trees-silence");
        Bitmap after = keep(draw("after", trees, song, 26_000, AS_MADE, W, H), "trees-26s");
        keep(draw("quiet", session.lookJson(LOOK), song, 19_200, AS_MADE, W, H), "whole-19s");
        keep(draw("empty", session.lookJson(LOOK), null, 19_200, AS_MADE, W, H), "whole-silence");
        // Trees are dark on light: over black only what the light catches shows, so the layer's own cover is measured instead.
        double right = cover("before2", trees, song, 19_200, 0.6, 1, AS_MADE), left = cover("before3", trees, song, 19_200, 0, 0.45, AS_MADE),
                all = cover("after2", trees, song, 26_000, 0, 1, AS_MADE), still = cover("none2", trees, null, 19_200, 0, 1, AS_MADE),
                deaf = cover("deaf", trees, song, 26_000, 0, 1, DEAF);
        String line = String.format(Locale.US, "covered at 19.2 s: right %.4f, left %.4f; at 26 s %.4f; no sound %.4f; Reactivity 0 %.4f", right, left, all, still, deaf);
        Log.i(TAG, "HIGHWAY " + line);
        assertTrue("trees stand ahead: " + line, right > 0.01);
        assertTrue("none where the song was silent: " + line, left < right * 0.15);
        assertTrue("and all along once it plays: " + line, all > 0.02);
        assertTrue("no sound, no trees: " + line, still == 0 && deaf == 0);
        assertTrue("seen", light(after) >= 0 && light(before) >= 0 && light(none) >= 0);
    }

    /** The share of the picture a look hides (its own see-through picture's cover), from {@code left} to {@code right}. */
    private double cover(String key, String json, Uri sound, long ms, double left, double right, VisControls how) throws Exception {
        Bitmap b = StudioVis.get(app).renderBlocking(StudioVis.exportKey(key), json, sound, ms, ms, W, H, how, null, null);
        assertNotNull(b);
        double sum = 0;
        int n = 0;
        for (int y = 0; y < H; y += 2) {
            for (int x = (int) (W * left); x < W * right; x += 2) {
                sum += Color.alpha(b.getPixel(x, y)) / 255.0;
                n++;
            }
        }
        return sum / n;
    }

    /** In the room the whole song becomes known while it plays: the view turns to what is coming, nothing leaps. */
    @Test public void theRoomTurnsToWhatIsComingWithoutALeap() throws Exception {
        String land = only("range", "roadside", "wires");
        SongMap whole = SoundHits.of(app, song).map();
        int w = 480, h = 270;
        OffscreenGl gl = new OffscreenGl();
        assertTrue("a place to draw", gl.awaitReady(10_000));
        double[] known = {33};
        Bitmap[] last = {null};
        double[] worst = {0, 0, 0}, sum = {0, 0};
        Throwable[] broke = {null};
        CountDownLatch done = new CountDownLatch(1);
        gl.handler().post(() -> {
            try {
                VisRenderer r = VisLab.get(app).newRenderer();
                r.init();
                r.setScene(VisScene.parse(land));
                double[] at = {0};
                r.setSongSource(new VisRenderer.SongSource() {
                    @Override public SongMap map() { return at[0] >= known[0] ? whole : null; }
                    @Override public double seconds(double look) { return look; }
                    @Override public boolean slowly() { return true; }
                });
                SoundClock ear = new SoundClock(app, song);
                for (int i = 24 * 30; i < 40 * 30; i++) {
                    at[0] = i / 30.0;
                    Features f = ear.at(at[0]);
                    r.render(f, at[0], 1 / 30.0, gl.framebuffer(w, h), w, h);
                    if (at[0] < 31) continue;
                    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    gl.readInto(b);
                    if (last[0] != null) {
                        double d = apart(last[0], b, 0, 0, 1, 0.6);          // the far land and the wires: the trees rush by anyway
                        if (Math.abs(at[0] - known[0]) < 0.02) worst[2] = d;
                        else if (at[0] < known[0]) worst[0] = Math.max(worst[0], d);
                        else worst[1] = Math.max(worst[1], d);
                    }
                    if (i % 30 == 0) keep(overBlack(b), "room-" + i / 30 + "s");
                    last[0] = b;
                }
                r.release();
            } catch (Throwable t) {
                broke[0] = t;
            } finally {
                done.countDown();
            }
        });
        assertTrue("drawn in time", done.await(240, TimeUnit.SECONDS));
        if (broke[0] != null) throw new AssertionError("drawing in the room's way", broke[0]);
        String line = String.format(Locale.US, "change a frame: heard %.2f at most, as it became known %.2f, turning %.2f at most", worst[0], worst[2], worst[1]);
        Log.i(TAG, "HIGHWAY " + line);
        assertTrue("no leap as it becomes known: " + line, worst[2] < Math.max(worst[0], worst[1]) * 1.6 + 0.5);
        assertTrue("it moves: " + line, worst[1] > 0.2);
    }

    /** The room hears the demo song to its end on its own, in a fraction of its length. */
    @Test public void theRoomHearsTheWholeDemoSong() throws Exception {
        SongPlayer player = SongPlayer.ofAsset(new PcmRing(4096, 44100), "vislab/demo/vislab_demo.m4a");
        long t0 = System.currentTimeMillis();
        SongMaps.Known k = null;
        while (k == null && System.currentTimeMillis() - t0 < 150_000) {
            k = SongMaps.of(app, "test:demo", player);
            Thread.sleep(50);
        }
        assertNotNull("the demo song is known", k);
        String line = String.format(Locale.US, "%.2f s of song (%.2f heard) in %d ms", k.seconds, k.map.seconds(), System.currentTimeMillis() - t0);
        Log.i(TAG, "HIGHWAY " + line);
        assertTrue(line, k.seconds > 60 && Math.abs(k.seconds - k.map.seconds()) < 0.1);
        assertTrue("and kept", SongMaps.of(app, "test:demo", player) == k);
    }
}
