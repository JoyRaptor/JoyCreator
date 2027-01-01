package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk, the film's end with layers on it (STU-pauseshift). Beside StateWalkFilmEndTest: together they took longer than the 15 minutes the cloud gives a class. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFilmEndLayersTest {
    private StateWalkMaskHand h;
    private StateWalkEditHand e;

    private interface Change { void to(FaditorProject p) throws Exception; }

    private StateWalkMaskHand hand(String group) {
        h = new StateWalkMaskHand(group);
        e = new StateWalkEditHand(h);
        return h;
    }

    private void open(FaditorProject p) {
        h.open(p);
        h.letGo();
    }

    private long total() { return h.project().getTimeline().getTotalDurationMs(); }

    /** At the end the picture is that of 20 ms before it: the same last frame, with everything that lasts to the end, and no effect that starts there. */
    @Test public void layersAtTheEnd() throws Exception {
        try (StateWalkMaskHand hand = hand("walk-end-layers")) {
            final long end = 2000;
            FaditorProject bare = StateWalkShapeHand.films("end bare", "A2000");
            open(bare);
            Bitmap film = h.preview(end, "0-bare");
            layer("picture", film, p -> StateWalkMaskHand.picture(p, "still", StateWalkMaskHand.YELLOW, 0.12f, 0.2f, 0.2f, 1, 500, end));
            layer("title", film, p -> title(p, 500, end));
            layer("small-video", film, p -> {
                Clip small = StateWalkShapeHand.clip('B', (int) (end - 500));
                small.setAudioMuted(true);
                small.setLayerId("video");
                small.setOverlayStartMs(500);
                KeyframeSet place = new KeyframeSet();
                place.getOrCreate(KeyframeSet.X).put(0, 0.2f, Easing.LINEAR);
                place.getOrCreate(KeyframeSet.Y).put(0, 0.85f, Easing.LINEAR);
                place.getOrCreate(KeyframeSet.SCALE).put(0, 0.25f, Easing.LINEAR);
                small.setOverlayTransform(place);
                p.getTimeline().addOverlayClip(small);
            });
            layer("caption", film, p -> {
                Transcript words = new Transcript();
                words.words.add(new TranscriptWord("river", 1200, end));
                Clip spoken = p.getTimeline().getClip(0);
                spoken.addTranscript(new NamedTranscript("TEST", "test", words));
                spoken.setCaptionsEnabled(true);
            });
            layer("look", film, p -> p.getTimeline().addAdjustmentLayer(invert(500, end - 500)));
            startsThere("look", film, p -> p.getTimeline().addAdjustmentLayer(invert(end, 0)));
            h.end();
        }
    }

    private static void title(FaditorProject p, long from, long to) {
        TextOverlayItem title = new TextOverlayItem("title", Color.WHITE, 0.5f, 0.2f, 0.15f, 0f);
        title.setName("title");
        title.setLayerId("title");
        title.setTimeRange(from, to);
        p.getTimeline().addTextOverlay(title);
    }

    /** One layer at a time, and measured by its own size: a caption is a small part of the film. */
    private void layer(String name, Bitmap bare, Change change) {
        h.look.step(name + "-lasts-to-the-end", () -> {
            FaditorProject p = StateWalkShapeHand.films("end " + name, "A2000");
            change.to(p);
            open(p);
            Bitmap before = h.preview(total() - 20, name), at = h.preview(total(), name);
            double told = StateWalkMaskHand.off(before, bare), off = StateWalkMaskHand.off(at, before);
            h.look.info(name + ": changes " + StateWalkEditHand.pct(told) + " of the film's picture; at the end differs on " + StateWalkEditHand.pct(off));
            if (told < 0.002) throw new AssertionError(name + " is not to be seen before the end either");
            if (off > told / 4) throw new AssertionError(name + " at the end differs on " + StateWalkEditHand.pct(off));
        });
    }

    /** Open to the end, or under 100 ms: any longer and Studio makes the film longer with black. */
    private void startsThere(String name, Bitmap bare, Change change) {
        h.look.step(name + "-that-starts-there-is-off", () -> {
            FaditorProject p = StateWalkShapeHand.films("end later " + name, "A2000");
            change.to(p);
            open(p);
            long film = e.s.timeline().getVideoTrackDurationMs();
            h.look.info("the clips are " + film + " long, all of it " + total());
            double off = StateWalkMaskHand.off(h.preview(2000, "later-" + name), bare);
            h.look.info(name + " that starts there: differs from the bare film on " + StateWalkEditHand.pct(off));
            if (off > 0.004) throw new AssertionError(name + " that starts there is on: " + StateWalkEditHand.pct(off));
        });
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
