package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, the end of a film of ONE clip (STU-pauseshift), beside StateWalkFilmEndTest. The player has the whole file there, not one cut
 * for it, and an exact seek shows the first frame at or after a place: for the last frame (59) the first that was cut away (60).
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFilmEndOneClipTest {
    private final StateWalkFilmEndHand w = new StateWalkFilmEndHand();

    @Test public void cutInTheFile() throws Exception {
        w.walk("walk-end-one-cut", () -> {
            w.open("cut", "A2000", c -> { });
            w.jumped("cut-at-2000", 2000, 1997);
            w.jumped("cut-at-1999", 1999, 1997);
            w.jumped("cut-at-1980", 1980, 1980);
            w.jumped("cut-at-1900", 1900, 1902);   // before the last frame nothing is changed: the frame at 1900 itself
            w.playedOut("cut-played-out", 800, 1997);
            w.saved("cut", 1997);
            w.noted(() -> w.playsAnew("cut"));
        });
    }

    /** The film is loaded anew while the playhead is at its end: closed and opened again, back from behind another app, and Undo of a cut. */
    @Test public void loadedAnew() throws Exception {
        w.walk("walk-end-one-anew", () -> {
            w.open("anew", "A2000", c -> { });
            w.jumped("anew-before", 2000, 1997);
            w.h.leaveAndReopen();
            w.h.letGo();
            w.h.look.info("opened again the playhead stands at " + w.e.s.head() + " of " + w.total());
            w.jumped("anew-opened-again", 2000, 1997);

            w.h.awayAndBack();
            w.noted(() -> w.shows("anew-back-from-behind", 1997));
            w.noted(() -> w.stands("anew-back-from-behind", 2000));

            int steps = w.h.steps();
            w.e.s.choose(0);
            w.h.playhead(1000);
            w.h.tool("Split");
            if (w.e.s.clips() != 2) throw new AssertionError("Split left " + w.e.s.clips() + " clips");
            w.h.letGo();
            w.jumped("anew-in-two", 2000, 1997);
            w.h.undoTo(steps);
            if (w.e.s.clips() != 1) throw new AssertionError("Undo left " + w.e.s.clips() + " clips");
            Look.sleep(1500);
            w.noted(() -> w.shows("anew-undone", 1997));
            w.noted(() -> w.stands("anew-undone", 2000));
            w.noted(() -> w.playsAnew("anew-undone"));
        });
    }
    /** The trim's end is the file's: nothing after it could be shown. */
    @Test public void theWholeFile() throws Exception {
        w.walk("walk-end-one-whole", () -> {
            w.open("whole", "A4000", c -> { });
            w.jumped("whole-at-4000", 4000, 3997);
            w.playedOut("whole-played-out", 2800, 3997);
            w.saved("whole", 3997);
            w.noted(() -> w.playsAnew("whole"));
        });
    }

    /** Shorter than one frame: its only frame, and no place before the clip's start. */
    @Test public void lessThanAFrame() throws Exception {
        w.walk("walk-end-one-short", () -> {
            w.open("short", "A20", c -> { });
            w.h.look.info("the film is " + w.total() + " ms long");
            w.jumped("short-at-its-end", w.total(), 1);
        });
    }
}
