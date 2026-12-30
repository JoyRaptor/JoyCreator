package com.fadcam.shortcuts;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.BuildConfig;
import com.fadcam.PhotoCaptureActivity;
import com.fadcam.R;
import com.fadcam.RecordingStartActivity;
import com.fadcam.launch.LaunchList;

import java.util.ArrayList;
import java.util.List;

import cc.joycreator.rooms.HomeRoom;

/** What Joy Creator can put on the home screen as a button of its own: its name, its picture, and what a tap does. */
public enum HomeShortcut {
    FILM_BACK(ShortcutsManager.ID_START, "RecordingStartActivity", R.string.shortcut_start_back, R.string.home_page_film_back,
            R.drawable.start_back_shortcut, RecordingStartActivity.CAMERA_MODE_BACK),
    FILM_FRONT(ShortcutsManager.ID_START_FRONT, "RecordingStartActivity", R.string.shortcut_start_front, R.string.home_page_film_front,
            R.drawable.start_front_shortcut, RecordingStartActivity.CAMERA_MODE_FRONT),
    FILM_LAST(ShortcutsManager.ID_START_CURRENT, "RecordingStartActivity", R.string.shortcut_start_current, R.string.home_page_film_last,
            R.drawable.start_current_shortcut, RecordingStartActivity.CAMERA_MODE_CURRENT),
    FILM_BOTH(ShortcutsManager.ID_START_DUAL, "RecordingStartActivity", R.string.shortcut_start_dual, R.string.home_page_film_both,
            R.drawable.start_dual_shortcut, RecordingStartActivity.CAMERA_MODE_DUAL),
    STOP(ShortcutsManager.ID_STOP, "RecordingStopActivity", R.string.stop_recording, R.string.home_page_stop, R.drawable.stop_shortcut, null),
    PHOTO(ShortcutsManager.ID_SHOT, "PhotoCaptureActivity", R.string.shortcut_take_photo, R.string.home_page_photo,
            R.drawable.fadshot_shortcut, null),
    SELFIE(ShortcutsManager.ID_SHOT_FRONT, "PhotoCaptureActivity", R.string.shortcut_take_photo_front, R.string.home_page_selfie,
            R.drawable.fadshot_front_shortcut, PhotoCaptureActivity.PHOTO_CAMERA_MODE_FRONT),
    SCREEN(ShortcutsManager.ID_SCREENSHOT, "ScreenShotCaptureActivity", R.string.shortcut_take_screenshot, R.string.home_page_screen,
            R.drawable.fadrec_screenshot_shortcut, null),
    LIGHT(ShortcutsManager.ID_TORCH, "TorchToggleActivity", R.string.torch_shortcut_short_label, R.string.home_page_light,
            R.drawable.flashlight_shortcut, null),
    // New ones at the end: the page keeps the chosen one by its place in this list.
    ROOM_STUDIO(HomeRoom.STUDIO), ROOM_CAPTURE(HomeRoom.CAPTURE), ROOM_SPRITES(HomeRoom.SPRITES), ROOM_AVATAR(HomeRoom.AVATAR),
    ROOM_VIZ(HomeRoom.VIZ), ROOM_TEXTLAB(HomeRoom.TEXTLAB), ROOM_JOYBRUSH(HomeRoom.JOYBRUSH);

    @NonNull public final String id;
    public final int name, does, picture;
    /** The room it opens; null for a button that does something. */
    @Nullable public final HomeRoom room;
    private final String opens;
    @Nullable private final String camera;

    HomeShortcut(String id, String opens, int name, int does, int picture, @Nullable String camera) {
        this.id = id;
        this.opens = opens;
        this.name = name;
        this.does = does;
        this.picture = picture;
        this.camera = camera;
        room = null;
    }

    HomeShortcut(HomeRoom room) {
        id = "room_" + room.id;
        opens = "";
        name = room.name;
        does = R.string.room_icon_does;
        picture = room.icon;
        camera = null;
        this.room = room;
    }

    @NonNull public static HomeShortcut of(@NonNull HomeRoom room) {
        for (HomeShortcut s : values()) if (s.room == room) return s;
        throw new IllegalArgumentException(room.id);
    }

    /** Those this build has: a picture of the screen needs a service the Play build leaves out (SHOW-1), and a room may be on the launch list. */
    @NonNull public static List<HomeShortcut> all() {
        List<HomeShortcut> out = new ArrayList<>();
        for (HomeShortcut s : values()) {
            if (s == SCREEN && BuildConfig.PLAY_BUILD || s.room != null && s.room != HomeRoom.STUDIO && LaunchList.hidden(s.room.key)) continue;
            out.add(s);
        }
        return out;
    }

    @NonNull public Intent intent(@NonNull Context c) {
        if (room != null) return room.door(c);
        Intent i = new Intent(Intent.ACTION_VIEW).setClassName(c, "com.fadcam." + opens);
        if (camera != null) {
            i.putExtra(this == SELFIE ? PhotoCaptureActivity.EXTRA_SHORTCUT_PHOTO_CAMERA_MODE : RecordingStartActivity.EXTRA_SHORTCUT_CAMERA_MODE, camera);
        }
        return i;
    }
}
