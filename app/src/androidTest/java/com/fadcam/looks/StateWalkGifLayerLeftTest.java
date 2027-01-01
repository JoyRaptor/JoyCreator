package com.fadcam.looks;

import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.function.Consumer;

/**
 * STATE walk, a GIF on a layer of an older project ({@link StateWalkGifLayerTest}) that has something a sprite does not carry, or that would
 * have to be made smaller: it is left exactly as it was.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifLayerLeftTest extends StateWalkGifLayerHand {
    /** It is as it was: the same clip with the same GIF, no sheet, no step, and the file unchanged at the next visit too. */
    private void left(String group, File gif, Consumer<Clip> change, Walk before) throws Exception { left(group, gif, change, before, p -> {}); }

    /** @param also looked at on each visit */
    private void left(String group, File gif, Consumer<Clip> change, Walk before, Walk also) throws Exception {
        Clip c = onALayer(gif);
        change.accept(c);
        opened(group, c, before, p -> h.look.step("as-it-was", () -> {
            byte[] first = saved();
            h.look.shot("opened");
            for (int visit = 1; visit < 3; visit++) {
                is("visit " + visit, p.getTimeline().getOverlayClips().size(), 0, 0);
                Clip now = timeline().getOverlayClips().get(0);
                if (!now.isImageClip() || !Uri.fromFile(gif).equals(now.getSourceUri())) throw new AssertionError("it became " + now.getSourceUri());
                if (!sheets().isEmpty()) throw new AssertionError("sheets are left: " + sheets());
                if (!h.project().getSpriteSheets().isEmpty()) throw new AssertionError("the project got a sheet");
                if (!Arrays.equals(first, saved())) throw new AssertionError("visit " + visit + " changed the project's file");
                also.go(p);
                if (visit == 1) {
                    h.leaveAndReopen();
                    Look.sleep(12000);
                }
            }
        }));
    }

    /** Turned over: a sprite is not known to carry that. */
    @Test public void whatASpriteCannotCarryIsLeft() throws Exception {
        left("walk-gif-layer-flip", StateWalkGifLiftTest.gif("walk-gif-layer-flip", 320, 180, 3, EACH), c -> c.setFlipHorizontal(true), p -> {});
    }

    /** 66 pictures of 640 x 360 fit on a sheet; 70 would only fit made smaller, and at opening nothing is ever made smaller. */
    @Test public void oneThatWouldHaveToShrinkIsLeft() throws Exception {
        left("walk-gif-layer-big", StateWalkGifLiftTest.gif("walk-gif-layer-big", 640, 360, 70, 100), c -> {}, p -> {});
    }

    /** No sheet can be written into the project (a file stands where its folder should be, as a full phone would refuse it). */
    @Test public void whenNoSheetCanBeWrittenItIsLeft() throws Exception {
        left("walk-gif-layer-full", StateWalkGifLiftTest.gif("walk-gif-layer-full", 320, 180, 3, EACH), c -> {}, p -> {
            File dir = new ProjectStorage(Look.app()).projectDir(p.getId());
            if (!dir.isDirectory() && !dir.mkdirs()) throw new AssertionError("no folder for the project");
            Files.write(new File(dir, "assets").toPath(), new byte[]{1});
        });
    }

    /** In the old layer order small films and sprites lie at different heights: a picture over the GIF stays over it, whether the GIF moves or not. */
    @Test public void inTheOldOrderWhatLiesOverItStaysOverIt() throws Exception {
        opened("walk-gif-layer-order", onALayer(StateWalkGifLiftTest.gif("walk-gif-layer-order", 320, 180, 3, EACH)), p -> {
            p.setTrueLayerOrder(false);
            StateWalkMaskHand.picture(p, "top", StateWalkMaskHand.YELLOW, 0.5f, 0.5f, 0.1f, 5, 0, 4000);
        }, p -> h.look.step("order", () -> {
            h.look.info("opened: " + told());
            for (long t : WHEN) {
                int is = at(h.preview(t, "order"), 0.5, 0.5);
                h.look.info("at " + t + " ms in the middle #" + Integer.toHexString(is));
                if (apart(is, StateWalkMaskHand.YELLOW) >= 90) throw new AssertionError("at " + t + " ms the picture over the GIF is covered");
            }
        }));
    }

    /** An effect over the GIF changed it before, in the old order too, and still does, whether the GIF moves or not. */
    @Test public void inTheOldOrderAnEffectOverItStillChangesIt() throws Exception {
        opened("walk-gif-layer-effect", onALayer(StateWalkGifLiftTest.gif("walk-gif-layer-effect", 320, 180, 3, EACH)), p -> {
            p.setTrueLayerOrder(false);
            p.getTimeline().addAdjustmentLayer(invert(0, 4000));
            p.getTimeline().getOrCreateTrackFlags("effect").zIndex = 5;
        }, p -> h.look.step("effect", () -> {
            h.look.info("opened: " + told());
            for (long t : WHEN) {
                int is = at(h.preview(t, "effect"), 0.5, 0.5);
                h.look.info("at " + t + " ms in the middle #" + Integer.toHexString(is));
                for (int plain : SEEN) if (apart(is, plain) < 90) throw new AssertionError("at " + t + " ms the effect does not change the GIF");
            }
        }));
    }

    /**
     * In the true order, a picture under an effect, both away from the GIF: the old order, which the GIF holds the whole film in today, draws that
     * picture over the effect, the true one under it. Opening must not change them, so the GIF stays as it is.
     */
    @Test public void whenOtherLayersWouldChangePlacesItIsLeft() throws Exception {
        left("walk-gif-layer-others", StateWalkGifLiftTest.gif("walk-gif-layer-others", 320, 180, 3, EACH), c -> {}, p -> {
            StateWalkMaskHand.picture(p, "under", StateWalkMaskHand.YELLOW, 0.1f, 0.85f, 0.1f, 1, 0, 4000);
            p.getTimeline().addAdjustmentLayer(invert(0, 4000));
            p.getTimeline().getOrCreateTrackFlags("effect").zIndex = 2;
        }, p -> {
            int is = at(h.preview(FROM + 200, "others"), 0.1, 0.85);
            h.look.info("the picture under the effect is #" + Integer.toHexString(is));
            if (apart(is, StateWalkMaskHand.YELLOW) >= 90) throw new AssertionError("the picture under the effect is not drawn as the old order does: #" + Integer.toHexString(is));
        });
    }

    /** In the old order, another small film over the GIF at the same time: a sprite would come to lie over it, so the GIF stays as it is. */
    @Test public void inTheOldOrderUnderAnotherSmallFilmItIsLeft() throws Exception {
        left("walk-gif-layer-two", StateWalkGifLiftTest.gif("walk-gif-layer-two", 320, 180, 3, EACH), c -> {}, p -> {
            p.setTrueLayerOrder(false);
            p.getTimeline().addOverlayClip(small());
            p.getTimeline().getOrCreateTrackFlags("video").zIndex = 5;
        });
    }

    private static Clip small() throws Exception {
        Clip c = StateWalkShapeHand.clip('B', 3000);
        c.setAudioMuted(true);
        c.setLayerId("video");
        c.setOverlayStartMs(0);
        KeyframeSet place = new KeyframeSet();
        place.getOrCreate(KeyframeSet.X).put(0, 0.5f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.Y).put(0, 0.5f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.SCALE).put(0, 0.3f, Easing.LINEAR);
        c.setOverlayTransform(place);
        return c;
    }

    private static AdjustmentLayer invert(long from, long lasts) {
        AdjustmentLayer l = new AdjustmentLayer();
        l.setLayerId("effect");
        l.setStartMs(from);
        l.setDurationMs(lasts);
        l.getFx().add("invert");
        return l;
    }
}
