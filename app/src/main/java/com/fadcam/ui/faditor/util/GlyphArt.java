package com.fadcam.ui.faditor.util;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

/**
 * ICON-1: a symbol-font glyph view that wears a picture instead (a room's art, say) without changing its layout. The
 * picture is laid over the view as its foreground, centred, sized to the glyph's text and tinted the text colour, so a
 * chosen chip that turns its glyph black turns the art black too ({@link #retint}). Art id 0, or art that will not
 * load, shows the glyph as before. Recycled views are reset on every call.
 */
public final class GlyphArt {

    private GlyphArt() {}

    /** Show {@code art} in {@code g}, or {@code glyph} as text when {@code art} is 0 or missing. */
    public static void show(@NonNull TextView g, @DrawableRes int art, @NonNull String glyph) {
        Drawable d = art == 0 ? null : ContextCompat.getDrawable(g.getContext(), art);
        if (d == null) {
            g.setForeground(null);
            g.setText(glyph);
            return;
        }
        d = DrawableCompat.wrap(d.mutate());
        DrawableCompat.setTint(d, g.getCurrentTextColor());
        LayerDrawable layer = new LayerDrawable(new Drawable[]{d});
        int px = Math.round(g.getTextSize() * 1.1f);
        layer.setLayerSize(0, px, px);
        layer.setLayerGravity(0, Gravity.CENTER);
        g.setText("");
        g.setMinWidth(px);   // an empty wrap-content view would shrink to nothing and hide the art
        g.setForeground(layer);
    }

    /** After the glyph view's text colour changed (chosen, lit, empty): the art follows it, as a glyph would. */
    public static void retint(@NonNull TextView g) {
        Drawable f = g.getForeground();
        if (f instanceof LayerDrawable && ((LayerDrawable) f).getNumberOfLayers() > 0) {
            DrawableCompat.setTint(((LayerDrawable) f).getDrawable(0), g.getCurrentTextColor());
        }
    }
}
