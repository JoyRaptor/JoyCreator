package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, loop: a two second clip is made to go on for three more by the Loop tool, as a loop, as a ping-pong and as a still, and
 * at twice its speed. A green picture moves over it, a yellow one stands over the clip after it and goes along with that clip. Each
 * moment shows the frame the way of looping says, on the paused preview and in the film; Undo and Redo, leaving and opening keep it.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLoopTest {
    /** The clip's own pass, then its three seconds more, then the next clip. */
    private static final long[] AT = {500, 2500, 3500, 4500, 5500};

    private static FaditorProject project(String name) throws Exception {
        FaditorProject p = StateWalkShapeHand.films(name, "A2000 B2000");
        StateWalkMaskHand.slides(StateWalkMaskHand.picture(p, "moving", StateWalkMaskHand.GREEN, 0.2f, 0.88f, 0.18f, 9, 200, 1900), StateWalkMaskHand.X, 0.2f, 0.8f);
        StateWalkMaskHand.picture(p, "still", StateWalkMaskHand.YELLOW, 0.3f, 0.88f, 0.2f, 1, 2300, 3300);
        return p;
    }

    private static void longer(StateWalkShapeHand s, int mode, long after) {
        Clip c = s.timeline().getClip(0);
        if (c.getLoopMode() != mode || c.getLoopAfterMs() != after || c.getLoopBeforeMs() != 0) throw new AssertionError("the clip: " + s.told());
    }

    /** The yellow picture stands over the next clip as before, that much later. */
    private static void wentAlong(StateWalkShapeHand s, long at) throws Exception {
        RectF y = StateWalkMaskHand.where(s.h.preview(at, "yellow"), StateWalkMaskHand.YELLOW);
        s.h.look.info("the yellow picture at " + at + ": " + StateWalkShapeHand.said(y) + ", its time " + s.h.item("still").getStartMs());
        if (y == null) throw new AssertionError("the yellow picture is not over its clip any more");
    }

    @Test public void aLoopStartsAgain() throws Exception { walk("loop", R.id.loop_mode_normal, Clip.LOOP_MODE_NORMAL); }

    @Test public void aStillStays() throws Exception { walk("still", R.id.loop_mode_still, Clip.LOOP_MODE_STILL); }

    static void walk(String name, int button, int mode) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-" + name)) {
            StateWalkShapeHand s = new StateWalkShapeHand(h);
            h.open(project(name));
            if (mode == Clip.LOOP_MODE_PING_PONG) s.backwardCopy(0);
            s.previews("0-once", 1.5, 500, 2500);
            int before = h.steps();
            s.choose(0);
            s.loop(button, R.id.loop_extend_end, R.id.loop_extend_end);
            longer(s, mode, 3000);
            int looped = h.steps();
            Bitmap[] seen = s.previews("1-" + name, 1.5, AT);
            h.look.step("1-the-yellow-one-went-along", () -> wentAlong(s, 5800));
            h.look.step("2-undone", () -> {
                h.undoTo(before);
                longer(s, Clip.LOOP_MODE_OFF, 0);
                s.previews("2-undone", 1.5, 2500);
                wentAlong(s, 2800);
                h.redoTo(looped);
                longer(s, mode, 3000);
                h.same("done again", h.preview(AT[2], "2-redone"), seen[2]);
            });
            h.redoTo(looped);

            // twice as fast: its own pass is one second now, the three seconds more stay
            s.choose(0);
            s.speed(0, "2x", 2f);
            Look.sleep(3000);
            long[] fast = {250, 1250, 1750, 2250, 3250, 4500};
            Bitmap[] quick = s.previews("3-fast", 2.5, fast);
            h.leaveAndReopen();
            s.previews("4-reopened", 2.5, fast[1], fast[2], fast[4]);
            h.look.step("5-the-film", () -> {
                String film = h.export();
                s.filmIsDue(film, "5-film-shows", 2.5, fast);
                h.filmIsThePreview(film, "5-film", fast, quick);
            });

            // before the clip as well, and then off
            s.choose(0);
            s.loop(R.id.loop_extend_start);
            s.previews("6-before-too", 2.5, 300, 700, 1250);
            s.choose(0);
            s.loop(R.id.loop_mode_off);
            h.look.step("7-off", () -> {
                longer(s, Clip.LOOP_MODE_OFF, 0);
                s.previews("7-off", 2.5, 500, 1500);
            });
            h.end();
        }
    }
}