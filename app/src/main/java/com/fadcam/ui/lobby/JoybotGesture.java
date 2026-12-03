package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;

/**
 * Tells apart what a finger is doing to Joybot (owner, 12-03). Pure Java, thresholds in dp so the PC checks them.
 * <ul>
 *   <li>A tap on him: his click.</li>
 *   <li>A drag that starts on his body, not fast: LIFT (he is picked up and follows the finger).</li>
 *   <li>A light touch on his left or right edge, or a slow drag along his bottom: WALK (he walks away from the finger).</li>
 *   <li>A quicker drag from an edge or the bottom: GLIDE (a nudge with momentum; friction stops him).</li>
 *   <li>Anything faster than {@link #FLICK_DP_S}: FLICK (flung, as before).</li>
 * </ul>
 */
public final class JoybotGesture {
    private JoybotGesture() {}

    public enum Zone { BODY, EDGE, BOTTOM }
    public enum Kind { TAP, LIFT, WALK, GLIDE, FLICK, POKE }

    /** Faster than this (dp a second) is a flick. Same as before. */
    public static final float FLICK_DP_S = 900f;
    /** A drag from an edge or the bottom faster than this glides; slower walks him away. */
    public static final float GLIDE_DP_S = 320f;
    /** On the move, a drag that starts on his body faster than this is a flick coming, not a lift. */
    public static final float LIFT_MAX_DP_S = 650f;
    /** Edge bands, as a share of his width; the bottom band is the lowest share of his height. */
    public static final float EDGE_SHARE = .22f, BOTTOM_SHARE = .72f;
    /** A touch on an edge shorter than this and not moved is a "light touch": it scoots him. */
    public static final long LIGHT_TOUCH_MS = 420L;

    /** Where on him ({@code fx, fy} are 0..1 across his box) the finger came down. */
    @NonNull
    public static Zone zone(float fx, float fy) {
        if (fy >= BOTTOM_SHARE) return Zone.BOTTOM;
        if (fx <= EDGE_SHARE || fx >= 1f - EDGE_SHARE) return Zone.EDGE;
        return Zone.BODY;
    }

    /**
     * The finger has just gone past the touch slop: does a lift begin? Only from his body and not at flick speed. The
     * decision is made once, here.
     */
    public static boolean startsLift(@NonNull Zone z, float speedDpS) {
        return z == Zone.BODY && speedDpS < LIFT_MAX_DP_S;
    }

    /**
     * The finger came up (not a lift in progress).
     * @param travelDp how far it travelled
     * @param slopDp   the touch slop
     * @param speedDpS speed at release (or the best of the last moments)
     * @param heldMs   how long it was down
     */
    @NonNull
    public static Kind onRelease(@NonNull Zone z, float travelDp, float slopDp, float speedDpS, long heldMs) {
        if (travelDp <= slopDp) {
            if (z == Zone.BODY) return Kind.TAP;
            return heldMs <= LIGHT_TOUCH_MS ? Kind.WALK : Kind.TAP;
        }
        if (speedDpS > FLICK_DP_S) return Kind.FLICK;
        if (z == Zone.BODY) return Kind.POKE;                       // a short push on his body, as before
        return speedDpS > GLIDE_DP_S ? Kind.GLIDE : Kind.WALK;
    }

    /** He is lifted and let go at this speed: thrown if fast, else he hovers. */
    public static boolean releaseThrows(float speedDpS) { return speedDpS > FLICK_DP_S; }

    /** Unit horizontal direction he walks, away from the finger ({@code fingerX} and {@code botCx} in the same space). */
    public static float walkAway(float fingerX, float botCx) { return fingerX < botCx ? 1f : -1f; }
}
