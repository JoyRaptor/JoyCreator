package com.fadcam.vislab.room;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.tools.DrawerPlace;

/**
 * Where VisLab's editor drawer stands, and what moves for it (TAB-1): the owner's Studio rules (11-15), applied to a
 * room whose picture fills the window.
 *
 * <ul>
 *   <li>A phone held upright (under 600 dp wide) is the room as drawn: the drawer along the bottom, the look drawn
 *       smaller above it.</li>
 *   <li>A wider window never draws the look smaller. A look composes around the middle of the window, so the free room
 *       is what a square would leave: beside it on a window held sideways, below it on one held upright
 *       ({@link DrawerPlace#choose}, with Studio's own Automatic / Drop down / Beside, Tall column and Left-hand
 *       settings). The look fills the window, so there is no room to slide into: the see-through drawer overlaps.</li>
 *   <li><b>Editing desk</b>: the drawer beside, from under the top bar down to the look strip, which stays whole and in
 *       use. <b>Tall column</b>: the drawer the full height; the top bar and the strip stop at its side.</li>
 *   <li>Along the bottom of a wide window it is a centred drawer, not a stretched phone one.</li>
 *   <li>Joybot's chat beside the look is the second panel: the drawer moves in next to it. Along the bottom (an
 *       upright tablet) the drawer stacks above the chat.</li>
 * </ul>
 *
 * <p>Pure apart from {@link DrawerPlace}'s constants and sum, for the JVM harness
 * ({@code tools/jvm-harness/run-vislabplace.sh}).
 */
public final class RoomPlace {

    private RoomPlace() {}

    /** The sound-source row never grows past this on a wide window, dp. */
    public static final int SOURCES_DP = 420;
    /** The drawer along the bottom of a wide window is never wider than this, dp. */
    public static final int BOTTOM_WIDE_DP = 640;

    /** The share of a wide window's height a drawer along the bottom takes. */
    private static final float BOTTOM_SHARE = 0.45f;
    /** A drawer beside the look is never shorter than this, dp (Studio's own floor). */
    private static final int MIN_SIDE_DP = 160;

    /** Everything in the room's pixels; the window's top left is 0,0. */
    public static final class Plan {
        /** The window is wider than a phone held upright: the layout switches are offered. */
        public boolean wide;
        @NonNull public DrawerPlace.Place place = DrawerPlace.Place.DROP;
        /** +1 a panel on the right, -1 on the left, 0 along the bottom. */
        public int edge;
        /** The picture is drawn smaller above the open drawer (the phone's own way). */
        public boolean shrink;
        /** The looks and the sound sources stay in use while the editor is open. */
        public boolean keepStrip;
        public int panelLeft, panelTop, panelWidth, panelHeight;
        /** Side margins of the top bar and of the look strip. */
        public int topLeft, topRight, stripLeft, stripRight;
        /** Further side margins of the sound-source row, and its widest (0: the whole top bar). */
        public int sourcesLeft, sourcesRight, sourcesMax;
    }

    /**
     * @param mode      {@link DrawerPlace#AUTO}, {@link DrawerPlace#DROP} or {@link DrawerPlace#BESIDE}
     * @param column    the side layout: Tall column (true) or Editing desk (false)
     * @param left      panels on the left, for left hands
     * @param topBar    where the top bar's first row ends
     * @param strip     the look strip's height
     * @param chatLeft  how much of the left side Joybot's chat panel takes
     * @param chatRight the same on the right
     * @param barLeft   the system bar (or cutout) down the window's left side
     * @param barRight  the same on the right
     */
    @NonNull
    public static Plan plan(boolean open, @NonNull String mode, boolean column, boolean left, int width, int height,
                            float density, int topBar, int strip, int chatLeft, int chatRight,
                            int barLeft, int barRight) {
        return plan(open, mode, column, left, width, height, density, topBar, strip, chatLeft, chatRight, 0,
                barLeft, barRight);
    }

    /**
     * As above, with Joybot's chat along the bottom taking {@code chatBottom} px (TAB-a): a drawer along the bottom
     * stacks above it instead of lying under it (the owner's two-panels rule, TAB-1 K5), shortened if it must be to
     * stay below the top bar.
     */
    @NonNull
    public static Plan plan(boolean open, @NonNull String mode, boolean column, boolean left, int width, int height,
                            float density, int topBar, int strip, int chatLeft, int chatRight, int chatBottom,
                            int barLeft, int barRight) {
        Plan p = new Plan();
        int widthDp = Math.round(width / density), heightDp = Math.round(height / density);
        p.wide = DrawerPlace.switchable(widthDp);
        p.place = DrawerPlace.choose(mode, column, widthDp, widthDp - heightDp, heightDp - widthDp);
        boolean beside = p.place != DrawerPlace.Place.DROP;
        p.edge = beside ? (left ? -1 : 1) : 0;
        p.shrink = !p.wide;
        p.topLeft = p.stripLeft = chatLeft;
        p.topRight = p.stripRight = chatRight;
        p.keepStrip = !open || beside;
        if (p.wide) p.sourcesMax = Math.round(SOURCES_DP * density);
        int room = Math.max(0, width - chatLeft - chatRight);
        if (!beside) {
            if (p.wide) {
                // Not under a drawer's width of height, where the window can spare it (never past the phone's 62%).
                int floor = Math.min(Math.round(DrawerPlace.PANEL_DP * density), Math.round(height * 0.62f));
                p.panelHeight = Math.max(Math.round(height * BOTTOM_SHARE), floor);
                p.panelWidth = Math.min(room, Math.round(BOTTOM_WIDE_DP * density));
            } else {
                p.panelHeight = Math.round(height * (height > width ? 0.55f : 0.62f));
                p.panelWidth = room;
            }
            int floorAt = height - Math.max(0, chatBottom);
            if (chatBottom > 0) p.panelHeight = Math.min(p.panelHeight, Math.max(0, floorAt - topBar));
            p.panelTop = floorAt - p.panelHeight;
            p.panelLeft = chatLeft + (room - p.panelWidth) / 2;
            return p;
        }
        // At the window's edge the drawer also reaches under a bar there: it grows by the bar, so its rows keep 360.
        int bar = left ? (chatLeft == 0 ? barLeft : 0) : (chatRight == 0 ? barRight : 0);
        p.panelWidth = Math.min(room, Math.round(DrawerPlace.PANEL_DP * density) + bar);
        p.panelLeft = left ? chatLeft : width - chatRight - p.panelWidth;
        // The top bar and the looks already keep clear of the bar themselves: they give up only what is left.
        int taken = Math.max(0, p.panelWidth - bar);
        boolean tall = p.place == DrawerPlace.Place.COLUMN;
        p.panelTop = tall ? 0 : topBar;
        p.panelHeight = tall ? height : Math.max(Math.round(MIN_SIDE_DP * density), height - topBar - strip);
        if (!open) return p;
        if (tall) {
            if (left) {
                p.topLeft += taken;
                p.stripLeft += taken;
            } else {
                p.topRight += taken;
                p.stripRight += taken;
            }
        } else if (left) {
            p.sourcesLeft = taken;
        } else {
            p.sourcesRight = taken;
        }
        return p;
    }
}
