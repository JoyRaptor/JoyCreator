import com.fadcam.ui.faditor.export.ExportTimeLeft;

import java.util.Arrays;

/** The export screen's time left: hidden until it is real, about right once shown, never nothing while it works. */
public class ExportTimeLeftTest {
    static int failed = 0;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    static boolean is(long ms, int... want) { return Arrays.equals(ExportTimeLeft.rough(ms), want); }

    public static void main(String[] a) {
        // a steady 60 s export, read three times a second, whole percents as Media3 gives them
        for (boolean own : new boolean[]{true, false}) {
            ExportTimeLeft t = new ExportTimeLeft();
            long firstShown = -1, worst = 0, least = Long.MAX_VALUE;
            for (long now = 0; now < 60_000; now += 333) {
                float part = (int) (now / 600) / 100f;
                long got = t.update(part, own ? -1 : now < 600 ? -1 : 60_000 - now, now);
                if (got < 0) continue;
                if (firstShown < 0) firstShown = now;
                worst = Math.max(worst, Math.abs(got - (60_000 - now)));
                least = Math.min(least, got);
            }
            String who = own ? "own pace: " : "exporter's pace: ";
            check(who + "first shown between 3 and 12 s, at " + firstShown, firstShown >= 3000 && firstShown <= 12_000);
            check(who + "never more than 8 s out, was " + worst, worst <= 8000);
            check(who + "never nothing while it works, least " + least, least >= 1);
        }
        // a start that races and then settles: nothing wild is shown while the readings disagree
        ExportTimeLeft t = new ExportTimeLeft();
        long low = Long.MAX_VALUE;
        for (long now = 0; now < 100_000; now += 333) {
            float part = now < 5000 ? now / 20_000f : 0.25f + (now - 5000) / 95_000f * 0.75f;
            long got = t.update(part, now < 5000 ? 15_000 - now : 100_000 - now, now);
            if (got > 0 && now > 8000) low = Math.min(low, got - (100_000 - now));
        }
        check("a racing start is not believed later on, off by " + low, low > -15_000);
        // stuck: the promise runs out
        t = new ExportTimeLeft();
        for (long now = 0; now < 30_000; now += 333) t.update(now / 40_000f, 40_000 - now, now);
        check("stuck long past its promise: nothing", t.update(0.75f, -1, 90_000) == -1);
        // an export already under way when the screen opens
        t = new ExportTimeLeft();
        long got = -1;
        for (long now = 0; now < 10_000; now += 333) got = t.update(0.5f + now / 100_000f, -1, now);
        check("opened half way: about 40 s, was " + got, got > 34_000 && got < 46_000);
        // a slow one, 46 minutes: said within its first 6%, not after 8%
        t = new ExportTimeLeft();
        long at = -1;
        for (long now = 0; now < 300_000 && at < 0; now += 333) if (t.update((int) (now / 27_600) / 100f, -1, now) > 0) at = now;
        check("a slow export says so by 6%, at " + at / 1000 + " s", at > 0 && at <= 6 * 27_600);
        // the next export starts afresh
        check("a new export says nothing at first", t.update(0f, -1, 200_000) == -1 && t.update(0.01f, 5000, 200_333) == -1);

        check("0 and 6 s: a few seconds", is(0, 0) && is(6000, 0));
        check("19 s: 20 seconds", is(19_000, 1, 20));
        check("58 s and 80 s: a minute", is(58_000, 2, 1) && is(80_000, 2, 1));
        check("12 min 40 s: 13 minutes", is(760_000, 2, 13));
        check("59 min 50 s: an hour", is(3_590_000, 3, 1, 0));
        check("83 min: 1 h 20 min", is(83 * 60_000L, 3, 1, 20));
        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
