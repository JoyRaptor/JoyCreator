package com.fadcam.media;

/**
 * When a film needs a whole picture. A piece of the file is closed, and safe from then on, by the sound that comes in. When
 * none does (it was never wanted, or it broke), only a whole picture closes it, and an encoder that counts its pictures makes
 * none for minutes of a screen that stands still: all of it was lost when the app was ended.
 *
 * <p>Times are the film's own, in microseconds, so a pause is none.</p>
 */
public final class WholeDue {
    private static final long PIECE_US = 2_000_000L, AGAIN_US = 1_000_000L, NEVER = Long.MIN_VALUE;
    /** An encoder that has not answered so often does not know the question. */
    private static final int MOST = 10;

    private long whole = NEVER, last = NEVER, heard = NEVER, asked = NEVER;
    private int unanswered;

    /** Sound went into the film. */
    public synchronized void sound(long at) { heard = Math.max(at, last); }

    /**
     * A picture goes into the film.
     *
     * @param needed a whole one is wanted in any case
     * @return whether to ask the encoder for a whole one now
     */
    public synchronized boolean picture(long at, boolean isWhole, boolean needed) {
        last = at;
        if (isWhole || whole == NEVER) {
            whole = at;
            asked = NEVER;
            unanswered = 0;
        }
        if (isWhole || asked != NEVER && at - asked < AGAIN_US) return false;
        boolean silent = heard == NEVER || at - heard >= PIECE_US;
        if (!needed && (!silent || at - whole < PIECE_US || unanswered >= MOST)) return false;
        asked = at;
        unanswered++;
        return true;
    }
}
