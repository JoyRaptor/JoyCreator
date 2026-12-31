package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
/**
 * STATE walk: split, trim and reorder, by finger on the timeline. The first film is cut in two, its first piece loses its last part, the
 * second film loses its first, and that second film is carried in between the two pieces. After each of them every picture must be the
 * frame the cuts say. Two pictures lie over the film all the while, one of them moving by keys. Then Undo to the start and Redo, out of
 * Studio and in again, and the film.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkCutsTest {
    private static final long[] AT = {700, 1900, 2100, 3900, 4200, 6200};

    @Test public void splitTrimmedAndReordered() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-cuts")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            h.open(StateWalkFilmHand.project("cuts"));
            Bitmap[] before = f.previews("0-before", 1, AT);
            int none = h.steps();

            f.split(2000, 0);
            f.order("split", "AAB");
            Bitmap[] cut = f.previews("1-split", 1, 1900, 2100, 4200);
            h.look.step("1-split-changes-nothing", () -> {
                h.same("before the cut", cut[0], before[1]);
                h.same("after the cut", cut[1], before[2]);
                h.same("in the next film", cut[2], before[4]);
            });

            f.pullEnd(0, true, -800);
            long at = Math.round(f.startOf(1));
            f.previews("2-end-pulled", 1, at - 80, at + 80);

            f.pullEnd(2, false, 600);
            at = Math.round(f.startOf(2));
            f.previews("3-start-pulled", 1, at - 80, at + 80);

            f.carry(2, 1);
            f.order("carried", "ABA");
            long first = Math.round(f.startOf(1)), second = Math.round(f.startOf(2)), end = Math.round(f.length());
            long[] now = {600, first - 80, first + 80, second - 80, second + 80, end - 300};
            Bitmap[] done = f.previews("4-carried", 1, now);
            int all = h.steps();

            h.look.step("5-undone-and-done-again", () -> {
                h.undoTo(none);
                f.order("undone", "AB");
                h.same("undone", f.preview("5-undone", 1, 2100), before[2]);
                h.redoTo(all);
                f.order("done again", "ABA");
                h.same("done again", f.preview("5-redone", 1, now[2]), done[2]);
            });
            h.leaveAndReopen();
            f.order("reopened", "ABA");
            Bitmap[] again = f.previews("6-reopened", 1, now);
            for (int i = 0; i < now.length; i++) {
                int k = i;
                h.look.step("6-as-before-" + now[i], () -> h.same("reopened at " + now[k], again[k], done[k]));
            }
            String film = h.export();
            h.look.step("7-the-film-is-the-preview", () -> h.filmIsThePreview(film, "7-film", now, done));
            h.look.step("7-every-frame-near-the-cuts", () -> {
                for (long c : new long[]{first, second}) {
                    List<Double> times = new ArrayList<>();
                    List<StateWalkFilmHand.Seen> seen = f.frames(film, c - 250, c + 250, times);
                    for (int i = 0; i < seen.size(); i++) {
                        if (Math.abs(times.get(i) - c) < 50) continue;      // which side of the cut this one is on is StateWalkCutFramesTest's
                        StateWalkFilmHand.Seen due = f.due(times.get(i) + 1);
                        if (seen.get(i).film != due.film || Math.abs(seen.get(i).frame - due.frame) > 1.6) {
                            throw new AssertionError("the film at " + Math.round(times.get(i)) + " ms shows " + seen.get(i) + ", due " + due);
                        }
                    }
                }
            });
            h.end();
        }
    }
}