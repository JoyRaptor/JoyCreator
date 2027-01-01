package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.RelinkIndex;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * STATE walk, a lost VIDEO found again while it is not the clip selected (STU-relinkplays): its picture is seen at once, in play and in
 * the film saved; Undo brings its MISSING card back and Redo takes it away. The film: two seconds of film A, then three of the lost one.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkRelinkPlaysTest {
    private static final int FIRST = 2000, LOST = 3000;

    private StateWalkMaskHand h;
    private StateWalkEditHand e;

    private interface Walk { void go(File found, int steps) throws Exception; }

    private interface Put { void in(FaditorProject p, Uri gone); }

    private static Clip piece(Uri gone, int from, int to) {
        Clip c = new Clip(gone, StateWalkShapeHand.LONG);
        c.setOutPointMs(to);
        c.setInPointMs(from);
        return c;
    }

    private void walk(String group, Walk w) throws Exception { walk(group, "A" + FIRST, StateWalkShapeHand.LONG, (p, gone) -> p.getTimeline().addClip(piece(gone, 0, LOST)), w); }

    /** The film found is film B, {@code lasts} ms of it. */
    private void walk(String group, String before, int lasts, Put put, Walk w) throws Exception {
        File gone = new File(Look.app().getCacheDir(), "TEST-lost-" + group + ".mp4"), found = new File(Look.app().getCacheDir(), "TEST-found-" + group + ".mp4");
        gone.delete();
        if (lasts < StateWalkShapeHand.LONG) StateWalkFilmMaker.make(found, StateWalkShapeHand.FPS, lasts * StateWalkShapeHand.FPS / 1000, true);
        else Files.copy(new File(StateWalkShapeHand.clip('B', LOST).getSourceUri().getPath()).toPath(), found.toPath(), StandardCopyOption.REPLACE_EXISTING);
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            e = new StateWalkEditHand(h);
            FaditorProject p = StateWalkShapeHand.films(group, before);
            put.in(p, Uri.fromFile(gone));
            h.open(p);
            h.letGo();
            w.go(found, h.steps());
            h.end();
        } finally { found.delete(); }
    }

    private void replace(File found) { replace(found, 1, 1); closeCatalog(); }

    /** The row replaced, and a clip of the film that has the same lost file. */
    private void replace(File found, int row, int clip) {
        Uri was = e.s.timeline().getClip(clip).getSourceUri();
        Look.call(h.a, "handleRelinkPick", row, Uri.fromFile(found));
        h.look.tap(h.look.want(h.a.getString(R.string.faditor_relink_confirm_yes), 8000));
        for (int i = 0; i < 300 && was.equals(e.s.timeline().getClip(clip).getSourceUri()); i++) Look.sleep(100);
        if (was.equals(e.s.timeline().getClip(clip).getSourceUri())) throw new AssertionError("the walk did not replace it");
    }

    private void closeCatalog() {
        Look.sleep(3000);
        for (String name : new String[]{"Done", "Later"}) {   // the catalog, then the offer to gather the files
            View[] on = {null};
            Look.main(() -> on[0] = Look.first(v -> Look.says(v, name, true)));
            if (on[0] != null) h.look.tap(on[0]);
            Look.sleep(1500);
        }
        h.look.info("replaced: clip " + Look.get(h.a, "selectedClipIndex") + " selected, playhead " + e.s.head() + ", " + e.s.told());
    }

    private void card(String when, boolean due) throws Exception {
        boolean[] up = {false};
        Look.main(() -> { View v = (View) Look.get(h.a, "missingOverlayView"); up[0] = v != null && v.isShown(); });
        h.look.shot(when);
        h.look.info(when + ": a MISSING card " + up[0]);
        if (up[0] != due) throw new AssertionError(when + (due ? ": there is no MISSING card" : ": the MISSING card is there"));
    }

    /** What stands on the screen, nothing touched. */
    private void seen(String when) throws Exception {
        Look.sleep(2000);
        card(when, false);
        long at = e.s.head();
        e.s.isDue(when, e.s.settled(e.s.now(when), when, at, 1.1), at, 1.1);
    }

    private boolean rolls(View play) {
        boolean[] r = {false};
        Look.main(() -> r[0] = "pause".contentEquals(((TextView) play).getText()));
        return r[0];
    }

    /** Played from here until the playhead is past this moment, then paused. */
    private void playedPast(long past, String when) throws Exception {
        View play = h.a.findViewById(R.id.btn_play_pause);
        Look.main(play::performClick);
        for (int k = 0; k < 1500 && e.s.head() < past; k++) Look.sleep(10);
        h.look.info(when + ": played to " + e.s.head());
        if (rolls(play)) Look.main(play::performClick);
        Look.sleep(2000);
        if (e.s.head() < past) throw new AssertionError(when + ": the playhead stayed at " + e.s.head());
        seen(when);
    }

    private void saved(String name) throws Exception { saved(name, FIRST + LOST, 1000, 2600, 4000); }

    private void saved(String name, int lasts, long... at) throws Exception {
        String film = e.exportFilm(name);
        long is = StateWalkMaskHand.length(film);
        h.look.info("the film is " + is + " ms long");
        if (Math.abs(is - lasts) > 150) throw new AssertionError("the film is " + is + " ms long, not " + lasts);
        e.s.filmIsDue(film, name, 1.1, at);
    }

    /** One lost film in three clips and, small, on a layer: all are seen after one replace, whichever row it was done by, and one Undo takes it back. */
    private void threeClipsAndALayer(String group, int row) throws Exception {
        walk(group, "A" + FIRST, StateWalkShapeHand.LONG, (p, gone) -> {
            for (int i = 0; i < 3; i++) p.getTimeline().addClip(piece(gone, i * 1000, (i + 1) * 1000));
            Clip small = piece(gone, 0, LOST);
            small.setAudioMuted(true);
            small.setLayerId("video");
            small.setOverlayStartMs(FIRST);
            KeyframeSet place = new KeyframeSet();
            place.getOrCreate(KeyframeSet.X).put(0, 0.2f, Easing.LINEAR);
            place.getOrCreate(KeyframeSet.Y).put(0, 0.85f, Easing.LINEAR);
            place.getOrCreate(KeyframeSet.SCALE).put(0, 0.25f, Easing.LINEAR);
            small.setOverlayTransform(place);
            p.getTimeline().addOverlayClip(small);
        }, (found, steps) -> {
            h.playhead(3500);
            Look.call(h.a, "selectSegment", -1);
            Look.sleep(1500);
            replace(found, row, 2);
            closeCatalog();
            h.look.step("untouched", () -> { seen("untouched"); smallIsSeen("untouched"); });
            for (long at : new long[]{2300, 4700}) h.look.step("put-on-" + at, () -> { h.playhead(at); seen("put-on-" + at); smallIsSeen("put-on-" + at); });
            h.look.step("one-undo", () -> {
                if (h.steps() != steps + 1) throw new AssertionError("it took " + (h.steps() - steps) + " steps");
                h.undoTo(steps);
                Look.sleep(3000);
                card("after-undo", true);
            });
        });
    }

    /** The small film's own blue block, in the low left part of the picture where the large one has none. */
    private void smallIsSeen(String when) throws Exception {
        Bitmap b = e.s.now(when + "-small");
        int blue = 0;
        for (int y = b.getHeight() * 3 / 4; y < b.getHeight() * 97 / 100; y++) for (int x = b.getWidth() * 8 / 100; x < b.getWidth() * 32 / 100; x++) {
            int p = b.getPixel(x, y);
            if (Color.blue(p) - Color.red(p) > 60) blue++;
        }
        h.look.info(when + ": the small film has " + blue + " blue points");
        if (blue < b.getWidth() * b.getHeight() / 1000) throw new AssertionError(when + ": the small film is not seen, " + blue + " blue points");
    }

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

    /** The film found is shorter than the clip: the clip ends with it, and a playhead left past the new end is not. */
    @Test public void aShorterOne() throws Exception {
        walk("walk-relink-plays-shorter", "A" + FIRST, 1500, (p, gone) -> p.getTimeline().addClip(piece(gone, 0, LOST)), (found, steps) -> {
            h.playhead(4500);
            Look.call(h.a, "selectSegment", -1);
            Look.sleep(1500);
            replace(found);
            h.look.step("untouched", () -> {
                long all = e.s.timeline().getTotalDurationMs(), head = e.s.head();
                h.look.info("the film is " + all + " now, the playhead " + head);
                if (Math.abs(all - 3500) > 50) throw new AssertionError("the film is " + all);
                if (head > all) throw new AssertionError("the playhead stands at " + head + ", past the film's end at " + all);
                seen("untouched");
            });
            h.look.step("put-on-it", () -> { h.playhead(2900); seen("put-on-it"); });
            h.look.step("saved", () -> saved("shorter-film", 3500, 1000, 2600, 3300));
        });
    }

    /** Replaced while the preview plays: it plays on, and into the film found. */
    @Test public void whileItPlays() throws Exception {
        walk("walk-relink-plays-rolling", "A4000 A4000 A4000", StateWalkShapeHand.LONG, (p, gone) -> p.getTimeline().addClip(piece(gone, 0, LOST)), (found, steps) -> {
            View play = h.a.findViewById(R.id.btn_play_pause);
            Look.main(play::performClick);
            Look.sleep(500);
            h.look.step("plays-on", () -> {
                boolean before = rolls(play);
                replace(found, 3, 3);
                long at = e.s.head();
                Look.sleep(1500);
                h.look.info("rolling before " + before + ", after " + rolls(play) + ", the playhead from " + at + " to " + e.s.head());
                if (!before || !rolls(play) || e.s.head() <= at) throw new AssertionError("it does not play on, from " + at + " to " + e.s.head());
            });
            closeCatalog();
            h.look.info("after the catalog it rolls: " + rolls(play) + ", playhead " + e.s.head());
            if (rolls(play)) Look.main(play::performClick);
            Look.sleep(1000);
            h.look.step("played-into-it", () -> { h.playhead(11500); playedPast(12700, "played-into-it"); });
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
            h.look.step("played", () -> playedPast(3600, "played"));
            h.look.step("undo", () -> { h.playhead(2600); h.undoTo(steps); Look.sleep(3000); card("after-undo", true); });
            h.look.step("redo", () -> { h.redoTo(steps + 1); Look.sleep(3000); seen("after-redo"); });
            h.look.step("saved", () -> saved("on-it-film"));
        });
    }
}
