import com.fadcam.ui.faditor.timeline.PlayheadCatch;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;

/**
 * W1-P013 playhead rework: a scrubbing playhead is caught by a bookmark it passes, parks on it
 * exactly (so it lights up), and lets go as soon as the finger itself is out of reach. Plus
 * source checks that the timeline wires it in and that the time chip grows while scrubbing
 * again (that flag was never set any more, so the chip never grew).
 */
public class PlayheadCatchTest {
    static int pass = 0, fail = 0;

    static void check(boolean ok, String what) {
        if (ok) { pass++; System.out.println("PASS " + what); }
        else { fail++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] args) throws Exception {
        List<Long> marks = Arrays.asList(1000L, 5000L, 9000L);

        // nearest(): binary search picks the closer neighbour, honours the reach, 0 = off.
        check(PlayheadCatch.nearest(marks, 1040, 50) == 1000L, "nearest finds a mark within reach");
        check(PlayheadCatch.nearest(marks, 1060, 50) == Long.MIN_VALUE, "nearest ignores a mark out of reach");
        check(PlayheadCatch.nearest(marks, 4990, 50) == 5000L, "nearest finds the mark above");
        check(PlayheadCatch.nearest(marks, 9000, 0) == Long.MIN_VALUE, "reach 0 turns the catch off");
        check(PlayheadCatch.nearest(Arrays.<Long>asList(), 9000, 50) == Long.MIN_VALUE, "no marks, no catch");
        check(PlayheadCatch.nearest(marks, 99999, 50) == Long.MIN_VALUE, "past the last mark, no catch");

        // A slow scrub: 1 px = 10 ms (pxPerMs 0.1), reach 50 ms. The finger walks right in
        // 2 px (20 ms) steps from 900 ms. The drawn x is what the timeline would scroll to; the
        // finger x is recovered from it each step, as EditorTimelineView.scrubPlayheadBy does.
        float pxPerMs = 0.1f;
        PlayheadCatch c = new PlayheadCatch();
        float drawnX = 90f; // 900 ms
        long caughtFirstAt = -1, releasedAt = -1;
        int ticks = 0;
        long before = c.caughtMs();
        for (int i = 0; i < 20; i++) {
            float fingerX = c.fingerX(drawnX) + 2f;
            long fingerMs = Math.round(fingerX / pxPerMs);
            long shown = c.step(fingerX, fingerMs, marks, 50, pxPerMs);
            if (PlayheadCatch.newlyCaught(before, c.caughtMs())) ticks++;
            before = c.caughtMs();
            if (shown == 1000L && caughtFirstAt < 0) caughtFirstAt = fingerMs;
            if (caughtFirstAt >= 0 && releasedAt < 0 && shown != 1000L) releasedAt = fingerMs;
            drawnX = shown * pxPerMs;
        }
        check(caughtFirstAt == 960, "caught when the finger comes within reach (960 ms), got " + caughtFirstAt);
        check(releasedAt == 1060, "released as soon as the finger is out of reach (1060 ms), got " + releasedAt);
        check(ticks == 1, "one haptic tick per catch, got " + ticks);
        check(c.caughtMs() == Long.MIN_VALUE && c.residualPx() == 0f, "uncaught after walking off");

        // The finger is never trapped: after 20 steps of 2 px the finger is exactly 40 px on.
        check(Math.abs(c.fingerX(drawnX) - (90f + 40f)) < 0.01f, "finger position kept through the catch");

        // reset() starts a new touch clean.
        c.step(100f, 1000L, marks, 50, pxPerMs);
        check(c.caughtMs() == 1000L, "parked on the mark exactly");
        c.reset();
        check(c.caughtMs() == Long.MIN_VALUE && c.residualPx() == 0f, "reset clears the catch");

        // Source checks on the timeline.
        String src = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/timeline/EditorTimelineView.java")),
                StandardCharsets.UTF_8);
        check(src.contains("playheadScrubbing = true"), "the time chip's scrubbing flag is set again (chip grows)");
        check(src.contains("playheadScrubbing = false"), "the scrubbing flag clears when the finger lifts");
        check(count(src, "scrubPlayheadBy(distanceX);") == 2 && count(src, "scrubPlayheadBy(byX);") == 1,
                "timeline scrub, row-band scrub and after-pinch pan all go through the catch");
        check(src.contains("playheadCatch.reset()"), "each new touch starts uncaught");
        check(src.contains("clipSnapReach"), "the shared snap reach setting scales (and can turn off) the catch");

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static int count(String s, String needle) {
        int n = 0, i = 0;
        while ((i = s.indexOf(needle, i)) >= 0) { n++; i += needle.length(); }
        return n;
    }
}
