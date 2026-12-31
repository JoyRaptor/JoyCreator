package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.player.FaditorPlayerManager;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, a Still that holds its FIRST frame before the clip, while the film plays: the playhead goes through the hold at
 * the clock's own pace with the layers' time, the clip's picture waits at its first frame, and the clip follows. Played from
 * the start, from inside the hold, paused inside it, and come to from the clip before. (StateWalkStillPlayTest: the hold after.)
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkStillFirstTest {
    private static final long HOLD = 3000, PASS = 2000;

    @Test public void playedFromTheStart() throws Exception { walk("from-the-start", 0, 1f, 0, h -> plays(h, 0, 0, HOLD + PASS + 500)); }

    @Test public void andAtTwiceTheSpeedWithAHoldAfterItToo() throws Exception {
        walk("twice-as-fast-both", 0, 2f, 2000, h -> plays(h, 0, 0, HOLD + PASS / 2 + 2000 + 500));
    }

    @Test public void playedFromInsideTheHold() throws Exception { walk("from-inside", 0, 1f, 0, h -> plays(h, 1200, 0, HOLD + 800)); }

    @Test public void comeToFromTheClipBefore() throws Exception { walk("from-the-clip-before", 1, 1f, 0, h -> plays(h, 1000, PASS, PASS + HOLD + 800)); }

    @Test public void pausedInsideTheHold() throws Exception {
        walk("paused-inside", 0, 1f, 0, h -> {
            h.playhead(0);
            tap(h);
            long at = until(h, 700);
            tap(h);
            Look.sleep(300);
            long rests = now(h)[0];
            Look.sleep(1200);
            h.look.info("paused at " + rests + " (seen at " + at + " before the tap), later " + now(h)[0]);
            if (Math.abs(now(h)[0] - rests) > 20) throw new AssertionError("paused at " + rests + " it went on to " + now(h)[0]);
            if (at > 1800 || rests < at - 100 || rests > at + 700) throw new AssertionError("the pause moved the playhead from " + at + " to " + rests);
            plays(h, -1, 0, HOLD + 800);
        });
    }

    private interface Doing { void run(StateWalkMaskHand h) throws Exception; }

    private static void walk(String name, int which, float speed, long after, Doing doing) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-still-first-" + name)) {
            FaditorProject p = StateWalkShapeHand.films("still first " + name, "A2000 B2000");
            Clip c = p.getTimeline().getClip(which);
            c.setSpeedMultiplier(speed);
            c.setLoopMode(Clip.LOOP_MODE_STILL);
            c.setLoopBeforeMs(HOLD);
            c.setLoopAfterMs(after);
            StateWalkMaskHand.slides(StateWalkMaskHand.picture(p, "moving", StateWalkMaskHand.GREEN, 0.2f, 0.88f, 0.18f, 9, 0, 6000), StateWalkMaskHand.X, 0.2f, 0.8f);
            new StateWalkShapeHand(h).ownFilms();
            h.open(p);
            h.look.step("plays", () -> doing.run(h));
            h.end();
        }
    }

    /** Plays from {@code from} (below 0: from where it rests) to {@code to}; the clip that holds begins at {@code clip}. */
    private static void plays(StateWalkMaskHand h, long from, long clip, long to) {
        if (from >= 0) h.playhead(from);
        long was = now(h)[0], first = was, wasAt = android.os.SystemClock.uptimeMillis(), begun = wasAt, inHold = 0;
        tap(h);
        String wrong = "";
        while (was < to && android.os.SystemClock.uptimeMillis() - begun < 30_000) {
            Look.sleep(150);
            long[] now = now(h);
            h.look.info("playhead " + now[0] + ", the layers' time " + now[1] + ", the clip's own " + now[3] + ", after " + (now[2] - begun) + " ms");
            if (now[0] < was - 100) wrong += "back from " + was + " to " + now[0] + "; ";
            if (now[0] - was > (now[2] - wasAt) * 3 / 2 + 250) wrong += "from " + was + " to " + now[0] + " in " + (now[2] - wasAt) + " ms; ";
            if (Math.abs(now[0] - now[1]) > 100) wrong += "playhead " + now[0] + " but the layers' time " + now[1] + "; ";
            if (now[0] > clip + 100 && now[0] < clip + HOLD - 100) {
                inHold++;
                if (now[3] > 100) wrong += "in the hold at " + now[0] + " the clip's own picture went on to " + now[3] + "; ";
            }
            was = now[0];
            wasAt = now[2];
        }
        Look.main(() -> { if (((FaditorPlayerManager) Look.get(h.a, "playerManager")).isPlaying()) h.a.findViewById(R.id.btn_play_pause).performClick(); });
        if (was < to) wrong += "it never came to " + to + ", only to " + was + "; ";
        if (inHold < (clip + HOLD - Math.max(clip, first)) / 500) wrong += "seen in the hold only " + inHold + " times; ";
        if (!wrong.isEmpty()) throw new AssertionError(wrong);
    }

    /** The playhead, the layers' time, the clock on the wall, where the clip's own picture is. */
    private static long[] now(StateWalkMaskHand h) {
        long[] now = new long[4];
        Look.main(() -> {
            now[0] = ((EditorTimelineView) Look.get(h.a, "editorTimeline")).getPlayheadPositionMs();
            now[1] = (Long) Look.get(h.a, "lastPlayheadAbsoluteMs");
            now[2] = android.os.SystemClock.uptimeMillis();
            now[3] = ((FaditorPlayerManager) Look.get(h.a, "playerManager")).getCurrentPosition();
        });
        return now;
    }

    private static long until(StateWalkMaskHand h, long ms) {
        long begun = android.os.SystemClock.uptimeMillis(), at = now(h)[0];
        while (at < ms) {
            if (android.os.SystemClock.uptimeMillis() - begun > 20_000) throw new AssertionError("the playhead stands at " + at + " and never came to " + ms);
            Look.sleep(60);
            at = now(h)[0];
        }
        return at;
    }

    private static void tap(StateWalkMaskHand h) { Look.main(() -> h.a.findViewById(R.id.btn_play_pause).performClick()); }
}