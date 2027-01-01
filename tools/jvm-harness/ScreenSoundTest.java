package com.fadcam.media;

import android.os.SystemClock;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * CAP-screensound: a 54-minute screen recording of December 2026 had 19 s less sound than picture. Here such a take runs on a made
 * clock with a click each second: how many clicks are lost, and how far from its place each one is, at the start, in the middle
 * and at the end. The recorder of 12-16 runs beside today's two as a control: on a busy phone it MUST lose sound, or this test
 * sees nothing.
 *
 * <p>Real: HeardClock, TakeClock, SoundFeed. Written again here: the reading loops of MicReader and of the recorders. Made, so
 * only assumed: a microphone whose store throws new sound away when it is full, encoders with four places that now and then stand
 * still, and how busy a phone is. Whether Android's count goes on for samples it threw away is not known, so both are tried. Our recorder's SoundQueue (30 s, a thread of its own) is taken as never full: its own test is
 * run-taketimes.sh.</p>
 */
public final class ScreenSoundTest {
    private static final int RATE = 48000;
    private static final long S = 1_000_000_000L, BASE = 1000 * S;
    /** -Dtrace=true: every click that is not in its place. */
    private static final boolean TRACE = Boolean.getBoolean("trace");
    private static int pass, fail;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    /** Something stands still: from when, for how long. */
    private record Stop(long from, long length) { }

    /** Every {@code each} seconds or so, for {@code least} to {@code most} ms. */
    private static List<Stop> stops(long seconds, int seed, double each, int least, int most) {
        List<Stop> out = new ArrayList<>();
        Random r = new Random(seed);
        for (double at = each; at < seconds; at += each * (0.5 + r.nextDouble())) {
            out.add(new Stop(BASE + (long) (at * S), (least + r.nextInt(most - least + 1)) * 1_000_000L));
        }
        return out;
    }

    private static final class Encoder implements SoundFeed.Into {
        private final List<Stop> stops;
        private final ArrayDeque<Long> busy = new ArrayDeque<>();
        private final ByteBuffer place = ByteBuffer.allocate(16384);
        private int next;
        private long done;
        /** Of each second's click: where it is by its time (-1 = lost), and where by the samples before it. */
        final double[] byTime, byCount;
        long samples, made, end;
        int holes;

        Encoder(List<Stop> stops, int seconds) {
            this.stops = stops;
            byTime = new double[seconds + 1];
            byCount = new double[seconds + 1];
            Arrays.fill(byTime, -1);
        }

        private boolean full() {
            while (!busy.isEmpty() && busy.peek() <= SystemClock.ns) busy.poll();
            return busy.size() >= 4;
        }

        @Override public ByteBuffer room() {
            if (full()) SystemClock.passes.accept(Math.min(10_000_000L, busy.peek() - SystemClock.ns));
            if (full()) return null;
            place.clear();
            return place;
        }

        /** When the encoder has made something of this much sound. */
        long takes(int n) {
            long from = Math.max(SystemClock.ns, done);
            while (next < stops.size() && stops.get(next).from + stops.get(next).length <= from) next++;
            if (next < stops.size() && stops.get(next).from <= from) from = stops.get(next).from + stops.get(next).length;
            done = from + n * S / RATE / 50;
            busy.add(done);
            return done;
        }

        @Override public void give(int bytes, long atUs) {
            takes(bytes / 2);
            write(place, bytes / 2, atUs, true);
        }

        /** @param runs the samples follow each other from this time on; else all of them stand at it */
        void write(ByteBuffer b, int n, long atUs, boolean runs) {
            if (runs && atUs - end > 15_000) holes++;
            for (int i = 0; i < n; i++) {
                short v = b.getShort(i * 2);
                if (v == 0) made++;
                else if (v >= 10000) {
                    byTime[v - 10000] = (runs ? atUs + i * 1e6 / RATE : atUs) / 1e6;
                    byCount[v - 10000] = (samples + i) / (double) RATE;
                }
            }
            samples += n;
            end = atUs + (runs ? n * 1_000_000L / RATE : 0);
        }
    }

    private static final class Take {
        final int seconds;
        final long over;
        final TakeClock clock = new TakeClock();
        private final List<long[]> pauses = new ArrayList<>();      // when, and 1 = it begins
        private final List<Stop> thread;
        private int nextPause, nextStop;
        private final long[] store;
        private int head, count;
        private long heard;
        long thrown;
        private final HeardClock times = new HeardClock(RATE);
        private long at;
        int told;
        /** The first sample of the block read last, and how far off its time was. */
        private long last, was;

        Take(int seconds, int storeSamples, List<Stop> thread, int pauses) {
            this.seconds = seconds;
            this.thread = thread;
            store = new long[storeSamples];
            over = BASE + seconds * S;
            for (int i = 1; i <= pauses; i++) {
                long from = BASE + seconds * S / (pauses + 1) * i + 123_456_789L;
                this.pauses.add(new long[]{from, 1});
                this.pauses.add(new long[]{from + 7 * S + 300_000_000L, 0});
            }
            SystemClock.ns = BASE;
            SystemClock.passes = this::passes;
            clock.start(BASE);
        }

        private void passes(long by) {
            SystemClock.ns += by;
            while (nextPause < pauses.size() && pauses.get(nextPause)[0] <= SystemClock.ns) {
                long[] p = pauses.get(nextPause++);
                if (p[1] == 1) clock.pause(p[0]); else clock.resume(p[0]);
            }
            long to = (SystemClock.ns - BASE) / 1000 * RATE / 1_000_000;
            for (; heard < to; heard++) {
                if (count == store.length) {
                    thrown++;
                    continue;
                }
                int i = head + count++;
                store[i < store.length ? i : i - store.length] = heard;
            }
        }

        boolean on() { return SystemClock.ns < over; }

        /** The phone gives the sound's thread no time. */
        void breath() {
            if (nextStop < thread.size() && thread.get(nextStop).from <= SystemClock.ns) passes(thread.get(nextStop++).length);
        }

        private int take(byte[] out, int from, int room) {
            int n = Math.min(count, room / 2);
            if (from == 0 && n > 0) last = store[head];
            for (int i = 0; i < n; i++) {
                long s = store[head];
                head = head + 1 == store.length ? 0 : head + 1;
                int v = s % RATE == 0 ? (int) (10000 + s / RATE) : 1;
                out[from + 2 * i] = (byte) (v >> 8);
                out[from + 2 * i + 1] = (byte) v;
            }
            count -= n;
            return n * 2;
        }

        /** MicReader.read. */
        int read(byte[] out, int size, boolean pause) {
            int got = 0;
            boolean waited = false;
            while (on() && clock.paused() == pause) {
                int n = take(out, got, size - got);
                if (n > 0) {
                    got += n;
                    if (got >= size) return stamped(got, waited);
                    continue;
                }
                waited = true;
                SystemClock.sleep(20);
            }
            return stamped(got, false);
        }

        /** Whether Android's count goes on for the samples the full store threw away. Not known: both are tried. */
        boolean countsThrown = true;

        private int stamped(int got, boolean fresh) {
            if (got <= 0) return got;
            at = times.heard(got / 2, SystemClock.ns, fresh, countsThrown ? heard : heard - thrown, SystemClock.ns);
            long off = Math.round((at - BASE - last * (double) S / RATE) / 1e6);
            if (TRACE && off != was) System.out.printf(Locale.US, "      at %.3f s: a block is given a time %d ms off%s, %.3f s thrown away so far, %d ms wait behind it%n",
                    (SystemClock.ns - BASE) / 1e9, off, fresh ? " (the store was empty)" : "", thrown / (double) RATE, count * 1000L / RATE);
            was = off;
            return got;
        }

        /** AudioRecord.read as the recorder of 12-16 had it: it waits till all of it is there. */
        int readAll(byte[] out) {
            int got = 0;
            while (got < out.length && on()) {
                int n = take(out, got, out.length - got);
                got += n;
                if (n == 0) passes(5_000_000L);
            }
            return got;
        }
    }

    /** The webcam's SoundQueue as the microphone's thread sees it: it never waits, and holds half a minute. */
    private static final class Line {
        final ArrayDeque<byte[]> blocks = new ArrayDeque<>();
        final ArrayDeque<Long> times = new ArrayDeque<>();
        final Encoder to;
        final SoundFeed feed;
        int told;
        Line(Encoder to, TakeClock clock) { this.to = to; feed = new SoundFeed(to, RATE, 1, clock); }

        void put(byte[] pcm, int n, long at) {
            if (told == 0 && (blocks.size() + 1) * 2048L > 30L * RATE) {       // it will not come back: that film goes on without sound
                told++;
                blocks.clear();
                times.clear();
            }
            if (told > 0) return;
            blocks.add(Arrays.copyOf(pcm, n));
            times.add(at);
            while (!blocks.isEmpty() && !to.full()) {
                byte[] b = blocks.poll();
                feed.feed(ByteBuffer.wrap(b), b.length, times.poll(), () -> true);
            }
        }
    }

    /** What became of the webcam's own sound in the last take. */
    private static Line beside;

    /**
     * Today's two read the same way. Ours hands its sound to a queue; the old one waits for its encoder itself.
     * @param waits the webcam's encoder is waited for on the microphone's thread, as it was before CAP-screensound
     */
    private static Encoder today(boolean ours, Take t, List<Stop> own, List<Stop> webcam, boolean waits) {
        Encoder film = new Encoder(ours ? List.of() : own, t.seconds), second = webcam == null ? null : new Encoder(webcam, t.seconds);
        SoundFeed feed = new SoundFeed(!ours ? film : new SoundFeed.Into() {
            @Override public ByteBuffer room() {
                film.busy.clear();      // behind the queue nobody on the microphone's thread waits for it
                return film.room();
            }
            @Override public void give(int bytes, long atUs) { film.give(bytes, atUs); }
        }, RATE, 1, t.clock);
        SoundFeed then = second == null || !waits ? null : new SoundFeed(second, RATE, 1, t.clock);
        beside = second == null || waits ? null : new Line(second, t.clock);
        feed.onLost(() -> {
            t.told++;
            return true;
        });
        byte[] pcm = new byte[4096];
        while (t.on()) {
            t.breath();
            boolean pause = t.clock.paused();
            int n = t.read(pcm, pause && !ours ? 2048 : 4096, pause);
            if (n <= 0 || pause && !ours) continue;
            feed.feed(ByteBuffer.wrap(pcm), n, t.at, t::on);
            if (then != null) then.feed(ByteBuffer.wrap(pcm), n, t.at, t::on);
            if (beside != null) beside.put(pcm, n, t.at);
        }
        return film;
    }

    /** ScreenRecordingPipeline at a2f481ecc1: ten milliseconds for a place, or the block is gone; its time is when it comes out. */
    private static Encoder ofDecember16(Take t, List<Stop> own) {
        Encoder film = new Encoder(own, t.seconds);
        byte[] pcm = new byte[16384];
        while (t.on()) {
            t.breath();
            if (t.clock.paused()) {
                SystemClock.sleep(10);
                continue;
            }
            int n = t.readAll(pcm);
            if (n <= 0 || film.room() == null) continue;
            long out = film.takes(n / 2);
            film.write(ByteBuffer.wrap(pcm), n / 2, t.clock.at(out + 5_000_000L), false);
        }
        return film;
    }

    private static final class Seen {
        int clicks, lost, off, run, longest;
        double worst, fewer, made;
        String line;
    }

    private static Seen look(Take t, Encoder film) {
        Seen s = new Seen();
        double[] sum = new double[3], n = new double[3], counted = new double[3];
        for (int i = 1; i < t.seconds - 1; i++) {
            long moment = BASE + i * S;
            if (!t.clock.in(moment)) continue;
            s.clicks++;
            if (film.byTime[i] < 0) {
                s.lost++;
                continue;
            }
            double right = t.clock.at(moment) / 1e6, off = (film.byTime[i] - right) * 1000;
            if (Math.abs(off) > Math.abs(s.worst)) s.worst = off;
            s.run = Math.abs(off) > 20 ? s.run + 1 : 0;
            if (s.run > 0) {
                s.off++;
                s.longest = Math.max(s.longest, s.run);
                if (TRACE) System.out.printf(Locale.US, "      click %d is %.0f ms off%n", i, off);
            }
            int k = i <= 60 ? 0 : Math.abs(i - t.seconds / 2) <= 30 ? 1 : i >= t.seconds - 60 ? 2 : -1;
            if (k < 0) continue;
            sum[k] += off;
            counted[k] += (film.byCount[i] - right) * 1000;
            n[k]++;
        }
        s.fewer = t.clock.at(t.over) / 1e6 - film.samples / (double) RATE;
        s.made = film.made / (double) RATE;
        s.line = String.format(Locale.US, "%d of %d clicks lost, %d more than 20 ms off (at most %d one after the other); off by their time: first minute %.0f, middle %.0f, last %.0f ms, worst %.0f; "
                        + "by the samples counted: %.0f, %.0f, %.0f ms; %.2f s fewer samples than film; %.2f s of silence made up, %d holes; "
                        + "the microphone threw %.2f s away; told %d times",
                s.lost, s.clicks, s.off, s.longest, sum[0] / n[0], sum[1] / n[1], sum[2] / n[2], s.worst, counted[0] / n[0], counted[1] / n[1], counted[2] / n[2],
                s.fewer, film.made / (double) RATE, film.holes, t.thrown / (double) RATE, t.told);
        return s;
    }

    private static void whole(String what, Seen s) {
        check(s.lost == 0 && Math.abs(s.worst) <= 20 && s.fewer < 0.25, what + ": " + s.line);
    }

    /** More than a second is missing. It does not ask for a lost click: a short run can lose sound between two of them. */
    private static void mustLose(String what, Seen s) { check(s.fewer + s.made > 1, what + ", it MUST lose sound: " + s.line); }

    public static void main(String[] a) {
        int seconds = (a.length > 0 ? Integer.parseInt(a[0]) : 54) * 60;
        List<Stop> none = List.of(), encoder = stops(seconds, 1, 25, 200, 900), thread = stops(seconds, 2, 10, 30, 250),
                slow = stops(seconds, 3, 30, 1200, 1900), slower = stops(seconds, 4, 60, 2500, 4000);
        int store = RATE, storeThen = 3840;      // today's second, and the one of 12-16: twice Android's least, taken as 80 ms

        System.out.println("-- the recorder of 12-16, the control");
        Take t = new Take(seconds, storeThen, none, 0);
        Seen s = look(t, ofDecember16(t, none));
        check(s.lost == 0, "a phone with nothing to do, nothing may be lost: " + s.line);
        t = new Take(seconds, storeThen, none, 0);
        mustLose("its encoder stands still now and then", look(t, ofDecember16(t, encoder)));
        t = new Take(seconds, storeThen, thread, 0);
        mustLose("its thread gets no time now and then", look(t, ofDecember16(t, none)));
        t = new Take(seconds, storeThen, thread, 3);
        mustLose("both, and three pauses", look(t, ofDecember16(t, encoder)));

        for (boolean ours : new boolean[]{false, true}) {
            String who = ours ? "ours, " : "the old one, ";
            System.out.println("-- today, " + who.replace(", ", ""));
            t = new Take(seconds, store, none, 0);
            whole(who + "a phone with nothing to do", look(t, today(ours, t, none, null, false)));
            t = new Take(seconds, store, thread, 0);
            whole(who + "a busy phone", look(t, today(ours, t, encoder, null, false)));
            t = new Take(seconds, store, thread, 3);
            whole(who + "a busy phone and three pauses", look(t, today(ours, t, encoder, null, false)));
            t = new Take(seconds, store, none, 0);
            s = look(t, today(ours, t, slow, null, false));
            if (ours) whole(who + "its own encoder stands still for 1.2 to 1.9 s", s);
            else mustLose("STILL OPEN (its own encoder has no queue yet): " + who + "its own encoder stands still for 1.2 to 1.9 s", s);
            t = new Take(seconds, store, none, 0);
            whole(who + "the webcam beside it, all well", look(t, today(ours, t, none, none, false)));
            t = new Take(seconds, store, none, 0);
            whole(who + "the WEBCAM's encoder stands still for 1.2 to 1.9 s", look(t, today(ours, t, none, slow, false)));
            check(beside.told == 0 && look(t, beside.to).lost == 0, "  and the webcam's own sound is whole too");
            t = new Take(seconds, store, none, 0);
            whole(who + "the WEBCAM's encoder stands still for 2.5 to 4 s", look(t, today(ours, t, none, slower, false)));
            check(beside.told == 0 && look(t, beside.to).lost == 0, "  and the webcam's own sound is whole too");
            t = new Take(seconds, store, none, 0);
            whole(who + "the WEBCAM's encoder never comes back", look(t, today(ours, t, none, List.of(new Stop(BASE + 60 * S, 2L * seconds * S)), false)));
            check(beside.told == 1 && beside.blocks.isEmpty() && beside.to.end < 65_000_000L, "  the webcam's sound ends there (" + beside.to.end / 1000 + " ms), told " + beside.told + " time, and nothing waits for it");
            for (boolean counts : new boolean[]{true, false}) {
                t = new Take(seconds, store, none, 0);
                t.countsThrown = counts;
                mustLose(who + "as it was, the microphone's thread waits for the WEBCAM's encoder (1.2 to 1.9 s; Android " + (counts ? "counts" : "does not count") + " what it threw away)",
                        look(t, today(ours, t, none, slow, true)));
            }
        }
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
