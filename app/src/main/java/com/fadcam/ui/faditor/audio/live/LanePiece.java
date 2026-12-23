package com.fadcam.ui.faditor.audio.live;

/**
 * One piece of a sound lane as the export lays it: where it starts in the film and how long it lasts, in samples at
 * {@link LaneMixer#RATE}, and what it is made of ({@code key}: two pieces that start at the same place with the same key
 * sound the same for as long as both last). {@code line} says which file plays and which moment of it is heard at which moment
 * of the film: two pieces on one line carry the same recording on, whatever clip they belong to and however it is set.
 */
public final class LanePiece {
    public final String key, line;
    public final long start, length;
    /** What the reader needs to know; the mixer only hands it on. */
    public final Object what;
    /** How far into {@code what} this begins: the mixer reads the rest of a piece that was made longer by itself. */
    final long from;

    public LanePiece(String key, String line, long start, long length, Object what) { this(key, line, start, length, what, 0); }

    LanePiece(String key, String line, long start, long length, Object what, long from) {
        this.line = line;
        this.from = from;
        this.key = key;
        this.start = start;
        this.length = length;
        this.what = what;
    }

    long end() { return start + length; }

    /** Where what it is made of begins. */
    long origin() { return start - from; }

    LanePiece part(long a, long b) { return new LanePiece(key, line, a, b - a, what, a - origin()); }

    boolean sameAs(LanePiece p) { return key.equals(p.key) && origin() == p.origin(); }

    @Override public boolean equals(Object o) {
        return o instanceof LanePiece && ((LanePiece) o).start == start && ((LanePiece) o).length == length && ((LanePiece) o).from == from && ((LanePiece) o).key.equals(key);
    }

    @Override public int hashCode() { return key.hashCode() * 31 + (int) start; }
}
