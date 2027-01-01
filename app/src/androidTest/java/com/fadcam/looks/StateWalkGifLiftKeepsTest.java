package com.fadcam.looks;

import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.List;
import java.util.function.Consumer;

/**
 * STATE walk, what a GIF lifted to a layer may not lose (STU-giflift): what a sprite can not carry keeps it a film, and the person is told;
 * its moves and its speed go along; nothing half done is left when the clip or the project went away meanwhile. The change that is tested for
 * is set on the clip itself, the lift is the Move drawer's arrow.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifLiftKeepsTest {
    private StateWalkMaskHand h;
    private StateWalkFilmHand f;
    private File assets;

    private interface Walk { void go() throws Exception; }

    private Timeline timeline() { return h.project().getTimeline(); }

    private String told() {
        Timeline t = timeline();
        return t.getClipCount() + " clips, " + t.getOverlayClips().size() + " film layers, " + t.getSpriteOverlays().size() + " sprites";
    }

    private void is(int clips, int films, int sprites) {
        h.look.info(told());
        Timeline t = timeline();
        if (t.getClipCount() != clips || t.getOverlayClips().size() != films || t.getSpriteOverlays().size() != sprites) throw new AssertionError(told());
    }

    private int sheets() {
        File[] all = assets.listFiles((d, n) -> n.startsWith("sheet-"));
        return all == null ? 0 : all.length;
    }

    private void putIn(File gif, int clips) {
        h.playhead(0);
        Look.sleep(800);
        Look.call(h.a, "onImageAssetPicked", Uri.fromFile(gif));
        for (int i = 0; i < 240 && timeline().getClipCount() < clips; i++) Look.sleep(500);
        if (timeline().getClipCount() != clips) throw new AssertionError("the GIF is not on the track: " + told());
        Look.sleep(3000);
    }

    private void arrow() {
        f.tapClip(0, 1500);
        h.press(h.a.findViewById(R.id.tool_move));
        Look.sleep(1000);
        h.look.tap(h.a.findViewById(R.id.move_layer_up));
    }

    private void drawerAway() {
        boolean[] up = {false};
        Look.main(() -> { View v = h.a.findViewById(R.id.move_layer_up); up[0] = v != null && v.isShown(); });
        if (up[0]) Look.back();
        Look.sleep(1500);
    }

    /** A project of one film with the GIF put in before it. */
    private void with(String group, int w, int high, int pictures, int ms, Walk walk) throws Exception {
        File gif = StateWalkGifLiftTest.gif(group, w, high, pictures, ms);
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            h.open(StateWalkShapeHand.films(group, "B4000"));
            putIn(gif, 2);
            assets = new File(timeline().getClip(0).getGif().getPath()).getParentFile();
            walk.go();
            h.end();
        } finally { gif.delete(); }
    }

    /** It stays a film on its layer, with the note, in one step, and no sheet is left. */
    private void staysAFilm(String group, int w, int high, int pictures, int note, Consumer<Clip> change) throws Exception {
        with(group, w, high, pictures, 100, () -> h.look.step("stays-a-film", () -> {
            Clip clip = timeline().getClip(0);
            Look.main(() -> change.accept(clip));
            int steps = h.steps();
            arrow();
            h.look.want(h.a.getString(note), 40000);
            h.look.shot("told");
            is(1, 1, 0);
            if (timeline().getOverlayClips().get(0) != clip) throw new AssertionError("another clip lies on the layer");
            if (h.steps() != steps + 1) throw new AssertionError((h.steps() - steps) + " steps");
            if (sheets() != 0) throw new AssertionError(sheets() + " sheets are left");
        }));
    }

    @Test public void turnedOverItStaysAFilm() throws Exception {
        staysAFilm("walk-gif-keeps-flip", 320, 180, 3, R.string.gif_lift_stays, c -> c.setFlipHorizontal(true));
    }

    @Test public void withoutItsFileItStaysAFilm() throws Exception {
        staysAFilm("walk-gif-keeps-file", 320, 180, 3, R.string.gif_lift_stays, c -> {
            if (!new File(c.getGif().getPath()).delete()) throw new AssertionError("the GIF's file is not there");
        });
    }

    /** 66 pictures of 640 x 360 fit on a sheet, 70 do not. */
    @Test public void tooBigForASheetItStaysAFilm() throws Exception {
        staysAFilm("walk-gif-keeps-big", 640, 360, 70, R.string.gif_lift_too_big, c -> { });
    }

    /** Twice as fast, trimmed at its beginning, and it moves: the sprite does the same at the same times. */
    @Test public void itsMovesAndSpeedGoAlong() throws Exception {
        with("walk-gif-keeps-moves", 320, 180, 3, 400, () -> h.look.step("moves", () -> {
            Clip clip = timeline().getClip(0);
            Look.main(() -> {
                clip.setSpeedMultiplier(2f);
                clip.setInPointMs(400);
                KeyframeSet k = new KeyframeSet();
                k.getOrCreate(KeyframeSet.X).put(100, 0.2f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
                k.getOrCreate(KeyframeSet.X).put(900, 0.8f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
                k.getOrCreate(KeyframeSet.SCALE).put(0, 0.5f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
                clip.setOverlayTransform(k);
            });
            long lasts = clip.getTrimmedDurationMs();
            arrow();
            for (int i = 0; i < 60 && timeline().getSpriteOverlays().isEmpty(); i++) Look.sleep(500);
            is(1, 0, 1);
            SpriteOverlayItem s = timeline().getSpriteOverlays().get(0);
            long from = s.getStartMs();
            if (Math.abs(s.getEndMs() - from - lasts) > 2) throw new AssertionError("it lasts " + (s.getEndMs() - from) + ", the clip lasted " + lasts);
            for (long t : new long[]{100, 300, 500, 900}) {
                float x = s.animatedCenterX(from + t), due = clip.getOverlayTransform().valueAt(KeyframeSet.X, from + t, -1f);
                h.look.info("at " + t + " ms its middle is at " + x + ", due " + due);
                if (Math.abs(x - due) > 0.002f) throw new AssertionError("at " + t + " ms at " + x + ", due " + due);
                int cell = com.fadcam.ui.faditor.sprite.SpriteFrameResolver.resolveCellAt(h.project().getSpriteSheets().get(0), s, from + t);
                int want = (int) ((400 + 2 * t) / 400 % 3);
                if (cell != want) throw new AssertionError("at " + t + " ms picture " + cell + ", due " + want);
            }
            if (Math.abs(s.animatedSizeFraction(from) - 0.5f) > 0.01f) throw new AssertionError("its height is " + s.animatedSizeFraction(from));
            drawerAway();
            h.look.shot("moves");
        }));
    }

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
            long[] at = {200, 600, 1000};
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
            h.look.step("finished-film", () -> h.filmIsThePreview(h.export(), "under-an-effect", at, seen));
        });
    }

    /** A lane holds one sprite: the second GIF gets its own, just above. */
    @Test public void aSecondOneGetsItsOwnLaneAbove() throws Exception {
        with("walk-gif-keeps-two", 320, 180, 3, 400, () -> h.look.step("two", () -> {
            File other = StateWalkGifLiftTest.gif("walk-gif-keeps-two-b", 320, 180, 3, 400);
            putIn(other, 3);
            other.delete();
            arrow();
            for (int i = 0; i < 60 && timeline().getSpriteOverlays().isEmpty(); i++) Look.sleep(500);
            is(2, 0, 1);
            Look.sleep(3000);
            drawerAway();
            h.letGo();
            arrow();
            for (int i = 0; i < 60 && timeline().getSpriteOverlays().size() < 2; i++) Look.sleep(500);
            is(1, 0, 2);
            Look.sleep(3000);
            drawerAway();
            h.look.shot("two");
            List<SpriteOverlayItem> s = timeline().getSpriteOverlays();
            int a = row(s.get(0)), b = row(s.get(1));
            h.look.info("the first lies in row " + a + " (" + s.get(0).getLayerId() + "), the second in row " + b + " (" + s.get(1).getLayerId() + ")");
            if (b != a - 1) throw new AssertionError("rows " + a + " and " + b);
        }));
    }

    private int row(SpriteOverlayItem s) {
        List<com.fadcam.ui.faditor.layers.Track> band = timeline().getVisualBand();
        for (int i = 0; i < band.size(); i++) for (com.fadcam.ui.faditor.layers.TimedItem it : band.get(i).getItems()) if (s.getId().equals(it.getId())) return i;
        return -1;
    }

    /** The clip changes while the card is up: nothing is dropped. Then the project is closed in a second try: no sheet is left. */
    @Test public void nothingHalfDoneWhenItGoesAway() throws Exception {
        with("walk-gif-keeps-gone", 400, 225, 150, 40, () -> h.look.step("gone", () -> {
            Clip clip = timeline().getClip(0);
            int steps = h.steps();
            arrow();
            h.look.want(h.a.getString(R.string.gif_film_making), 8000);
            Look.main(() -> clip.setRotationDegrees(90));
            Look.sleep(20000);
            is(2, 0, 0);
            if (h.steps() != steps) throw new AssertionError((h.steps() - steps) + " steps");
            if (sheets() != 0) throw new AssertionError(sheets() + " sheets are left");
            Look.main(() -> clip.setRotationDegrees(0));
            drawerAway();
            arrow();
            h.look.want(h.a.getString(R.string.gif_film_making), 8000);
            Look.main(() -> h.a.finish());
            Look.sleep(20000);
            if (sheets() != 0) throw new AssertionError(sheets() + " sheets are left in the closed project");
        }));
    }
}