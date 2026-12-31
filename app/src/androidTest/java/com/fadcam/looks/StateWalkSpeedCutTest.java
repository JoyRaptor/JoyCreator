package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
/**
 * STATE walk: splits and saved trims keep the length. A clip three times as fast (a length that is no whole number) is split three times:
 * the project stays as long as it was and the film after it stays where it was. And a project whose saved clip end lies past its film's
 * last frame opens with that end held to the film, also when the length it noted for that film is too long.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkSpeedCutTest {
    @Test public void aFastClipSplitThreeTimes() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-speed-cut")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            h.open(StateWalkFilmHand.project("speed cut"));
            f.speed(0, "3x", 3f);
            int fast = h.steps();
            long length = f.timeline().getTotalDurationMs();
            long[] at = {250, 700, 1200, 1400, 3000};
            Bitmap[] before = f.previews("1-fast", 3, at);
            long[] cuts = {401, 777, 1102};
            for (int i = 0; i < cuts.length; i++) {
                f.split(cuts[i], i);
                long now = f.timeline().getTotalDurationMs();
                int k = i;
                h.look.step("2-as-long-after-" + cuts[i], () -> {
                    h.look.info(f.told());
                    if (now != length) throw new AssertionError("split at " + cuts[k] + ": " + now + " ms, before " + length);
                });
            }
            f.order("split", "AAAAB");
            int all = h.steps();
            Bitmap[] cut = f.previews("3-split", 3, at);
            same(h, "3-split", cut, before, at);
            h.look.step("4-undone-and-done-again", () -> {
                h.undoTo(fast);
                h.same("undone", f.preview("4-undone", 3, 1400), before[3]);
                h.redoTo(all);
                if (f.timeline().getTotalDurationMs() != length) throw new AssertionError("done again: " + f.told());
                h.same("done again", f.preview("4-redone", 3, 1400), before[3]);
            });
            h.leaveAndReopen();
            h.look.step("5-reopened-as-long", () -> {
                f.order("reopened", "AAAAB");
                if (f.timeline().getTotalDurationMs() != length) throw new AssertionError("reopened: " + f.told() + ", before " + length);
            });
            same(h, "5-reopened", f.previews("5-reopened", 3, 700, 1400), new Bitmap[]{before[1], before[3]}, new long[]{700, 1400});
            h.look.step("6-the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "6-film", at, before));
            h.end();
        }
    }

    @Test public void aSavedEndPastTheFilm() throws Exception { savedEnd("walk-saved-end", StateWalkFilmHand.B_MS); }

    /** The film was put back shorter than it was when the project noted its length. */
    @Test public void aSavedEndPastAFilmThatGotShorter() throws Exception { savedEnd("walk-saved-end-shorter", 4500); }

    private static void savedEnd(String group, long noted) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand(group)) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            FaditorProject p = StateWalkFilmHand.project("saved end");
            android.net.Uri film = p.getTimeline().getClip(1).getSourceUri();
            p.getTimeline().removeClip(1);
            p.getTimeline().addClip(new com.fadcam.ui.faditor.model.Clip("long-end", film, 0, 4500, noted));
            h.open(p);
            h.look.step("1-held-to-the-film", () -> {
                h.look.info(f.told());
                long is = f.timeline().getTotalDurationMs();
                if (Math.abs(is - 7000) > 40) throw new AssertionError("the project is " + is + " ms long, its films 7000");
            });
            long[] at = {4100, 6900};
            Bitmap[] seen = f.previews("2-to-the-last-frame", 1, at);
            h.look.step("3-the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "3-film", at, seen));
            h.end();
        }
    }

    private static void same(StateWalkMaskHand h, String what, Bitmap[] seen, Bitmap[] want, long[] at) {
        for (int i = 0; i < at.length; i++) {
            int k = i;
            h.look.step(what + "-as-before-" + at[i], () -> h.same(what + " at " + at[k], seen[k], want[k]));
        }
    }
}