package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * STATE walk, a GIF on the film's track of a project from before GIFs became films ({@link StateWalkGifOpenedTest}): what was set on the clip
 * stays, and one that cannot move is left as it is.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifOpenedKeepsTest extends StateWalkGifOpenedHand {
    /** Turned over, half as long, at twice the speed, with a fade, a crop and a name: all that stays, and so does its length. */
    @Test public void whatWasSetStays() throws Exception {
        Clip c = asBefore(gif("walk-gif-opened-set", 3));
        c.setFlipHorizontal(true);
        c.setInPointMs(1000);
        c.setSpeedMultiplier(2f);
        c.setMasterFadeInMs(300);
        c.setName("Mine");
        c.setCustomCropBounds(0.1f, 0.1f, 0.9f, 0.9f);
        with("walk-gif-opened-set", c, p -> h.look.step("kept", () -> {
            Clip is = h.project().getTimeline().getClip(0);
            sameButItsFilm(c.getId());
            h.look.info("it is " + (is.isImageClip() ? "a picture" : "a film") + " of " + is.getVisualDurationMs() + " ms, it was " + c.getVisualDurationMs() + " ms");
            if (Math.abs(is.getVisualDurationMs() - c.getVisualDurationMs()) > 2) throw new AssertionError("it lasts " + is.getVisualDurationMs());
            if (is.isImageClip()) throw new AssertionError("it still is a still picture");
        }));
    }

    /** With its sight keyed and a picture that goes along with it: the keys stay at their times and the picture stays its own, whether it moves or not. */
    @Test public void keysAndWhatHangsOnItStay() throws Exception {
        Clip c = asBefore(gif("walk-gif-opened-keys", 3));
        c.addOrUpdateOpacityKeyframe(0, 1f);
        c.addOrUpdateOpacityKeyframe(1200, 0.4f);
        with("walk-gif-opened-keys", c, p -> StateWalkMaskHand.picture(p, "rider", StateWalkMaskHand.YELLOW, 0.12f, 0.5f, 0.14f, 1, 500, 2500).setHostAnchor(c.getId(), 500),
                p -> h.look.step("kept", () -> {
                    Clip is = h.project().getTimeline().getClip(0);
                    h.look.info("it is " + (is.isImageClip() ? "a picture" : "a film") + " with " + is.getOpacityKeyframes().size() + " keys");
                    sameButItsFilm(c.getId());
                    if (is.getOpacityKeyframes().size() != 2) throw new AssertionError("it has " + is.getOpacityKeyframes().size() + " keys");
                    com.fadcam.ui.faditor.model.TextOverlayItem rider = h.item("rider");
                    if (!c.getId().equals(rider.getHostClipId()) || rider.getStartMs() != 500 || rider.getEndMs() != 2500) throw new AssertionError("the picture on it: host " + rider.getHostClipId() + ", " + rider.getStartMs() + " to " + rider.getEndMs());
                }));
    }

    /** No film can be written into the project (here a file stands where its folder should be, as a full phone would refuse it): it stands still as it did, and nothing is changed. */
    @Test public void whenNoFilmCanBeWrittenItStaysAsItWas() throws Exception {
        with("walk-gif-opened-full", asBefore(gif("walk-gif-opened-full", 3)), p -> {
            File dir = new ProjectStorage(Look.app()).projectDir(p.getId());
            if (!dir.isDirectory() && !dir.mkdirs()) throw new AssertionError("no folder for the project");
            Files.write(new File(dir, "assets").toPath(), new byte[]{1});
        }, p -> h.look.step("as-it-was", () -> {
            byte[] first = saved();
            h.look.shot("open");
            Clip is = h.project().getTimeline().getClip(0);
            if (!is.isImageClip() || !p.getTimeline().getClip(0).getSourceUri().equals(is.getSourceUri())) throw new AssertionError("it became " + is.getSourceUri());
            h.leaveAndReopen();
            Look.sleep(8000);
            if (!Arrays.equals(first, saved())) throw new AssertionError("the project's file was changed");
        }));
    }

    /** One that has a single picture, and one nothing can be read of: nothing is said, nothing is changed. */
    @Test public void oneThatCannotMoveIsLeftAlone() throws Exception {
        File broken = gif("walk-gif-opened-broken", 3);
        byte[] half = new byte[400];
        Arrays.fill(half, (byte) 0x55);
        System.arraycopy("GIF89a".getBytes(StandardCharsets.US_ASCII), 0, half, 0, 6);
        Files.write(broken.toPath(), half);
        for (File one : new File[]{gif("walk-gif-opened-one", 1), broken}) {
            with(one.getName().replace(".gif", ""), asBefore(one), p -> h.look.step("left-alone", () -> {
                Clip is = h.project().getTimeline().getClip(0);
                h.look.shot("open");
                if (!is.isImageClip() || !p.getTimeline().getClip(0).getSourceUri().equals(is.getSourceUri())) throw new AssertionError("it became " + is.getSourceUri());
                if (!films().isEmpty()) throw new AssertionError("films are left: " + films());
            }));
        }
    }
}
