package cc.joycreator.avatar.scene;

/**
 * The finger at the edge of the glass and the tabs of those waiting out of sight (a port of the pilot's {@code al-stage-walk.js}: push,
 * waiting, tabs, tabKey). Pure numbers, in the pilot's units: {@code px} here is whatever the glass is measured in, and the caller scales
 * {@link #EDGE} and the tab sizes by the screen's density (the pilot's 26 px are 26 dp on the phone).
 *
 * <p>A finger cannot leave the glass, so a finger that holds the body at the side edge means "keep going": the character walks on, out of
 * the picture, faster the deeper the finger is in the edge strip. Bring the finger back in and it comes back to the finger. A character
 * that cannot be seen (walked out, placed outside, the shot close on someone else) has a tab at that edge, at the height of its floor.</p>
 */
public final class StageEdge {
    /** How near the side edge of the glass a finger must be to mean "keep going" (the pilot's 26). */
    public static final double EDGE = 26;
    /** Strides a second it walks on at with the finger just inside that edge (twice that with the finger right on it). */
    public static final double PACE = 0;
    /** Tabs: how tall one is, the gap between two on one side, and how far inside the edge a tapped one brings its character. */
    public static final double TAB_H = 32, TAB_GAP = 36, TAB_IN = 40;

    private StageEdge() {
    }

    /** Which side edge a finger is in: -1 left, 1 right, 0 neither; and how deep (0 at the strip's inner line, 1 right on the edge). */
    public static double[] side(double fingerX, double glassW) {
        if (fingerX > glassW - EDGE) return new double[]{1, (fingerX - (glassW - EDGE)) / EDGE};
        if (fingerX < EDGE) return new double[]{-1, (EDGE - fingerX) / EDGE};
        return new double[]{0, 0};
    }

    /** One walking unit: the character's stride, or a quarter of its width without a walk. */
    public static double unit(double stride, double width) {
        return stride > 0 ? Math.max(8, stride) : width * 0.25;
    }

    /**
     * How far the walk's target moves this frame (own drawing units): on the way out at {@code PACE} strides a second, deeper = faster;
     * with the finger back inside, back toward the finger by what was pushed (twice as fast), never more than that.
     *
     * @param side -1, 0 or 1 from {@link #side}; @param deep 0..1 from it; @param have how far it has been pushed so far
     * @param tx the target now; @param lim the walker's room {left, right}
     */
    public static double push(int side, double deep, double unit, double dt, double have, double tx, double[] lim) {
        double d;
        if (side != 0) d = side * unit * PACE * (1 + SceneGeometry.clamp(deep, 0, 1)) * dt;
        else if (have != 0) d = -(have > 0 ? 1 : -1) * Math.min(Math.abs(have), unit * PACE * 2 * dt);
        else return 0;
        return SceneGeometry.clamp(tx + d, lim[0], lim[1]) - tx;
    }

    /**
     * Which side of the glass a thing is out of sight on: 'l' (its right edge is left of the glass), 'r' (its left edge is right of it),
     * or 0 when any of it shows. {@code box} is its stage box {x0, y0, x1, y1}; the view is glass pixels per stage unit and the stage's left
     * edge on the glass.
     */
    public static char waiting(double[] box, double viewS, double viewOx, double glassW) {
        if (box == null) return 0;
        if (viewOx + box[2] * viewS < 3) return 'l';
        if (viewOx + box[0] * viewS > glassW - 3) return 'r';
        return 0;
    }

    /** A tab's top on the glass: at its floor's height (a little above), kept inside the picture area and the glass. */
    public static double tabTop(double floorY, double viewS, double viewOy, double areaTop, double glassH) {
        return SceneGeometry.clamp(viewOy + floorY * viewS - 38, areaTop + 2, glassH - 40);
    }

    /** Two tabs on one side: the second one goes above the first when they would touch. {@code used} are the tops already taken. */
    public static double apart(double top, double[] used, int n) {
        boolean hit = true;
        for (int guard = 0; hit && guard < 8; guard++) {
            hit = false;
            for (int i = 0; i < n; i++) if (Math.abs(used[i] - top) < TAB_GAP) {
                top = used[i] - TAB_GAP;
                hit = true;
            }
        }
        return top;
    }

    /** Where a tapped tab sends its character: the walk target (own drawing units from its place) that stands it {@link #TAB_IN} inside the edge. */
    public static double tapTarget(char side, double glassW, double viewS, double viewOx, double k, double itemX) {
        double gx = side == 'l' ? TAB_IN : glassW - TAB_IN;
        return ((gx - viewOx) / viewS - itemX) / Math.max(1e-6, k);
    }

    /** The walk target that puts the character's middle line under a finger at glass x ({@code fingerChar} = the finger in its own drawing units). */
    public static double dragTarget(double fingerChar, double axisX) {
        return fingerChar - axisX;
    }
}
