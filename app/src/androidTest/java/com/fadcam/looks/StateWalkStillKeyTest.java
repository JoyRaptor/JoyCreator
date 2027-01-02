package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.motion.MotionShutter;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

/**
 * STATE walk, a still picture on a layer over a blue film. Its left half is red and its right half green: with the green keyed out
 * only the red half stands in the preview, and in the film. And one that slides across fast with motion blur on has soft edges in
 * the film, as a video on a layer has, and stands the right way up; with motion blur off its edges are sharp.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkStillKeyTest {
    private static final int RED = 0xFFD02020, GREEN = 0xFF20C040;

    @Test public void theKeyedColourIsGoneInThePreviewToo() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-still-key")) {
            FaditorProject p = StateWalkMaskHand.film("still key", 2000);
            CompositingSpec key = new CompositingSpec();
            key.keyEnabled = true;
            key.keyColor = GREEN & 0xFFFFFF;
            key.keyTolerance = 0.18f;
            key.keyFuzziness = 0.1f;
            still(p, 0.5f, 0.5f, 2000).setCompositing(key);   // last: an empty one is not kept
            h.open(p);
            Bitmap seen = h.preview(1000, "keyed");
            h.look.step("the-red-half-stands", () -> h.stands("in the preview", seen, RED, 0.25f, 0.25f, 0.5f, 0.75f));
            h.look.step("the-green-half-is-gone", () -> {
                if (StateWalkMaskHand.where(seen, GREEN) != null) throw new AssertionError("the green is still there: " + StateWalkMaskHand.where(seen, GREEN).toShortString());
            });
            h.look.step("the-film", () -> h.filmIsThePreview(h.export(), "keyed", new long[]{1000}, new Bitmap[]{seen}));
            h.end();
        }
    }

    @Test public void aFastOneIsBlurredInTheFilm() throws Exception { slides("blurred", true); }

    @Test public void andSharpWithTheBlurOff() throws Exception { slides("sharp", false); }

    private static void slides(String name, boolean blur) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-still-" + name)) {
            FaditorProject p = StateWalkMaskHand.film("still " + name, 1000);
            Clip c = still(p, 0.25f, 0.75f, 500);
            c.setRigidMotionBlurEnabled(blur);
            c.setRigidMotionShutter(new MotionShutter.Controls(360, MotionShutter.Timing.TRAILING, 0, 100));
            p.setMotionBlurEnabled(blur);
            h.open(p);
            h.preview(250, name);
            h.look.step("the-film", () -> {
                double soft = soft(h, h.export(), 250);
                h.look.info(name + ": soft edges over " + soft + " of the film's width");
                if (blur ? soft < 0.02 : soft > 0.015) throw new AssertionError("motion blur is " + (blur ? "on" : "off") + ", and its edges are soft over " + soft + " of the film's width");
            });
            h.end();
        }
    }

    /** The still on a layer over the whole film, half as large, going from {@code from} to {@code to} in {@code ms}. */
    private static Clip still(FaditorProject p, float from, float to, long ms) throws Exception {
        File f = new File(Look.app().getCacheDir(), "TEST-walk-red-and-green.png");
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        b.eraseColor(GREEN);
        Paint red = new Paint();
        red.setColor(RED);
        new Canvas(b).drawRect(0, 0, 320, 360, red);
        if (from != to) {   // a white band along its top, to see which way up it is
            Paint white = new Paint();
            white.setColor(Color.WHITE);
            new Canvas(b).drawRect(0, 0, 640, 90, white);
        }
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        Clip c = new Clip(Uri.fromFile(f), 3_600_000);
        c.setImageClip(true);
        c.setOutPointMs(p.getTimeline().getTotalDurationMs());
        c.setAudioMuted(true);
        KeyframeSet at = new KeyframeSet();
        at.getOrCreate(KeyframeSet.X).put(0, from, Easing.LINEAR);
        if (from != to) at.getOrCreate(KeyframeSet.X).put(ms, to, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.Y).put(0, 0.5f, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.SCALE).put(0, 0.5f, Easing.LINEAR);
        c.setOverlayTransform(at);
        c.setLayerId("still");
        c.setOverlayStartMs(0);
        p.getTimeline().addOverlayClip(c);
        p.getTimeline().getOrCreateTrackFlags("still").zIndex = 9;
        return c;
    }

    /** How much of the film's middle row is neither the film's blue nor the picture's red or green, as a share of its width. */
    private static double soft(StateWalkMaskHand h, String film, long ms) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            Bitmap b = r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST).copy(Bitmap.Config.ARGB_8888, false);
            int w = b.getWidth(), y = b.getHeight() / 2, soft = 0, red = 0;
            for (int x = 0; x < w; x++) {
                int c = b.getPixel(x, y);
                if (near(c, RED)) red++;
                else if (!near(c, GREEN) && !near(c, StateWalkMaskHand.BLUE)) soft++;
            }
            h.look.info("the film's middle row at " + ms + " ms: " + w + " wide, red " + red + ", soft " + soft);
            int top = b.getPixel(w * 3 / 8, b.getHeight() * 29 / 100), foot = b.getPixel(w * 3 / 8, b.getHeight() * 71 / 100);
            h.look.info("near its top " + Integer.toHexString(top) + ", near its foot " + Integer.toHexString(foot));
            if (!near(top, Color.WHITE) || !near(foot, RED)) throw new AssertionError("it is not the right way up: near its top " + Integer.toHexString(top) + ", near its foot " + Integer.toHexString(foot));
            if (red < w / 10) throw new AssertionError("the picture is not in the film: red on " + red + " of " + w);
            return soft / (double) w;
        } finally { r.release(); }
    }

    private static boolean near(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) < 45 && Math.abs(Color.green(a) - Color.green(b)) < 45 && Math.abs(Color.blue(a) - Color.blue(b)) < 45;
    }
}