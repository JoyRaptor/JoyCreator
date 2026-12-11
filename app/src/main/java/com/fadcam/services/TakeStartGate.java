package com.fadcam.services;

/**
 * Lets a take initialise once. While a take is STARTING, the camera-opened callback and a preview surface change can
 * each post a start; two starts built two camera sessions, the second closed the first, and the take stopped with
 * empty files (Z Fold 4, queue 287). {@link #newTake()} when a take enters STARTING; {@link #tryBegin()} at the top of
 * the start, which goes ahead only when it returns true. Pure Java (no Android) so tools/capture-tests can check it.
 * Every start runs on the recorder's one background thread; the field is volatile for the main-thread reset.
 */
public final class TakeStartGate {
    private volatile boolean begun;

    /** A new take entered STARTING: it may initialise once. */
    public void newTake() {
        begun = false;
    }

    /** True for the first start of the current take, false for every later one. */
    public boolean tryBegin() {
        if (begun) return false;
        begun = true;
        return true;
    }
}
