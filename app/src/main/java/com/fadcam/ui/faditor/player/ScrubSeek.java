package com.fadcam.ui.faditor.player;

/**
 * STU-8c: which kind of seek a move of the scrubbing finger gets, so that a single frame can be found.
 *
 * <p>While the finger dragged, the player only ever jumped to keyframes, about a second apart; the exact frame came
 * on lifting the finger, and only when a flag had survived the drag (owner, 12-13: "preview not exact on scrub;
 * single frames cannot be found"). Now:</p>
 * <ul>
 *   <li>a fast finger still gets keyframe seeks (they are what keeps a long drag fluid); a drag starts as a slow
 *       one until its speed is known, so that looking for a frame never begins with a jump to a keyframe;</li>
 *   <li>a slow finger, or a timeline zoomed in far enough that a frame is wide enough to aim at, gets exact seeks,
 *       one at a time: while one is still decoding the next move waits, so the picture is never starved by a
 *       queue of seeks that each cancel the one before;</li>
 *   <li>a finger that rests gets the exact frame ({@link #restDue});</li>
 *   <li>the last position of a drag is always shown exact ({@link #exactOwedOnLift}), whatever happened to flags.</li>
 * </ul>
 *
 * <p>One instance per editor; {@link #start} at the first move of a drag. Pure, no Android:
 * {@code tools/jvm-harness/ScrubSeekTest.java} runs it against the old rule.</p>
 */
public final class ScrubSeek {

    public enum Kind { KEYFRAME, EXACT, WAIT }

    /** Slower than this (ms of timeline per ms of wall clock) the finger is looking for a frame. */
    public static final float SLOW_SPEED = 0.75f;
    /** A frame at least this wide on screen (dp) can be aimed at: exact at any finger speed. */
    public static final float AIM_FRAME_DP = 6f;
    /** The finger has rested this long: the exact frame is shown. */
    public static final long REST_MS = 120L;
    /** An exact seek that has not drawn yet is given this long before another may replace it. */
    public static final long IN_FLIGHT_MS = 400L;
    /** The finger's speed is taken over this much of the recent past. */
    public static final long SPEED_WINDOW_MS = 90L;

    private boolean dragging;
    private long moves;
    private long windowWallMs, windowTimelineMs;      // the start of the stretch the speed is measured over
    private float speed;                              // unknown yet: treated as slow
    private long lastWallMs, lastTimelineMs;
    private long exactAtWallMs = -1L;                 // when the exact seek still in flight was sent
    private boolean lastSentExact;
    private long lastSentTimelineMs = Long.MIN_VALUE;

    /** A drag begins (the first move calls this by itself). */
    public void start(long timelineMs, long wallMs) {
        dragging = true;
        moves = 0;
        windowWallMs = lastWallMs = wallMs;
        windowTimelineMs = lastTimelineMs = timelineMs;
        speed = 0f;
        exactAtWallMs = -1L;
        lastSentExact = false;
        lastSentTimelineMs = Long.MIN_VALUE;
    }

    /**
     * One move of the finger to {@code timelineMs}.
     *
     * @param frameDp      how wide one frame of the film is on screen, in dp
     * @param frameDrawn   the last seek sent has drawn its frame
     * @return the seek to send now, or WAIT: an exact seek is still decoding and this position is sent later
     *         (by the next move, by {@link #restDue} or on lifting)
     */
    public Kind onMove(long timelineMs, long wallMs, float frameDp, boolean frameDrawn) {
        if (!dragging) start(timelineMs, wallMs);
        moves++;
        if (wallMs - windowWallMs >= SPEED_WINDOW_MS) {
            speed = Math.abs(timelineMs - windowTimelineMs) / (float) Math.max(1L, wallMs - windowWallMs);
            windowWallMs = wallMs;
            windowTimelineMs = timelineMs;
        }
        lastWallMs = wallMs;
        lastTimelineMs = timelineMs;
        boolean exact = frameDp >= AIM_FRAME_DP || speed <= SLOW_SPEED;
        if (!exact) return sent(false, timelineMs, wallMs);
        if (inFlight(wallMs, frameDrawn)) return Kind.WAIT;
        return sent(true, timelineMs, wallMs);
    }

    /** The picture is not the exact frame of where the finger is, and no seek that was sent will make it so. */
    public boolean exactOwed() {
        return dragging && moves > 0 && !(lastSentExact && lastSentTimelineMs == lastTimelineMs);
    }

    /** The finger has not moved for {@link #REST_MS} and the picture is not the exact frame of where it is. */
    public boolean restDue(long wallMs, boolean frameDrawn) {
        return exactOwed() && wallMs - lastWallMs >= REST_MS && !inFlight(wallMs, frameDrawn);
    }

    /** The seek {@link #onMove} asked for was not taken by the player (it does not hold this clip). */
    public void refused() {
        lastSentExact = false;
        lastSentTimelineMs = Long.MIN_VALUE;
        exactAtWallMs = -1L;
    }

    /** The rest's exact seek was sent. */
    public void restSent(long wallMs) {
        sent(true, lastTimelineMs, wallMs);
    }

    /**
     * The finger lifted: true when the last position still has to be shown exact. False after a tap (no move was
     * made: its own seek was exact already) and when the last seek sent was an exact one to this very position.
     */
    public boolean exactOwedOnLift() {
        boolean owed = exactOwed();
        dragging = false;
        moves = 0;
        exactAtWallMs = -1L;
        return owed;
    }

    public boolean isDragging() {
        return dragging;
    }

    private boolean inFlight(long wallMs, boolean frameDrawn) {
        return lastSentExact && exactAtWallMs >= 0L && !frameDrawn && wallMs - exactAtWallMs < IN_FLIGHT_MS;
    }

    private Kind sent(boolean exact, long timelineMs, long wallMs) {
        lastSentExact = exact;
        lastSentTimelineMs = timelineMs;
        exactAtWallMs = exact ? wallMs : -1L;
        return exact ? Kind.EXACT : Kind.KEYFRAME;
    }

    /** The old rule, kept as the test's control: every move of a drag was a keyframe seek. */
    public static Kind oldOnMove() {
        return Kind.KEYFRAME;
    }

    /** The old rule, kept as the test's control: the exact frame on lifting hung on a flag that could be cleared. */
    public static boolean oldExactOwedOnLift(boolean flagStillSet) {
        return flagStillSet;
    }
}
