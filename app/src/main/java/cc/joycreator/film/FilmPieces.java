package cc.joycreator.film;

import androidx.annotation.NonNull;

import java.util.Arrays;

/**
 * Where each piece of a film written in pieces lies, and when it plays. A recorder writes this way so that a film stopped
 * halfway still plays; the price is that the file has no list of its own to jump by. This is that list.
 */
public final class FilmPieces {
    public final int count;
    /** Of each piece: where it starts in the file and how many bytes it is long; when it starts and how long it plays. */
    final long[] at, bytes, startUs, lengthUs;
    public final long durationUs;
    /** Ticks in a second, as the film counts them. */
    final long ticks;
    /** The length this app gave before 12-23, when it guessed 2 s for a piece that lists no lengths ({@link OldFilmLength}). */
    final long oldDurationUs;
    /** The length it gave before 12-31 when the last piece holds a single picture (CAP-lengthlie); 0 for any other film. */
    final long shortUs;
    /** Where the film's own clock starts (PLAY-g3). Every time here is counted from there, as ffmpeg, and so the film's words
     *  and its copies, count; the reader takes it off each picture and sound. */
    final long clockUs;
    /** False when the file could not be read to its end: good for now, never kept. */
    final boolean complete;

    FilmPieces(int count, @NonNull long[] at, @NonNull long[] bytes, @NonNull long[] startUs, @NonNull long[] lengthUs,
               long oldDurationUs, long shortUs, long ticks, boolean complete, long clockUs) {
        this.count = count;
        this.at = Arrays.copyOf(at, count);
        this.bytes = Arrays.copyOf(bytes, count);
        this.startUs = Arrays.copyOf(startUs, count);
        this.lengthUs = Arrays.copyOf(lengthUs, count);
        this.durationUs = count == 0 ? 0 : this.startUs[count - 1] + this.lengthUs[count - 1];
        this.oldDurationUs = oldDurationUs;
        this.shortUs = shortUs;
        this.ticks = ticks;
        this.complete = complete;
        this.clockUs = clockUs;
    }
}
