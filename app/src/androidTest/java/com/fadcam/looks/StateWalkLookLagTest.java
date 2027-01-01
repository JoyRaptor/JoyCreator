package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.Surface;
import android.view.View;

import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.effects.LutManager;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.player.FaditorPlayerManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STATE walk, the look goes with the picture (STU-looklag). While the film plays, the picture on the screen is behind the player: a little on
 * a quick phone, seconds on a slow one. Over a cut the look went with the player, so the old clip's last picture stood under the new one's
 * look. StateWalkLookPlayTest meets that now and then and counts it; here it is made sure, for the look, the effects, and crop and place.
 *
 * <p>Just before each cut the player's frames are led to a surface nobody sees. The player and the editor go on over the cut, the old
 * clip's picture stays on the screen: its own look has to stay with it. Then the frames come to the screen again, and the new clip's first
 * picture has its look.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLookLagTest {
    /** One picture taken while the film plays, and where everything stood. */
    private static final class Taken {
        final int cut;
        final boolean held;
        final Bitmap picture;
        final String told;
        final boolean editorIsOver;

        Taken(int cut, boolean held, Bitmap picture, String told, boolean editorIsOver) {
            this.cut = cut;
            this.held = held;
            this.picture = picture;
            this.told = told;
            this.editorIsOver = editorIsOver;
        }
    }

    @Test public void theOldPictureKeepsItsLook() throws Exception {
        try (StateWalkLookHand w = new StateWalkLookHand("walk-look-lag")) {
            Bitmap[][] looks = w.eachLookChosen("A4000 B4000 A4000 B4000", 2000, 6000, 10_000, 14_000);
            w.step("3-held-picture", () -> heldPicture(w.h, w.e, looks[1], StateWalkLookHand.LOOKS, COLOUR));
            w.h.end();
        }
    }

    /** A clip's effect card and its sliders go with its look. */
    @Test public void theOldPictureKeepsItsEffects() throws Exception {
        try (StateWalkLookHand w = new StateWalkLookHand("walk-look-lag-cards")) {
            w.ownFilms();
            FaditorProject p = StateWalkShapeHand.films("look lag cards", "A4000 B4000 A4000");
            p.getTimeline().getClip(1).getOrCreateFx().add("invert");
            p.getTimeline().getClip(2).getEffectStack().setExposure(0.8f);
            w.open(p);
            Bitmap[] seen = w.sees("1-cards", 2000, 6000, 10_000);
            w.step("2-held-picture", () -> heldPicture(w.h, w.e, seen, new String[]{"nothing", "an effect card", "a slider"}, COLOUR));
            w.h.end();
        }
    }

    /** So do its crop and its place. */
    @Test public void theOldPictureKeepsItsShape() throws Exception {
        try (StateWalkLookHand w = new StateWalkLookHand("walk-look-lag-shape")) {
            w.ownFilms();
            FaditorProject p = StateWalkShapeHand.films("look lag shape", "A4000 B4000 A4000");
            p.getTimeline().getClip(1).setCustomCropBounds(0.2f, 0, 0.6f, 1);
            p.getTimeline().getClip(2).setSpineScale(0.6f);
            for (Clip c : p.getTimeline().getClips()) StateWalkLookHand.look(c, LutManager.BUILTIN_WARM, 1);   // one look for all: the picture goes the same way
            w.open(p);
            Bitmap[] seen = w.sees("1-shape", 2000, 6000, 10_000);
            // Nothing held, as a person plays it: what the cropped and the small picture leave free is black (15 in 255: the screen's own grain).
            w.step("2-plain-play", () -> barsInPlay(w.h, w.e, seen));
            w.step("3-held-picture", () -> heldPicture(w.h, w.e, seen, new String[]{"whole", "cropped", "small"}, SHAPE));
            w.h.end();
        }
    }

    /** How far a picture lies from another, and how far is too far. */
    private interface Way { double off(Bitmap a, Bitmap b); }

    /** Of 255, on the average point, where no clip has its moving block. */
    private static final Way COLOUR = (a, b) -> StateWalkLookHand.apart(a, b, StateWalkLookHand.CLEAR) / StateWalkLookHand.NEAR;
    /** The place of what is not black, in shares of the film. */
    private static final Way SHAPE = (a, b) -> {
        RectF p = StateWalkShapeHand.lit(a), q = StateWalkShapeHand.lit(b);
        if (p == null || q == null) return p == q ? 0 : 99;
        return Math.max(Math.max(Math.abs(p.left - q.left), Math.abs(p.right - q.right)), Math.max(Math.abs(p.top - q.top), Math.abs(p.bottom - q.bottom))) / 0.04;
    };

    /** Which of the clips' pictures at rest this one is like, or -1. */
    private static int like(Bitmap b, Bitmap[] seen, Way way) {
        int is = 0;
        for (int k = 1; k < seen.length; k++) if (way.off(b, seen[k]) < way.off(b, seen[is])) is = k;
        return way.off(b, seen[is]) <= 1 ? is : -1;
    }

    private static Bitmap screen(Rect on, RectF canvas) {
        Bitmap all = Look.ins().getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
        Bitmap b = Bitmap.createScaledBitmap(Bitmap.createBitmap(all, on.left + Math.round(canvas.left), on.top + Math.round(canvas.top),
                Math.round(canvas.width()), Math.round(canvas.height())), StateWalkMaskHand.W, StateWalkMaskHand.H, true);
        all.recycle();
        return b;
    }

    private static Taken take(StateWalkMaskHand h, StateWalkEditHand e, Rect on, RectF canvas, int cut, boolean held) {
        Bitmap b = screen(on, canvas);
        StateWalkLookPlayTest.Player now = StateWalkLookPlayTest.player(h, e);
        int editor = (Integer) Look.get(h.a, "selectedClipIndex");
        return new Taken(cut, held, b, String.format(Locale.ROOT, "the player is at %d ms in clip %d, the editor in clip %d", now.at, now.in + 1, editor + 1),
                editor == cut && now.in == cut);
    }

    private static void waitFor(StateWalkMaskHand h, StateWalkEditHand e, long ms) {
        for (long until = SystemClock.uptimeMillis() + 60_000; StateWalkLookPlayTest.player(h, e).at < ms; Look.sleep(15)) {
            if (SystemClock.uptimeMillis() > until) throw new AssertionError("the film did not come to " + ms + " ms");
        }
    }

    private static void barsInPlay(StateWalkMaskHand h, StateWalkEditHand e, Bitmap[] seen) throws Exception {
        View play = h.a.findViewById(R.id.btn_play_pause);
        h.letGo();
        h.playhead(0);
        Look.sleep(3000);
        Rect on = Look.placeNow((View) Look.get(h.a, "overlayLayer"));
        RectF canvas = (RectF) Look.call(h.a, "computeCanvasRect");
        FaditorPlayerManager m = (FaditorPlayerManager) Look.get(h.a, "playerManager");
        List<Taken> taken = new ArrayList<>();
        try {
            Look.main(play::performClick);
            for (int cut = 1; cut < seen.length; cut++) {
                for (int after : new int[]{1500, 2200, 2900}) {
                    waitFor(h, e, e.s.timeline().getClipStartMs(cut) + after);
                    taken.add(take(h, e, on, canvas, cut, false));
                }
            }
        } finally {
            Look.main(() -> { if (m.isPlaying()) play.performClick(); });
        }
        List<String> wrong = new ArrayList<>();
        for (int i = 0; i < taken.size(); i++) {
            Taken t = taken.get(i);
            h.save(t.picture, "2-plain-play-" + i);
            // the left edge, top to bottom: free in both, and far from where the picture begins
            int brightest = 0;
            for (int y = 4; y < t.picture.getHeight() - 4; y += 4) for (int x = 4; x < t.picture.getWidth() / 8; x += 4) {
                int c = t.picture.getPixel(x, y);
                brightest = Math.max(brightest, Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c))));
            }
            String line = String.format(Locale.ROOT, "played, clip %d: beside the picture the brightest point is %d of 255; %s", t.cut + 1, brightest, t.told);
            h.look.info(line);
            if (brightest > 15) wrong.add("THE FILM SHOWS IN THE BARS: " + line);
        }
        if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
    }

    private static void heldPicture(StateWalkMaskHand h, StateWalkEditHand e, Bitmap[] seen, String[] has, Way way) throws Exception {
        for (int k = 1; k < seen.length; k++) {
            double apart = way.off(seen[k], seen[k - 1]);
            h.look.info(String.format(Locale.ROOT, "at rest clip %d (%s) and clip %d (%s) lie %.1f times the limit apart", k, has[k - 1], k + 1, has[k], apart));
            if (apart < 2) throw new AssertionError("NOT TRIED: clips " + k + " and " + (k + 1) + " look alike at rest");
        }
        View play = h.a.findViewById(R.id.btn_play_pause);
        h.letGo();
        h.playhead(0);
        Look.sleep(3000);
        Rect on = Look.placeNow((View) Look.get(h.a, "overlayLayer"));
        RectF canvas = (RectF) Look.call(h.a, "computeCanvasRect");
        FaditorPlayerManager m = (FaditorPlayerManager) Look.get(h.a, "playerManager");
        ExoPlayer player = StateWalkLookPlayTest.exo(m);
        Object preview = Look.get(h.a, "fxLivePreview");
        Surface screen = (Surface) Look.get(preview, "inputSurface");
        if (screen == null || Look.get(preview, "routedPlayer") != player) throw new AssertionError("NOT TRIED: the film does not come to the screen through the looks' picture");

        HandlerThread eats = new HandlerThread("walk-nobody-sees");
        eats.start();
        ImageReader away = ImageReader.newInstance(StateWalkMaskHand.W, StateWalkMaskHand.H, ImageFormat.PRIVATE, 3);
        away.setOnImageAvailableListener(r -> { try (Image i = r.acquireLatestImage()) { } }, new Handler(eats.getLooper()));
        List<Taken> taken = new ArrayList<>();
        try {
            Look.main(play::performClick);
            for (int cut = 1; cut < seen.length; cut++) {
                long at = e.s.timeline().getClipStartMs(cut);
                waitFor(h, e, at - 500);
                Look.main(() -> player.setVideoSurface(away.getSurface()));
                try {
                    for (int after : new int[]{200, 500, 800}) {
                        waitFor(h, e, at + after);
                        taken.add(take(h, e, on, canvas, cut, true));
                    }
                } finally {
                    Look.main(() -> player.setVideoSurface(screen));
                }
                Taken t = take(h, e, on, canvas, cut, false);
                while (like(t.picture, seen, way) != cut && StateWalkLookPlayTest.player(h, e).at < at + 3300) {
                    Look.sleep(100);
                    t = take(h, e, on, canvas, cut, false);
                }
                taken.add(t);
            }
        } finally {
            Look.main(() -> { if (m.isPlaying()) play.performClick(); });
            Look.main(() -> player.setVideoSurface(screen));
            away.close();
            eats.quitSafely();
        }

        List<String> wrong = new ArrayList<>();
        int[] tried = new int[seen.length];
        for (int i = 0; i < taken.size(); i++) {
            Taken t = taken.get(i);
            h.save(t.picture, "3-held-picture-" + i);
            // A held picture is the old clip's by how it was made; nothing of the new one came to the screen.
            int want = t.held ? t.cut - 1 : t.cut, is = like(t.picture, seen, way);
            String line = String.format(Locale.ROOT, "cut %d, %s: the picture is %s, due is clip %d's (%s), %.1f times the limit off; %s", t.cut, t.held ? "the old one held" : "given back",
                    is < 0 ? "like no clip's" : "like clip " + (is + 1) + "'s (" + has[is] + ")", want + 1, has[want], way.off(t.picture, seen[want]), t.told);
            h.look.info(line);
            if (t.held && t.editorIsOver) tried[t.cut]++;
            if (is != want) wrong.add((t.held ? is == t.cut ? "MIXED: " : "NOT ITS OWN: " : "THE NEW CLIP NEVER CAME AS IT IS: ") + line);
        }
        for (int cut = 1; cut < seen.length; cut++) if (tried[cut] == 0) wrong.add("NOT TRIED: at cut " + cut + " the old picture never stood with the editor in the new clip");
        if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
    }
}
