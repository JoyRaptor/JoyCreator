package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, STU-maskwhere piece 1: in the film a look with a mask is laid in as a cut picture, one without by the look's own GPU
 * pass. Both must give the same picture: for a look that fills its box ("hypno") and for a see-through one with soft glows
 * ("neon-bars"), the sound steady. What the other road costs in time: {@link StateWalkMaskVisualizerTimeTest}.
 *
 * <p>The two roads are compared with a mask as large as the film, in the film's own whole frames (one is packed by itself, those after
 * it only by what changed). Between them the packing leaves grains that are not the same twice in the fine pattern of "hypno": half a
 * second from a whole frame 10.7 and 4.9 % of the points, at one 0.1 %, and after a blur of one point 0.0 % at all three (run
 * 53184729811). So in between the strict measure is held against the blurred pictures, and the raw figures are told. A film also differs from the preview that way with no mask at all: 16 to 22 % for "hypno", 4 to
 * 6 % for "neon-bars". So there the mask may not make it worse, and the figures are told.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskVisualizerRoadsTest {

    static FaditorProject film(String name, String look, boolean tones, int seconds, float w, float h) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask roads " + name, seconds * 1000L);
        AudioClip song = new AudioClip(Uri.fromFile(StateWalkMaskVisualizerTest.song(tones, seconds + 1)), (seconds + 1) * 1000L);
        song.setOutPointMs(seconds * 1000L);
        p.getTimeline().addAudioClip(song);
        CompositingSpec cut = new CompositingSpec();
        CompositingSpec.MaskShape m = cut.addShape();
        m.cx = 0.5f; m.cy = 0.5f; m.w = w; m.h = h;
        cut.invertMasks = true;   // "Show only inside the box"
        if (look != null) StateWalkMaskVisualizerTest.visualizer(p, song, look, seconds * 1000L).setCompositing(w > 0 ? cut : null);
        return p;
    }

    @Test public void aLookThatFillsItsBox() throws Exception { roads("walk-mask-roads-full", "hypno", false); }

    @Test public void aSeeThroughLook() throws Exception { roads("walk-mask-roads-glow", "neon-bars", true); }

    private static void roads(String group, String look, boolean tones) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand(group)) {
            h.open(film("nothing", null, tones, 4, 0, 0));
            Bitmap[] nothing = StateWalkMaskVisualizerTest.previews(h, "0-nothing");
            h.open(film(look, look, tones, 4, 0, 0));
            Bitmap[] whole = StateWalkMaskVisualizerTest.previews(h, "1-whole");
            String plain = h.export();
            Bitmap[] wholeFilm = StateWalkMaskVisualizerTest.frames(h, plain, "1-whole");
            h.open(film(look + " masked", look, tones, 4, 0.4f, 0.36f));
            Bitmap[] cut = StateWalkMaskVisualizerTest.previews(h, "2-cut");
            Bitmap[] cutFilm = StateWalkMaskVisualizerTest.frames(h, h.export(), "2-cut");
            h.open(film(look + " all in the mask", look, tones, 4, 1, 1));
            String other = h.export();
            Bitmap[] otherRoad = StateWalkMaskVisualizerTest.frames(h, other, "3-other-road");
            StateWalkMaskVisualizerTest.judge(h, "4-preview-with-against-without", cut, whole, nothing);
            alike(h, "5-the-two-roads", wholeFrames(h, other, "3-other-road"), wholeFrames(h, plain, "1-whole"), null, null);
            for (int i = 0; i < otherRoad.length; i++) apart(h, "5-in-between-raw-" + i, otherRoad[i], wholeFilm[i]);   // told only
            alike(h, "5-in-between", blurred(otherRoad), blurred(wholeFilm), null, null);
            for (int i = 0; i < cutFilm.length; i++) apart(h, "6-small-mask-against-none-" + i, cutFilm[i], wholeFilm[i]);   // told only
            alike(h, "7-film-against-preview", cutFilm, cut, wholeFilm, whole);
            h.end();
        }
    }

    /** Those packed by themselves that lie nearest to each whole second. */
    private static Bitmap[] wholeFrames(StateWalkMaskHand h, String film, String name) throws Exception {
        Bitmap[] b = new Bitmap[3];
        try (MediaMetadataRetriever r = new MediaMetadataRetriever()) {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            for (int i = 0; i < b.length; i++) {
                Bitmap f = r.getFrameAtTime((i + 1) * 1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (f == null) throw new AssertionError("no whole frame near second " + (i + 1) + " in " + name);
                b[i] = Bitmap.createScaledBitmap(f.copy(Bitmap.Config.ARGB_8888, false), StateWalkMaskHand.W, StateWalkMaskHand.H, true);
                h.save(b[i], name + "-whole-frame-" + (i + 1));
            }
        }
        return b;
    }

    /** Each point the mean of itself and the eight about it. */
    private static Bitmap[] blurred(Bitmap[] of) {
        Bitmap[] out = new Bitmap[of.length];
        for (int i = 0; i < of.length; i++) {
            int w = of[i].getWidth(), h = of[i].getHeight();
            out[i] = of[i].copy(Bitmap.Config.ARGB_8888, true);
            for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) {
                int r = 0, g = 0, b = 0;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int p = of[i].getPixel(x + dx, y + dy);
                    r += Color.red(p); g += Color.green(p); b += Color.blue(p);
                }
                out[i].setPixel(x, y, Color.rgb(r / 9, g / 9, b / 9));
            }
        }
        return out;
    }

    /**
     * Inside the mask, its rim left out: at most SAME of the points further apart than LEVELS, and the whole not shifted by 4 levels.
     * With {@code c} and {@code d}: at most that much more than those two are apart, which have no mask.
     */
    private static void alike(StateWalkMaskHand h, String what, Bitmap[] a, Bitmap[] b, Bitmap[] c, Bitmap[] d) {
        for (int i = 0; i < a.length; i++) {
            int k = i;
            h.look.step(what + "-" + k, () -> {
                double[] is = apart(h, what + "-" + k, a[k], b[k]), may = c == null ? new double[2] : apart(h, what + "-" + k + " (without a mask)", c[k], d[k]);
                if (is[0] > may[0] + StateWalkMaskHand.SAME || Math.abs(is[1] - may[1]) > 4) throw new AssertionError(what + "-" + k + ": " + is[0] + " of the points, " + is[1] + " levels; allowed beside " + may[0] + ", " + may[1]);
            });
        }
    }

    /** The share of points further apart than LEVELS, and how much brighter the first is. */
    private static double[] apart(StateWalkMaskHand h, String what, Bitmap a, Bitmap b) {
        RectF in = StateWalkMaskHand.mask(50, 50, 40, 36);
        int n = 0, far = 0, most = 0;
        double apart = 0, shift = 0;
        for (int y = (int) in.top + StateWalkMaskHand.EDGE; y < in.bottom - StateWalkMaskHand.EDGE; y++) {
            for (int x = (int) in.left + StateWalkMaskHand.EDGE; x < in.right - StateWalkMaskHand.EDGE; x++) {
                int p = a.getPixel(x, y), q = b.getPixel(x, y);
                int r = Color.red(p) - Color.red(q), g = Color.green(p) - Color.green(q), l = Color.blue(p) - Color.blue(q);
                int d = Math.max(Math.abs(r), Math.max(Math.abs(g), Math.abs(l)));
                n++;
                if (d > StateWalkMaskHand.LEVELS) far++;
                most = Math.max(most, d);
                apart += d;
                shift += (r + g + l) / 3.0;
            }
        }
        String line = what + ": of " + n + " points " + Math.round(1000.0 * far / n) / 10.0 + "% further apart than " + StateWalkMaskHand.LEVELS
                + " levels, on average " + Math.round(10 * apart / n) / 10.0 + ", at most " + most + ", brighter by " + Math.round(10 * shift / n) / 10.0;
        h.look.info(line);
        return new double[]{far / (double) n, shift / n};
    }
}
