package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.AddedAtEnd;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.project.RelinkIndex;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/** STATE walk, the file found is shorter or longer than the lost one: the film's length, the clock and the playhead agree (STU-relinkplays). */
@RunWith(AndroidJUnit4.class)
public final class StateWalkRelinkLengthTest extends StateWalkRelinkHand {
    /** The film found is shorter than the clip: the clip ends with it, and a playhead left past the new end is not. */
    @Test public void aShorterOne() throws Exception {
        walk("walk-relink-plays-shorter", "A" + FIRST, 1500, (p, gone) -> p.getTimeline().addClip(piece(gone, 0, LOST)), (found, steps) -> {
            h.playhead(4500);
            Look.call(h.a, "selectSegment", -1);
            Look.sleep(1500);
            replace(found);
            h.look.step("untouched", () -> {
                lasts("untouched", 3500, 3500);
                seen("untouched");
            });
            h.look.step("undo", () -> { h.undoTo(steps); Look.sleep(3000); card("after-undo", true); lasts("after-undo", 5000, 3500); });
            h.look.step("redo", () -> { h.redoTo(steps + 1); Look.sleep(3000); lasts("after-redo", 3500, 3500); seen("after-redo"); });
            h.look.step("put-on-it", () -> { h.playhead(2900); seen("put-on-it"); });
            h.look.step("saved", () -> saved("shorter-film", 3500, 1000, 2600, 3300));
        });
    }

    /** The same under a sound that is as long as the film was: black is laid under it, and the playhead stays. */
    @Test public void aShorterOneUnderASound() throws Exception {
        File runsOn = tone("TEST-runs-on.wav", 5);
        try {
            walk("walk-relink-shorter-under-sound", "A" + FIRST, 1500, (p, gone) -> {
                p.getTimeline().addClip(piece(gone, 0, LOST));
                p.getTimeline().addAudioClip(sound(runsOn, FIRST + LOST), false);
            }, (found, steps) -> {
                h.playhead(4500);
                Look.call(h.a, "selectSegment", -1);
                Look.sleep(1500);
                replace(found);
                h.look.step("untouched", () -> { card("untouched", false); lasts("untouched", 5000, 4500); });
            });
        } finally { runsOn.delete(); }
    }

    /** A longer file: the clip plays the part it played before, so the film's length and the playhead stay. */
    @Test public void aLongerOne() throws Exception {
        File longer = new File(Look.app().getCacheDir(), "TEST-longer.mp4");
        StateWalkFilmMaker.make(longer, StateWalkShapeHand.FPS, 6 * StateWalkShapeHand.FPS, true);
        try {
            walk("walk-relink-longer", (unused, steps) -> {
                h.playhead(4500);
                Look.call(h.a, "selectSegment", -1);
                Look.sleep(1500);
                replace(longer);
                h.look.step("untouched", () -> {
                    h.look.info("the clip's file is " + e.s.timeline().getClip(1).getSourceDurationMs() + " ms long");
                    lasts("untouched", 5000, 4500);
                    seen("untouched");
                });
            });
        } finally { longer.delete(); }
    }

    /** A small film added at the film's end, which the film lasts as long as, is found shorter: the black under it, the clock and the playhead go with it. */
    @Test public void aShorterSmallFilmPastTheEnd() throws Exception {
        walk("walk-relink-shorter-small", "A4000", 1500, (p, gone) -> {
            Clip last = small(gone, 4000);
            AddedAtEnd.video(p.getTimeline(), last);
            p.getTimeline().addOverlayClip(last);
        }, (found, steps) -> {
            h.playhead(6500);
            Look.call(h.a, "selectSegment", -1);
            Look.sleep(1500);
            h.look.step("before", () -> lasts("before", 7000, 6500));
            replace(found, RelinkIndex.ofLayerFilm(0), () -> e.s.timeline().getOverlayClips().get(0).getSourceUri());
            closeCatalog();
            h.look.step("untouched", () -> { card("untouched", false); lasts("untouched", 5500, 5500); });
            h.look.step("undo", () -> { h.undoTo(steps); Look.sleep(3000); lasts("after-undo", 7000, 5500); });
        });
    }

    /** The same with a sound. */
    @Test public void aShorterSoundPastTheEnd() throws Exception {
        File gone = new File(Look.app().getCacheDir(), "TEST-lost-long.wav"), shorter = tone("TEST-shorter.wav", 5);
        gone.delete();
        try {
            walk("walk-relink-shorter-sound", "A4000", StateWalkShapeHand.LONG, (p, unused) -> p.getTimeline().addAudioClip(sound(gone, 6000), false), (unused, steps) -> {
                h.playhead(5500);
                Look.call(h.a, "selectSegment", -1);
                Look.sleep(1500);
                h.look.step("before", () -> lasts("before", 6000, 5500));
                replace(shorter, RelinkIndex.ofSound(0), () -> e.s.timeline().getAudioClips().get(0).getSourceUri());
                closeCatalog();
                h.look.step("untouched", () -> { card("untouched", false); lasts("untouched", 5000, 5000); });
                h.look.step("undo", () -> { h.undoTo(steps); Look.sleep(3000); lasts("after-undo", 6000, 5000); });
            });
        } finally { shorter.delete(); }
    }
}
