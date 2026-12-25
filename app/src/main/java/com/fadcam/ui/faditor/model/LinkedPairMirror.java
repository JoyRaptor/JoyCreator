package com.fadcam.ui.faditor.model;

/**
 * Trimming and splitting a linked screen + webcam pair together (SHELL-54). Both halves keep the same
 * length of time on the timeline, so across different speeds a cut of the master's file is scaled by
 * the speed ratio before it is applied to the partner's. Plain Java.
 */
public final class LinkedPairMirror {

    private LinkedPairMirror() {}

    private static long scaled(long masterDelta, float masterSpeed, float partnerSpeed) {
        if (masterSpeed <= 0f || partnerSpeed <= 0f) return masterDelta;
        return Math.round(masterDelta * (double) partnerSpeed / masterSpeed);
    }

    /** The partner's new {in, out} after the master went from {oldIn, oldOut} to {newIn, newOut}. */
    public static long[] trim(long oldIn, long oldOut, long newIn, long newOut, float masterSpeed,
            long partnerIn, long partnerOut, float partnerSpeed, long partnerSourceMs) {
        long end = Math.max(1, partnerSourceMs);
        long in = clamp(partnerIn + scaled(newIn - oldIn, masterSpeed, partnerSpeed), 0, end - 1);
        long out = clamp(partnerOut + scaled(newOut - oldOut, masterSpeed, partnerSpeed), in + 1, end);
        return new long[] {in, out};
    }

    /** Where in the partner's file to cut so that it matches the master cut at {@code masterSplit}. */
    public static long splitPoint(long masterIn, long masterSplit, float masterSpeed,
            long partnerIn, long partnerOut, float partnerSpeed) {
        long at = partnerIn + scaled(masterSplit - masterIn, masterSpeed, partnerSpeed);
        return clamp(at, partnerIn + 1, partnerOut - 1);
    }

    /** The partner's speed once the master went from {@code was} to {@code now}: both still last as long as each other. */
    public static float speed(float partnerSpeed, float was, float now) {
        return was <= 0f ? partnerSpeed : (float) (partnerSpeed * (double) now / was);
    }

    private static long clamp(long v, long low, long high) {
        return Math.max(low, Math.min(v, high));
    }
}
