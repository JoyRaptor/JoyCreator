package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * The paused preview after a trim and after a new speed, the playhead not touched: with layers and the line about them left alone, with
 * layers and "Leave them" tapped, and with no layer at all. Each time the picture at the playhead is the film's frame of that moment.
 * The project and the trim are {@link StateWalkMovedLineTest}'s own.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPreviewAfterEditTest {
    private StateWalkMaskHand h;
    private StateWalkShapeHand s;
    private StateWalkMovedLineTest walk;

    private static Object own(StateWalkMovedLineTest on, String name) throws Exception {
        Method m = StateWalkMovedLineTest.class.getDeclaredMethod(name);
        m.setAccessible(true);
        return m.invoke(on);
    }

    private void give(String field, Object what) throws Exception {
        Field f = StateWalkMovedLineTest.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(walk, what);
    }

    /** What the player that draws the film says of itself. */
    private String player() {
        String[] is = {""};
        Look.main(() -> {
            ExoPlayer p = (ExoPlayer) Look.call(Look.get(h.a, "playerManager"), "activeVideoPlayer");
            is[0] = p == null ? "no player" : "player state " + p.getPlaybackState() + ", window " + p.getCurrentMediaItemIndex() + " at " + p.getCurrentPosition() + " ms";
        });
        return is[0];
    }

    private void after(String name, boolean fast, boolean leave) {
        int before = h.steps();
        h.look.step(name, () -> {
            s.choose(0);
            if (fast) s.speed(0, "2x", 2f);
            else own(walk, "trim");
            if (leave) h.look.tap(h.look.want("Leave them", 3000));
            long head = s.head();
            Bitmap b = s.settled(s.now(name), name, head, 2.5);
            h.look.info(name + ": " + player() + "; " + s.told());
            s.isDue(name, b, head, 2.5);
        });
        h.undoTo(before);
    }

    @Test public void theFilmIsStillThere() throws Exception {
        walk = new StateWalkMovedLineTest();
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-after-edit")) {
            h = hand;
            s = new StateWalkShapeHand(h);
            give("h", h);
            give("s", s);
            s.ownFilms();
            h.open((FaditorProject) own(null, "project"));
            after("1-trim-left-alone", false, false);
            after("2-trim-leave-them", false, true);
            after("3-speed-left-alone", true, false);
            after("4-speed-leave-them", true, true);
            h.end();
        }
    }

    @Test public void andWithNoLayers() throws Exception {
        walk = new StateWalkMovedLineTest();
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-after-edit-bare")) {
            h = hand;
            s = new StateWalkShapeHand(h);
            give("h", h);
            give("s", s);
            h.open(StateWalkShapeHand.films("after edit", "A3000 B3000"));
            after("1-trim", false, false);
            after("2-speed", true, false);
            h.end();
        }
    }
}