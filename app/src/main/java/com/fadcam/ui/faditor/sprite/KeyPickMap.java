package com.fadcam.ui.faditor.sprite;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where the background-key eyedropper should read, given where the finger landed on the grid.
 *
 * <p>The grid draws each display SLOT with that slot's own drawing: after a swap or a move the
 * art in slot 3 comes from some other source cell, and a nudge, turn or scale shifts it inside
 * its slot. The picker used to read the pixel at the tapped place in the SOURCE image, so after
 * a reorder it sampled the neighbour (INBOX 2026-09-16, FUTURE_PLANS A5). This maps the tap the
 * way the drawing does, backwards: slot, then undo the cell's alignment, then the source cell.
 * Pure geometry, so it runs off the phone.</p>
 */
public final class KeyPickMap {
    private KeyPickMap() {}

    /** Unrounded cell box {left, top, right, bottom} in source pixels (the one grid formula). */
    @NonNull
    public static float[] cellBox(@NonNull SpriteSheet s, int index, int srcW, int srcH) {
        int cols = Math.max(1, s.getCols());
        int rows = Math.max(1, s.getRows());
        int col = index % cols;
        int rowI = index / cols;
        float innerW = srcW - 2f * s.getMarginX() - (cols - 1) * (float) s.getSpacingX();
        float innerH = srcH - 2f * s.getMarginY() - (rows - 1) * (float) s.getSpacingY();
        float cw = Math.max(1f, innerW / cols);
        float ch = Math.max(1f, innerH / rows);
        float left = s.getMarginX() + col * (cw + s.getSpacingX());
        float top = s.getMarginY() + rowI * (ch + s.getSpacingY());
        return new float[]{left, top, left + cw, top + ch};
    }

    /**
     * @param x,y a point in source-image space where the grid was tapped
     * @return {x, y} in source-image pixels holding the colour the user is looking at, or null
     *         when nothing is drawn there (outside the grid, or the nudged art has moved off it)
     */
    @Nullable
    public static float[] sourcePoint(@NonNull SpriteSheet s, int srcW, int srcH, float x, float y) {
        int slot = -1;
        float[] box = null;
        for (int i = 0; i < s.cellCount(); i++) {
            float[] b = cellBox(s, i, srcW, srcH);
            if (Math.round(x) >= Math.round(b[0]) && Math.round(x) < Math.round(b[2])
                    && Math.round(y) >= Math.round(b[1]) && Math.round(y) < Math.round(b[3])) {
                slot = i; box = b; break;
            }
        }
        if (slot < 0) return null;
        float dw = box[2] - box[0], dh = box[3] - box[1];
        float u = (x - box[0]) / dw, v = (y - box[1]) / dh;      // 0..1 inside the slot
        SpriteSheet.CellXf xf = s.cellTransform(slot);
        if (xf != null && !xf.isIdentity()) {
            // Undo SpriteSheetRenderer.drawCellTransformed: translate, rotate, scale about the pivot.
            float px = s.getPivotX(), py = s.getPivotY();
            float[] src = cellBox(s, s.sourceCell(slot), srcW, srcH);
            float cw = Math.max(1f, src[2] - src[0]), ch = Math.max(1f, src[3] - src[1]);
            float lx = x - (box[0] + px * dw + xf.dx * (dw / cw));
            float ly = y - (box[1] + py * dh + xf.dy * (dh / ch));
            double a = Math.toRadians(-xf.rot);
            float rx = (float) (lx * Math.cos(a) - ly * Math.sin(a));
            float ry = (float) (lx * Math.sin(a) + ly * Math.cos(a));
            float k = xf.scale == 0f ? 1f : xf.scale;
            u = rx / k / dw + px;
            v = ry / k / dh + py;
            if (u < 0f || u >= 1f || v < 0f || v >= 1f) return null;
        }
        float[] from = cellBox(s, s.sourceCell(slot), srcW, srcH);
        return new float[]{from[0] + u * (from[2] - from[0]), from[1] + v * (from[3] - from[1])};
    }
}
