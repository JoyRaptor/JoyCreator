package com.fadcam.ui.faditor.pick;

/**
 * A finger came down on the end of a clip, a title or a sound. Is it taking hold of that end, or only starting a flick
 * along the film? The end moves for a touch that was still for a moment, or that set off no faster than a drag does;
 * a touch that is off at once looks along the film and changes nothing.
 *
 * <p>The answer comes within {@link #SETTLE_MS}. From then on the end follows at any speed, so a quick trim is only
 * ever held up by the tenth of a second in which the finger lands. A flick that gathers speed too late for that is
 * seen when it lets go: see {@link #wasFlick}.
 */
public final class EndGrab {

    public enum Is { WAITING, GRAB, LOOK }

    /** Long enough to tell a flick from a drag, too short to be felt as a wait. */
    public static final long SETTLE_MS = 90;
    /** Farther than this in the first {@link #SETTLE_MS}, and it is a flick. */
    static final float OFF_AT_ONCE_DP = 36f;
    /** A finger lying still wavers this much; the end does not move for it. */
    static final float WAVER_DP = 3f;
    /** A whole gesture this short, still this fast as it lets go, was thrown and not placed. */
    static final long THROW_MS = 300;
    static final float THROW_DP_PER_S = 500f;

    private boolean waiting, settled;
    private long downMs, lastMs;
    private float lastDp;

    public void begin(long timeMs) {
        waiting = true;
        settled = false;
        downMs = lastMs = timeMs;
        lastDp = 0f;
    }

    public void end() { waiting = false; }

    /** The end was touched, and it has not been decided yet what for. */
    public boolean isWaiting() { return waiting; }

    /** Nothing should show as taken hold of yet: a flick would only make it flash. */
    public boolean isTooSoonToShow(long nowMs) { return waiting && !settled && nowMs - downMs < SETTLE_MS; }

    /** @param awayDp how far the finger is from where it came down */
    public Is move(long timeMs, float awayDp) {
        if (!waiting) return Is.GRAB;
        if (!settled) {
            float early = awayDp;
            if (timeMs - downMs >= SETTLE_MS) {
                // Where it was when the moment was up, between the two places it was seen at.
                float part = timeMs == lastMs ? 1f : (float) (downMs + SETTLE_MS - lastMs) / (timeMs - lastMs);
                early = lastDp + (awayDp - lastDp) * Math.max(0f, Math.min(1f, part));
                settled = early < OFF_AT_ONCE_DP;
            }
            lastMs = timeMs;
            lastDp = awayDp;
            if (early >= OFF_AT_ONCE_DP) return decided(Is.LOOK);
        }
        return settled && awayDp >= WAVER_DP ? decided(Is.GRAB) : Is.WAITING;
    }

    /** Lifted while still waiting: a tap, or a flick too short to have been seen as one. */
    public Is lift(float awayDp, float tapDp) {
        boolean tap = !waiting || awayDp <= tapDp;
        waiting = false;
        return tap ? Is.WAITING : Is.LOOK;
    }

    /** The end did move, but the finger threw it: a flick that set off gently. What it changed is to be put back. */
    public boolean wasFlick(long upMs, float dpPerSecond) {
        return upMs - downMs < THROW_MS && Math.abs(dpPerSecond) >= THROW_DP_PER_S;
    }

    private Is decided(Is is) {
        waiting = false;
        return is;
    }
}
