package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, a Still while the film PLAYS: the playhead goes on through the held frame at the clock's own pace, the layers'
 * time with it, and the next clip follows. (StateWalkStillTest looks at it paused.) As filmed, and with the clip at twice its speed.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkStillPlayTest {
    private static final long HOLD = 3000;

    @Test
    public void thePlayheadGoesOnThroughTheHold() throws Exception { walk("as-filmed", 1f); }

    @Test
    public void andAtTwiceTheSpeed() throws Exception { walk("twice-as-fast", 2f); }

    private static void walk(String name, float speed) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-still-play-" + name)) {
            StateWalkShapeHand s = new StateWalkShapeHand(h);
            FaditorProject p = StateWalkShapeHand.films("still play " + name, "A2000 B2000");
            Clip a = p.getTimeline().getClip(0);
            a.setSpeedMultiplier(speed);
            a.setLoopMode(Clip.LOOP_MODE_STILL);
            a.setLoopAfterMs(HOLD);
            StateWalkMaskHand.slides(StateWalkMaskHand.picture(p, "moving", StateWalkMaskHand.GREEN, 0.2f, 0.88f, 0.18f, 9, 0, 6000), StateWalkMaskHand.X, 0.2f, 0.8f);
            s.ownFilms();
            h.open(p);
            h.look.step("plays", () -> plays(h, (long) (2000 / speed)));
            h.end();
        }
    }

    private static void plays(StateWalkMaskHand h, long pass) {
        EditorTimelineView line = (EditorTimelineView) Look.get(h.a, "editorTimeline");
        h.playhead(0);
        Look.main(() -> h.a.findViewById(R.id.btn_play_pause).performClick());
        long begun = android.os.SystemClock.uptimeMillis(), was = 0, wasAt = begun, inHold = 0;
        String wrong = "";
        while (android.os.SystemClock.uptimeMillis() - begun < 30_000) {
            android.os.SystemClock.sleep(150);
            long[] now = new long[3];
            Look.main(() -> {
                now[0] = line.getPlayheadPositionMs();
                now[1] = (Long) Look.get(h.a, "lastPlayheadAbsoluteMs");
                now[2] = android.os.SystemClock.uptimeMillis();
            });
            h.look.info("playhead " + now[0] + ", the layers' time " + now[1] + ", after " + (now[2] - begun) + " ms");
            if (now[0] >= pass + HOLD) break;
            if (now[0] < was - 100) wrong += "back from " + was + " to " + now[0] + "; ";
            if (now[0] - was > (now[2] - wasAt) * 3 / 2 + 250) wrong += "from " + was + " to " + now[0] + " in " + (now[2] - wasAt) + " ms; ";
            if (Math.abs(now[0] - now[1]) > 100) wrong += "playhead " + now[0] + " but the layers' time " + now[1] + "; ";
            if (now[0] > pass + 100) inHold++;
            was = now[0];
            wasAt = now[2];
        }
        Look.main(() -> { if (((com.fadcam.ui.faditor.player.FaditorPlayerManager) Look.get(h.a, "playerManager")).isPlaying()) h.a.findViewById(R.id.btn_play_pause).performClick(); });
        if (was < pass + HOLD - 700) wrong += "it never came to the end of the hold, only to " + was + "; ";
        if (inHold < 4) wrong += "seen in the hold only " + inHold + " times; ";
        if (!wrong.isEmpty()) throw new AssertionError(wrong);
    }
}