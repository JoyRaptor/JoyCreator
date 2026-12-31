package com.fadcam.looks;

import android.graphics.Bitmap;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Transition;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, pausing (STU-pausecut): what lies beside {@link StateWalkFrameTest}'s pause just past a cut. The picture on the screen is
 * the playhead's after a pause in the middle of a clip, at the film's end, in clips at another speed and past a transition; a frame saved
 * after a pause at a cut is the one on the screen; and what the hand does right after such a pause (another place, play) is done.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPauseTest {
    private static final double SLACK = 1.5;

    private StateWalkMaskHand h;
    private StateWalkEditHand e;
    private View play;

    private StateWalkMaskHand hand(String group) {
        h = new StateWalkMaskHand(group);
        e = new StateWalkEditHand(h);
        return h;
    }

    private void open(FaditorProject p) {
        h.open(p);
        h.letGo();
        play = h.a.findViewById(R.id.btn_play_pause);
    }

    /** Played from here and paused as soon as the playhead is past there. Says where it was seen. */
    private long pausedPast(long from, long there) {
        h.playhead(from);
        Look.sleep(2000);
        Look.main(play::performClick);
        long seen = e.s.head();
        for (int k = 0; k < 1600 && seen <= there; k++) { Look.sleep(5); seen = e.s.head(); }
        boolean[] rolls = {false};
        Look.main(() -> { rolls[0] = "pause".contentEquals(((android.widget.TextView) play).getText()); play.performClick(); });
        if (!rolls[0]) throw new AssertionError("the film had stopped by itself at " + seen + ": nothing was paused");
        if (seen <= there) throw new AssertionError("play from " + from + " stood at " + seen);
        return seen;
    }

    /** Three seconds after the pause the picture is the playhead's. */
    private Bitmap rests(String name) throws Exception {
        Look.sleep(3000);
        long at = e.s.head();
        long shown = Math.min(at, h.project().getTimeline().getTotalDurationMs() - 10);
        Bitmap b = e.s.settled(e.s.now(name), name, shown, SLACK);
        h.look.shot(name);
        e.s.isDue(name, b, shown, SLACK);
        // The film rests on a frame's own time, so that everything that asks for the playhead's frame gets this one.
        StateWalkShapeHand.Frame on = StateWalkShapeHand.read(b), due = e.s.due(shown + 2);
        h.look.info(name + " rests at " + at + " on " + on + ", the frame of that time is " + due);
        if (!on.is(due, 0.6)) throw new AssertionError(name + " rests at " + at + " on " + on + ", the frame of that time is " + due);
        return b;
    }

    /**
     * Row STU-framewrong: the emulator's own film decoder loses four of a clip's first pictures, not the same ones each time, so a frame
     * saved right after a cut is sometimes a neighbour there (runs 52972466779 and 52995699944; right in 52979616550).
     */
    private static boolean emulatorsDecoder() {
        String name = new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS)
                .findDecoderForFormat(android.media.MediaFormat.createVideoFormat("video/avc", 640, 360));
        return name != null && name.contains("goldfish");
    }

    /** Played over the cut, paused past there, and that frame saved. */
    private void savedIsTheScreens(String name, long past, boolean clipOnly) throws Exception {
        pausedPast(1200, past);
        Bitmap screen = rests(name);
        Bitmap saved = e.picture(e.exportFrame(name + "-saved", false), name + "-saved");
        StateWalkShapeHand.Frame is = StateWalkShapeHand.read(saved), was = StateWalkShapeHand.read(screen);
        h.look.info(name + ": saved " + is + ", on the screen " + was);
        if (is.film != was.film) throw new AssertionError("saved " + is + ", the screen showed " + was);
        if (clipOnly) {
            h.look.info("SKIPPED: " + name + ", whether the saved frame is the very one on the screen: the emulator's decoder loses pictures here (STU-framewrong); on a phone it is asked");
            return;
        }
        if (!is.is(was, 0.6)) throw new AssertionError("saved " + is + ", the screen showed " + was);
        h.same(name + "-saved", saved, screen);
    }

    @Test public void pausesInTwoClips() throws Exception {
        try (StateWalkMaskHand hand = hand("walk-pause")) {
            open(StateWalkShapeHand.films("pauses", "A2500 B2000"));

            h.look.step("1-inside-a-clip", () -> { pausedPast(500, 1400); rests("1-inside"); });
            h.look.step("2-a-frame-saved-past-the-cut", () -> savedIsTheScreens("2-past-the-cut", 2500, emulatorsDecoder()));
            h.look.step("2-a-frame-saved-further-on", () -> savedIsTheScreens("2-further-on", 2900, false));
            h.look.step("3-another-place-right-after", () -> {
                pausedPast(1200, 2500);
                h.playhead(1000);
                Look.sleep(3000);
                if (Math.abs(e.s.head() - 1000) > 40) throw new AssertionError("put on 1000, the playhead stands at " + e.s.head());
                e.s.isDue("3-back-in-the-first", e.s.settled(e.s.now("3-back"), "3-back", 1000, SLACK), 1000, SLACK);
            });
            h.look.step("4-play-right-after", () -> {
                long seen = pausedPast(1200, 2500);
                Look.main(play::performClick);
                long on = e.s.head();
                for (int k = 0; k < 200 && on < seen + 700; k++) { Look.sleep(20); on = e.s.head(); }
                Look.main(play::performClick);
                if (on < seen + 700) throw new AssertionError("paused at " + seen + " and played again, it stands at " + on);
                rests("4-played-on");
            });
            h.look.step("5-near-the-films-end", () -> { pausedPast(3000, 3950); rests("5-near-the-end"); });
            h.look.step("6-the-films-end", () -> {
                h.playhead(3300);
                Look.sleep(2000);
                Look.main(play::performClick);
                boolean[] rolls = {true};
                for (int k = 0; k < 300 && (rolls[0] || k < 10); k++) {
                    Look.sleep(20);
                    Look.main(() -> rolls[0] = "pause".contentEquals(((android.widget.TextView) play).getText()));
                }
                Look.sleep(2500);
                // Studio stops up to 120 ms before the end and the playhead keeps the last place it was told: seen at 4239 to 4343 here.
                if (rolls[0] || e.s.head() < 4000) throw new AssertionError((rolls[0] ? "still playing at " : "stopped at ") + e.s.head() + " of 4500");
                h.look.shot("6-end");
                h.look.info("6-end at " + e.s.head() + ": " + StateWalkShapeHand.read(e.s.now("6-end")));
            });
            h.end();
        }
    }

    @Test public void pausesAtAnotherSpeed() throws Exception {
        try (StateWalkMaskHand hand = hand("walk-pause-speed")) {
            FaditorProject p = StateWalkShapeHand.films("pauses at speed", "A2000 B3000 A2000");
            p.getTimeline().getClip(1).setSpeedMultiplier(2f);
            p.getTimeline().getClip(2).setSpeedMultiplier(0.5f);
            open(p);
            h.look.step("1-into-the-fast-clip", () -> { pausedPast(800, 2000); rests("1-into-the-fast"); });
            h.look.step("2-inside-the-fast-clip", () -> { pausedPast(2100, 2800); rests("2-inside-the-fast"); });
            h.look.step("3-into-the-slow-clip", () -> { pausedPast(2400, 3500); rests("3-into-the-slow"); });
            h.end();
        }
    }

    /** In a blend and past it the picture is that of a touch on the same place; how the clips lie over each other there is not asked. */
    @Test public void pausesAtATransition() throws Exception {
        try (StateWalkMaskHand hand = hand("walk-pause-blend")) {
            FaditorProject p = StateWalkShapeHand.films("pauses at a transition", "A2500 B2500");
            p.getTimeline().addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 600, 0));
            open(p);
            long second = h.project().getTimeline().getClipStartMs(1), over = Math.max(2500, second + 600);
            h.look.info("the second clip starts at " + second);
            for (long past : new long[]{2150, over, over + 500}) h.look.step("past-" + past, () -> {
                pausedPast(900, past);
                Look.sleep(4000);
                long at = e.s.head();
                String name = "past-" + past;
                Bitmap paused = e.s.now(name);
                h.look.shot(name);
                Bitmap touched = e.see(at, name + "-touched");
                h.look.info(name + " rests at " + at + ": " + StateWalkShapeHand.read(paused) + ", touched there " + StateWalkShapeHand.read(touched));
                h.same(name + ", paused and touched at " + at, paused, touched);
            });
            h.end();
        }
    }
}