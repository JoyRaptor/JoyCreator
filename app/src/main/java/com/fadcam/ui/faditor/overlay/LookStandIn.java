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
    /** The first picture of a fresh view: drawn at its own size (the box takes that size next). */
    static final int DRAW_FIRST = 3;
    /** No picture yet: draw nothing, so a title wearing a look never shows its plain words first. */
    static final int DRAW_NOTHING = 4;

    /** How long a title waits blank for its first look picture before showing its plain words (a look that cannot draw). */
    static final long FIRST_WAIT_MS = 1500L;

    private LookStandIn() {}

    /**
     * @param madeForEm pixels to the em the picture was drawn at (0 or less = unknown)
     * @param wantedEm  pixels to the em wanted now
     */
    static int choose(boolean havePicture, boolean recycled, boolean sameWordsAndLook, float madeForEm, float wantedEm) {
        if (!havePicture || recycled || wantedEm <= 0f) return DRAW_PLAIN;
        if (madeForEm <= 0f) return sameWordsAndLook ? DRAW_FIRST : DRAW_PLAIN;
        if (Math.abs(madeForEm - wantedEm) <= 0.001f * wantedEm) return DRAW_EXACT;
        return sameWordsAndLook ? DRAW_SCALED : DRAW_PLAIN;
    }

    /** Before the first look picture: nothing for {@link #FIRST_WAIT_MS}, then the plain words. */
    static int beforeFirst(long sinceFirstAskMs) {
        return sinceFirstAskMs <= FIRST_WAIT_MS ? DRAW_NOTHING : DRAW_PLAIN;
    }

    /** How much to scale a picture made at {@code madeForEm} to the wanted em (1 when either is unknown). */
    static float scale(float madeForEm, float wantedEm) {
        return madeForEm > 0f && wantedEm > 0f ? wantedEm / madeForEm : 1f;
    }
}
