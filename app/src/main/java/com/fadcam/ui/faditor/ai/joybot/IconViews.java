package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

/**
 * ICON-1's pictures in Joybot's chat (BOT-7): the create tree's bubbles and the room icon on "Take me there". The
 * drawables are white on a 24 dp grid; they take the button's own ink, as its words do. Named in code (not looked up
 * by string) so the build keeps every one.
 */
public final class IconViews {
    private IconViews() { }

    /** The drawable for an ICON-1 name ({@link CreateTree.Kind#icon}, {@link RoomIcons}), or 0 for an unknown one. */
    @DrawableRes
    public static int res(@Nullable String name) {
        if (name == null) return 0;
        switch (name) {
            case "ic_make_paint": return com.fadcam.studiokit.R.drawable.ic_make_paint;
            case "ic_tool_persp1": return com.fadcam.studiokit.R.drawable.ic_tool_persp1;
            case "ic_tool_persp2": return com.fadcam.studiokit.R.drawable.ic_tool_persp2;
            case "ic_tool_persp3": return com.fadcam.studiokit.R.drawable.ic_tool_persp3;
            case "ic_board_animation": return com.fadcam.studiokit.R.drawable.ic_board_animation;
            case "ic_board_tile": return com.fadcam.studiokit.R.drawable.ic_board_tile;
            case "ic_board_sprite": return com.fadcam.studiokit.R.drawable.ic_board_sprite;
            case "ic_make_sprite_edit": return com.fadcam.studiokit.R.drawable.ic_make_sprite_edit;
            case "ic_make_video": return com.fadcam.studiokit.R.drawable.ic_make_video;
            case "ic_make_audio": return com.fadcam.studiokit.R.drawable.ic_make_audio;
            case "ic_make_find": return com.fadcam.studiokit.R.drawable.ic_make_find;
            case "ic_room_lobby": return com.fadcam.studiokit.R.drawable.ic_room_lobby;
            case "ic_room_joybrush": return com.fadcam.studiokit.R.drawable.ic_room_joybrush;
            case "ic_room_studio": return com.fadcam.studiokit.R.drawable.ic_room_studio;
            case "ic_room_vislab": return com.fadcam.studiokit.R.drawable.ic_room_vislab;
            case "ic_room_textlab": return com.fadcam.studiokit.R.drawable.ic_room_textlab;
            case "ic_room_spritelab": return com.fadcam.studiokit.R.drawable.ic_room_spritelab;
            case "ic_room_avatar": return com.fadcam.studiokit.R.drawable.ic_room_avatar;
            case "ic_room_capture": return com.fadcam.studiokit.R.drawable.ic_room_capture;
            case "ic_room_capture_audio": return com.fadcam.studiokit.R.drawable.ic_room_capture_audio;
            case "ic_room_library": return com.fadcam.studiokit.R.drawable.ic_room_library;
            default: return 0;
        }
    }

    /** The icon tinted {@code ink} at {@code sizeDp}, or null for an unknown name. */
    @Nullable
    public static Drawable tinted(@NonNull Context c, @Nullable String name, int ink, int sizeDp) {
        int id = res(name);
        if (id == 0) return null;
        Drawable d = ContextCompat.getDrawable(c, id);
        if (d == null) return null;
        d = DrawableCompat.wrap(d.mutate());
        DrawableCompat.setTint(d, ink);
        int px = Math.round(sizeDp * c.getResources().getDisplayMetrics().density);
        d.setBounds(0, 0, px, px);
        return d;
    }

    /** Puts the room's icon before a button's words, in the words' colour (call after the button is tinted). */
    public static void lead(@NonNull TextView t, @Nullable String name, int sizeDp) {
        Drawable d = tinted(t.getContext(), name, t.getCurrentTextColor(), sizeDp);
        if (d == null) return;
        t.setCompoundDrawablesRelative(d, null, null, null);
        t.setCompoundDrawablePadding(Math.round(5 * t.getResources().getDisplayMetrics().density));
    }
}
