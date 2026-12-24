package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.Nullable;

/**
 * Which ICON-1 picture goes with a place Joybot can take you (BOT-7): the room's own icon on "Take me there" and on
 * the tour's buttons, the same one the lobby and the room show. Names are the drawables in studiokit
 * ({@code tasks/jobs/ICON-1_icons_rooms_tools_boards.md}); {@link IconViews} draws them. Pure Java for the harness.
 */
public final class RoomIcons {
    private RoomIcons() { }

    /** The icon for a route() name ("joybrush", "record", "project:…"), or null for a place with no room icon. */
    @Nullable
    public static String forRoute(@Nullable String route) {
        if (route == null) return null;
        if (route.startsWith("project:")) return "ic_room_studio";
        switch (route) {
            case "lobby": return "ic_room_lobby";
            case "joybrush": return "ic_room_joybrush";
            case "studio":
            case "studio_audio": return "ic_room_studio";
            case "vislab": return "ic_room_vislab";
            case "textlab": return "ic_room_textlab";
            case "spritelab": return "ic_room_spritelab";
            case "avatar": return "ic_room_avatar";
            case "record": return "ic_room_capture";
            case "library":
            case "storyboard":
            case "supplies": return "ic_room_library";
            default: return null;   // Setup, Remote, Detect, Space, Recently deleted: no ICON-1 picture yet
        }
    }
}
