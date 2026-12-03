package com.fadcam.ui.faditor.move;

import java.util.List;
import java.util.function.LongSupplier;

import com.fadcam.ui.faditor.move.ObjectTimeMover.Lane;
import com.fadcam.ui.faditor.move.ObjectTimeMover.Span;

/**
 * Move-in-time for ANY timeline object (text, sprite, sound, picture-in-picture, visualizer).
 * The object kind only supplies a {@link Subject}: where it starts, how long it is, who shares
 * its lane, and how to set its start. This class does the rest the same way for every kind:
 * lock flush against neighbours, snap, cap at the end, live refresh per tick, and exactly ONE
 * undo step per gesture (none when nothing moved). Android-free so it is tested on the host.
 */
public final class TimeMoveController {

    public interface Subject {
        long startMs();
        long durationMs();
        /** Farthest the start may go. */
        long maxStartMs();
        /** Spans of the OTHER objects on this object's lane. */
        List<Span> siblingSpans();
        /** Move the whole span so it starts at {@code ms} (a move, not a trim). */
        void setStart(long ms);
        /** Light live refresh after each preview move. */
        void onMoved(long ms);
        /** Gesture finished with a net move: record one undo step from these two actions. */
        void onCommitted(long fromMs, long toMs, Runnable redo, Runnable undo);
    }

    private final Subject subject;
    private final ObjectTimeScrubSession session;
    private long from;

    public TimeMoveController(Subject subject, LongSupplier snapStepMs) {
        this.subject = subject;
        this.session = new ObjectTimeScrubSession(new ObjectTimeScrubSession.Host() {
            @Override public long durationMs() { return Math.max(1, subject.durationMs()); }
            @Override public long startMs() { return subject.startMs(); }
            @Override public List<Span> originLaneSpans() { return subject.siblingSpans(); }
            @Override public List<Span> aboveLaneSpans() { return null; }
            @Override public boolean pushThrough() { return false; }
            @Override public long breakthroughMs() { return Long.MAX_VALUE / 4; }
            @Override public long snapStepMs() { return snapStepMs.getAsLong(); }
            @Override public long maxStartMs() { return subject.maxStartMs(); }
            @Override public void onPreview(long start, Lane lane, boolean laneChanged) {
                subject.setStart(start);
                subject.onMoved(start);
            }
            @Override public void onCommit(long start, Lane lane) {
                final long f = from, t = subject.startMs();
                if (f == t) return;
                subject.onCommitted(f, t, () -> subject.setStart(t), () -> subject.setStart(f));
            }
        });
    }

    public void begin() { from = subject.startMs(); session.begin(); }
    public void tick(long deltaMs) { session.tick(deltaMs); }
    public void end() { session.end(); }
    public void jumpTo(long targetMs) { session.jumpTo(targetMs); }
}
