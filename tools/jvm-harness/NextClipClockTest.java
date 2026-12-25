import com.fadcam.ui.faditor.player.NextClipClock;

/** The next clip starts in time to be in step when it takes over (AUD-live2). */
public final class NextClipClockTest {
    private static int pass, fail;

    private static void check(boolean ok, String what) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) {
        check(!NextClipClock.near(1000, 4001, 1f), "3 s ahead and not a moment sooner");
        check(NextClipClock.near(1000, 4000, 1f), "3 s ahead");
        check(NextClipClock.near(0, 6000, 2f), "a clip at 2x gets there in half the time");
        check(!NextClipClock.near(0, 6000, 1f), "at 1x it does not");
        check(!NextClipClock.near(0, Long.MAX_VALUE, 1f), "a loop that comes round again has no next clip yet");
        check(NextClipClock.startsIn(1000, 1400, 1f, 60) == 340, "told to play 60 ms early");
        check(NextClipClock.startsIn(1000, 1400, 2f, 60) == 140, "in wall time, at 2x");
        check(NextClipClock.due(1700, 1400, 1f, 1f) == 300, "under the blend it runs along");
        check(NextClipClock.due(1700, 1400, 2f, 0.5f) == 75, "each at its own speed");
        check(NextClipClock.off(250, 300, 1f) == -50 && NextClipClock.off(75, 75, 0.5f) == 0
                && NextClipClock.off(100, 75, 0.5f) == 50, "off in wall time");
        check(NextClipClock.fits(-250) && !NextClipClock.fits(-251) && NextClipClock.fits(1000) && !NextClipClock.fits(1001), "a little behind or a second ahead it goes on from where it is; further off it is moved");
        check(NextClipClock.putRight(-91, 500) && !NextClipClock.putRight(-90, 500)
                && !NextClipClock.putRight(-300, 499), "put right only with time to settle");

        // five dissolves on a phone whose clips are heard 260 ms after "play"; at first its players say 190
        long lead = 130, behind = 0, last = 0;
        for (int i = 0; i < 5; i++) {
            last = Math.max(0, 260 - lead);
            behind += last;
            long since = NextClipClock.SETTLED_MS + 20;
            lead = NextClipClock.learn(lead, NextClipClock.took(since, since - 260, 1f), i == 0);
        }
        check(behind == 130, "only the very first is late: " + behind + " ms");
        check(last == 0, "it learns the phone: the fifth is " + last + " ms late");
        check(NextClipClock.took(1200, 1900, 2f) == 250, "a clip at 2x plays twice as much of itself");
        check(NextClipClock.learn(200, 260, false) == 230, "later ones go half way: one slow start is not the rule");
        check(NextClipClock.learn(200, 900, false) == 200 && NextClipClock.learn(200, -5, true) == 200, "a start that hung, or was moved, teaches nothing");
        System.out.println("NextClipClockTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
