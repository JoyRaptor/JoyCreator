package com.fadcam.media;

import android.media.MediaCodec;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;

/**
 * Gives a take's sound to its encoder (AUD-rec): each piece with the time in the film it was heard at. What was heard in a
 * pause is left out; where a bit is missing (a microphone that is stopped throws its last tenth of a second away) silence
 * stands in for it, because a player runs on over a small hole and everything after it would be early. An encoder that is full
 * is waited for: the microphone keeps a second. The sound's thread only.
 */
public final class SoundFeed {
    private static final String TAG = "SoundFeed";
    /** A hole is a sudden one: two clocks that drift apart are no hole. And no more silence than this is made up. */
    static final long HOLE_US = 15_000L, MOST_US = 5_000_000L;
    private static final long BUSY_MS = 2000;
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
    @Nullable private BooleanSupplier lost;
    private boolean gaveUp;
    private long busy = BUSY_MS;
    private final SoundTally tally = new SoundTally();
    /** The moment up to which everything is given, on {@code System.nanoTime}; 0 = nothing yet. */
    private long upTo;
    /** An older phone's microphone is stopped in a pause, and throws its last moment away: nobody misses that. */
    private static final long AT_A_PAUSE_US = 200_000L;
    private long end, last = -1;        // the sound begins where the take does: Android's own reader puts a late one at 0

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

    /** Asked when sound is lost because the encoder took none, until it says true: the person was told. On the sound's thread. */
    public void onLost(@Nullable BooleanSupplier tell) { lost = tell; }

    /** How long an encoder that takes nothing is waited for before a piece is given up. */
    void waitsFor(long ms) { busy = ms; }

    /** The time the last piece got; the end of the sound may not stand before it. */
    public long last() { return Math.max(0, last); }

    /** What of the sound is not in the film. */
    public SoundTally tally() { return tally; }

    /** This sound will not be given at all. */
    public void never(int bytes, long heardAt, boolean muted) {
        long us = take.at(heardAt + us(bytes) * 1000) - take.at(heardAt);
        if (muted) tally.there(us); else tally.missing(us);
    }

    private long us(long bytes) { return bytes / frame * 1_000_000L / rate; }

    /** @param on false: the recorder is stopping, or pausing */
    public void feed(@NonNull ByteBuffer pcm, int size, long heardAt, @NonNull BooleanSupplier on) { feed(pcm, size, heardAt, false, false, on); }

    /** @param muted silence, as the person wants it; @param gone silence in place of sound that was lost on its way here */
    public void feed(@NonNull ByteBuffer pcm, int size, long heardAt, boolean muted, boolean gone, @NonNull BooleanSupplier on) {
        int offset = 0;
        while (offset < size && on.getAsBoolean()) {
            long heard = heardAt + (long) (offset / frame) * 1_000_000_000L / rate, from = take.nextIn(heard);
            if (from == Long.MAX_VALUE) return;
            if (from > heard) {
                offset += (int) Math.min(size - offset, ((from - heard) * rate / 1_000_000_000L + 1) * frame);
                continue;
            }
            long at = take.at(heard), hole = at - end;
            if (gaveUp) {
                gaveUp = false;
                FLog.w(TAG, "The sound from " + end / 1000 + " to " + at / 1000 + " ms is lost: " + (hole <= MOST_US ? "silence stands in for it" : "the film has a hole there"));
            }
            long missed = hole <= HOLE_US || upTo == 0 || muted ? 0 : (heard - upTo) / 1000 - hole > 1000 ? hole - AT_A_PAUSE_US : hole;
            if (hole > HOLE_US && hole <= MOST_US) {
                long before = end;
                boolean all = silence(hole, on);
                tally.missing(Math.min(missed, end - before + HOLE_US));
                if (!all) {
                    if (on.getAsBoolean()) lost(size - offset, muted);
                    return;
                }
                missed = 0;
            }
            ByteBuffer room = wait(on);
            if (room == null) {
                if (on.getAsBoolean()) lost(size - offset, muted);
                return;
            }
            tally.missing(missed);
            tally.owed(0);
            int n = Math.min(size - offset, room.remaining());
            n -= n % frame;
            long out = take.nextOut(heard);     // a piece a pause begins in is cut there, or all that follows it is late
            if (out != Long.MAX_VALUE) n = (int) Math.min(n, Math.max(1, (out - heard) * rate / 1_000_000_000L) * frame);
            ByteBuffer piece = pcm.duplicate();
            piece.limit(offset + n).position(offset);
            room.put(piece);
            give(n, at);
            upTo = heard + us(n) * 1000;
            if (gone && !muted) tally.missing(us(n)); else tally.there(us(n));
            offset += n;
        }
    }

    private void lost(int bytes, boolean muted) {
        if (!muted) tally.owed(us(bytes));
        FLog.w(TAG, "The sound encoder takes nothing: " + bytes + " bytes lost");
        gaveUp = true;
        if (lost != null && lost.getAsBoolean()) lost = null;
    }

    private boolean silence(long us, @NonNull BooleanSupplier on) {
        long left = us * rate / 1_000_000L * frame;
        while (left > 0) {
            ByteBuffer room = on.getAsBoolean() ? wait(on) : null;
            if (room == null) return false;
            int n = (int) Math.min(left, room.remaining());
            n -= n % frame;
            for (int i = 0; i < n; i++) room.put((byte) 0);
            give(n, end);
            if (upTo != 0) upTo += us(n) * 1000;
            left -= n;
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
            long now = SystemClock.elapsedRealtime();
            if (since == 0) since = now;
            if (now - since >= busy) return null;
        }
        return null;
    }
}
