package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteFrameResolver;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.Map;

/**
 * STATE walk, a GIF on a layer of a project from before GIFs became sprites (STU-giflayer): opened, it moves where it lay, paused and in the
 * finished film, with the film showing round it; its time, place, moves and lane stay, and looking changes no byte of the project.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifLayerTest extends StateWalkGifLayerHand {
    /** Opened three times: it moves, nothing is to be undone, no byte of the project changes and no second sheet is made. */
    @Test public void itMovesAndLookingWritesNothing() throws Exception {
        opened("walk-gif-layer", onALayer(StateWalkGifLiftTest.gif("walk-gif-layer", 320, 180, 3, EACH)), p -> {}, p -> {
            byte[] first = saved(), folder = inFolder();
            h.look.info(folder == null ? "NOT COVERED: this device has no Joy Creator folder, so its copy of the project is not compared" : "the folder has a copy of the project");
            h.look.shot("opened");
            Bitmap[] seen = h.previews("opened", WHEN);
            h.look.step("one-sprite-no-step", () -> is("opened", 0, 1, 0));
            h.look.step("moves", () -> due("opened", seen, SEEN, true));
            h.look.step("finished-film", () -> {
                StateWalkGifLiftTest.lateEnough(h, WHEN);
                h.filmIsThePreview(h.export(), "opened", WHEN, seen);
            });
            h.look.step("on-disk-as-before", () -> {
                Map<String, Long> made = sheets();
                h.look.info("made: " + made);
                for (int visit = 2; visit < 4; visit++) {
                    h.leaveAndReopen();
                    Look.sleep(12000);
                    if (!Arrays.equals(first, saved())) throw new AssertionError("visit " + visit + " changed the project's file");
                    if (!Arrays.equals(folder, inFolder())) throw new AssertionError("visit " + visit + " changed the folder's copy");
                    if (!made.equals(sheets())) throw new AssertionError("visit " + visit + ": the sheets are " + sheets() + ", they were " + made);
                }
                if (made.size() != 1) throw new AssertionError(made.size() + " sheets were made");
                is("third visit", 0, 1, 0);
            });
        });
    }

    /** A GIF without see-through points moves as well, as large as it was. */
    @Test public void oneThatCoversItsPictureMovesToo() throws Exception {
        opened("walk-gif-layer-whole", onALayer(gif("walk-gif-layer-whole", 3)), p -> {}, p -> h.look.step("moves", () -> {
            is("opened", 0, 1, 0);
            due("opened", h.previews("opened", WHEN), COLOURS, false);
        }));
    }

    /** Trimmed, at twice the speed, moving, with a name, locked, and under a picture: all of it stays at its times and in its lane. */
    @Test public void whatWasSetStays() throws Exception {
        Clip c = onALayer(StateWalkGifLiftTest.gif("walk-gif-layer-set", 320, 180, 3, EACH));
        c.setInPointMs(400);
        c.setSpeedMultiplier(2f);
        c.setName("Mine");
        c.setLockedObject(true);
        KeyframeSet k = c.getOverlayTransform().copy();
        k.getOrCreate(KeyframeSet.X).put(0, 0.3f, Easing.LINEAR);
        k.getOrCreate(KeyframeSet.X).put(1600, 0.7f, Easing.LINEAR);
        c.setOverlayTransform(k);
        long lasts = c.getTrimmedDurationMs();
        opened("walk-gif-layer-set", c, p -> StateWalkMaskHand.picture(p, "top", StateWalkMaskHand.YELLOW, 0.5f, 0.5f, 0.1f, 5, 0, 4000), p -> h.look.step("kept", () -> {
            h.look.shot("opened");
            is("opened", 0, 1, 0);
            SpriteOverlayItem s = timeline().getSpriteOverlays().get(0);
            h.look.info("from " + s.getStartMs() + " to " + s.getEndMs() + " in lane " + s.getLayerId() + ", called " + s.getName() + ", locked " + s.isLocked());
            if (s.getStartMs() != FROM || Math.abs(s.getEndMs() - FROM - lasts) > 2) throw new AssertionError("it lies from " + s.getStartMs() + " to " + s.getEndMs() + ", due from " + FROM + " for " + lasts);
            if (!"gif".equals(s.getLayerId()) || timeline().getOrCreateTrackFlags("gif").zIndex != 3) throw new AssertionError("its lane is " + s.getLayerId());
            if (!"Mine".equals(s.getName()) || !s.isLocked()) throw new AssertionError("its name is " + s.getName() + ", locked " + s.isLocked());
            for (long t : new long[]{FROM + 100, FROM + 300, FROM + 700}) {
                float x = s.animatedCenterX(t), want = c.getOverlayTransform().valueAt(KeyframeSet.X, t, -1f);
                int cell = SpriteFrameResolver.resolveCellAt(h.project().getSpriteSheets().get(0), s, t), due = (int) ((400 + 2 * (t - FROM)) / EACH % 3);
                h.look.info("at " + t + " ms its middle is at " + x + ", due " + want + "; picture " + cell + ", due " + due);
                if (Math.abs(x - want) > 0.002f || cell != due) throw new AssertionError("at " + t + " ms at " + x + " with picture " + cell + ", due " + want + " with " + due);
            }
            if (apart(at(h.preview(FROM + 200, "under"), 0.5, 0.5), StateWalkMaskHand.YELLOW) >= 90) throw new AssertionError("the picture above it is not above it any more");
        }));
    }

    /** A change of the person's own is saved with the sprite in it; its Undo takes back that change and not the sprite. */
    @Test public void theNextChangeKeepsIt() throws Exception {
        opened("walk-gif-layer-saved", onALayer(StateWalkGifLiftTest.gif("walk-gif-layer-saved", 320, 180, 3, EACH)), p -> {}, p -> h.look.step("changed", () -> {
            is("opened", 0, 1, 0);
            f.split(3500, 0);
            is("changed", 0, 1, 1);
            h.undoTo(0);
            Look.sleep(3000);
            is("undone", 0, 1, 0);
            h.redoTo(1);
            Look.sleep(3000);
            h.leaveAndReopen();
            Look.sleep(8000);
            h.look.info("opened again: " + told());
            FaditorProject kept = new ProjectStorage(Look.app()).load(h.project().getId());
            if (kept.getTimeline().getSpriteOverlays().size() != 1 || !kept.getTimeline().getOverlayClips().isEmpty() || kept.getSpriteSheets().size() != 1) throw new AssertionError("it was saved without its sprite");
            due("opened again", h.previews("again", WHEN), SEEN, true);
            if (sheets().size() != 1) throw new AssertionError("the sheets are " + sheets());
        }));
    }
}
