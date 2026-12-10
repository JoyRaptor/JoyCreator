package com.fadcam.ui.capture.voice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One recording made of segments played in order. Immutable: every change returns a new take.
 * The total length is the sum of the segments. Neighbouring pieces that continue the same file
 * are joined, so the plan stays short.
 */
public final class VoiceTake {
    public static final VoiceTake EMPTY = new VoiceTake(Collections.<VoiceSegment>emptyList());

    private final List<VoiceSegment> segments;
    private final long totalMs;

    public VoiceTake(List<VoiceSegment> parts) {
        List<VoiceSegment> out = new ArrayList<>();
        long sum = 0;
        for (VoiceSegment s : parts) {
            if (s.lengthMs() == 0) continue;
            int last = out.size() - 1;
            if (last >= 0 && out.get(last).file.equals(s.file) && out.get(last).outMs == s.inMs) {
                out.set(last, new VoiceSegment(s.file, out.get(last).inMs, s.outMs));
            } else {
                out.add(s);
            }
            sum += s.lengthMs();
        }
        this.segments = Collections.unmodifiableList(out);
        this.totalMs = sum;
    }

    public long lengthMs() { return totalMs; }

    /** The whole play plan in order: (file, fromMs, toMs) for the player and the exporter. */
    public List<VoiceSegment> plan() { return segments; }

    /** The play plan from {@code fromMs} on; the first piece starts part way into its file. */
    public List<VoiceSegment> planFrom(long fromMs) { return slice(fromMs, totalMs); }

    /**
     * The piece playing at {@code ms}, cut so its {@code inMs} is the exact place in the file,
     * running to the end of that segment. Null at or past the end.
     */
    public VoiceSegment segmentAt(long ms) {
        List<VoiceSegment> rest = planFrom(Math.max(0, ms));
        return rest.isEmpty() ? null : rest.get(0);
    }

    /** Adds a new part at the end. The default when the person records again. */
    public VoiceTake append(String file, long lengthMs) {
        if (lengthMs <= 0) return this;
        List<VoiceSegment> out = new ArrayList<>(segments);
        out.add(new VoiceSegment(file, 0, lengthMs));
        return new VoiceTake(out);
    }

    /**
     * Records over the take from {@code atMs} for {@code lengthMs}. This is a punch-in: only the
     * span atMs..atMs+lengthMs is replaced; if the new part is shorter than what was there, the
     * old audio after it stays and plays on. If it runs past the end, the take grows.
     * {@code atMs} is clamped to 0..length, so an overwrite at the very end is an append.
     */
    public VoiceTake overwriteFrom(long atMs, String file, long lengthMs) {
        if (lengthMs <= 0) return this;
        long at = Math.max(0, Math.min(atMs, totalMs));
        List<VoiceSegment> out = new ArrayList<>(slice(0, at));
        out.add(new VoiceSegment(file, 0, lengthMs));
        out.addAll(slice(at + lengthMs, totalMs));
        return new VoiceTake(out);
    }

    /** The pieces covering take time fromMs..toMs, cut at both ends. */
    List<VoiceSegment> slice(long fromMs, long toMs) {
        List<VoiceSegment> out = new ArrayList<>();
        long start = 0;
        for (VoiceSegment s : segments) {
            long end = start + s.lengthMs();
            long a = Math.max(fromMs, start), b = Math.min(toMs, end);
            if (a < b) out.add(new VoiceSegment(s.file, s.inMs + (a - start), s.inMs + (b - start)));
            start = end;
        }
        return out;
    }

    @Override public boolean equals(Object o) {
        return o instanceof VoiceTake && segments.equals(((VoiceTake) o).segments);
    }

    @Override public int hashCode() { return segments.hashCode(); }

    @Override public String toString() { return segments.toString(); }
}
