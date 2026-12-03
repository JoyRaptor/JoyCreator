package com.fadcam.ui.faditor.move;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.move.ObjectTimeMover.Span;

import java.util.ArrayList;
import java.util.List;

/**
 * "Move in time" for every free-floating object, not only text (SPEC_OBJECT_TIME_SCRUBBER §4,
 * audit 2026-12-03 #11): sprites, visualizers, picture-in-picture clips, audio and adjustment
 * layers. One place knows which payload setter shifts which object, so the drawer wiring is the
 * same for all of them and the maths is provable off the phone.
 *
 * <p>A move shifts the WHOLE span (start and end together). An open-ended object stays
 * open-ended. Keyframes need no shift: they are stored item-local, relative to the start.</p>
 */
public final class TimedItemMove {
    private TimedItemMove() {}

    /** Master video/image clips are the sequence itself (reordered, not free-moved); captions are views. */
    public static boolean canMove(@NonNull TimedItem it) {
        if (it.getCaptionSpan() != null) return false;
        if (it.getClip() != null) return it.getClip().isOverlayClip();
        return it.getTextOverlay() != null || it.getAudioClip() != null || it.getSprite() != null
                || it.getWaveform() != null || it.getAdjustment() != null;
    }

    /** The object's real (payload) start, never the view's cached copy. */
    public static long startOf(@NonNull TimedItem it) {
        if (it.getTextOverlay() != null) return it.getTextOverlay().getStartMs();
        if (it.getAudioClip() != null) return it.getAudioClip().getOffsetMs();
        if (it.getSprite() != null) return it.getSprite().getStartMs();
        if (it.getWaveform() != null) return it.getWaveform().getStartMs();
        if (it.getAdjustment() != null) return it.getAdjustment().getStartMs();
        if (it.getClip() != null) return it.getClip().getOverlayStartMs();
        return it.getTimelineStartMs();
    }

    /** The payload end; {@code Long.MAX_VALUE} when open-ended or when the payload has no end field. */
    public static long endOf(@NonNull TimedItem it) {
        if (it.getTextOverlay() != null) return it.getTextOverlay().getEndMs();
        if (it.getSprite() != null) return it.getSprite().getEndMs();
        if (it.getWaveform() != null) return it.getWaveform().getEndMs();
        return Long.MAX_VALUE;
    }

    /** Length on the timeline; open-ended objects run to {@code totalMs}. At least 1 ms. */
    public static long durationOf(@NonNull TimedItem it, long totalMs) {
        long start = startOf(it);
        if (it.getTextOverlay() != null || it.getSprite() != null || it.getWaveform() != null) {
            long end = endOf(it);
            return SpanShift.duration(start, end, totalMs);
        }
        return Math.max(1, it.getDisplayDurationMs(totalMs));
    }

    /** Put the object's start at {@code newStart} (clamped to 0), keeping its length. */
    public static void apply(@NonNull TimedItem it, long newStart) {
        long start = SpanShift.start(newStart);
        long end = SpanShift.end(startOf(it), endOf(it), newStart);
        if (it.getTextOverlay() != null) it.getTextOverlay().setTimeRange(start, end);
        else if (it.getSprite() != null) it.getSprite().setTimeRange(start, end);
        else if (it.getWaveform() != null) it.getWaveform().setTimeRange(start, end);
        else if (it.getAudioClip() != null) it.getAudioClip().setOffsetMs(start);
        else if (it.getAdjustment() != null) it.getAdjustment().setStartMs(start);
        else if (it.getClip() != null && it.getClip().isOverlayClip()) it.getClip().setOverlayStartMs(start);
        else return;
        it.setTimelineStartMs(start);
    }

    /** Where the object was and where it ended up: undo and redo restore these. */
    public static final class Move {
        public final long fromStart, fromEnd, toStart, toEnd;
        Move(long fs, long fe, long ts, long te) { fromStart = fs; fromEnd = fe; toStart = ts; toEnd = te; }
        public boolean isNoOp() { return fromStart == toStart; }
    }

    /** Capture the state before a gesture. */
    public static long[] snapshot(@NonNull TimedItem it) { return new long[] {startOf(it), endOf(it)}; }

    /** The net move of a finished gesture, from a {@link #snapshot}. */
    @NonNull public static Move since(@NonNull TimedItem it, @NonNull long[] before) {
        return new Move(before[0], before[1], startOf(it), endOf(it));
    }

    /** Put the object back at {@code start} with the given end (undo / redo). */
    public static void restore(@NonNull TimedItem it, long start, long end) {
        if (it.getTextOverlay() != null) it.getTextOverlay().setTimeRange(start, end);
        else if (it.getSprite() != null) it.getSprite().setTimeRange(start, end);
        else if (it.getWaveform() != null) it.getWaveform().setTimeRange(start, end);
        else apply(it, start);
        it.setTimelineStartMs(start);
    }

    /** Spans of the OTHER items on the same lane, for the collision lock. */
    @NonNull public static List<Span> siblingSpans(@NonNull TimedItem self,
            @NonNull Iterable<TimedItem> lane, long totalMs) {
        List<Span> out = new ArrayList<>();
        for (TimedItem o : lane) {
            if (o.getId().equals(self.getId())) continue;
            long s = o.getTimelineStartMs();
            long d = o.getDisplayDurationMs(totalMs);
            if (d > 0) out.add(new Span(s, s + d));
        }
        return out;
    }
}
