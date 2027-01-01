package com.fadcam.looks;

import android.net.Uri;
import android.os.SystemClock;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.project.RelinkIndex;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** STATE walk, a lost video, a small film or a sound found again WHILE the film plays: it plays on; and at the film's very end (STU-relinkplays). */
@RunWith(AndroidJUnit4.class)
public final class StateWalkRelinkRollsTest extends StateWalkRelinkHand {
    @Test public void aSoundWhileItPlays() throws Exception {
        File gone = new File(Look.app().getCacheDir(), "TEST-lost-sound.wav"), found = tone("TEST-found-sound.wav", 11);
        gone.delete();
        try {
            besideTheFilm("walk-relink-plays-sound", (p, unused) -> {
                AudioClip s = new AudioClip(Uri.fromFile(gone), 11000);
                s.setLabel("lost");
                s.setLayerId("audio");
                s.setOffsetMs(0);
                p.getTimeline().addAudioClip(s, false);
            }, found, RelinkIndex.ofSound(0), () -> e.s.timeline().getAudioClips().get(0).getSourceUri());
        } finally { found.delete(); }
    }

    @Test public void aSmallFilmWhileItPlays() throws Exception {
        File found = new File(Look.app().getCacheDir(), "TEST-found-small.mp4");
        Files.copy(new File(StateWalkShapeHand.clip('B', LOST).getSourceUri().getPath()).toPath(), found.toPath(), StandardCopyOption.REPLACE_EXISTING);
        try {
            besideTheFilm("walk-relink-plays-small", (p, gone) -> p.getTimeline().addOverlayClip(small(gone, 0)), found, RelinkIndex.ofLayerFilm(0),
                    () -> e.s.timeline().getOverlayClips().get(0).getSourceUri());
        } finally { found.delete(); }
    }

    /** Replaced while the preview plays: it plays on, and into the film found. */
    @Test public void whileItPlays() throws Exception {
        walk("walk-relink-plays-rolling", "A4000 A4000 A4000", StateWalkShapeHand.LONG, (p, gone) -> p.getTimeline().addClip(piece(gone, 0, LOST)), (found, steps) -> {
            View play = h.a.findViewById(R.id.btn_play_pause);
            Look.main(play::performClick);
            Look.sleep(500);
            h.look.step("plays-on", () -> {
                boolean before = rolls(play);
                Watch w = new Watch();
                w.start();
                replace(found, 3, 3);
                since = 0;   // its picture runs: not timed
                long at = e.s.head(), from = SystemClock.uptimeMillis();
                while (SystemClock.uptimeMillis() - from < 20000 && !(rolls(play) && e.s.head() > at)) Look.sleep(50);
                h.look.info("it went on after " + (SystemClock.uptimeMillis() - from) + " ms");
                h.look.info("measured, with the question before it: " + w.told(0));
                h.look.info("rolling before " + before + ", after " + rolls(play) + ", the playhead from " + at + " to " + e.s.head());
                if (!before || !rolls(play) || e.s.head() <= at) throw new AssertionError("it does not play on, from " + at + " to " + e.s.head());
            });
            closeCatalog();
            h.look.step("plays-on-after-the-catalog", () -> {
                long all = e.s.timeline().getTotalDurationMs(), from = SystemClock.uptimeMillis(), at = e.s.head();
                while (SystemClock.uptimeMillis() - from < 20000 && e.s.head() < all && e.s.head() <= at) Look.sleep(50);
                h.look.info("after the catalog: from " + at + " to " + e.s.head() + " after " + (SystemClock.uptimeMillis() - from) + " ms more");
                if (e.s.head() <= at && e.s.head() < all) throw new AssertionError("the film stands at " + at);
            });
            h.look.info("after the catalog it rolls: " + rolls(play) + ", playhead " + e.s.head());
            if (rolls(play)) Look.main(play::performClick);
            Look.sleep(1000);
            h.look.step("played-into-it", () -> { h.playhead(11500); playedPast(12700, "played-into-it"); });
        });
    }

    /** At the film's very end: how long until its last frame is seen, and how long when Studio's own reload does it there and inside the clip. */
    @Test public void atTheVeryEnd() throws Exception {
        walk("walk-relink-plays-end", (found, steps) -> {
            h.playhead(FIRST + LOST);
            Look.call(h.a, "selectSegment", -1);
            Look.sleep(1500);
            h.look.step("lost", () -> card("lost", true));
            replace(found);
            h.look.step("untouched", () -> {
                if (Math.abs(e.s.head() - FIRST - LOST) > 1) throw new AssertionError("the playhead went to " + e.s.head());
                seen("untouched");
            });
            h.look.step("loaded-anew", () -> loadedAnew("loaded-anew"));
            h.look.step("loaded-anew-inside", () -> { h.playhead(3500); loadedAnew("loaded-anew-inside"); });
            h.look.step("put-there", () -> { h.playhead(1000); Look.sleep(2000); timed(); h.playhead(FIRST + LOST); seen("put-there"); });
        });
    }
}
