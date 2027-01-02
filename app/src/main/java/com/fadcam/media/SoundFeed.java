package com.fadcam.media;

import android.media.MediaCodec;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;

/**
 * Gives a take's sound to its encoder (AUD-rec): each piece with the time in the film it was heard at. What was heard in a
 * pause is left out; where a bit is missing (a microphone that is stopped throws its last tenth of a second away) silence
 * stands in for it, because a player runs on over a small hole and everything after it would be early, and behind
 * a long one Android's own reader finds no sound at all (CAP-soundafterhole). An encoder that is full is waited for: the
 * microphone keeps a second. The sound's thread only, and at the end whoever closes the film.
 */
public final class SoundFeed {
    private static final String TAG = "SoundFeed";
    /** A hole is a sudden one: two clocks that drift apart are no hole. After a longer one than this the microphone is not kept waiting for the silence. */
    static final long HOLE_US = 15_000L, MOST_US = 5_000_000L;
    private static final long BUSY_MS = 2000;
    /** Silence goes in by pieces no bigger than this; while much of it does, each new block gives it so long, and waits with at most so many seconds of others. */
    private static final int PIECE = 16_384, LATER_S = 60;
    private static final long TURN_MS = 15;
    /** After Stop: how long silence is put in, and how long there is for all of it. */
    private static final long SILENCE_MS = 8000, END_MS = 12_000;
    /** A full file waits so long with the next one for sound that is so much late. */
    private static final long LAG_US = 1_000_000L, CUT_MS = 15_000;
    /** What is told at the end (CAP-soundhole): holes from BIG on when they are more than MUCH together; smaller ones when they are twice that and a five-hundredth of the film. */
    private static final long BIG_US = 100_000L, MUCH_US = 1_000_000L;
    /** No hole: what a microphone throws away at a pause, and what the sound ends before the last picture at Stop. */
    private static final long REST_US = 150_000L, TAIL_US = 500_000L;
    /** Tests only: the encoder takes nothing, as on a phone whose processor is busy. */
    public static volatile boolean busyForTest;

    /** Where the samples go. */
    interface Into {
        /** Somewhere to put the next samples, or null when there is none yet. */
        @Nullable ByteBuffer room();
        void give(int bytes, long atUs);
    }

    private final Into into;
    private final TakeClock take;
    private final int rate, frame;
    private boolean gaveUp;
    private long busy = BUSY_MS;
    private volatile long end;
    private long last = -1;             // the sound begins where the take does: Android's own reader puts a late one at 0
    /** What was really heard: from and to where in the film, and how many samples; holes, and what pauses took. */
    private volatile long first = -1, to, samples, holes, rested;
    private long lastHole, heardLast;
    private static final class Block {
        final ByteBuffer pcm;
        final long heardAt;
        Block(ByteBuffer pcm, long heardAt) { this.pcm = pcm; this.heardAt = heardAt; }
    }
    private final ArrayDeque<Block> later = new ArrayDeque<>();
    private int laterBytes;
    private boolean mayWait;            // whoever feeds may be kept waiting: nobody listens on that thread
    @Nullable private Runnable empty;
    /** On elapsedRealtime: no silence after the one, nothing at all after the other. */
    private volatile long silentUntil = Long.MAX_VALUE, until = Long.MAX_VALUE;
    private volatile boolean closing;
    /** Where the newest sound belongs, and where the file in hand begins. */
    private volatile long newest, begins;
    private long lagsSince;
    private volatile boolean off;       // the sound was switched off when the last piece came

    public SoundFeed(@NonNull MediaCodec encoder, int rate, int channels, @NonNull TakeClock take) {
        this(new Into() {
            private int index;
            @Override public ByteBuffer room() {
                if (busyForTest) {
                    SystemClock.sleep(10);
                    return null;
                }
                index = encoder.dequeueInputBuffer(10_000);
                ByteBuffer b = index < 0 ? null : encoder.getInputBuffer(index);
                if (b != null) b.clear();
                return b;
            }
            @Override public void give(int bytes, long atUs) { encoder.queueInputBuffer(index, 0, bytes, atUs, 0); }
        }, rate, channels, take);
    }

    SoundFeed(@NonNull Into into, int rate, int channels, @NonNull TakeClock take) {
        this.into = into;
        this.take = take;
        this.rate = rate;
        this.frame = channels * 2;
    }

    /** Asked when sound is lost, until it says true: the person was told. For all films of the take; on the thread that finds out. */
    public void onLost(@Nullable BooleanSupplier tell) { take.onLost(tell); }

    void tellLost() { if (!take.muted()) take.lost(); }

    public void over(long pictureUs) { over(pictureUs, null); }

    /** For a recorder that gives it no time of its own. */
    public boolean over(long pictureUs, @Nullable Runnable empties) {
        ends(SILENCE_MS, END_MS);
        return over(pictureUs, () -> SystemClock.elapsedRealtime() < until, empties);
    }

    /** The take ends: silence goes in only so long, for what was heard must not be cut off for it, and all of it only so long. Any thread. */
    public void ends(long silenceMs, long allMs) {
        long now = SystemClock.elapsedRealtime();
        silentUntil = Math.min(silentUntil, now + silenceMs);
        until = Math.min(until, now + allMs);
    }

    /** {@link #over} is at work: the encoder is still needed. */
    public boolean closing() { return closing; }

    /** Sound that belongs into the file in hand is still on its way, so the next file waits a little. The pictures' thread only. */
    public boolean lags() {
        if (newest - start() <= LAG_US) {
            lagsSince = 0;
            return false;
        }
        long now = SystemClock.elapsedRealtime();
        if (lagsSince == 0) lagsSince = now;
        return now - lagsSince < CUT_MS;
    }

    /** The next file begins with the picture at this time: no silence of the file before goes into it. */
    public void begins(long pictureUs) { begins = pictureUs; }

    /** Sound heard then is on its way here. */
    void comes(long heardAt) {
        long in = take.nextIn(heardAt);
        if (in != Long.MAX_VALUE) newest = Math.max(newest, take.at(in));
    }

    private long start() { return Math.max(end, begins); }

    /**
     * The film ends with the picture at this time. What still waits goes in, a hole that lasts until here becomes silence too, and
     * what is missing is told. Before the encoder hears that it is over.
     *
     * @param on      false: no more time
     * @param empties takes out what the encoder has made, when nobody else does
     * @return whether the encoder got something more
     */
    public synchronized boolean over(long pictureUs, @NonNull BooleanSupplier on, @Nullable Runnable empties) {
        empty = empties;
        closing = true;
        long before = last;
        try {
            work(on, Long.MAX_VALUE, on);
            if (laterBytes > 0) lost(laterBytes);
            later.clear();
            laterBytes = 0;
            check(pictureUs);
            if (first >= 0 && pictureUs - start() >= TAIL_US) silence(pictureUs - start(), on);
            return last != before;
        } finally {
            empty = null;
            closing = false;
        }
    }

    /** Sound that never came is told, whether silence stands in for it or not. Any thread. */
    public void check(long pictureUs) {
        if (first < 0 || pictureUs <= 0) return;        // no sound at all, or no film: others tell that
        long tail = pictureUs - to, big = holes + (tail >= TAIL_US && !(off && take.muted()) ? tail : 0);
        long small = to - first - samples * 1_000_000L / rate - holes - rested;     // a block that only came late adds nothing
        if (big <= MUCH_US && small <= Math.max(2 * MUCH_US, pictureUs / 500)) return;
        FLog.w(TAG, "Sound is missing: " + big / 1000 + " ms in holes, " + small / 1000 + " ms in small pieces");
        take.lost();
    }

    private void count(long at, long heard, int n) {
        long gap = first < 0 ? 0 : at - to;
        if (first < 0) first = at;
        boolean was = off;
        off = take.muted();
        if (was && off) {
            rested += gap;
            gap = 0;
        }
        if (gap > 0 && take.nextOut(heardLast) <= heard) {
            long spared = Math.min(gap, REST_US);
            rested += spared;
            gap -= spared;
        }
        if (gap >= BIG_US) holes += lastHole = gap;
        else if (gap < 0) {         // the block before was only late
            long back = Math.min(lastHole, -gap);
            holes -= back;
            lastHole -= back;
        }
        heardLast = heard;
        samples += n / frame;
        to = at + us(n);
    }

    /** How long an encoder that takes nothing is waited for before a piece is given up. */
    void waitsFor(long ms) {
        busy = ms;
        mayWait = true;
    }

    /** The time the last piece got; the end of the sound may not stand before it. */
    public long last() { return Math.max(0, last); }

    private long us(long bytes) { return bytes / frame * 1_000_000L / rate; }

    /** @param on false: the recorder is stopping, or pausing */
    public synchronized void feed(@NonNull ByteBuffer pcm, int size, long heardAt, @NonNull BooleanSupplier on) {
        comes(heardAt);
        if (mayWait || later.isEmpty() && hole(heardAt) <= MOST_US) {
            put(pcm, size, heardAt, on);
            return;
        }
        if (!on.getAsBoolean()) return;
        if (laterBytes + size > LATER_S * rate * frame) lost(size);
        else {
            ByteBuffer own = ByteBuffer.allocate(size);
            ByteBuffer from = pcm.duplicate();
            from.limit(size).position(0);
            own.put(from);
            later.add(new Block(own, heardAt));
            laterBytes += size;
        }
        work(on, SystemClock.elapsedRealtime() + TURN_MS, () -> true);      // one that is taken up is not dropped for Stop
    }

    /** What is missing before a block that was heard then. */
    private long hole(long heardAt) {
        long from = take.nextIn(heardAt);
        return from == Long.MAX_VALUE ? 0 : take.at(from) - start();
    }

    /** Silence, piece by piece, and behind it what was heard meanwhile; until then. */
    private void work(@NonNull BooleanSupplier on, long until, @NonNull BooleanSupplier onForBlock) {
        BooleanSupplier time = () -> on.getAsBoolean() && SystemClock.elapsedRealtime() < until;
        for (Block b; (b = later.peek()) != null; ) {
            long hole = hole(b.heardAt);
            if (hole > HOLE_US && !silence(hole, time) || !time.getAsBoolean()) return;
            later.poll();
            laterBytes -= b.pcm.capacity();
            put(b.pcm, b.pcm.capacity(), b.heardAt, onForBlock);
            if (gaveUp) return;
        }
    }

    private void put(ByteBuffer pcm, int size, long heardAt, BooleanSupplier on) {
        int offset = 0;
        while (offset < size && on.getAsBoolean()) {
            long heard = heardAt + (long) (offset / frame) * 1_000_000_000L / rate, from = take.nextIn(heard);
            if (from == Long.MAX_VALUE) return;
            if (from > heard) {
                offset += (int) Math.min(size - offset, ((from - heard) * rate / 1_000_000_000L + 1) * frame);
                continue;
            }
            long at = take.at(heard), hole = at - start();
            if (gaveUp) {
                gaveUp = false;
                FLog.w(TAG, "The sound from " + end / 1000 + " to " + at / 1000 + " ms is lost: silence stands in for it");
            }
            if (hole > HOLE_US && !silence(hole, on)) {
                if (on.getAsBoolean()) lost(size - offset);
                return;
            }
            ByteBuffer room = wait(on);
            if (room == null) {
                if (on.getAsBoolean()) lost(size - offset);
                return;
            }
            int n = Math.min(size - offset, room.remaining());
            n -= n % frame;
            long out = take.nextOut(heard);     // a piece a pause begins in is cut there, or all that follows it is late
            if (out != Long.MAX_VALUE) n = (int) Math.min(n, Math.max(1, (out - heard) * rate / 1_000_000_000L) * frame);
            ByteBuffer piece = pcm.duplicate();
            piece.limit(offset + n).position(offset);
            room.put(piece);
            count(at, heard, n);
            give(n, at);
            offset += n;
        }
    }

    private void lost(int bytes) {
        FLog.w(TAG, "The sound encoder takes nothing: " + bytes + " bytes lost");
        gaveUp = true;
        tellLost();
    }

    /** @return false when what comes behind it has to wait, or the encoder takes nothing */
    private boolean silence(long us, @NonNull BooleanSupplier on) {
        BooleanSupplier more = () -> on.getAsBoolean() && SystemClock.elapsedRealtime() < silentUntil;
        long from = start(), to = from + us, done = 0;
        for (long left; (left = (to - from - us(done)) * rate / 1_000_000L * frame) > 0; ) {
            if (begins > from + us(done)) {
                from = begins;
                done = 0;
                continue;
            }
            ByteBuffer room = more.getAsBoolean() ? wait(more) : null;
            if (room == null) return SystemClock.elapsedRealtime() >= silentUntil;     // then the hole stays, and what was heard goes in
            int n = (int) Math.min(left, Math.min(PIECE, room.remaining()));
            n -= n % frame;
            for (int i = 0; i < n; i++) room.put((byte) 0);
            give(n, from + us(done));       // not piece upon piece: what is rounded off would add up
            done += n;
        }
        return true;
    }

    private void give(int bytes, long at) {
        last = Math.max(at, last + 1);
        into.give(bytes, last);
        end = at + us(bytes);
    }

    @Nullable
    private ByteBuffer wait(@NonNull BooleanSupplier on) {
        long since = 0;
        while (on.getAsBoolean()) {
            ByteBuffer b = into.room();
            if (b != null) return b;
            if (empty != null) empty.run();
            long now = SystemClock.elapsedRealtime();
            if (since == 0) since = now;
            if (now - since >= busy) return null;
        }
        return null;
    }
}
