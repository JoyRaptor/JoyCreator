package com.fadcam.streaming;

/**
 * What a browser's record button should do (12-22). A browser says which it wants, start or stop, so two people
 * tapping Start at once get one take, not a start and a stop. Plain Java for the JVM harness.
 */
public final class RecordAsk {

    public enum Act { START, STOP, RESUME, NOTHING }

    /** A start takes a moment to show; a second one inside this time is the same wish. */
    static final long SETTLE_MS = 4_000L;

    private long lastAt = Long.MIN_VALUE / 2;
    private Act last = Act.NOTHING;

    /**
     * @param want "start", "stop", or null from something that only knows how to toggle
     */
    public synchronized Act decide(String want, boolean recording, boolean paused, long nowMs) {
        Act act;
        if ("start".equals(want)) {
            act = paused ? Act.RESUME : recording ? Act.NOTHING : Act.START;
        } else if ("stop".equals(want)) {
            act = recording || paused ? Act.STOP : Act.NOTHING;
        } else {
            act = paused ? Act.RESUME : recording ? Act.STOP : Act.START;
        }
        if (act == Act.NOTHING || (act == last && nowMs - lastAt < SETTLE_MS)) return Act.NOTHING;
        last = act;
        lastAt = nowMs;
        return act;
    }
}
