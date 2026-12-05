package com.fadcam.vislab.room;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.tools.DrawerPlace;

/**
 * Where VisLab's editor drawer stands, and what moves for it (TAB-1). This first version states what the room did
 * before the wide-screen rules: the phone drawer on every window.
 */
public final class RoomPlace {

    private RoomPlace() {}

    /** The sound-source row never grows past this on a wide window, dp. */
    public static final int SOURCES_DP = 420;
    /** The drawer along the bottom of a wide window is never wider than this, dp. */
    public static final int BOTTOM_WIDE_DP = 640;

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
     */
    @NonNull
    public static Plan plan(boolean open, @NonNull String mode, boolean column, boolean left, int width, int height,
                            float density, int topBar, int strip, int chatLeft, int chatRight) {
        Plan p = new Plan();
        p.shrink = true;
        p.panelHeight = Math.round(height * (height > width ? 0.55f : 0.62f));
        p.panelTop = height - p.panelHeight;
        p.panelLeft = chatLeft;
        p.panelWidth = width - chatLeft - chatRight;
        p.topLeft = p.stripLeft = chatLeft;
        p.topRight = p.stripRight = chatRight;
        return p;
    }
}
