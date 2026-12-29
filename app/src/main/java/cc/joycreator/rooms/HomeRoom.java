package cc.joycreator.rooms;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.launch.LaunchGate;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;
import com.fadcam.vislab.room.VisLabActivity;

import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.joybrush.android.JoyBrushActivity;
import cc.joycreator.textlab.TextLabActivity;

/** A room that can have an icon of its own on the phone's home screen. In the lobby's order. */
public enum HomeRoom {
    STUDIO("studio", "room_studio", R.string.lobby_room_studio, R.drawable.room_icon_studio, FaditorEditorActivity.class),
    CAPTURE("capture", "room_capture", R.string.lobby_room_capture, R.drawable.room_icon_capture, MainActivity.class),
    SPRITES("sprites", "room_sprite_lab", R.string.lobby_room_sprites, R.drawable.room_icon_sprites, SpriteSheetEditorActivity.class),
    AVATAR("avatar", "room_avatar", R.string.lobby_room_avatar, R.drawable.room_icon_avatar, AvatarRoomActivity.class),
    VIZ("viz", "room_viz_lab", R.string.lobby_room_viz, R.drawable.room_icon_viz, VisLabActivity.class),
    TEXTLAB("textlab", "room_textlab", R.string.lobby_room_textlab, R.drawable.room_icon_textlab, TextLabActivity.class),
    JOYBRUSH("joybrush", "room_joybrush", R.string.lobby_room_joybrush, R.drawable.room_icon_joybrush, JoyBrushActivity.class);

    private static final String SCHEME = "joycreator-room";

    /** Kept on the phone's home screen inside every icon: never rename one. */
    @NonNull public final String id;
    /** Its key on the launch list. */
    @NonNull public final String key;
    public final int name, icon;
    /** The screen the room is. Capture is a page of the app's main screen. */
    @NonNull final Class<? extends Activity> screen;

    HomeRoom(String id, String key, int name, int icon, Class<? extends Activity> screen) {
        this.id = id;
        this.key = key;
        this.name = name;
        this.icon = icon;
        this.screen = screen;
    }

    /** In this version of the app: a room on the launch list has no door. Studio always has one, as in the lobby. */
    public boolean here(@NonNull Context c) {
        return this == STUDIO || !LaunchGate.hidden(c, key);
    }

    @NonNull public static List<HomeRoom> all(@NonNull Context c) {
        List<HomeRoom> out = new ArrayList<>();
        for (HomeRoom r : values()) if (r.here(c)) out.add(r);
        return out;
    }

    /** What its icon opens. The room is named in the address, which Android keeps with the task. */
    @NonNull public Intent door(@NonNull Context c) {
        return new Intent(Intent.ACTION_VIEW, Uri.fromParts(SCHEME, id, null)).setClass(c, RoomIconActivity.class);
    }

    @Nullable static HomeRoom of(@Nullable Intent door) {
        Uri u = door == null ? null : door.getData();
        return u == null || !SCHEME.equals(u.getScheme()) ? null : of(u.getSchemeSpecificPart());
    }

    @Nullable public static HomeRoom of(@Nullable String id) {
        for (HomeRoom r : values()) if (r.id.equals(id)) return r;
        return null;
    }

    /** By its key on the launch list, which the lobby knows its rooms by. */
    @Nullable public static HomeRoom ofKey(@Nullable String key) {
        for (HomeRoom r : values()) if (r.key.equals(key)) return r;
        return null;
    }
}
