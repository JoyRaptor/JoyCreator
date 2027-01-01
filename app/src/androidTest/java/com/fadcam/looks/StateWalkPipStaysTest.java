package com.fadcam.looks;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.fx.FxGradeMigration;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * STATE walk (STU-pipstays): a small film over a blue one is seen only while it is due, also when its first picture comes after its end:
 * played past, and the playhead put into it and out again at once. It stayed on the preview until something was touched. The film underneath has
 * an effect card, so the GL preview runs and takes the small film's player. The exported film must not have it there either.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPipStaysTest {
    /** So short that no player has a picture of it in time. */
    private static final long LONG = 5000, FROM = 1000, TO = 1250;
    /** Played to its end before that picture comes: while it still played, the next moment took the small film away again. */
    private static final long SOON = 1600;

    private static FaditorProject project(String name, long ms, boolean small) throws Exception {
        FaditorProject p = StateWalkMaskHand.film(name, ms);
        Clip under = p.getTimeline().getClip(0);
        under.getEffectStack().setSaturation(0.7f);
        if (!FxGradeMigration.migrate(under.getEffectStack(), under.getOrCreateFx())) throw new AssertionError("no card was made");
        if (!small) return p;
        Clip c = StateWalkShapeHand.clip('A', (int) (TO - FROM));
        c.setAudioMuted(true);
        c.setLayerId("small");
        c.setOverlayStartMs(FROM);
        KeyframeSet at = new KeyframeSet();
        at.getOrCreate(KeyframeSet.X).put(FROM, 0.5f, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.Y).put(FROM, 0.5f, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.SCALE).put(FROM, 0.5f, Easing.LINEAR);
        c.setOverlayTransform(at);
        p.getTimeline().addOverlayClip(c);
        p.getTimeline().getOrCreateTrackFlags("small").zIndex = 3;
        return p;
    }

    private interface Does { void run() throws Exception; }

    /**
     * The project opened anew, this done, and the preview once all has come to rest, 10 s after the small film's player had its first
     * picture. That one must come when the small film is over, or nothing was tried.
     */
    private static void isGone(StateWalkMaskHand h, String name, long ms, Bitmap bare, Does does) throws Exception {
        h.open(project("pip stays " + name, ms, true));
        h.letGo();
        h.playhead(0);
        View layer = (View) Look.get(h.a, "overlayVideoLayer");
        if ((Boolean) Look.get(layer, "ownDrawn")) throw new AssertionError("NOT TRIED: the player had a picture before anything was done");
        AtomicLong came = new AtomicLong(-1);
        AtomicBoolean end = new AtomicBoolean();
        Thread eye = new Thread(() -> {
            while (!end.get() && came.get() < 0) {
                if ((Boolean) Look.get(layer, "ownDrawn") || (Boolean) Look.get(layer, "fxRouted")) came.set((Long) Look.get(layer, "currentTimeMs"));
                Look.sleep(1);
            }
        });
        eye.start();
        try {
            does.run();
            for (int i = 0; i < 300 && came.get() < 0; i++) Look.sleep(100);
        } finally {
            end.set(true);
            eye.join(5000);
        }
        Look.sleep(10_000);
        long now = (Long) Look.get(layer, "currentTimeMs");
        h.look.info(name + ": the player's first picture came with the playhead at " + came.get() + " ms, it rests at " + now);
        if (now <= TO || came.get() != now) throw new AssertionError("NOT TRIED: the picture came before the playhead rested");
        Bitmap is = h.glance();
        h.save(is, name);
        h.playhead(now - 200);
        Bitmap touched = h.glance();
        h.save(touched, name + "-playhead-moved");
        h.look.info(name + ": once the playhead is moved it differs on " + StateWalkMaskHand.off(touched, bare));
        h.same(name, is, bare);
    }

    /**
     * Nothing plays: the playhead is put into a small film, past it, and into it again, one place at a time. It is seen both times, and
     * where it should be as it slides, not where it was a step before: the same as when the preview is planned once more.
     */
    @Test public void steppedIntoAgainItIsThere() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-again")) {
            new StateWalkEditHand(h).s.ownFilms();
            h.open(project("pip again bare", LONG, false));
            Bitmap bare = h.preview(4000, "bare");
            FaditorProject p = project("pip again", LONG, true);
            Clip c = p.getTimeline().getOverlayClips().get(0);
            c.setOutPointMs(2000);
            c.getOverlayTransform().getOrCreate(KeyframeSet.X).put(FROM, 0.3f, Easing.LINEAR);
            c.getOverlayTransform().getOrCreate(KeyframeSet.X).put(3000, 0.7f, Easing.LINEAR);
            h.open(p);
            long[] at = {1200, 4000, 1200, 2600};
            for (int i = 0; i < at.length; i++) {
                long ms = at[i];
                String name = "step-" + (i + 1) + "-to-" + ms;
                h.look.step(name, () -> {
                    Bitmap is = h.preview(ms, name);
                    Look.call(h.a, "syncAdjustmentPreview", ms);
                    Look.sleep(2500);
                    Bitmap again = h.glance();
                    h.save(again, name + "-planned-again");
                    double there = StateWalkMaskHand.off(is, bare), then = StateWalkMaskHand.off(again, bare);
                    h.look.info(name + ": it covers " + there + ", planned again " + then + "; the two differ on " + StateWalkMaskHand.off(is, again));
                    if (ms == 4000 ? then > StateWalkMaskHand.SAME : then < 0.1) throw new AssertionError("NOT TRIED: planned again it covers " + then);
                    h.same(name, is, again);
                });
            }
            h.end();
        }
    }

    @Test public void itIsGoneAfterItsEnd() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-stays")) {
            new StateWalkEditHand(h).s.ownFilms();
            h.open(project("pip stays bare", LONG, false));
            Bitmap bare = h.preview(4000, "bare");
            h.look.step("played-past", () -> isGone(h, "played-past", SOON, bare, () -> {
                View play = h.a.findViewById(R.id.btn_play_pause);
                Look.main(play::performClick);
            }));
            h.look.step("stepped-over", () -> isGone(h, "stepped-over", LONG, bare, () -> {
                Look.call(h.a, "seekMarkerPosition", FROM + 100);
                Look.sleep(50);
                Look.call(h.a, "seekMarkerPosition", 4000L);
            }));
            h.look.step("there-while-due", () -> {
                double there = StateWalkMaskHand.off(h.preview(FROM + 100, "due"), bare);
                h.look.info("while it is due it covers " + there);
                if (there < 0.1) throw new AssertionError("it is not seen while it is due: " + there);
            });
            h.look.step("the-film-has-it-only-while-due", () -> {
                String film = h.export();
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
                    else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
                    for (long ms : new long[]{500, FROM + 100, TO + 150, 3000, LONG - 200}) {
                        Bitmap f = r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                        if (f == null) throw new AssertionError("no frame at " + ms);
                        f = Bitmap.createScaledBitmap(f.copy(Bitmap.Config.ARGB_8888, false), StateWalkMaskHand.W, StateWalkMaskHand.H, true);
                        h.save(f, "film-" + ms);
                        double off = StateWalkMaskHand.off(f, bare);
                        h.look.info("the film at " + ms + " ms is unlike the one without it on " + off);
                        boolean due = ms >= FROM && ms <= TO;
                        if (due ? off < 0.1 : off > StateWalkMaskHand.SAME) throw new AssertionError("the film at " + ms + " ms " + (due ? "has not got it: " : "has it, or something else: ") + off);
                    }
                } finally { r.release(); }
            });
            h.end();
        }
    }
}
