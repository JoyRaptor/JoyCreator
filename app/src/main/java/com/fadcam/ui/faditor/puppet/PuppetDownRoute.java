package com.fadcam.ui.faditor.puppet;

/**
 * What a finger coming DOWN on the puppet preview claims, decided without any Android types so a
 * host test can hold it.
 *
 * <p>The order is the overlay's: a pin wins over everything (it is the smaller target and the one
 * that does more), then, with Grab, the shaft of a bone, then empty art when a placement tool will
 * drop a pin on the UP. Nothing else is ours, and the touch falls through to what is beneath.
 *
 * <p>The bone has to be claimed on the DOWN. A view that answers false to the DOWN never sees the
 * MOVE or the UP, so a bone that was only looked for on MOVE could never be selected by a tap
 * (ANI-a, 12-10: read from the code by the scripted-finger queue entry).
 */
public final class PuppetDownRoute {

    /** What the DOWN is for. */
    public enum Claim { PIN, BONE, PLACE_ON_UP, NONE }

    private PuppetDownRoute() { }

    /**
     * @param pinHit     the pin under the finger, or -1
     * @param grabTool   true while the Grab tool is armed
     * @param boneHit    the bone whose shaft is under the finger, or -1 (only looked up with Grab)
     * @param toolPlaces true when the armed tool drops a pin on empty art
     * @param onPicture  true when the finger is on the picture
     */
    public static Claim decide(int pinHit, boolean grabTool, int boneHit,
                               boolean toolPlaces, boolean onPicture) {
        if (pinHit >= 0) return Claim.PIN;
        if (grabTool && boneHit >= 0) return Claim.BONE;
        if (toolPlaces && onPicture) return Claim.PLACE_ON_UP;
        return Claim.NONE;
    }

    /** Distance from a point to the segment a-b, in the same units as the inputs. */
    public static float pointToSegment(float px, float py,
                                       float ax, float ay, float bx, float by) {
        float vx = bx - ax, vy = by - ay;
        float len2 = vx * vx + vy * vy;
        if (len2 < 1e-6f) return (float) Math.hypot(px - ax, py - ay);
        float t = ((px - ax) * vx + (py - ay) * vy) / len2;
        t = t < 0f ? 0f : (t > 1f ? 1f : t);
        return (float) Math.hypot(px - (ax + t * vx), py - (ay + t * vy));
    }
}
