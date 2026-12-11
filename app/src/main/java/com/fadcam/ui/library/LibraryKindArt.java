package com.fadcam.ui.library;

import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.joybot.IconViews;
import com.fadcam.ui.faditor.util.GlyphArt;

/**
 * ICON-a: the Library's kinds that ARE a room (projects = Studio, drawings = JoyBrush, sprite sheets = SpriteLab,
 * characters = Avatar Studio) wear that room's ICON-1 art wherever the kind shows its mark: the filter chips, the empty
 * shelf, a card with no picture yet. The other kinds keep their symbol-font glyph. The art is laid over the glyph view by
 * {@link GlyphArt}, so every place keeps its own layout.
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
        GlyphArt.show(g, IconViews.res(art(k)), glyph);
    }

    /** After the glyph view's text colour changed (chosen, empty): the art follows it, as a glyph would. */
    public static void retint(@NonNull TextView g) {
        GlyphArt.retint(g);
    }
}
