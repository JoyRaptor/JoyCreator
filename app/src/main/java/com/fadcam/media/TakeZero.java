package com.fadcam.media;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;

/**
 * Where 0 is in a file of a take (AUD-rec): one moment for its pictures and its sound. Each track used to begin at a 0 of
 * its own, so whatever time lay between the first sound and the first picture was lost, and with it the sync.
 *
 * <p>The first file of a take begins at its first picture; sound that came before that waits a moment and is left out. A
 * file that goes on where another one ended leaves out nothing: it begins at the earlier of the two. A second film of the
 * same take (the webcam beside the screen) begins at the same moment as the first. When what it waits for does not come,
 * what there is is written: a take is never lost for this. Not thread safe: the muxer's lock covers it.</p>
 *
 * <p>Where sound is missing, silence goes into the file ({@link #quiet}, CAP-soundafterhole): a piece of the file without any
 * sound ends the film's sound for Android's own reader, and a player runs on over a hole. It is written as the encoder would
 * have made it, so it costs the encoder nothing and nobody waits for it, also at Stop.</p>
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
    /** A hole from so long on is filled. Sound may come so late: what the microphone keeps. It is missed when none came for so long. And what it may end before the last picture. */
    private static final long HOLE_US = 100_000L, LATE_US = 1_200_000L, GONE_US = 1_000_000L, TAIL_US = 500_000L;
    private static final int[] RATES = {96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350};
    /** One frame of silence, AAC-LC, in one and in two channels. */
    private static final byte[] ONE = {0, (byte) 0xC8, 0, (byte) 0x80, 0x23, (byte) 0x80},
            TWO = {0x21, 0, 0x49, (byte) 0x90, 2, 0x19, 0, 0x23, (byte) 0x80};
    @Nullable private byte[] silence;
    private int soundTrack, soundFlags, rate;
    private long silentTo = NONE;
    private long heardAt;       // the picture that was the last one when sound came
    @Nullable private BooleanSupplier waits;

    /** @param both the file has pictures and sound; with one of them there is nothing to wait for */
    TakeZero(boolean both, @NonNull Out out) {
        this.both = both;
        this.out = out;
    }

    /**
     * The file's sound is AAC and says this of itself ({@code csd-0}): holes in it are filled. Any other kind is left as it is.
     *
     * @param flags what each piece of sound is marked with
     */
    void quiet(int track, @Nullable ByteBuffer says, int flags) {
        if (says == null || says.remaining() < 2) return;
        int a = says.get(says.position()) & 255, b = says.get(says.position() + 1) & 255;
        int which = (a & 7) << 1 | b >> 7, channels = b >> 3 & 15;
        if (a >> 3 != 2 || which >= RATES.length || channels < 1 || channels > 2) return;
        silence = channels == 1 ? ONE : TWO;
        rate = RATES[which];
        soundTrack = track;
        soundFlags = flags;
    }

    /** Asked: sound that was heard is still on its way here, so silence must not take its place. */
    void waits(@Nullable BooleanSupplier w) { waits = w; }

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

    /** The take ends: what still waits is written. */
    void finish() throws Exception {
        if (zero == NONE && !held.isEmpty()) begin(zeroNow(true));
        if (lastPicture - Math.max(0, lastSound) >= TAIL_US) silent(lastPicture);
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
            if (p - lastSound > LATE_US && p - heardAt > GONE_US) {     // at any picture: an encoder may hardly ever make a whole one
                boolean late = waits != null && waits.getAsBoolean();
                silent(late ? 0 : p - LATE_US);
                if (late) heardAt = p;      // one frame a second, so that no piece is without
            }
        } else {
            if (p < 0 && !goesOn || p < silentTo) return;       // silence stands there already
            if (silence != null && p - Math.max(0, lastSound) >= HOLE_US && (goesOn || lastSound >= 0)) silent(p - frames(1));
            p = Math.max(Math.max(0, p), lastSound + 1);
            lastSound = p;
            heardAt = Math.max(0, lastPicture);
        }
        out.write(track, data, p, flags);
    }

    /** From the last sound to there, and one frame at least. Not before any sound has come, unless it is a file that goes on. */
    private void silent(long to) throws Exception {
        if (silence == null || lastSound < 0 && !goesOn) return;
        long from = lastSound < 0 ? 0 : lastSound + frames(1);
        for (long n = 0; n == 0 || from + frames(n) <= to; n++) {
            lastSound = from + frames(n);
            out.write(soundTrack, ByteBuffer.wrap(silence), lastSound, soundFlags);
        }
        silentTo = lastSound + frames(1) / 2;
    }

    private long frames(long n) { return n * 1024 * 1_000_000L / rate; }
}
