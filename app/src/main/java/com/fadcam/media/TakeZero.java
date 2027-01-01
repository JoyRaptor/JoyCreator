package com.fadcam.media;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;

/**
 * Where 0 is in a file of a take (AUD-rec): one moment for its pictures and its sound. Each track used to begin at a 0 of
 * its own, so whatever time lay between the first sound and the first picture was lost, and with it the sync.
 *
 * <p>The first file of a take begins at its first picture; sound that came before that waits a moment and is left out. A
 * file that goes on where another one ended leaves out nothing: it begins at the earlier of the two. A second film of the
 * same take (the webcam beside the screen) begins at the same moment as the first. When what it waits for does not come,
 * what there is is written: a take is never lost for this. Not thread safe: the muxer's lock covers it.</p>
 */
public final class TakeZero {

    interface Out { void write(int track, @NonNull ByteBuffer data, long atUs, int flags) throws Exception; }

    /** The first film's 0, for a second one. */
    public static final class Shared { volatile long us = NONE; }

    private static final long NONE = Long.MIN_VALUE;
    /** It waits for so much sound, so many bytes, or so long, and no longer. */
    static final long WAIT_US = 3_000_000L, WAIT_MS = 4_000L, WAIT_BYTES = 16L << 20;

    private static final class Held {
        final boolean picture, key;
        final int track, flags;
        final long at;
        final ByteBuffer data;

        Held(boolean picture, int track, @NonNull ByteBuffer from, long at, int flags, boolean key) {
            this.picture = picture;
            this.track = track;
            this.at = at;
            this.flags = flags;
            this.key = key;
            data = ByteBuffer.allocateDirect(from.remaining());
            data.put(from.duplicate());
            data.flip();
        }
    }

    private final Out out;
    private final boolean both;
    private boolean goesOn, follows;
    @Nullable private Shared shared;
    private final ArrayDeque<Held> held = new ArrayDeque<>();
    private long zero = NONE, firstPicture = NONE, firstSound = NONE, bytes, since = -1;
    private long lastPicture = -1, lastSound = -1;
    private boolean begun;

    /** @param both the file has pictures and sound; with one of them there is nothing to wait for */
    TakeZero(boolean both, @NonNull Out out) {
        this.both = both;
        this.out = out;
    }

    /** This file goes on where another one ended. */
    void goesOn() { goesOn = true; }

    /** The first film of two: the other one asks {@code s}. */
    void leads(@Nullable Shared s) { shared = s; }

    /** The second film of two. */
    void follows(@NonNull Shared s) {
        shared = s;
        follows = true;
    }

    /** @param now the time on any clock of milliseconds: only how long it waits */
    void add(boolean picture, int track, @NonNull ByteBuffer data, long at, int flags, boolean key, long now) throws Exception {
        if (picture && firstPicture == NONE) {
            if (!key) return;   // nothing can be shown of it
            firstPicture = at;
        }
        if (!picture && firstSound == NONE) firstSound = at;
        if (zero != NONE) { put(picture, track, data, at, flags); return; }
        if (since < 0) since = now;
        held.add(new Held(picture, track, data, at, flags, key));
        bytes += data.remaining();
        long z = zeroNow(now - since >= WAIT_MS || bytes >= WAIT_BYTES || at - held.peekFirst().at >= WAIT_US);
        if (z != NONE) begin(z);
    }

    /** Sound that came before the first picture and was left out does not count. */
    boolean hasSound() { return lastSound >= 0; }

    /** The take ends: what still waits is written. */
    void finish() throws Exception {
        if (zero == NONE && !held.isEmpty()) begin(zeroNow(true));
    }

    private long zeroNow(boolean enough) {
        long earliest = firstPicture == NONE ? firstSound : firstSound == NONE ? firstPicture : Math.min(firstPicture, firstSound);
        if (!goesOn && follows && shared != null) return shared.us != NONE ? shared.us : enough ? earliest : NONE;
        if (!both) return earliest;
        if (goesOn) return enough || firstPicture != NONE && firstSound != NONE ? earliest : NONE;
        return firstPicture != NONE ? firstPicture : enough ? earliest : NONE;
    }

    private void begin(long z) throws Exception {
        zero = z;
        if (!goesOn && !follows && shared != null && shared.us == NONE) shared.us = z;
        while (!held.isEmpty()) {
            Held h = held.poll();
            put(h.picture, h.track, h.data, h.at, h.flags);
        }
    }

    private void put(boolean picture, int track, @NonNull ByteBuffer data, long at, int flags) throws Exception {
        long p = at - zero;
        if (picture) {
            if (!begun) p = 0;   // a film shows its first picture from its beginning
            else if (p <= 0) p = lastPicture + 1;
            begun = true;
            lastPicture = Math.max(lastPicture, p);
        } else {
            if (p < 0 && !goesOn) return;
            p = Math.max(Math.max(0, p), lastSound + 1);
            lastSound = p;
        }
        out.write(track, data, p, flags);
    }
}
