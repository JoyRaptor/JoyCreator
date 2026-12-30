package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
/**
 * STATE walk: speed, by the strip's Speed tool. The first film is made twice as fast and the second half as fast, under two pictures, one
 * moving by keys. Each clip becomes shorter or longer by just that, each picture is the frame due, a visit to the sheet is one Undo,
 * and the film shows the same.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkSpeedTest {
    @Test public void fasterAndSlower() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-speed")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            h.open(StateWalkFilmHand.project("speed"));
            Bitmap before = h.preview(3000, "0-before");
            int none = h.steps();
            f.speed(0, "2x", 2f);
            h.look.step("1-one-step-and-half-as-long", () -> {
                if (h.steps() != none + 1) throw new AssertionError("a visit to the Speed sheet is " + (h.steps() - none) + " steps");
                long_(f, 5000);
            });
            f.previews("1-twice-as-fast", 2, 500, 1500, 1950, 2100, 4000);
            f.speed(1, "0.5x", 0.5f);
            h.look.step("2-one-step-and-twice-as-long", () -> {
                if (h.steps() != none + 2) throw new AssertionError("two visits to the Speed sheet are " + (h.steps() - none) + " steps");
                long_(f, 8000);
            });
            long[] at = {500, 1500, 1950, 2100, 4000, 7000};
            Bitmap[] done = f.previews("2-half-as-fast", 2, at);
            h.look.step("3-undone-and-done-again", () -> {
                h.undoTo(none);
                long_(f, 7000);
                h.same("undone", h.preview(3000, "3-undone"), before);
                h.redoTo(none + 2);
                long_(f, 8000);
                h.same("done again", h.preview(4000, "3-redone"), done[4]);
            });
            h.leaveAndReopen();
            Bitmap[] again = f.previews("4-reopened", 2, 1500, 4000);
            h.look.step("4-as-before", () -> { h.same("at 1500", again[0], done[1]); h.same("at 4000", again[1], done[4]); });
            String film = h.export();
            h.look.step("5-the-film-is-the-preview", () -> h.filmIsThePreview(film, "5-film", at, done));
            h.look.step("5-the-film-runs-so", () -> {
                for (double from : new double[]{800, 4500}) {
                    List<Double> times = new ArrayList<>();
                    List<StateWalkFilmHand.Seen> seen = f.frames(film, from, from + 400, times);
                    for (int i = 0; i < seen.size(); i++) {
                        StateWalkFilmHand.Seen due = f.due(times.get(i) + 5);
                        if (seen.get(i).film != due.film || Math.abs(seen.get(i).frame - due.frame) > 2.1) {
                            throw new AssertionError("the film at " + Math.round(times.get(i)) + " ms shows " + seen.get(i) + ", due " + due);
                        }
                    }
                }
            });
            h.end();
        }
    }

    private static void long_(StateWalkFilmHand f, long ms) {
        f.h.look.info(f.told());
        long is = f.timeline().getTotalDurationMs();
        if (Math.abs(is - ms) > 2) throw new AssertionError("the project is " + is + " ms long, not " + ms);
    }
}