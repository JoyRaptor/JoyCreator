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

        // five dissolves on a phone whose players take 150 ms to get going
        long lead = 60, behind = 0, last = 0;
        for (int i = 0; i < 5; i++) {
            last = lead - 150;
            behind -= last;
            lead = NextClipClock.learn(lead, last);
        }
        check(behind < 200, "five in a row stay together: " + behind + " ms behind");
        check(Math.abs(last) <= 6, "it learns the phone: the fifth is " + last + " ms off");
        check(NextClipClock.learn(390, -900) == 400 && NextClipClock.learn(10, 900) == 0, "within reason");
        System.out.println("NextClipClockTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
