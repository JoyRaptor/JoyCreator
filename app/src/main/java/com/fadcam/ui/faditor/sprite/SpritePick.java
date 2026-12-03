package com.fadcam.ui.faditor.sprite;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Which pixel of the sheet's art lies under a tap on the grid (the Bg-key eyedropper).
 *
 * <p>The grid draws each display slot's own drawing, which after a swap is a different cell's art,
 * and after a nudge, scale or rotate is moved inside its slot. Reading the pixel straight under the
 * finger sampled the neighbour. This undoes what {@code SpriteSheetRenderer.drawCellTransformed}
 * does, so the pixel read is the pixel shown. Pure Java, all in source-image pixels.</p>
 */
public final class SpritePick {
    private SpritePick() { }

    /**
     * @param slot the display slot's rect under the tap {l,t,r,b}
     * @param art  the rect of the drawing shown in that slot (its source cell) {l,t,r,b}
     * @param dx,dy,scale,rot that cell's alignment (cell-pixel offsets, scale and degrees about the pivot)
     * @param px,py the sheet pivot (0..1 of the cell)
     * @return the art pixel under the tap, or null when the slot shows no art there (a nudge left a gap)
     */
    @Nullable
    public static float[] artPoint(float tx, float ty, @NonNull float[] slot, @NonNull float[] art,
                                   float dx, float dy, float scale, float rot, float px, float py) {
        float dw = slot[2] - slot[0], dh = slot[3] - slot[1];
        float cw = Math.max(1f, art[2] - art[0]), ch = Math.max(1f, art[3] - art[1]);
        if (dw <= 0f || dh <= 0f) return null;
        float lx = tx - (slot[0] + px * dw + dx * (dw / cw));
        float ly = ty - (slot[1] + py * dh + dy * (dh / ch));
        if (rot != 0f) {
            double r = Math.toRadians(rot), c = Math.cos(r), s = Math.sin(r);
            float x = (float) (lx * c + ly * s), y = (float) (-lx * s + ly * c);
            lx = x; ly = y;
        }
        if (scale != 1f && scale != 0f) { lx /= scale; ly /= scale; }
        float u = lx / dw + px, v = ly / dh + py;
        if (u < 0f || u >= 1f || v < 0f || v >= 1f) return null;
        return new float[]{art[0] + u * cw, art[1] + v * ch};
    }
}
