package com.fadcam.ui.faditor.timeline;

/**
 * Where a finger finds a transition on the film. Zoomed out it is a sliver, so it is easier to hit than it looks; but it
 * never takes more than a third of the clip on either side, so every clip can still be tapped, whatever stands at its ends.
 */
public final class TransitionTouch {
    /** This far to each side of the cut, room allowing. */
    public static final float REACH_DP = 16f;

    private TransitionTouch() { }

    /**
     * @param left      left edge of the transition as drawn, {@code right} its right edge
     * @param cut       the middle of the blend
     * @param clipLeft  where the clip before it starts, {@code clipRight} where the clip after it ends
     * @param reach     {@link #REACH_DP} in the same unit
     * @return {from, to}
     */
    public static float[] zone(float left, float right, float cut, float clipLeft, float clipRight, float reach) {
        float before = Math.min(Math.max(cut - left, reach), Math.max(0f, cut - clipLeft) / 3f);
        float after = Math.min(Math.max(right - cut, reach), Math.max(0f, clipRight - cut) / 3f);
        return new float[]{cut - before, cut + after};
    }
}
