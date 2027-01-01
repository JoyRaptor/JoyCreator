package com.fadcam.looks;

import android.graphics.Bitmap;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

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

    private void walk(String group, Walk w) throws Exception {
        File gone = new File(Look.app().getCacheDir(), "TEST-lost-" + group + ".mp4"), found = new File(Look.app().getCacheDir(), "TEST-found-" + group + ".mp4");
        gone.delete();
        Clip film = StateWalkShapeHand.clip('B', LOST);
        Files.copy(new File(film.getSourceUri().getPath()).toPath(), found.toPath(), StandardCopyOption.REPLACE_EXISTING);
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            e = new StateWalkEditHand(h);
            FaditorProject p = StateWalkShapeHand.films(group, "A" + FIRST);
            Clip lost = new Clip(Uri.fromFile(gone), StateWalkShapeHand.LONG);
            lost.setOutPointMs(LOST);
            p.getTimeline().addClip(lost);
            h.open(p);
            h.letGo();
            w.go(found, h.steps());
            h.end();
        } finally { found.delete(); }
    }

    private void replace(File found) {
        Uri was = e.s.timeline().getClip(1).getSourceUri();
        Look.call(h.a, "handleRelinkPick", 1, Uri.fromFile(found));
        h.look.tap(h.look.want(h.a.getString(R.string.faditor_relink_confirm_yes), 8000));
        for (int i = 0; i < 60 && was.equals(e.s.timeline().getClip(1).getSourceUri()); i++) Look.sleep(500);
        if (was.equals(e.s.timeline().getClip(1).getSourceUri())) throw new AssertionError("the walk did not replace it");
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

    private void saved(String name) throws Exception {
        String film = e.exportFilm(name);
        long is = StateWalkMaskHand.length(film);
        h.look.info("the film is " + is + " ms long");
        if (Math.abs(is - FIRST - LOST) > 150) throw new AssertionError("the film is " + is + " ms long, not " + (FIRST + LOST));
        e.s.filmIsDue(film, name, 1.1, 1000, 2600, 4000);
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
