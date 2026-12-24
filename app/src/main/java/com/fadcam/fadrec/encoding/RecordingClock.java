package com.fadcam.fadrec.encoding;

import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.fadcam.media.TakeClock;
import com.fadcam.media.TakeZero;

/**
 * The one clock of a take that makes one film or two (spec Decision 3): every picture and every sound, in either film,
 * is placed by the moment it happened, with the same pauses taken out, and both films begin at the same moment.
 */
public final class RecordingClock {

    private final TakeClock take;
    /** Where the first film begins; the second one asks it. */
    private final TakeZero.Shared zero;
    private final boolean own;
    private final Stream primary = new Stream();

    public RecordingClock() {
        take = new TakeClock();
        zero = new TakeZero.Shared();
        own = true;
    }

    /** For a second film beside one that has its clock already: that one starts, pauses and resumes it. */
    public RecordingClock(@NonNull TakeClock of, @NonNull TakeZero.Shared zero) {
        take = of;
        this.zero = zero;
        own = false;
    }

    public void start() {
        if (own) take.start(System.nanoTime());
        primary.last = -1;
    }

    public boolean isPaused() { return take.paused(); }

    public void pause() { if (own) take.pause(System.nanoTime()); }

    public void resume() { if (own) take.resume(System.nanoTime()); }

    @NonNull public TakeZero.Shared zero() { return zero; }

    /** Microseconds into the film of a moment on {@code System.nanoTime}. */
    public long at(long moment) { return take.at(moment); }

    /** The first moment from this one on that is in the film, not in a pause; MAX_VALUE = there is none yet. */
    public long nextIn(long moment) { return take.nextIn(moment); }

    private long lastDrawn = Long.MIN_VALUE;
    private long drawnAt = System.nanoTime();

    /** How long ago a picture was last drawn into the film. On the thread that draws. */
    public long sinceDrawnMs() { return (System.nanoTime() - drawnAt) / 1_000_000L; }

    /**
     * For whoever draws the pictures into the encoder: the time to give one, from the time the screen gave it; -1 = it is from a
     * pause, so it is not drawn at all and nothing after it has to wait. One that is drawn again is drawn for now. One thread.
     */
    public long stamp(long given) {
        long now = System.nanoTime();
        boolean again = given == lastDrawn;
        lastDrawn = given;
        long taken = again ? now : TakeClock.pictureTime(given, now, SystemClock.elapsedRealtimeNanos());
        if (take.into(taken < 0 ? now : taken) > 0) return -1;
        drawnAt = now;
        return again ? now : given;
    }

    /** The first film's pictures. */
    public long videoPtsUs(long codecTimestampUs) { return primary.videoPtsUs(codecTimestampUs); }

    /** The second film's pictures. */
    public Stream newStream() { return new Stream(); }

    private static final long ON_ITS_WAY_MS = 200;

    /** An encoder takes no more pictures from its surface, or takes them again: a pause is not in the film, and costs nothing. */
    static void rest(@NonNull android.media.MediaCodec pictures, boolean on) {
        try {
            android.os.Bundle b = new android.os.Bundle();
            b.putInt(android.media.MediaCodec.PARAMETER_KEY_SUSPEND, on ? 1 : 0);
            pictures.setParameters(b);
        } catch (RuntimeException e) {      // it has ended, or knows no rest: its pictures are left out one by one
            com.fadcam.FLog.w("RecordingClock", "the encoder would not " + (on ? "rest" : "go on"), e);
        }
    }

    /** One film's pictures: their times only ever go on. */
    public final class Stream {
        private long last = -1;

        /**
         * Where a picture belongs in the film, by the time the screen or the camera gave it (the encoder hands it through);
         * -1 = nowhere, it was taken in a pause. A picture from before the take is its first one. One that was on its way when
         * the pause began (the encoder is told to take none, and that needs a moment) is the last one before it: left out, the
         * ones after it could not be shown until the next whole picture.
         */
        public synchronized long videoPtsUs(long codecTimestampUs) {
            long now = System.nanoTime();
            long taken = TakeClock.pictureTime(codecTimestampUs * 1000L, now, SystemClock.elapsedRealtimeNanos());
            if (taken < 0) taken = now;     // a clock of its own
            if (take.into(taken) > ON_ITS_WAY_MS) return -1;
            last = Math.max(take.at(taken), last + 1);
            return last;
        }
    }
}
