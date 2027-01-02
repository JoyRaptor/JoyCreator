package com.fadcam.media;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** AUD-rec: the take's clock with its pauses, when a sound was heard, and one 0 for pictures and sound. */
public final class TakeTimesTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }
    static final long MS = 1_000_000L, S = 1000 * MS;

    // ── the clock ──

    static void clock() {
        TakeClock c = new TakeClock();
        long t0 = 5_000 * S;
        check(c.at(t0) == 0 && c.nextIn(t0) == Long.MAX_VALUE, "before a take nothing belongs to it");
        c.start(t0);
        check(c.at(t0 + 2 * S) == 2_000_000 && c.at(t0 - S) == 0 && c.nextIn(t0 - S) == t0, "it counts from its start");
        c.pause(t0 + 3 * S);
        check(c.paused() && c.at(t0 + 9 * S) == 3_000_000 && c.nextIn(t0 + 4 * S) == Long.MAX_VALUE, "in a pause it stands still");
        c.resume(t0 + 10 * S);
        c.pause(t0 + 12 * S);
        c.resume(t0 + 13 * S);
        check(c.at(t0 + 14 * S) == 6_000_000, "two pauses are taken out");
        check(c.at(t0 + 2_900 * MS) == 2_900_000 && c.nextIn(t0 + 2_900 * MS) == t0 + 2_900 * MS, "a word said just before a pause keeps its place, however late it arrives");
        check(c.nextIn(t0 + 5 * S) == t0 + 10 * S && !c.in(t0 + 5 * S) && c.in(t0 + 11 * S) && c.in(t0 - S), "what was in a pause is told from what was not");
        c.resume(t0 + 20 * S);
        check(c.at(t0 + 21 * S) == 13_000_000, "a second Resume changes nothing");
        long nano = 100 * S, elapsed = 400 * S;
        check(TakeClock.pictureTime(nano - 30 * MS, nano, elapsed) == nano - 30 * MS, "a camera on the running clock");
        check(TakeClock.pictureTime(elapsed - 30 * MS, nano, elapsed) == nano - 30 * MS, "a camera that counts the time asleep");
        check(TakeClock.pictureTime(nano - 30 * MS, nano, nano + 3 * MS) == nano - 30 * MS, "a phone that hardly slept: the same");
        check(TakeClock.pictureTime(77, nano, elapsed) == -1 && TakeClock.pictureTime(nano + 5 * S, nano, elapsed) == -1, "a clock of its own is told apart");
    }

    // ── when it was heard ──

    /** A made-up microphone: its samples come 25 ms late, in bursts of 20 ms; the reader now and then sleeps. */
    static final class Mic {
        static final int RATE = 48_000;
        final Random r;
        final long begin;
        long now, read;
        long offset;       // what Android's count has that ours has not
        long skipped;      // samples lost because nobody read
        Mic(long begin, int seed) { this.begin = begin; now = begin; r = new Random(seed); }
        long there() { return Math.max(0, (now - begin - 25 * MS) / (20 * MS) * 960); }
        long truth(long sample) { return begin + (sample) * S / RATE; }
    }

    /** @return how far off the worst block was after {@code settle} blocks, in ms */
    static double hear(HeardClock h, Mic m, int blocks, int n, boolean stamps, double lies, int settle, boolean[] back) {
        double worst = 0;
        long last = Long.MIN_VALUE;
        for (int b = 0; b < blocks; b++) {
            if (m.r.nextInt(30) == 0) m.now += (50 + m.r.nextInt(500)) * MS;   // a busy phone
            boolean fresh = false;
            while (m.there() - m.read - m.skipped < n) { m.now += 20 * MS; fresh = true; }
            m.now += m.r.nextInt(3) * MS;
            long pos = m.there() + m.offset, when = m.truth(m.there()) + (long) (m.r.nextGaussian() * 0.3 * MS);
            boolean lie = m.r.nextDouble() < lies;
            long got = h.heard(n, m.now, fresh && m.there() - m.read - m.skipped - n < 960, stamps ? lie ? 12 : pos : 0, stamps ? lie ? m.now + 9 * S : when : 0);
            if (got <= last) back[0] = true;
            last = got;
            if (b >= settle) worst = Math.max(worst, Math.abs(got - m.truth(m.read + m.skipped)) / 1e6);
            m.read += n;
        }
        return worst;
    }

    static void heard() {
        boolean[] back = {false};
        double worst = 0, noStamps = 0, liar = 0, cumulative = 0, first = 0;
        for (int s = 0; s < 20; s++) {
            worst = Math.max(worst, hear(new HeardClock(48000), new Mic(s * S + 1, s), 1500, 2048, true, 0, 1, back));
            noStamps = Math.max(noStamps, hear(new HeardClock(48000), new Mic(s * S + 1, s), 1500, 2048, false, 0, 30, back));
            liar = Math.max(liar, hear(new HeardClock(48000), new Mic(s * S + 1, s), 1500, 2048, true, 0.2, 30, back));
        }
        check(worst < 2, "with Android's stamps every block is known to the millisecond, however late it is read (" + worst + " ms)");
        check(noStamps < 60, "without any, to within what a microphone needs to answer (" + noStamps + " ms)");
        check(liar < 60, "stamps that jump about are not believed (" + liar + " ms)");
        // stopped and started again: Android goes on counting, or begins at 0
        for (int way = 0; way < 4; way++) {
            HeardClock h = new HeardClock(48000);
            Mic a = new Mic(S, 4);
            hear(h, a, 200, 2048, true, 0, 1, back);
            Mic b = new Mic(a.now + 4 * S, 5);
            if (way > 0) b.offset = a.read + (way - 1) * 2400;      // with what it had when it was stopped, 0, 50 or 100 ms
            h.restarted();
            first = Math.max(first, hear(h, b, 14, 2048, true, 0, 1, back));
            cumulative = Math.max(cumulative, hear(h, b, 400, 2048, true, 0, 1, back));
        }
        check(cumulative < 8 && first < 40, "after a pause too, whichever way Android counts and whatever it threw away: " + cumulative + " ms off at most, " + first + " in the first half second");
        check(!back[0], "and it never runs backwards");
        HeardClock h = new HeardClock(48000);
        Mic m = new Mic(S, 9);
        hear(h, m, 100, 2048, true, 0, 1, back);
        long at = m.truth(m.read), s1 = h.silence(4800, m.now + 1500 * MS), s2 = h.silence(4800, m.now + 1600 * MS);
        check(Math.abs(s1 - at) < 3 * MS && s2 == s1 + 100 * MS, "silence for a dead microphone goes on from the last sound");
        h.reopened();
        Mic n = new Mic(m.now + 2 * S, 10);
        check(hear(h, n, 200, 2048, true, 0, 1, back) < 2 && !back[0], "one that was opened again is right from its first block");
    }

    // ── into the encoder ──

    /** An encoder that takes 1000 samples at a time and now and then has no room; it writes down what stands where. */
    static final class Encoder implements SoundFeed.Into {
        final Random r = new Random(2);
        final List<long[]> pieces = new ArrayList<>();      // at, samples, first sample's mark
        ByteBuffer b;
        @Override public ByteBuffer room() { b = r.nextInt(4) == 0 ? null : ByteBuffer.allocate(2000); return b; }
        @Override public void give(int bytes, long at) { pieces.add(new long[]{at, bytes / 2, b.getShort(0)}); }
        long samples() { long n = 0; for (long[] p : pieces) n += p[1]; return n; }
    }

    static ByteBuffer hum(int n) { ByteBuffer b = ByteBuffer.allocate(n * 2); for (int i = 0; i < n; i++) b.putShort(i * 2, (short) 7); return b; }

    static void feed() {
        TakeClock c = new TakeClock();
        c.start(S);
        Encoder e = new Encoder();
        SoundFeed f = new SoundFeed(e, 48000, 1, c);
        long at = S;
        for (int i = 0; i < 100; i++, at += 2048 * S / 48000) f.feed(hum(2048), 4096, at, () -> true);
        check(e.samples() == 204_800, "an encoder with no room for a moment loses nothing (" + e.samples() + " of 204800)");
        // a pause of 5 s; the microphone threw its last 100 ms away
        c.pause(at + 100 * MS);
        c.resume(at + 5_100 * MS);
        long back = at + 5_100 * MS;
        for (int i = 0; i < 100; i++, back += 2048 * S / 48000) f.feed(hum(2048), 4096, back - 30 * MS, () -> true);
        long silent = 0, off = 0, sum = 0;
        for (long[] p : e.pieces) {
            if (p[2] == 0) silent += p[1];
            off = Math.max(off, Math.abs(p[0] - sum * 1_000_000 / 48000));
            sum += p[1];
        }
        check(Math.abs(silent - 4800) < 100, "what the microphone threw away at a pause is silence (" + silent * 1000 / 48000 + " ms)");
        check(off < 1000, "so every sample stands where its count says, for a player that runs straight on (" + off + " us)");
        check(Math.abs(sum - (409_600 + 4800 - 1440)) < 100, "and what was heard in the pause is left out (" + sum + ")");
        // a microphone that comes on after the take began: Android's own reader begins every track at 0
        e = new Encoder();
        f = new SoundFeed(e, 48000, 1, c = new TakeClock());
        c.start(S);
        for (int i = 0; i < 100; i++) f.feed(hum(2048), 4096, S + 640 * MS + i * 2048L * S / 48000, () -> true);
        silent = 0;
        for (long[] p : e.pieces) if (p[2] == 0) silent += p[1];
        check(e.pieces.get(0)[0] == 0 && Math.abs(silent - 640 * 48) < 5, "a microphone that is late is silence from the beginning (" + silent / 48 + " ms)");
        // a microphone that goes on listening through three pauses: not a sample too many or too few, wherever a block is cut
        e = new Encoder();
        f = new SoundFeed(e, 48000, 1, c = new TakeClock());
        c.start(S);
        long rested = 0;
        for (int k = 0; k < 3; k++) {
            long from = S + (k + 1) * 3 * S + k * 7_130_000, until = from + S + k * 11_770_000;
            c.pause(from);
            c.resume(until);
            rested += until - from;
        }
        long heard = 12 * 48000 / 2048 * 2048;
        for (int i = 0; i < heard; i += 2048) f.feed(hum(2048), 4096, S + i * S / 48000, () -> true);
        off = sum = silent = 0;
        for (long[] p : e.pieces) {
            if (p[2] == 0) silent += p[1];
            off = Math.max(off, Math.abs(p[0] - sum * 1_000_000 / 48000));
            sum += p[1];
        }
        check(off < 100 && silent == 0 && Math.abs(sum - (heard - rested * 48 / 1_000_000)) < 6, "a block that a pause begins in is cut at the sample (" + off + " us off, " + sum + ")");
        e = new Encoder();
        f = new SoundFeed(e, 48000, 1, c = new TakeClock());
        c.start(S);
        at = S;
        for (int i = 0; i < 3000; i++, at += 2048 * S / 48000 + 5_000) f.feed(hum(2048), 4096, at, () -> true);
        silent = 0;
        for (long[] p : e.pieces) if (p[2] == 0) silent += p[1];
        check(silent == 0 && Math.abs(e.pieces.get(e.pieces.size() - 1)[0] - (at - S) / 1000) < 60_000, "two clocks that drift apart are no hole; the stamps follow");
        int[] calls = {0};
        SoundFeed full = new SoundFeed(new SoundFeed.Into() {
            @Override public ByteBuffer room() { calls[0]++; try { Thread.sleep(10); } catch (InterruptedException x) { throw new RuntimeException(x); } return null; }
            @Override public void give(int bytes, long us) { }
        }, 48000, 1, c);
        long t = System.nanoTime();
        full.feed(hum(2048), 4096, S, () -> true);
        check(System.nanoTime() - t >= 2 * S && System.nanoTime() - t < 20 * S && calls[0] > 5, "an encoder that takes nothing for two seconds is given up on, not waited for for ever");
    }

    // ── an encoder that stalls (CAP-soundhole) ──

    /** A second of sound, then an encoder that is full for so many tries of 2 s, then two more seconds from {@code goesOn} on. */
    static Stalled stall(int tries, long goesOn, boolean stops) {
        Stalled s = new Stalled();
        TakeClock c = new TakeClock();
        c.start(S);
        SoundFeed f = new SoundFeed(s, 48000, 1, c);
        f.onLost(() -> { s.told++; return true; });
        for (int i = 0; i < 24; i++) f.feed(hum(2000), 4000, S + i * 2000L * S / 48000, () -> true);
        s.full = true;
        long since = System.nanoTime();
        for (int i = 0; i < tries; i++) f.feed(hum(2000), 4000, 2 * S + i * 2 * S, () -> !stops || System.nanoTime() - since < 300 * MS);
        s.full = false;
        s.toldInTime = s.told;
        if (!stops) for (int i = 0; i < 48; i++) f.feed(hum(2000), 4000, S + goesOn + i * 2000L * S / 48000, () -> true);
        return s;
    }

    static final class Stalled implements SoundFeed.Into {
        final List<long[]> pieces = new ArrayList<>();
        boolean full;
        int told, toldInTime;
        ByteBuffer b;
        @Override public ByteBuffer room() {
            if (full) try { Thread.sleep(10); } catch (InterruptedException x) { throw new RuntimeException(x); }
            return b = full ? null : ByteBuffer.allocate(4000);
        }
        @Override public void give(int bytes, long at) { pieces.add(new long[]{at, bytes / 2, b.getShort(0)}); }
        long ms(boolean silent) { long n = 0; for (long[] p : pieces) if ((p[2] == 0) == silent) n += p[1]; return n / 48; }
        long lastEnds() { long[] p = pieces.get(pieces.size() - 1); return p[0] / 1000 + p[1] / 48; }
    }

    static void stalls() {
        Stalled s = stall(1, 3 * S, false);
        check(Math.abs(s.ms(true) - 2000) < 5 && s.ms(false) == 3000, "a hole of 2 s is filled with silence (" + s.ms(true) + " ms of silence, " + s.ms(false) + " ms of sound), so the film's sound is as long as its picture");
        check(s.told == 1, "  and that sound was lost is told, once (" + s.told + ")");
        check(s.toldInTime == 1, "  as soon as it is lost, not when the encoder goes on (" + s.toldInTime + ")");
        s = stall(3, 7 * S, false);
        check(Math.abs(s.ms(true) - 6000) < 5 && s.ms(false) == 3000 && Math.abs(s.lastEnds() - 9000) < 5, "a hole of 6 s is silence too (" + s.ms(true) + " ms): Android's own reader loses all sound after one that is left open");
        check(s.told == 1, "  and that is told, once, however often the encoder was given up on (" + s.told + ")");
        s = stall(1, 0, true);
        check(s.told == 0, "a recorder that stops while the encoder is full has lost nothing to tell of (" + s.told + ")");
    }

    // ── the sound's own thread stands still, and nobody asks the encoder (CAP-soundhole) ──

    /** The take is over and its last picture stands there. A recorder that cannot be told has nobody to tell. */
    static void over(SoundFeed f, long pictureUs) {
        try {
            java.lang.reflect.Method m = SoundFeed.class.getDeclaredMethod("over", long.class);
            m.setAccessible(true);
            m.invoke(f, pictureUs);
        } catch (NoSuchMethodException e) {     // as it was before
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    /** A second of sound, a hole, a second of sound, and so on; {@code paused}: the take rests for a hundred seconds as well. */
    static Stalled stood(long forMs, int times, boolean paused, long tailMs) {
        Stalled s = new Stalled();
        TakeClock c = new TakeClock();
        c.start(S);
        SoundFeed f = new SoundFeed(s, 48000, 1, c);
        f.onLost(() -> { s.told++; return true; });
        long at = S;
        for (int k = 0; k <= times; k++) {
            for (int i = 0; i < 24; i++, at += 2000L * S / 48000) f.feed(hum(2000), 4000, at, () -> true);
            if (k == times) break;
            at += forMs * MS;
            if (paused) { c.pause(at); at += 100 * S; c.resume(at); }
        }
        over(f, c.at(at) + tailMs * 1000);
        return s;
    }

    /** So many minutes in blocks of 42 ms that come a little early or late by chance; {@code lost}: so often 20 ms are really missing. */
    static Stalled hour(int minutes, int lost, long[] lateMs) {
        Stalled s = new Stalled();
        TakeClock c = new TakeClock();
        c.start(S);
        SoundFeed f = new SoundFeed(s, 48000, 1, c);
        f.onLost(() -> { s.told++; return true; });
        Random r = new Random(7);
        long blocks = minutes * 60L * 24, at = S, each = 2000L * S / 48000, sum = 0;
        for (long i = 0; i < blocks; i++, at += each) {
            if (lost > 0 && i % (blocks / lost) == 5) at += 20 * MS;
            long off = r.nextInt(4) == 0 ? r.nextInt(41) : 0;
            sum += off;
            f.feed(hum(2000), 4000, at + off * MS, () -> true);
        }
        lateMs[0] = sum;
        over(f, c.at(at));
        return s;
    }

    /** Sound to 2 s and from 10 s on ({@code back}), the last picture at 11 s; switched off from one second to another. How often it is told. */
    static int mutedFor(double from, double until, boolean back) {
        Stalled s = new Stalled();
        TakeClock c = new TakeClock();
        c.start(S);
        SoundFeed f = new SoundFeed(s, 48000, 1, c);
        f.onLost(() -> { s.told++; return true; });
        for (int i = 0; i < 11 * 24; i++) {
            double at = i / 24.0;
            if (at >= 2 && (at < 10 || !back)) continue;
            c.mute(at >= from && at < until);
            f.feed(hum(2000), 4000, S + i * 2000L * S / 48000, () -> true);
        }
        c.mute(11 >= from && 11 < until);
        over(f, 11_000_000);
        return s.told;
    }

    /** An encoder that takes sound so many times faster than it is spoken, and keeps what it was given: time, samples, the first one; its buffers hold 64 kB. */
    static class Eater implements SoundFeed.Into {
        final List<long[]> pieces = new ArrayList<>();
        final int times;
        int silent;
        long free;
        ByteBuffer b;
        Eater(int times) { this.times = times; }
        @Override public ByteBuffer room() { return b = ByteBuffer.allocate(1 << 16); }
        @Override public void give(int bytes, long at) {
            pieces.add(new long[]{at, bytes / 2, b.getShort(0)});
            if (b.getShort(0) == 0) silent = Math.max(silent, bytes);
            free = Math.max(free, System.nanoTime()) + bytes / 2 * S / 48000 / times;
            while (System.nanoTime() < free) Thread.onSpinWait();
        }
        /** Every piece begins where the samples before it end, so a player that only counts samples is right as well. */
        long off() {
            long sum = 0, off = 0;
            for (long[] p : pieces) {
                off = Math.max(off, Math.abs(p[0] - sum * 1_000_000 / 48000));
                sum += p[1];
            }
            return off;
        }
        /** What was heard, block after block, each told by its number: null = all there and in order. */
        String order(int blocks) {
            int next = 1;
            for (long[] p : pieces) {
                if (p[2] == 0) continue;
                if (p[2] != next) return "block " + next + " is missing, " + p[2] + " came";
                next++;
            }
            return next == blocks + 1 ? null : next - 1 + " of " + blocks;
        }
        long silentMs() { long n = 0; for (long[] p : pieces) if (p[2] == 0) n += p[1]; return n / 48; }
        long ends() { long[] p = pieces.get(pieces.size() - 1); return p[0] / 1000 + p[1] / 48; }
    }

    static byte[] numbered(int k) {
        byte[] b = new byte[4096];
        for (int i = 0; i < b.length; i += 2) { b[i] = (byte) (k >> 8); b[i + 1] = (byte) k; }
        return b;
    }

    /** Ten minutes are missing, and while silence is put in for them people go on talking. {@code queue}: our recorder's way; else the old ones', whose microphone keeps one second. */
    static void tenMinutes(boolean queue) {
        String who = queue ? "our recorder: " : "the old ones: ";
        Eater e = new Eater(200);
        TakeClock c = new TakeClock();
        c.start(S);
        int[] told = {0};
        SoundFeed f = new SoundFeed(e, 48000, 1, c);
        SoundQueue q = queue ? new SoundQueue(f, 48000, 1) : null;
        f.onLost(() -> { told[0]++; return true; });
        if (queue) q.start();
        long each = 2048 * S / 48000, at = S, longest = 0, real = 0;
        int blocks = 150;
        System.gc();
        long used = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory(), most = 0;
        for (int k = 1; k <= blocks; k++, at += each) {
            if (k == 25) { at += 600 * S; real = System.nanoTime() - k * each; }
            if (k > 25) java.util.concurrent.locks.LockSupport.parkNanos(real + k * each - System.nanoTime());     // as fast as it is spoken
            long t = System.nanoTime();
            if (queue) q.put(numbered(k), 4096, at); else f.feed(ByteBuffer.wrap(numbered(k)), 4096, at, () -> true);
            longest = Math.max(longest, System.nanoTime() - t);
        }
        if (queue) { q.over(() -> { }); q.done(20_000); }
        over(f, c.at(at));
        for (long[] p : e.pieces) most = Math.max(most, p[1]);
        check(e.order(blocks) == null, who + "after ten minutes of hole all that is said is there, in its order (" + e.order(blocks) + ")");
        check(Math.abs(e.silentMs() - 600_000) < 50 && e.off() < 1000 && Math.abs(e.ends() - c.at(at) / 1000) < 5, who + "and at its true time (" + e.silentMs() + " ms of silence, " + e.off() + " us off)");
        check(e.silent > 0 && e.silent <= 16_384, who + "silence goes in by small pieces (" + e.silent + " bytes)");
        check(longest < 500 * MS, who + "nobody who listens waits for it longer than the microphone keeps (" + longest / MS + " ms)");
        check(told[0] == 1, who + "and it is told, once (" + told[0] + ")");
    }

    /** What only the mend has: on the code before it nothing happens, and the case is red. */
    static Object call(Object f, String name, Object... with) {
        for (java.lang.reflect.Method m : f.getClass().getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != with.length) continue;
            try {
                m.setAccessible(true);
                return m.invoke(f, with);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
        return null;
    }

    /**
     * Ten minutes are missing, two seconds more are said, and Stop is pressed; the encoder is slow, so the silence cannot be done
     * in time. {@code times}: how much faster than speech it is; 0: it takes nothing any more.
     */
    static void slowAtStop(boolean queue, int times) {
        String who = (queue ? "our recorder, " : "the old ones, ") + (times > 0 ? "an encoder " + times + " times as fast as speech: " : "an encoder that takes nothing at the end: ");
        boolean[] dead = {false};
        Eater e = new Eater(Math.max(times, 20)) {
            @Override public ByteBuffer room() {
                if (!dead[0]) return super.room();
                android.os.SystemClock.sleep(10);
                return null;
            }
        };
        TakeClock c = new TakeClock();
        c.start(S);
        int[] told = {0};
        SoundFeed f = new SoundFeed(e, 48000, 1, c);
        SoundQueue q = queue ? new SoundQueue(f, 48000, 1) : null;
        f.onLost(() -> { told[0]++; return true; });
        if (queue) q.start();
        long each = 2048 * S / 48000, at = S;
        for (int k = 1; k <= 70; k++, at += each) {
            if (k == 24) { at += 600 * S; dead[0] = times == 0; }
            if (queue) q.put(numbered(k), 4096, at); else f.feed(ByteBuffer.wrap(numbered(k)), 4096, at, () -> true);
        }
        long stop = System.nanoTime();
        boolean all = true;
        if (queue) {
            call(f, "ends", 2000L, 4000L);
            q.over(() -> { });
            all = q.done(4000);
            if (!all) q.giveUp();
            call(f, "check", c.at(at));
        } else {
            if (times > 0) call(f, "ends", 2000L, 4000L);
            over(f, c.at(at));
        }
        long took = (System.nanoTime() - stop) / MS;
        if (times > 0) {
            check(all && e.order(70) == null, who + "nothing that was said is cut off for the silence (" + e.order(70) + ")");
            long[] l = e.pieces.get(e.pieces.size() - 1);
            long[] p = e.pieces.stream().filter(x -> x[2] == 24).findFirst().orElse(l);
            check(p[2] == 24 && Math.abs(p[0] - c.at(S + 23 * each + 600 * S)) < 1000, who + "and it has its true time");
        } else check(e.order(23) == null, who + "what came before is whole (" + e.order(23) + ")");
        check(told[0] == 1, who + "it is told, once (" + told[0] + ")");
        check(took < 5000, who + "Stop comes to its end (" + took + " ms)");
    }

    /** The take goes on in the next file while sound is missing, and while sound waits behind the silence. */
    static void nextFile() {
        Eater e = new Eater(200);
        TakeClock c = new TakeClock();
        c.start(S);
        SoundFeed f = new SoundFeed(e, 48000, 1, c);
        f.onLost(() -> true);
        long each = 2048 * S / 48000, at = S;
        for (int k = 1; k <= 24; k++, at += each) f.feed(ByteBuffer.wrap(numbered(k)), 4096, at, () -> true);
        long hole = c.at(at);
        check(!Boolean.TRUE.equals(call(f, "lags")), "while nothing is heard a full file goes on in the next one at once");
        call(f, "begins", hole + 20_000_000L);
        at += 60 * S;
        boolean waits = false;
        int k = 25;
        for (; k <= 200; k++, at += each) {
            f.feed(ByteBuffer.wrap(numbered(k)), 4096, at, () -> true);
            boolean now = Boolean.TRUE.equals(call(f, "lags"));
            waits |= now;
            if (waits && !now) break;
        }
        check(waits && k < 200, "while sound waits behind the silence a full file waits with the next one, and then no longer (" + (k - 24) + " blocks)");
        over(f, c.at(at));
        long first = e.pieces.stream().filter(x -> x[2] == 0).mapToLong(x -> x[0]).min().orElse(-1);
        check(first == hole + 20_000_000L && Math.abs(e.silentMs() - 40_000) < 50, "the second file's silence begins with its first picture: none of the first file's goes into it (" + e.silentMs() + " ms)");
        check(e.order(Math.min(k, 200)) == null, "and all that was said is there (" + e.order(Math.min(k, 200)) + ")");
    }

    static void stands() {
        Stalled s = stood(8000, 1, false, 0);
        check(s.ms(false) == 2000 && Math.abs(s.lastEnds() - 10_000) < 5 && s.told == 1, "the sound's thread stands for 8 s: the hole is told, once (" + s.told + ")");
        s = stood(3000, 1, false, 0);
        check(s.ms(true) == 3000 && s.told == 1, "it stands for 3 s: silence stands in for it, and that is told too (" + s.told + ")");
        s = stood(8000, 3, false, 0);
        check(s.told == 1, "three such holes are told once (" + s.told + ")");
        s = stood(300, 5, false, 0);
        check(s.told == 1, "five small holes of 0.3 s are 1.5 s together, and that is told (" + s.told + ")");
        s = stood(0, 0, false, 7000);
        check(s.told == 1, "a hole that lasts until Stop, 7 s before the last picture, is told (" + s.told + ")");
        Stalled ours = new Stalled();
        TakeClock c = new TakeClock();
        c.start(S);
        SoundFeed of = new SoundFeed(ours, 48000, 1, c);
        SoundQueue q = new SoundQueue(of, 48000, 1);
        q.onLost(() -> { ours.told++; return true; });
        q.start();
        byte[] second = new byte[96_000];
        q.put(second, second.length, S);
        q.put(second, second.length, 10 * S);
        q.over(() -> { });
        boolean done = q.done(10_000);
        over(of, 10_000_000);
        check(done && ours.told == 1, "our recorder's queue tells it as well, once (" + ours.told + ")");
        tenMinutes(true);
        tenMinutes(false);
        slowAtStop(true, 20);
        slowAtStop(false, 20);
        slowAtStop(false, 0);
        nextFile();
        s = stood(0, 0, false, 7000);
        check(Math.abs(s.lastEnds() - 8000) < 5 && Math.abs(s.ms(true) - 7000) < 5, "a hole until Stop is silence up to the last picture (the sound ends at " + s.lastEnds() + " ms)");
        s = stood(0, 3, true, 0);
        check(s.ms(true) == 0, "a pause by the person puts no silence in (" + s.ms(true) + " ms)");
        // and what is none
        s = stood(300, 2, false, 0);
        check(s.told == 0, "two holes of 0.3 s are not worth a word (" + s.told + ")");
        long[] late = {0};
        Stalled twice = new Stalled(), beside = new Stalled();
        c = new TakeClock();
        c.start(S);
        SoundFeed a = new SoundFeed(twice, 48000, 1, c), w = new SoundFeed(beside, 48000, 1, c);
        a.onLost(() -> { twice.told++; return true; });
        for (long at : new long[]{S, 9 * S}) {
            a.feed(hum(2000), 4000, at, () -> true);
            w.feed(hum(2000), 4000, at, () -> true);
        }
        over(w, 8_041_000);
        over(a, 8_041_000);
        check(twice.told == 1, "a hole in the screen's film and in the webcam's beside it is told once (" + twice.told + ")");
        // the sound switched off: on from..to, in seconds; the hole is from 2 to 10, the last picture at 11, and until Stop when the sound does not come back
        check(mutedFor(11, 12, true) == 1, "a hole while the sound was on is told, though it is off at Stop");
        check(mutedFor(1, 12, true) == 0, "a hole while it was off is not, though nothing but that is missing");
        check(mutedFor(1, 10.5, true) == 0, "nor when it is on again by Stop");
        check(mutedFor(1, 12, false) == 0, "nor one that lasts until Stop with the sound off");
        check(mutedFor(20, 21, false) == 1, "but with the sound on it is");
        s = new Stalled();
        final Stalled behind = s;
        c = new TakeClock();
        c.start(S);
        a = new SoundFeed(s, 48000, 1, c);
        a.onLost(() -> { behind.told++; return true; });
        for (int i = 0; i < 2400; i++) a.feed(hum(2000), 4000, S + i * 2000L * S / 48000 + (i % 100 == 50 ? 150 * MS : 0), () -> true);
        over(a, 2400L * 2000 * 1_000_000 / 48000);
        check(s.told == 0, "24 blocks that come 0.15 s late, and the next in time again, are no holes (" + s.told + ")");
        s = hour(60, 0, late);
        check(s.told == 0 && late[0] > 60_000, "an hour whose blocks come up to 40 ms late and are all there is not told, though the lateness is " + late[0] / 1000 + " s together (" + s.told + ")");
        s = hour(54, 950, late);
        check(s.told == 1, "19 s that are missing in 950 blocks of 20 ms over 54 minutes are told (" + s.told + ")");
        s = hour(54, 90, late);
        check(s.told == 0, "1.8 s missing that way are not (" + s.told + ")");
        s = hour(5, 75, late);
        check(s.told == 0, "nor 1.5 s of 5 minutes, which is more than a five-hundredth but under 2 s (" + s.told + ")");
        s = hour(54, 200, late);
        check(s.told == 0, "nor 4 s of 54 minutes, which is less than a five-hundredth (" + s.told + ")");
        s = stood(0, 3, true, 0);
        check(s.told == 0 && s.ms(true) == 0, "a pause is no hole (" + s.told + ")");
        s = stood(100, 20, true, 0);
        check(s.told == 0, "nor are twenty pauses, each with the tenth of a second a microphone throws away as it stops (" + s.told + ")");
        s = stood(0, 0, false, 400);
        check(s.told == 0, "Stop's own last fraction of a second is no hole (" + s.told + ")");
        s = stood(0, 3, false, -2500);
        check(s.told == 0, "pictures that end before the sound make no hole (" + s.told + ")");
        Stalled slow = new Stalled();
        SoundFeed f = new SoundFeed(slow, 48000, 1, c);
        f.onLost(() -> { slow.told++; return true; });
        f.feed(hum(2000), 4000, 4 * S, () -> true);
        over(f, 3_000_000);
        check(slow.told == 0, "a microphone that comes up late is not a busy phone (" + slow.told + ")");
    }

    // ── the sound is kept through a stall (CAP-soundkeep) ──

    /** What a sample says of itself: when it was heard, in thirds of a millisecond, going round every 10 s; 0 is silence. */
    static short mark(long sample) { return (short) (1 + sample / 16 % 30_000); }

    /** What came of a take: which samples are in the film and how far each is from the moment it was heard at. */
    static final class Kept implements SoundFeed.Into {
        final long from, until;     // the encoder takes nothing between these two, in ms of the take
        final TakeClock clock = new TakeClock();
        long began, words, silence, foreign, offUs, most;
        int told, own = 1;
        ByteBuffer b;
        final java.util.BitSet in = new java.util.BitSet();     // which moments, by their marks counted straight on
        Kept(long from, long until) { this.from = from; this.until = until; }
        long ms() { return (System.nanoTime() - began) / MS; }
        @Override public ByteBuffer room() {
            long now = ms();
            if (now < from || now >= until) return b = ByteBuffer.allocate(4096).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            try { Thread.sleep(10); } catch (InterruptedException x) { throw new RuntimeException(x); }
            return b = null;
        }
        @Override public void give(int bytes, long at) {
            for (int i = 0; i < bytes / 2; i++) {
                short m = b.getShort(i * 2);
                if (m == 0) { silence++; continue; }
                if (m < 0) { foreign++; continue; }
                words++;
                long us = at + i * 1_000_000L / 48000, third = m - 1;       // the moment near this one with that mark
                long film = clock.at(began + third * 1_000_000_000L / 3000);
                while (film < us - 5_000_000L && third < 600_000) film = clock.at(began + (third += 30_000) * 1_000_000_000L / 3000);
                offUs = Math.max(offUs, Math.abs(film - us));
                in.set((int) third);
            }
        }
        /** How many ms of what was said between these two are in the film. */
        long has(long a, long b) { return in.get((int) a * 3, (int) b * 3).cardinality() / 3; }
    }

    /** A microphone that keeps one second for whoever is late, as Android's does; it listens on in a pause. */
    static final class Talk {
        final Kept k;
        final SoundQueue q;
        Talk(Kept k) {
            this.k = k;
            q = new SoundQueue(new SoundFeed(k, 48000, 1, k.clock), 48000, 1);
            q.onLost(() -> { k.told++; return true; });
            q.start();
            k.began = System.nanoTime();
            k.clock.start(k.began);
        }
        void talk(long ms, long pause, long resume) throws Exception {
            byte[] pcm = new byte[4096];
            ByteBuffer to = ByteBuffer.wrap(pcm).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            long read = 0, all = ms * 48;
            boolean rests = false;
            while (read < all) {
                long now = k.ms();
                if (pause > 0 && now >= pause && !rests) { k.clock.pause(k.began + pause * MS); rests = true; }
                if (pause > 0 && now >= resume && k.clock.paused()) k.clock.resume(k.began + resume * MS);
                long spoken = Math.min(all, now * 48);
                read = Math.max(read, spoken - 48000);
                int n = (int) Math.min(2048, all - read);
                if (spoken - read < n) { Thread.sleep(5); continue; }
                for (int i = 0; i < n; i++) to.putShort(i * 2, (short) (k.own * mark(read + i)));
                q.put(pcm, n * 2, k.began + read * S / 48000);
                k.most = Math.max(k.most, q.waiting());
                read += n;
            }
            q.over(() -> { });
        }
    }

    static Kept take(long ms, long from, long until) throws Exception {
        Talk t = new Talk(new Kept(from, until));
        t.talk(ms, 0, 0);
        if (!t.q.done(10_000)) t.q.giveUp();
        check(t.q.waiting() == 0 && t.q.done(0), "  and after the take nothing waits any more (" + t.k.most / 96 + " ms did, at most)");
        return t.k;
    }

    static void keeps() throws Exception {
        Kept k = take(5000, 1000, 1500);
        check(k.words > 4990 * 48 && k.told == 0, "an encoder that is busy for half a second costs nothing (" + k.words / 48 + " of 5000 ms)");
        k = take(7000, 1000, 4000);
        check(k.words > 6990 * 48 && k.silence == 0, "one that is busy for 3 s costs nothing either (" + k.words / 48 + " of 7000 ms are what was said, " + k.silence / 48 + " are silence put in)");
        check(k.told == 0, "  so there is nothing to tell (" + k.told + ")");
        check(k.offUs < 1000, "  and every sample stands at the moment it was heard, those after the stall too (" + k.offUs + " us off at most)");
        k = take(12000, 1000, 9000);
        check(k.words > 11990 * 48 && k.silence == 0, "nor one that is busy for 8 s (" + k.words / 48 + " of 12000 ms, " + k.silence / 48 + " silence)");
        check(k.offUs < 1000, "  in step after it (" + k.offUs + " us)");
        k = take(4000, 2500, 5500);
        check(k.words > 3990 * 48, "Stop in the middle of a stall: what was said before it is in the film (" + k.words / 48 + " of 4000 ms)");

        // paused at 2 s and on again at 3 s, all of it while the encoder takes nothing
        Talk t = new Talk(new Kept(1000, 4000));
        t.talk(6000, 2000, 3000);
        t.q.done(10_000);
        k = t.k;
        check(k.has(0, 2000) > 1995 && k.has(3002, 6000) > 2990, "a pause in a stall: what was said before it is kept (" + k.has(0, 2000) + " of 2000 ms), and what came after it (" + k.has(3002, 6000) + " of 2998)");
        check(k.has(2002, 2998) == 0 && k.offUs < 1000 && k.silence == 0, "  what was said in the pause is not in the film (" + k.has(2002, 2998) + " ms), and the rest is in step (" + k.offUs + " us)");

        // a second take begins while the first one's sound still waits
        Talk one = new Talk(new Kept(500, 4000));
        one.talk(2000, 0, 0);
        int left = one.q.waiting();
        Kept second = new Kept(0, 0);
        second.own = -1;
        Talk two = new Talk(second);
        two.talk(2000, 0, 0);
        one.q.done(10_000);
        two.q.done(10_000);
        check(left > 96_000 && one.k.foreign == 0 && one.k.words > 1990 * 48 && second.words == 0 && second.foreign > 1990 * 48,
                "a take begun while " + left / 96 + " ms of the one before still wait: each film has its own sound and nothing of the other's");

        // an encoder that never comes back
        t = new Talk(new Kept(0, Long.MAX_VALUE));
        byte[] second1 = new byte[96_000];
        for (int i = 0; i < 40; i++) t.q.put(second1, second1.length, t.k.began + i * S);
        check(t.q.waiting() == 30 * 96_000 && t.k.told == 1, "it keeps 30 s and no more, and that the rest is lost is told once, at once (" + t.q.waiting() / 96_000 + " s, told " + t.k.told + ")");
        t.q.over(() -> t_last[0]++);
        check(!t.q.done(300), "  whoever waits for it waits no longer than was said");
        t.q.giveUp();
        check(t.q.done(0) && t.q.waiting() == 0 && t_last[0] == 0, "  and when it is given up, nothing is held and nobody touches the encoder any more");
        t = new Talk(new Kept(0, Long.MAX_VALUE));
        t.q.put(second1, second1.length, t.k.began);
        t.q.over(() -> { });
        t.q.giveUp();
        check(t.k.told == 1, "the end of a take that did not get in is told too (" + t.k.told + ")");
    }

    static final int[] t_last = {0};
    // ── one 0 ──

    static final class File implements TakeZero.Out {
        final List<long[]> pictures = new ArrayList<>(), sounds = new ArrayList<>();   // at, which
        @Override public void write(int track, ByteBuffer d, long at, int flags) { (track == 0 ? pictures : sounds).add(new long[]{at, d.getInt(d.position())}); }
        long picture(int id) { for (long[] p : pictures) if (p[1] == id) return p[0]; return -1; }
        long sound(int id) { for (long[] p : sounds) if (p[1] == id) return p[0]; return -1; }
        boolean forward() {
            for (List<long[]> l : List.of(pictures, sounds)) for (int i = 1; i < l.size(); i++) if (l.get(i)[0] <= l.get(i - 1)[0]) return false;
            return true;
        }
    }

    static ByteBuffer id(int i) { ByteBuffer b = ByteBuffer.allocate(8); b.putInt(0, i); return b; }

    /** Pictures each 33 ms from {@code p}, sounds each 21 ms from {@code s}, in µs, handed over in their order, sound first by {@code ahead}. */
    static void feed(TakeZero z, long p, int pictures, long s, int sounds, long ahead, int keyEvery) throws Exception {
        for (int i = 0, k = 0; i < pictures || k < sounds; ) {
            long tp = p + i * 33_333L, ts = s + k * 21_333L;
            if (i < pictures && (k >= sounds || tp <= ts - ahead)) { z.add(true, 0, id(i), tp, 0, i % keyEvery == 0, tp / 1000); i++; }
            else { z.add(false, 1, id(k), ts, 0, true, ts / 1000); k++; }
        }
    }

    static void zero() throws Exception {
        File f = new File();
        TakeZero z = new TakeZero(true, f);
        feed(z, 700_000, 90, 0, 170, 0, 30);
        check(f.picture(0) == 0 && f.sound(33) == 33 * 21_333 - 700_000 && f.sound(32) == -1, "sound began 0.7 s before the picture: the film begins with the picture, and they stay together");
        check(f.forward() && f.pictures.size() == 90, "every picture is there, in order");
        f = new File();
        z = new TakeZero(true, f);
        feed(z, 100_000, 90, 400_000, 100, 0, 30);
        check(f.picture(0) == 0 && f.sound(0) == 300_000, "sound that begins after the picture stays after it");
        f = new File();
        z = new TakeZero(true, f);
        for (int i = 0; i < 120; i++) z.add(false, 1, id(i), 50_000 + i * 21_333L, 0, true, i * 21);
        check(f.sounds.isEmpty(), "it waits for a picture");
        for (int i = 120; i < 200; i++) z.add(false, 1, id(i), 50_000 + i * 21_333L, 0, true, i * 21);
        check(f.sounds.size() == 200 && f.sound(0) == 0, "but three seconds at most: then the sound is written, all of it");
        z.add(true, 0, id(0), 50_000 + 200 * 21_333L, 0, true, 4300);
        z.add(true, 0, id(1), 50_000 + 202 * 21_333L, 0, false, 4340);
        check(f.picture(1) == 202 * 21_333L, "a picture that comes after all is in step");
        f = new File();
        z = new TakeZero(true, f);
        for (int i = 0; i < 20; i++) z.add(false, 1, id(i), i * 21_333L, 0, true, i * 21);
        z.finish();
        check(f.sounds.size() == 20, "stopped before any picture: the sound is kept");
        f = new File();
        z = new TakeZero(true, f);
        z.add(true, 0, id(0), 9_000_000, 0, true, 0);
        z.finish();
        check(f.picture(0) == 0, "one picture and no sound: a film");
        f = new File();
        z = new TakeZero(false, f);
        z.add(true, 0, id(0), 9_000_000, 0, true, 0);
        z.add(true, 0, id(1), 9_033_333, 0, false, 33);
        check(f.picture(1) == 33_333, "a film without a sound track waits for nothing");
        // the next file of a long take
        f = new File();
        z = new TakeZero(true, f);
        z.goesOn();
        feed(z, 60_000_000, 90, 59_990_000, 150, 0, 30);
        check(f.sounds.size() == 150 && f.pictures.size() == 90 && f.sound(0) == 0 && f.picture(1) == 43_333, "the next file of a take leaves nothing out, and is in step");
        f = new File();
        z = new TakeZero(true, f);
        z.goesOn();
        for (int i = 0; i < 160; i++) z.add(false, 1, id(i), 60_000_000 + i * 21_333L, 0, true, i * 21);
        check(f.sounds.size() == 160, "on a still screen it does not wait for a picture for ever either");
        // two films of one take
        for (int way = 0; way < 2; way++) {
            TakeZero.Shared s = new TakeZero.Shared();
            File one = new File(), two = new File();
            TakeZero a = new TakeZero(true, one), b = new TakeZero(true, two);
            a.leads(s);
            b.follows(s);
            long screen = 500_000, cam = way == 0 ? 900_000 : 200_000;
            for (int t = 0; t < 4000; t++) {
                long us = t * 1000L;
                if (t % 21 == 0) { a.add(false, 1, id(t), us, 0, true, t); b.add(false, 1, id(t), us, 0, true, t); }
                if (us >= screen && (us - screen) % 33_000 == 0) a.add(true, 0, id(t), us, 0, us == screen, t);
                if (us >= cam && (us - cam) % 33_000 == 0) b.add(true, 0, id(t), us, 0, us == cam, t);
            }
            boolean same = one.sounds.size() == two.sounds.size();
            for (int i = 0; same && i < one.sounds.size(); i++) same = one.sounds.get(i)[0] == two.sounds.get(i)[0] && one.sounds.get(i)[1] == two.sounds.get(i)[1];
            long late = -1;
            for (long[] p : two.pictures) if (p[1] == cam / 1000 + 33 * 60) late = p[0];
            check(same && late == cam + 33_000 * 60 - screen && two.forward() && two.pictures.get(0)[0] == 0,
                    "two films of one take begin at the same moment, the webcam's first picture " + (way == 0 ? "after" : "before") + " the screen's");
        }
        TakeZero.Shared never = new TakeZero.Shared();
        f = new File();
        z = new TakeZero(true, f);
        z.follows(never);
        feed(z, 0, 200, 0, 300, 0, 30);
        check(f.pictures.size() == 200 && f.sounds.size() == 300 && f.forward(), "a webcam whose screen never begins is kept all the same");
    }

    public static void main(String[] a) throws Exception {
        clock();
        heard();
        feed();
        stalls();
        stands();
        keeps();
        zero();
        System.out.println("TakeTimesTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
