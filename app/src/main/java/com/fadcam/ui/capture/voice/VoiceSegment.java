package com.fadcam.ui.capture.voice;

import java.util.Objects;

/** One piece of a recording: the part of a source file from {@code inMs} to {@code outMs}. Immutable. */
public final class VoiceSegment {
    public final String file;
    public final long inMs;
    public final long outMs;

    public VoiceSegment(String file, long inMs, long outMs) {
        if (file == null) throw new IllegalArgumentException("file");
        if (inMs < 0 || outMs < inMs) throw new IllegalArgumentException("bad span " + inMs + ".." + outMs);
        this.file = file;
        this.inMs = inMs;
        this.outMs = outMs;
    }

    public long lengthMs() { return outMs - inMs; }

    @Override public boolean equals(Object o) {
        if (!(o instanceof VoiceSegment)) return false;
        VoiceSegment s = (VoiceSegment) o;
        return inMs == s.inMs && outMs == s.outMs && file.equals(s.file);
    }

    @Override public int hashCode() { return Objects.hash(file, inMs, outMs); }

    @Override public String toString() { return file + "[" + inMs + ".." + outMs + "]"; }
}
