package com.fadcam.ui.faditor.overlay;

/**
 * STU-8l: what a title wearing a TextLab look draws when its newest look picture is not exactly the size wanted now.
 * Pure (no android), so the decision is tested on the JVM. The old rule gave plain words for one frame whenever the
 * picture's size differed (letter size, preview zoom, pixel rounding, a rebuilt view); a live picture of the same
 * words and look is drawn scaled instead, until the right-size one arrives.
 */
final class LookStandIn {
    static final int DRAW_EXACT = 0;
    static final int DRAW_SCALED = 1;
    static final int DRAW_PLAIN = 2;

    private LookStandIn() {}

    /**
     * @param madeForEm pixels to the em the picture was drawn at (0 or less = unknown)
     * @param wantedEm  pixels to the em wanted now
     */
    static int choose(boolean havePicture, boolean recycled, boolean sameWordsAndLook, float madeForEm, float wantedEm) {
        if (!havePicture || recycled || madeForEm <= 0f || wantedEm <= 0f) return DRAW_PLAIN;
        if (Math.abs(madeForEm - wantedEm) <= 0.001f * wantedEm) return DRAW_EXACT;
        return sameWordsAndLook ? DRAW_SCALED : DRAW_PLAIN;
    }

    /** How much to scale a picture made at {@code madeForEm} to the wanted em (1 when either is unknown). */
    static float scale(float madeForEm, float wantedEm) {
        return madeForEm > 0f && wantedEm > 0f ? wantedEm / madeForEm : 1f;
    }
}
