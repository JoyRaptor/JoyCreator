package com.fadcam.vislab.studio;

import com.fadcam.vislab.audio.Features;

/** STU-1tp: what a look heard on its earlier ticks comes back step for step. */
public final class SoundPastTest {
    private static int bad;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) bad++;
    }

    private static Features step(int i) {
        Features f = new Features();
        f.bass = i; f.kick = i * 2; f.bassAcc = i * 3; f.levelAcc = i * 5; f.punch = i * 7; f.bpm = i * 11;
        f.shocks[7] = i * 13; f.shockCount = i % 8;
        return f;
    }

    public static void main(String[] a) {
        SoundPast p = new SoundPast();
        Features f = new Features();
        p.at(0, f);
        check("nothing heard yet: silence", f.bass == 0 && f.shockCount == 0);
        for (int i = 1; i <= 3000; i++) p.add(step(i));
        boolean same = true;
        for (int b = 0; b < SoundPast.STEPS; b++) {
            p.at(b, f);
            int i = 3000 - b;
            same &= f.bass == i && f.kick == i * 2 && f.bassAcc == i * 3 && f.levelAcc == i * 5 && f.punch == i * 7
                    && f.bpm == i * 11 && f.shocks[7] == i * 13 && f.shockCount == i % 8;
        }
        check("every kept step comes back as it was", same);
        p.at(SoundPast.STEPS, f);
        check("before the first kept step: silence, the running totals where they began",
                f.bass == 0 && f.punch == 0 && f.bassAcc == (3000 - SoundPast.STEPS + 1) * 3);
        p.endAt(10f, 20f);
        p.at(0, f);
        Features g = new Features();
        p.at(1, g);
        check("the running totals end where the other analysis is, their steps unchanged",
                f.bassAcc == 10 && f.levelAcc == 20 && g.bassAcc == 7 && g.levelAcc == 15);
        p.clear();
        for (int i = 0; i < 132; i++) p.add(step(i));
        p.settle(1);
        check("after a jump only the newest step is trusted", p.settled() == 1);
        p.add(step(1));
        check("each step played after it is trusted too", p.settled() == 2);
        System.out.println(bad == 0 ? "PASS" : "FAILED " + bad);
        System.exit(bad == 0 ? 0 : 1);
    }
}
