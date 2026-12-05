package com.fadcam.ui.dialogkit;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The pop-up kit's card as the background of a slide-up sheet (UI-DIALOGS step 3): the solid card wall with the
 * graffiti fading out toward its edge, the soft shadow and the title tab on its top edge. Only the top corners show;
 * the bottom ones sit below the screen's edge.
 *
 * <p>Always the solid card, on every Android: a sheet moves under the finger, and the kit's frosted glass is a still
 * picture of what was behind, which cannot follow it. The solid card is the owner's ruling for cards without blur.</p>
 */
public final class KitSheetWall extends Drawable {

    /** A sheet's top corners, as Studio's sheets have them (SheetKit SHEET_RADIUS_DP). */
    public static final float SHEET_RADIUS = 20f;

    private final CardWall wall;
    private final float d;
    private final RectF r = new RectF();

    public KitSheetWall(@NonNull Context c) {
        wall = new CardWall(c);
        wall.setSolid(true);
        d = c.getResources().getDisplayMetrics().density;
        wall.setRadius(SHEET_RADIUS * d);
    }

    @Override
    public void draw(@NonNull Canvas c) {
        Rect b = getBounds();
        // Room above the wall for the tab; the bottom corners go below the sheet (and the screen).
        r.set(b.left, b.top + DialogGeometry.TAB_RISE * d, b.right, b.bottom + SHEET_RADIUS * d);
        wall.drawEdge(c, r);
        wall.drawWall(c, r);
        wall.drawTab(c, r);
    }

    /** Words start below the tab. */
    @Override
    public boolean getPadding(@NonNull Rect padding) {
        padding.set(0, Math.round(DialogGeometry.TAB_RISE * d), 0, 0);
        return true;
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(@Nullable ColorFilter cf) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
