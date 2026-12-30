package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
/**
 * STATE walk: a cut keeps every frame up to it, paused and in the film. One film is cut twice, once between two of its frames and once
 * on one, so its frames must still come one by one with none left out and none standing still; the last piece plays twice as fast and
 * is followed by another film. (Films with B-frames, which the fault was about, cannot be made on this emulator.)
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkCutFramesTest {
    @Test public void everyFrameUpToTheCut() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-cut-frames")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            FaditorProject p = StateWalkFilmHand.project("cut frames");
            h.open(p);
            f.ownFilms();
            int none = h.steps();
            f.split(1510, 0);
            f.split(3000, 1);
            f.speed(2, "2x", 2f);
            f.order("cut", "AAAB");
            int all = h.steps();
            long[] at = {1470, 1505, 1515, 2970, 2995, 3005, 3490, 3505};
            Bitmap[] cut = f.previews("1-paused", 1, at);
            h.look.step("2-undone-and-done-again", () -> {
                h.undoTo(none);
                f.isDue("undone", f.preview("2-undone", 1, 1505), 1505, 1);
                h.redoTo(all);
                h.same("done again", f.preview("2-redone", 1, 1505), cut[1]);
            });
            h.leaveAndReopen();
            f.order("reopened", "AAAB");
            f.previews("3-reopened", 1, 1505, 2995, 3490);
            String film = h.export();
            h.look.step("4-the-film-is-the-preview", () -> h.filmIsThePreview(film, "4-film", at, cut));
            h.look.step("5-cut-between-two-frames", () -> oneByOne(f, film, 1200, 1850));
            h.look.step("5-cut-on-a-frame", () -> oneByOne(f, film, 2650, 3190));
            h.look.step("6-last-frames-of-the-fast-piece", () -> {
                List<StateWalkFilmHand.Seen> seen = f.frames(film, 3200, 3800, new ArrayList<>());
                int b = 0;
                while (b < seen.size() && seen.get(b).film == 'A') b++;
                if (b == 0 || b == seen.size()) throw new AssertionError("the cut from film A to film B is not in " + seen);
                if (seen.get(b - 1).frame < 116.5) throw new AssertionError("the last frame before the cut is " + seen.get(b - 1) + ", of 119");
                if (seen.get(b).film != 'B' || seen.get(b).frame > 1.6) throw new AssertionError("the first frame after the cut is " + seen.get(b));
                for (int i = 1; i < b; i++) {
                    double by = seen.get(i).frame - seen.get(i - 1).frame;
                    if (by < 0.5 || by > 3.5) throw new AssertionError("twice as fast, " + seen.get(i - 1) + " is followed by " + seen.get(i));
                }
            });
            h.look.step("6-first-frames-of-the-next-film", () -> {
                List<StateWalkFilmHand.Seen> seen = f.frames(film, 3495, 3990, new ArrayList<>());
                for (int i = 1; i < seen.size(); i++) {
                    double by = seen.get(i).frame - seen.get(i - 1).frame;
                    if (seen.get(i).film != 'B' || by < 0.5 || by > 1.5) throw new AssertionError(seen.get(i - 1) + " is followed by " + seen.get(i));
                }
            });
            h.end();
        }
    }

    /** Over a cut that changes nothing the film's frames go on one by one. */
    private static void oneByOne(StateWalkFilmHand f, String film, double from, double to) throws Exception {
        List<StateWalkFilmHand.Seen> seen = f.frames(film, from, to, new ArrayList<>());
        List<String> wrong = new ArrayList<>();
        for (int i = 1; i < seen.size(); i++) {
            double by = seen.get(i).frame - seen.get(i - 1).frame;
            if (seen.get(i).film != 'A' || by < 0.5 || by > 1.5) wrong.add(seen.get(i - 1) + " is followed by " + seen.get(i));
        }
        if (seen.size() < 8 || !wrong.isEmpty()) throw new AssertionError(seen.size() + " frames read; " + wrong);
    }
}