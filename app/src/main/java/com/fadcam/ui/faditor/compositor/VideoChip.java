package com.fadcam.ui.faditor.compositor;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The phone's video chip has room for a few films at a time (a Note 9: two at 4K). When the film on screen is
 * refused, work that can wait (the filmstrip's pictures) lets its own reader go until the film has its place.
 */
public final class VideoChip {

    /** Waits between tries, in ms: a refused film is asked for again soon, then less often. */
    private static final long[] WAITS = {150, 300, 600, 1000, 1500, 2000, 3000, 3000};
    private static final long LATER_MS = 5000;

    // Media3 PlaybackException codes (plain numbers, so the PC test needs no Media3).
    private static final int DECODER_INIT_FAILED = 4001;
    private static final int DECODING_RESOURCES_RECLAIMED = 4006;

    private static final Object LOCK = new Object();
    private static final Set<Object> WAITING = Collections.newSetFromMap(new WeakHashMap<>());

    private VideoChip() {}

    /** Whether the player stopped because the chip refused it or took its place back. */
    public static boolean isRefusal(int errorCode) {
        return errorCode == DECODER_INIT_FAILED || errorCode == DECODING_RESOURCES_RECLAIMED;
    }

    /** How long to wait before try number {@code n} (1 = the first one after the refusal). */
    public static long waitMs(int n) {
        return n >= 1 && n <= WAITS.length ? WAITS[n - 1] : LATER_MS;
    }

    /** The try at which the person is told; the tries go on. */
    public static int tellAt() {
        return WAITS.length + 1;
    }

    /** A film on screen was refused: others step aside until {@link #settled}. */
    public static void want(Object who) {
        synchronized (LOCK) { WAITING.add(who); }
    }

    /** The film has its place, or is gone. */
    public static void settled(Object who) {
        synchronized (LOCK) { if (WAITING.remove(who)) LOCK.notifyAll(); }
    }

    public static boolean wanted() {
        synchronized (LOCK) { return !WAITING.isEmpty(); }
    }

    /** Wait, off the main thread, until no film is waiting or {@code maxMs} has passed. */
    public static void awaitFree(long maxMs) throws InterruptedException {
        long end = System.nanoTime() + maxMs * 1_000_000L;
        synchronized (LOCK) {
            while (!WAITING.isEmpty()) {
                long left = (end - System.nanoTime()) / 1_000_000L;
                if (left <= 0) return;
                LOCK.wait(left);
            }
        }
    }
}
