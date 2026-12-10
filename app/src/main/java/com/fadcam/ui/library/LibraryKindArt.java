package com.fadcam.ui.library;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

import com.fadcam.ui.faditor.ai.joybot.IconViews;

/**
 * ICON-a: the Library's kinds that ARE a room (projects = Studio, drawings = JoyBrush, sprite sheets = SpriteLab,
 * characters = Avatar Studio) wear that room's ICON-1 art wherever the kind shows its mark: the filter chips, the empty
 * shelf, a card with no picture yet. The other kinds keep their symbol-font glyph. The art is laid over the glyph view
 * (its foreground, centred, sized to the glyph's text and tinted its colour), so every place keeps its own layout,
 * and a recycled view is reset each time.
 */
public final class LibraryKindArt {

    private LibraryKindArt() {}

    /** The ICON-1 drawable name for a kind, or null for a kind that is not a room. */
    @Nullable
    static String art(@Nullable LibraryKind k) {
        if (k == null) return null;
        switch (k) {
            case PROJECTS:      return "ic_room_studio";
            case DRAWINGS:      return "ic_room_joybrush";
            case SPRITE_SHEETS: return "ic_room_spritelab";
            case AVATARS:       return "ic_room_avatar";
            default:            return null;
        }
    }

    /**
     * Show {@code k}'s mark in {@code g}: the room art when it has one, else {@code glyph} as text (callers pass
     * {@link LibraryKindStyle#glyph} or their own stand-in, such as a supply's).
     */
    public static void show(@NonNull TextView g, @Nullable LibraryKind k, @NonNull String glyph) {
        String name = art(k);
        int id = IconViews.res(name);
        Drawable d = id == 0 ? null : ContextCompat.getDrawable(g.getContext(), id);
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
        g.setForeground(layer);
    }

    /** After the glyph view's text colour changed (chosen, empty): the art follows it, as a glyph would. */
    public static void retint(@NonNull TextView g) {
        Drawable f = g.getForeground();
        if (f instanceof LayerDrawable && ((LayerDrawable) f).getNumberOfLayers() > 0) {
            DrawableCompat.setTint(((LayerDrawable) f).getDrawable(0), g.getCurrentTextColor());
        }
    }
}
