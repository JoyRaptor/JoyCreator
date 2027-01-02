package com.fadcam.ui.lobby.comic;

/**
 * Where the eye stands before the page, -1..1 each way (right and down are more), from how the phone is turned. What lies
 * behind the page goes with the eye and what stands out in front of it goes against it, as when one looks round a post.
 *
 * <p>Only the turn since the last reading counts, and it slowly runs out, so there is no right way to hold the phone: in bed,
 * on a table or upside down the page comes to rest in the middle. Plain Java, so it is tested off the phone.</p>
 */
public final class ComicEye {

    /** So many degrees take the eye from the middle to the side. */
    public float reach = 16f;
    /** In this many seconds a held tilt has run out to about a third. */
    public float rest = 7f;

    private final float[] before = new float[9];
    private boolean has;
    private float x, y;

    public float x() { return x; }

    public float y() { return y; }

    /** The next reading starts anew. */
    public void forget() { has = false; }

    /**
     * @param r  the phone's turn, screen to world, as Android gives it (nine numbers, x right, y up the screen, z out of it)
     * @param dt seconds since the last one
     */
    public void turned(float[] r, float dt) {
        if (has) {
            // the way the screen faces now, seen from how it lay a moment ago
            float nx = before[0] * r[2] + before[3] * r[5] + before[6] * r[8];
            float ny = before[1] * r[2] + before[4] * r[5] + before[7] * r[8];
            float full = (float) Math.sin(Math.toRadians(reach));
            x = hold(x - nx / full);     // the right edge went away from the person: they now stand more to its left
            y = hold(y + ny / full);     // the top went away: they stand lower
            float stay = (float) Math.exp(-Math.min(1f, dt) / rest);
            x *= stay;
            y *= stay;
        }
        System.arraycopy(r, 0, before, 0, 9);
        has = true;
    }

    private static float hold(float v) { return Math.max(-1f, Math.min(1f, v)); }
}
