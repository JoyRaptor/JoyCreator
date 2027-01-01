package com.fadcam.looks;

import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.project.RelinkIndex;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STATE walk, a lost VIDEO found again while it is not the clip selected (STU-relinkplays): its picture is seen at once, in play and in
 * the film saved; Undo brings its MISSING card back and Redo takes it away. The film: two seconds of film A, then three of the lost one.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkRelinkPlaysTest extends StateWalkRelinkHand {
    @Test public void threeClipsAndALayerByTheClip() throws Exception { threeClipsAndALayer("walk-relink-plays-clip-row", 1); }

    @Test public void threeClipsAndALayerByTheLayer() throws Exception { threeClipsAndALayer("walk-relink-plays-layer-row", RelinkIndex.ofLayerFilm(0)); }

    /** Two lost films, one found: the other's card stays, where the playhead stands on it and whenever it comes there. */
    @Test public void anotherIsStillLost() throws Exception {
        File other = new File(Look.app().getCacheDir(), "TEST-other-lost.mp4");
        other.delete();
        walk("walk-relink-plays-two", "A" + FIRST, StateWalkShapeHand.LONG, (p, gone) -> {
            p.getTimeline().addClip(piece(gone, 0, LOST));
            p.getTimeline().addClip(piece(Uri.fromFile(other), 0, FIRST));
        }, (found, steps) -> {
            h.playhead(5600);
            Look.call(h.a, "selectSegment", -1);
            Look.sleep(1500);
            replace(found, 1, 1);
            closeCatalog();
            h.look.step("still-lost", () -> { Look.sleep(2000); card("still-lost", true); });
            h.look.step("found", () -> { h.playhead(3500); seen("found"); });
            h.look.step("lost-again", () -> { h.playhead(5600); Look.sleep(2500); card("lost-again", true); });
        });
    }

    /** The first clip is selected and the playhead on it; then the person goes on to the clip that was lost. */
    @Test public void theFirstClipSelected() throws Exception {
        walk("walk-relink-plays-first", (found, steps) -> {
            h.playhead(1000);
            Look.call(h.a, "selectSegment", 0);
            Look.sleep(1000);
            replace(found);
            h.look.step("where-it-stood", () -> {
                if (Math.abs(e.s.head() - 1000) > 1) throw new AssertionError("the playhead went to " + e.s.head());
                seen("where-it-stood");
            });
            h.look.step("played-into-it", () -> { h.playhead(1500); playedPast(2600, "played-into-it"); });
            h.look.step("put-on-it", () -> { h.playhead(1000); h.playhead(3500); seen("put-on-it"); });
            h.look.step("saved", () -> saved("first-film"));
        });
    }

    /** Nothing selected and the playhead on the lost clip: seen without a touch, then in play; Undo and Redo where it stands. */
    @Test public void nothingSelectedAndOnIt() throws Exception {
        walk("walk-relink-plays-on-it", (found, steps) -> {
            h.playhead(2600);
            Look.call(h.a, "selectSegment", -1);
            Look.sleep(1500);
            h.look.step("lost", () -> card("lost", true));
            replace(found);
            h.look.step("untouched", () -> {
                if (Math.abs(e.s.head() - 2600) > 1) throw new AssertionError("the playhead went to " + e.s.head());
                seen("untouched");
            });
            h.look.step("played", () -> playedPast(3100, "played"));
            h.look.step("undo", () -> { h.playhead(2600); h.undoTo(steps); Look.sleep(3000); card("after-undo", true); });
            h.look.step("redo", () -> { timed(); h.redoTo(steps + 1); lookFor(3000); seen("after-redo"); });
            h.look.step("saved", () -> saved("on-it-film"));
        });
    }
}
