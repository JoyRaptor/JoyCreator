package com.fadcam.ui.faditor.audio.live;

/** The sound of one piece, read ahead on threads of its own and taken by the mixer. */
public interface PieceSound {
    /** Adds up to {@code frames} of stereo onto {@code into} from {@code at} (a frame). @return how many: 0 = not read yet, -1 = it is over */
    int add(float[] into, int at, int frames);

    /** Leaves out up to {@code frames}. @return as {@link #add} */
    int skip(int frames);

    /** Sound for at least this many frames is there, or all there is. */
    boolean has(int frames);

    /** A decoder is open for it. */
    boolean reading();

    /** The same sound now belongs to {@code piece} (the clip was cut, or is another object after an Undo): read no further than its end. */
    default void belongsTo(LanePiece piece) { }

    void close();

    /** Opens the sound of what a piece is made of, from {@code skip} frames in. Must not wait. */
    interface Opener {
        PieceSound open(LanePiece piece, long skip);

        /** Frames that go by from opening a sound to hearing it, as it has been lately; {@code before}: the lane's piece before it, or null. */
        default int takes(LanePiece before, LanePiece piece) { return 0; }
    }
}
