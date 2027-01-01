package com.fadcam.ui.faditor.model;

/**
 * STU-8e: a span converted at a clip's speed, the one implementation. A FILM (media) span runs at the clip's speed; the
 * same span on the TIMELINE is it divided by the speed. Each method does exactly what the hand-written lines it replaced
 * did (float maths and truncation, or double maths and rounding, or rounding up), so moving a line here changes no result;
 * a speed of 0 or less leaves the span as it is (the hand lines divided by zero).
 *
 * <p>No dependencies at all, so the small pure classes (cache keys, the puppet's voice drive) and their JVM tests can use
 * it. {@link PreviewClock} offers the same methods for code that already speaks to it; both are checked by
 * {@code tools/jvm-harness/PreviewClockTest.java}.</p>
 */
public final class SpeedSpan {

    private SpeedSpan() {}

    /** Film ms of a timeline span: {@code (long) (timelineMs * speed)}. */
    public static long media(float speed, long timelineMs) {
        return speed > 0f ? (long) (timelineMs * speed) : timelineMs;
    }

    /** Timeline ms of a film span: {@code (long) (mediaMs / speed)}. */
    public static long editor(float speed, long mediaMs) {
        return speed > 0f ? (long) (mediaMs / speed) : mediaMs;
    }

    /** Film ms, rounded in double maths: {@code Math.round(timelineMs * (double) speed)}. */
    public static long mediaRound(double speed, double timelineMs) {
        return speed > 0d ? Math.round(timelineMs * speed) : Math.round(timelineMs);
    }

    /** Film ms, not rounded: which of two clips cut at one frame a moment lies in. */
    public static double mediaExact(double speed, double timelineMs) {
        return speed > 0d ? timelineMs * speed : timelineMs;
    }

    /** Timeline ms, rounded in double maths: {@code Math.round(mediaMs / (double) speed)}. */
    public static long editorRound(double speed, double mediaMs) {
        return speed > 0d ? Math.round(mediaMs / speed) : Math.round(mediaMs);
    }

    /** Film ms, rounded in FLOAT maths: {@code Math.round(timelineMs * speed)} with a float speed. */
    public static long mediaRoundF(float speed, long timelineMs) {
        return speed > 0f ? Math.round(timelineMs * speed) : timelineMs;
    }

    /** Timeline ms, rounded up: {@code (long) Math.ceil(mediaMs / speed)} (enough timeline for the film span). */
    public static long editorCeil(double speed, double mediaMs) {
        return speed > 0d ? (long) Math.ceil(mediaMs / speed) : (long) Math.ceil(mediaMs);
    }

    /**
     * Where a moment {@code at} ms into a clip on the timeline is once the clip's speed has changed: on the same footage.
     * {@code lead}: how long the clip loops before its own footage (that part keeps its time); {@code was}, {@code now}: how
     * long its footage lasted on the timeline before and lasts after. What lies past it keeps its distance from its end.
     */
    public static long sameMoment(long at, long lead, long was, long now) {
        long in = at - lead;
        if (in <= 0 || was <= 0) return at;
        return in >= was ? at + now - was : lead + Math.round(in * (now / (double) was));
    }

    /** A moment at {@code t} when the clip played at {@code was} is at {@code t} times this now that it plays at {@code now}. */
    public static double ratio(float was, float now) {
        return was / (double) now;
    }
}
