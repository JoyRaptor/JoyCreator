package com.fadcam.joyfolder;

/**
 * FLD-d3 (owner's picks, 12-29): how many cards go across a Story Board. Two on an upright phone; the person can set
 * three; more by itself where there is room (a tablet, a phone on its side). Plain numbers, no screen: so it can be
 * tested without one.
 */
public final class StoryBoardFit {

    private StoryBoardFit() {}

    /**
     * @param widthDp the board's width in dp
     * @param three   the person asked for three across (smaller cards)
     */
    public static int columns(int widthDp, boolean three) {
        // A card about 225 dp wide is the size the owner approved (two on his 549 dp phone, five with it on its side);
        // a phone stays at two up to 599 dp, and a 600 dp tablet is the first to show three.
        int usual = Math.max(2, (widthDp + 75) / 225);
        return three ? usual + 1 : usual;
    }
}
