package com.fadcam.fadrec.encoding;

import java.util.ArrayList;
import java.util.List;

/**
 * AUD-rec: pictures reach the file later than the screen gave them. One from before a pause that arrives after it used to lose
 * the whole pause and stand before pictures already written; Android 11's own reader gave up on such a film.
 */
public final class RecordingClockTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }
    static void nap(long ms) throws Exception { Thread.sleep(ms); }

    static boolean forward(List<Long> t) { for (int i = 1; i < t.size(); i++) if (t.get(i) <= t.get(i - 1)) return false; return true; }

    public static void main(String[] a) throws Exception {
        for (int film = 0; film < 2; film++) {
            String which = film == 0 ? "the screen: " : "the webcam beside it: ";
            RecordingClock c = new RecordingClock();
            long before = System.nanoTime();
            c.start();
            RecordingClock.Stream s = film == 0 ? null : c.newStream();
            List<Long> written = new ArrayList<>(), waiting = new ArrayList<>();
            long begin = System.nanoTime(), lastBefore = 0, inPause = 0, onItsWay = 0, last = 0, out = 0, paused = 0, shot11 = 0, shot12 = 0;
            for (int i = 0; i < 24; i++) {
                if (i == 12) { paused = System.nanoTime() / 1000; c.pause(); nap(30); onItsWay = System.nanoTime() / 1000; waiting.add(onItsWay); nap(270); inPause = System.nanoTime() / 1000; waiting.add(inPause); nap(150); out = System.nanoTime() / 1000 - paused; c.resume(); nap(5); }
                long p = System.nanoTime() / 1000;
                if (i == 11) { lastBefore = p; shot11 = p; }
                if (i == 12) shot12 = p;
                waiting.add(p);
                nap(10);
                while (waiting.size() > (i < 23 ? 5 : 0)) {      // five pictures are always still in the encoder
                    long at = s == null ? c.videoPtsUs(waiting.get(0)) : s.videoPtsUs(waiting.get(0));
                    long p0 = waiting.remove(0);
                    if (p0 == inPause) check(at < 0, which + "a picture from the pause is no part of the film");
                    else written.add(at);
                    if (p0 == onItsWay) check(at > last && at - last <= onItsWay - shot11 + 5_000, which + "one the encoder had taken already when the pause began is the last before it");
                    if (at >= 0) last = at;
                    if (p0 == lastBefore) check(at >= lastBefore - begin / 1000 - 1000 && at <= lastBefore - before / 1000 + 1000, which + "one from just before the pause keeps its place, though it arrives after it (" + at + ")");
                }
            }
            check(forward(written) && written.size() == 25, which + "no picture stands before the one before it (" + written.size() + ")");
            long gap = written.get(13) - written.get(11);
            check(gap > 0 && gap <= shot12 - shot11 - out + 5_000, which + "the pause is gone from the film (" + gap / 1000 + " ms between the pictures around it)");
        }
        RecordingClock d = new RecordingClock();
        d.start();
        long p1 = System.nanoTime();
        check(d.stamp(p1) == p1, "a picture keeps the time the screen gave it");
        d.pause();
        nap(20);
        long p2 = System.nanoTime();
        check(d.stamp(p2) == -1 && d.stamp(p2) == -1, "in a pause nothing is drawn, not even a picture drawn again");
        nap(20);
        d.resume();
        long from = System.nanoTime(), again = d.stamp(p2), to = System.nanoTime();
        check(again >= from && again <= to && d.videoPtsUs(again / 1000) >= 0, "after it the screen as it is now is drawn for now");
        long late = System.nanoTime();
        check(d.stamp(p2 + 5) == -1 && d.stamp(late) == late, "one from the pause that arrives only now is not drawn; the next one is");
        System.out.println("RecordingClockTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
