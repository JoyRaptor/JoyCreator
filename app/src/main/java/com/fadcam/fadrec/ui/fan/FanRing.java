package com.fadcam.fadrec.ui.fan;

/**
 * Where the buttons of one ring go: spread around the tab, all on the screen and never on top of each other. Near a corner the ring
 * turns away from it and, when the room is short, moves further out. Plain numbers in dp, so it can be checked without a phone.
 */
final class FanRing {

    /** A button's middle stays this far from the screen's edges. */
    static final float INSET = 28f;
    private static final float STEP = 4f, FURTHEST = 240f;

    /** x, y of each button, the first one at the top (or the left). */
    final float[][] at;
    /** How far from the tab they ended up. */
    final float radius;
    /** How far apart two neighbours are. */
    final float gap;

    private FanRing(float[][] at, float radius, float gap) {
        this.at = at;
        this.radius = radius;
        this.gap = gap;
    }

    /**
     * @param n    how many buttons
     * @param r    how far from the tab, if there is room
     * @param span how many degrees to spread over, if there is room
     * @param want how far apart two neighbours must be
     * @param edge LEFT, TOP, RIGHT or BOTTOM: the side the tab is on
     * @param x    the tab
     * @param y    the tab
     * @param w    the screen
     * @param h    the screen
     */
    static FanRing place(int n, float r, float span, float want, FanEdge edge, float x, float y, float w, float h) {
        float best = -1f, br = r, bs = 0f;
        float[] ba = {edge.opens, edge.opens};
        for (float far = r; far <= r + FURTHEST; far += STEP) {
            float[] room = room(far, edge.opens, x, y, w, h);
            if (room == null) continue;
            float s = Math.min(span, room[1] - room[0]);
            float gap = n < 2 ? Float.MAX_VALUE : 2f * far * (float) Math.sin(Math.toRadians(s / (n - 1) / 2f));
            if (gap > best) {
                best = gap;
                br = far;
                bs = s;
                ba = room;
            }
            if (gap >= want) break;
        }
        float middle = Math.max(ba[0] + bs / 2f, Math.min(ba[1] - bs / 2f, edge.opens));
        int way = edge == FanEdge.RIGHT || edge == FanEdge.TOP ? -1 : 1;
        float[][] out = new float[n][2];
        for (int i = 0; i < n; i++) {
            double a = Math.toRadians(middle + (n > 1 ? (i / (n - 1f) - 0.5f) * bs : 0f) * way);
            out[i][0] = x + br * (float) Math.cos(a);
            out[i][1] = y + br * (float) Math.sin(a);
        }
        return new FanRing(out, br, best);
    }

    /** The degrees around the way it opens in which a button this far away is on the screen, or null. */
    private static float[] room(float r, int opens, float x, float y, float w, float h) {
        int mid = Integer.MIN_VALUE;
        for (int k = 0; k <= 90 && mid == Integer.MIN_VALUE; k++) {
            if (fits(r, opens + k, x, y, w, h)) mid = opens + k;
            else if (fits(r, opens - k, x, y, w, h)) mid = opens - k;
        }
        if (mid == Integer.MIN_VALUE) return null;
        int lo = mid, hi = mid;
        while (lo > opens - 90 && fits(r, lo - 1, x, y, w, h)) lo--;
        while (hi < opens + 90 && fits(r, hi + 1, x, y, w, h)) hi++;
        return new float[]{lo, hi};
    }

    private static boolean fits(float r, int degrees, float x, float y, float w, float h) {
        double a = Math.toRadians(degrees);
        double px = x + r * Math.cos(a), py = y + r * Math.sin(a);
        return px >= INSET - 0.5 && px <= w - INSET + 0.5 && py >= INSET - 0.5 && py <= h - INSET + 0.5;
    }
}
