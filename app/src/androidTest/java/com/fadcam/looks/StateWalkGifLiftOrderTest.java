package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STATE walk, a GIF lifted to a layer in a project of the old layer order (STU-giflift): what is seen is what the finished film shows, and no
 * other layer comes to lie before or behind another one by it.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifLiftOrderTest extends StateWalkGifLiftHand {
    /**
     * In a project of the old layer order, with an effect that changes all under it over the GIF: whichever of the two lies over the other
     * once it is lifted, paused and in the finished film it is the same, and the effect still changes the film.
     */
    @Test public void inTheOldOrderUnderAnEffectTheFilmIsThePreview() throws Exception {
        with("walk-gif-keeps-order", 320, 180, 3, 400, () -> {
            Look.main(() -> {
                h.project().setTrueLayerOrder(false);
                com.fadcam.ui.faditor.model.AdjustmentLayer l = new com.fadcam.ui.faditor.model.AdjustmentLayer();
                l.setLayerId("effect");
                l.setStartMs(0);
                l.setDurationMs(3000);
                l.getFx().add("invert");
                timeline().addAdjustmentLayer(l);
                timeline().getOrCreateTrackFlags("effect").zIndex = 5;
            });
            Look.call(h.a, "syncTimelineOverlays");
            Look.sleep(1500);
            arrow();
            for (int i = 0; i < 60 && timeline().getSpriteOverlays().isEmpty(); i++) Look.sleep(500);
            Look.sleep(3000);
            drawerAway();
            h.look.step("lifted", () -> is(1, 0, 1));
            long[] at = {300, 600, 1000};
            android.graphics.Bitmap[] seen = h.previews("under-an-effect", at);
            h.look.step("the-effect-changes-the-film", () -> {
                for (int i = 0; i < at.length; i++) {
                    int film = seen[i].getPixel(seen[i].getWidth() / 10, seen[i].getHeight() / 2);
                    int gif = seen[i].getPixel(Math.round(seen[i].getWidth() * com.fadcam.ui.faditor.compositor.OverlayVideoPreviewView.DEFAULT_X),
                            Math.round(seen[i].getHeight() * com.fadcam.ui.faditor.compositor.OverlayVideoPreviewView.DEFAULT_Y));
                    h.look.info("at " + at[i] + " ms the film is #" + Integer.toHexString(film) + ", the GIF #" + Integer.toHexString(gif));
                    if ((film >> 8 & 255) < 130) throw new AssertionError("at " + at[i] + " ms the effect does not change the film: #" + Integer.toHexString(film));
                }
            });
            h.look.step("finished-film", () -> {
                StateWalkGifLiftTest.lateEnough(h, at);
                h.filmIsThePreview(h.export(), "under-an-effect", at, seen);
            });
        });
    }

    /**
     * In the old layer order, with a small film in a row above the GIF's and a title in a row below it, which that order draws before the small
     * film: the second GIF is lifted into a row that has a sprite, and the title is still seen. One Undo brings every row back.
     */
    @Test public void inTheOldOrderATitleStaysBeforeTheOtherSmallFilm() throws Exception {
        with("walk-gif-keeps-title", 320, 180, 3, 400, () -> {
            File other = StateWalkGifLiftTest.gif("walk-gif-keeps-title-b", 320, 180, 3, 400);
            putIn(other, 3);
            other.deleteOnExit();   // the project plays this very file
            arrow();
            for (int i = 0; i < 60 && timeline().getSpriteOverlays().isEmpty(); i++) Look.sleep(500);
            Look.sleep(3000);
            drawerAway();
            Clip small = StateWalkShapeHand.clip('B', 3000);
            Look.main(() -> {
                h.project().setTrueLayerOrder(false);
                small.setAudioMuted(true);
                small.setLayerId("text");
                small.setOverlayStartMs(0);
                KeyframeSet place = new KeyframeSet();
                place.getOrCreate(KeyframeSet.X).put(0, 0.3f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
                place.getOrCreate(KeyframeSet.Y).put(0, 0.65f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
                place.getOrCreate(KeyframeSet.SCALE).put(0, 0.45f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
                small.setOverlayTransform(place);
                timeline().addOverlayClip(small);
                com.fadcam.ui.faditor.model.TextOverlayItem title = new com.fadcam.ui.faditor.model.TextOverlayItem("HH", android.graphics.Color.WHITE, 0.3f, 0.65f, 0.15f, 0f);
                title.setName("title");
                title.setLayerId(timeline().createLayerTrack(com.fadcam.ui.faditor.layers.TrackKind.LAYER, "low"));
                title.setTimeRange(0, 3000);
                timeline().addTextOverlay(title);
            });
            Look.call(h.a, "saveProjectNow");
            Look.sleep(2000);
            h.leaveAndReopen();
            Look.sleep(3000);
            h.look.step("title-stays", () -> {
                is(2, 1, 1);
                String was = rows();
                int seen = white(600, "before"), steps = h.steps();
                if (seen < 100) throw new AssertionError("the title is not seen to begin with: " + seen);
                h.letGo();
                arrow();
                for (int i = 0; i < 60 && timeline().getSpriteOverlays().size() < 2; i++) Look.sleep(500);
                Look.sleep(3000);
                drawerAway();
                is(1, 1, 2);
                int now = white(600, "lifted");
                if (now < seen * 0.8) throw new AssertionError("the title went behind the small film: " + now + " white points, " + seen + " before");
                long[] at = {600};
                StateWalkGifLiftTest.lateEnough(h, at);
                h.filmIsThePreview(h.export(), "title-stays", at, h.previews("title-stays", at));
                h.letGo();
                h.undoTo(steps);
                Look.sleep(2000);
                is(2, 1, 1);
                if (!was.equals(rows())) throw new AssertionError("after Undo the rows are " + rows() + "they were " + was);
                now = white(600, "undone");
                if (now < seen * 0.8) throw new AssertionError("after Undo the title is not seen: " + now);
            });
        });
    }
}
