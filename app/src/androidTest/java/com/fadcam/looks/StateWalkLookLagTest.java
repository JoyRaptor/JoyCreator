package com.fadcam.looks;

import android.graphics.Bitmap;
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
import com.fadcam.ui.faditor.player.FaditorPlayerManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STATE walk, the look goes with the picture (STU-looklag). While the film plays, the picture on the screen is behind the player: a little on
 * a quick phone, seconds on a slow one. Over a cut the look went with the player, so the old clip's last picture stood under the new one's
 * look. StateWalkLookPlayTest meets that now and then and counts it; here it is made sure.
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
            w.step("3-held-picture", () -> heldPicture(w.h, w.e, looks[1]));
            w.h.end();
        }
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

    private static void heldPicture(StateWalkMaskHand h, StateWalkEditHand e, Bitmap[] seen) throws Exception {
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
                char due = cut % 2 == 0 ? 'A' : 'B';
                Taken t = take(h, e, on, canvas, cut, false);
                while (new StateWalkLookPlayTest.Shown(t.picture).film != due && StateWalkLookPlayTest.player(h, e).at < at + 3300) {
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
            StateWalkLookPlayTest.Shown shows = new StateWalkLookPlayTest.Shown(t.picture);
            int is = 0;
            for (int k = 1; k < seen.length; k++) if (StateWalkLookHand.apart(t.picture, seen[k], StateWalkLookHand.CLEAR) < StateWalkLookHand.apart(t.picture, seen[is], StateWalkLookHand.CLEAR)) is = k;
            double off = StateWalkLookHand.apart(t.picture, seen[is], StateWalkLookHand.CLEAR);
            boolean old = shows.film == ((t.cut - 1) % 2 == 0 ? 'A' : 'B');
            int want = old ? t.cut - 1 : t.cut;
            String line = String.format(Locale.ROOT, "cut %d, %s: film %c frame %d under clip %d's look %s (%.1f of 255 off), due clip %d's; %s", t.cut, t.held ? "picture held" : "given back",
                    shows.film, shows.frame, is + 1, StateWalkLookHand.LOOKS[is], off, want + 1, t.told);
            h.look.info(line);
            if (t.held && old && t.editorIsOver) tried[t.cut]++;
            if (off > StateWalkLookHand.NEAR) wrong.add("NO LOOK KNOWN: " + line);
            else if (is != want) wrong.add("MIXED: " + line);
            if (!t.held && old) wrong.add("THE NEW CLIP NEVER CAME: " + line);
        }
        for (int cut = 1; cut < seen.length; cut++) if (tried[cut] == 0) wrong.add("NOT TRIED: at cut " + cut + " the old picture never stood with the editor in the new clip");
        if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
    }
}
