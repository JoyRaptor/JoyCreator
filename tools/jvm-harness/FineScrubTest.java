package com.fadcam.ui.player;

import java.util.TreeSet;

/** PLAY-g2 (12-27): with a finger on the player's bar every frame of a film can be reached, short or long. */
public class FineScrubTest {
    static int failed;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    public static void main(String[] a) {
        int w = 984;                 // a phone's bar: 328 dp at 3 px each
        float d = 3f;
        for (long len : new long[]{5_000, 60_000, 3_600_000}) for (float fps : new float[]{24, 30, 60}) {
            float frame = 1000f / fps;
            String name = len / 1000 + " s at " + (int) fps + " frames a second: ";
            // to the middle on the bar, up, then slowly right, a dp at a time
            FineScrub s = new FineScrub(w / 2f, w, d, len, frame);
            long mid = s.ms();
            check(name + "the bar goes to where it is touched (" + mid + ")", Math.abs(mid - len / 2) <= 1);
            check(name + "lifting the finger moves nothing", s.move(w / 2f, 60 * d) == mid && s.move(w / 2f, 130 * d) == mid);
            TreeSet<Long> seen = new TreeSet<>();
            float x = w / 2f;
            for (int i = 0; i < 100; i++) seen.add((long) Math.floor(s.move(x += d, 130 * d) / frame));
            boolean all = seen.last() - seen.first() + 1 == seen.size();
            check(name + "up there it goes through every frame, none skipped (" + seen.size() + " in 100 dp)", all && seen.size() >= 4 && seen.size() <= 14);
            check(name + "a frame is wide enough to aim at (" + s.frameDp() + " dp)", s.frameDp() >= 7.9f);
            long before = s.ms();
            check(name + "going back down moves nothing", s.move(x, 0) == before);
            s.move(w + 50, 0);
            check(name + "the end is in reach", s.ms() == len);
            s.move(-20, 0);
            check(name + "the start is in reach", s.ms() == 0);
        }
        FineScrub s = new FineScrub(400, w, d, 0, 33);
        check("a film of unknown length stays at 0", s.move(500, 0) == 0);
        check("the time is told to the hundredth", PlayerRule.fineClock(63_420).equals("1:03.42"));
        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
