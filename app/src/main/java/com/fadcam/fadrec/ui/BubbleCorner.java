package com.fadcam.fadrec.ui;

import androidx.annotation.Nullable;

/** Where a floating bubble goes for a named corner, in a window placed from the top left. */
public final class BubbleCorner {

    public final int x;
    public final int y;

    private BubbleCorner(int x, int y) {
        this.x = x;
        this.y = y;
    }

    /** The place for top_left, top_right, bottom_left or bottom_right; null for any other name. */
    @Nullable
    public static BubbleCorner of(String where, int screenW, int screenH, int w, int h, int margin) {
        int right = Math.max(margin, screenW - w - margin);
        // Several margins at the bottom: the navigation bar sits there.
        int bottom = Math.max(margin, screenH - h - margin * 6);
        int top = margin * 4;
        switch (where) {
            case "top_left": return new BubbleCorner(margin, top);
            case "top_right": return new BubbleCorner(right, top);
            case "bottom_left": return new BubbleCorner(margin, bottom);
            case "bottom_right": return new BubbleCorner(right, bottom);
            default: return null;
        }
    }
}
