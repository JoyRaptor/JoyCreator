package com.fadcam.looks;

import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.gif.HalfFilms;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Arrays;

/**
 * STATE walk, a large GIF of a project from before GIFs became films ({@link StateWalkGifOpenedTest}): its film is made while the person does
 * nothing, and given up when they do something.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifOpenedGiveUpTest extends StateWalkGifOpenedHand {
    private String[] half() {
        String[] all = new File(dir(), "assets").list((d, n) -> n.endsWith(".part"));
        return all == null ? new String[0] : all;
    }

    private void isBeingMade(String visit) {
        for (int i = 0; i < 300 && half().length == 0; i++) Look.sleep(200);
        h.look.info(visit + ": being made: " + Arrays.toString(half()));
        if (half().length == 0) throw new AssertionError(visit + ": no film is being made; the films are " + films());
    }

    private void isGivenUp(String visit) {
        for (int i = 0; i < 25 && half().length > 0; i++) Look.sleep(200);
        h.look.info(visit + ": left are " + Arrays.toString(new File(dir(), "assets").list()));
        if (half().length > 0) throw new AssertionError(visit + ": it goes on: " + Arrays.toString(half()));
        Look.sleep(6000);
        if (half().length > 0 || !films().isEmpty()) throw new AssertionError(visit + ": it went on: " + Arrays.toString(half()) + ", films " + films());
        if (!h.project().getTimeline().getClip(0).isImageClip()) throw new AssertionError(visit + ": the clip became a film");
    }

    /** A large one takes a while: the person plays, or makes a change, and it is given up with nothing half made left. The next visit tries again. */
    @Test public void itIsGivenUpForThePersonAndTriedAgain() throws Exception {
        with("walk-gif-opened-giveup", asBefore(StateWalkGifLiftTest.gif("walk-gif-opened-giveup", 1280, 720, 400, 50)), p -> {}, 0, p -> {
            h.look.step("given-up-for-play", () -> {
                byte[] first = saved();
                isBeingMade("first visit");
                h.look.tap(h.a.findViewById(com.fadcam.R.id.btn_play_pause));
                isGivenUp("first visit");
                h.look.tap(h.a.findViewById(com.fadcam.R.id.btn_play_pause));
                Look.sleep(1000);
                if (h.steps() != 0 || !Arrays.equals(first, saved())) throw new AssertionError("the project was changed: " + h.steps() + " steps");
            });
            h.look.step("given-up-for-a-change", () -> {
                h.leaveAndReopen();
                isBeingMade("second visit");
                f.split(6500, 1);
                isGivenUp("second visit");
                if (h.steps() != 1) throw new AssertionError("the change made " + h.steps() + " steps");
            });
            h.look.step("made-at-the-next-visit", () -> {
                h.leaveAndReopen();
                long began = SystemClock.uptimeMillis(), from = 0, to = 0;   // while the round that is ready is written into the film
                while (h.project().getTimeline().getClip(0).isImageClip() && SystemClock.uptimeMillis() - began < 240_000) {
                    for (String one : half()) if (one.endsWith(HalfFilms.FILM)) {
                        to = SystemClock.uptimeMillis();
                        if (from == 0) from = to;
                    }
                    Look.sleep(10);
                }
                h.look.info("THE LAST MOMENT: the finished round was written in " + (from == 0 ? "less time than can be seen here" : "about " + (to - from) + " ms"));
                h.look.info("third visit: films " + films() + ", half " + Arrays.toString(half()));
                if (h.project().getTimeline().getClip(0).isImageClip() || films().size() != 1 || half().length > 0) throw new AssertionError("it was not made: films " + films());
                h.look.shot("made");
            });
        });
    }
}
