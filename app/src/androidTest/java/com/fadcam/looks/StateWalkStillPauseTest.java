package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, the play button while a Still holds: a tap pauses the hold where it is, the next goes on from there, and the
 * film goes on to the next clip, or stops at its end when the Still is the last. (StateWalkStillPlayTest plays it through.)
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkStillPauseTest {
    private static final long PASS = 2000, HOLD = 4000;

    @Test
    public void thenTheNextClip() throws Exception { walk("then-the-next", "A2000 B2000"); }

    @Test
    public void andAtTheFilmsEnd() throws Exception { walk("at-the-end", "A2000"); }

    private static void walk(String name, String clips) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-still-pause-" + name)) {
            FaditorProject p = StateWalkShapeHand.films("still pause " + name, clips);
            Clip a = p.getTimeline().getClip(0);
            a.setLoopMode(Clip.LOOP_MODE_STILL);
            a.setLoopAfterMs(HOLD);
            new StateWalkShapeHand(h).ownFilms();
            h.open(p);
            h.look.step("pause-and-play", () -> pauseAndPlay(h, clips.contains("B")));
            h.end();
        }
    }

    private static void pauseAndPlay(StateWalkMaskHand h, boolean another) {
        h.playhead(0);
        tap(h);
        long at = until(h, PASS + 800);
        tap(h);
        Look.sleep(300);
        long rests = head(h);
        Look.sleep(1200);
        h.look.info("paused at " + rests + " (seen at " + at + " before the tap), later " + head(h));
        if (Math.abs(head(h) - rests) > 20) throw new AssertionError("paused at " + rests + " it went on to " + head(h));
        if (rests < at - 100 || rests > at + 700) throw new AssertionError("the pause moved the playhead from " + at + " to " + rests);
        tap(h);
        long next = until(h, rests + 150);
        h.look.info("played on from " + rests + ", seen at " + next);
        if (next > rests + 900) throw new AssertionError("play went on from " + next + ", not from " + rests);
        if (another) {
            h.look.info("in the next clip at " + until(h, PASS + HOLD + 500));
            tap(h);
        } else {
            until(h, PASS + HOLD - 60);
            Look.sleep(1500);
            h.look.info("at the film's end " + head(h));
            if (Math.abs(head(h) - PASS - HOLD) > 60) throw new AssertionError("the film's end is " + (PASS + HOLD) + ", the playhead at " + head(h));
        }
    }

    /** Waits for the playhead to come to {@code ms}; says where it was seen. */
    private static long until(StateWalkMaskHand h, long ms) {
        long begun = android.os.SystemClock.uptimeMillis(), at = head(h);
        while (at < ms) {
            if (android.os.SystemClock.uptimeMillis() - begun > 20_000) throw new AssertionError("the playhead stands at " + at + " and never came to " + ms);
            Look.sleep(60);
            at = head(h);
        }
        return at;
    }

    private static long head(StateWalkMaskHand h) {
        long[] at = new long[1];
        Look.main(() -> at[0] = ((EditorTimelineView) Look.get(h.a, "editorTimeline")).getPlayheadPositionMs());
        return at[0];
    }

    private static void tap(StateWalkMaskHand h) { Look.main(() -> h.a.findViewById(R.id.btn_play_pause).performClick()); }
}
