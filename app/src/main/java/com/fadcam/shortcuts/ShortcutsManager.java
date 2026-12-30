package com.fadcam.shortcuts;

import android.content.Context;
import android.content.Intent;
import android.graphics.BitmapFactory;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import com.fadcam.R;
import com.fadcam.RecordingStartActivity;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.rooms.HomeRoom;
import cc.joycreator.rooms.RoomPicks;

/**
 * Applies customization to ShortcutInfoCompat before pinning/requesting dynamic shortcuts.
 */
public class ShortcutsManager {

    public static final String ID_TORCH = "torch_toggle";
    public static final String ID_START = "record_start";
    public static final String ID_START_FRONT = "record_start_front";
    public static final String ID_START_CURRENT = "record_start_current";
    public static final String ID_START_DUAL = "record_start_dual";
    public static final String ID_STOP = "record_stop";
    public static final String ID_SHOT = "capture_photo";
    public static final String ID_SHOT_FRONT = "capture_photo_front";
    public static final String ID_SCREENSHOT = "capture_screenshot";

    private final Context ctx;
    private final ShortcutsPreferences prefs;

    public ShortcutsManager(@NonNull Context context) {
        this.ctx = context.getApplicationContext();
        this.prefs = new ShortcutsPreferences(ctx);
        com.fadcam.launch.LaunchGate.hiddenKeys(ctx);       // read before HomeShortcut.all() asks which rooms there are
    }

    public ShortcutInfoCompat buildShortcut(
        @NonNull String id,
        @NonNull Intent intent,
        @DrawableRes int defaultIcon,
        @NonNull CharSequence defaultLabel
    ) {
        ShortcutInfoCompat.Builder b = new ShortcutInfoCompat.Builder(ctx, id);
        String customLabel = prefs.getCustomLabel(id);
        b.setShortLabel(customLabel != null ? customLabel : defaultLabel);
        b.setLongLabel(customLabel != null ? customLabel : defaultLabel);
        IconCompat icon = resolveIcon(id, defaultIcon);
        if (icon != null) b.setIcon(icon);
        b.setIntent(intent);
        return b.build();
    }

    /**
     * Build a ShortcutInfoCompat specifically for pinning. If there's customization for the given
     * id, we use a distinct id (id + "_custom") to avoid launchers falling back to static XML.
     */
    public ShortcutInfoCompat buildShortcutForPin(
        @NonNull String id,
        @NonNull Intent intent,
        @DrawableRes int defaultIcon,
        @NonNull CharSequence defaultLabel
    ) {
        boolean hasCustom =
            prefs.getCustomLabel(id) != null ||
            prefs.getCustomIconPath(id) != null;
        // Use a dedicated pinned id namespace to avoid launchers reusing stale static shortcut metadata.
        return pin(id, hasCustom ? PIN_CUSTOM : PIN, intent, defaultIcon, defaultLabel);
    }

    private static final String PIN = "_pin", PIN_CUSTOM = "_pin_custom";

    private ShortcutInfoCompat pin(String id, String end, Intent intent, @DrawableRes int defaultIcon, CharSequence defaultLabel) {
        ShortcutInfoCompat.Builder b = new ShortcutInfoCompat.Builder(ctx, id + end);
        String customLabel = prefs.getCustomLabel(id);
        CharSequence label = customLabel != null ? customLabel : defaultLabel;
        b.setShortLabel(label);
        b.setLongLabel(label);
        IconCompat icon = resolveIcon(id, defaultIcon);
        if (icon != null) b.setIcon(icon);
        b.setIntent(intent);
        return b.build();
    }

    @Nullable
    private IconCompat resolveIcon(
        @NonNull String id,
        @DrawableRes int fallback
    ) {
        // Prefer resource id when present to preserve adaptive icon masks and scaling
        int resId = prefs.getCustomIconRes(id);
        if (resId != 0) {
            return IconCompat.createWithResource(ctx, resId);
        }
        String path = prefs.getCustomIconPath(id);
        if (path != null) {
            File f = new File(path);
            if (f.exists()) {
                android.graphics.Bitmap bmp = BitmapFactory.decodeFile(path);
                if (bmp != null) {
                    if (
                        android.os.Build.VERSION.SDK_INT >=
                        android.os.Build.VERSION_CODES.O
                    ) {
                        try {
                            return IconCompat.createWithAdaptiveBitmap(bmp);
                        } catch (Throwable ignored) {}
                    }
                    return IconCompat.createWithBitmap(bmp);
                }
            }
        }
        return IconCompat.createWithResource(ctx, fallback);
    }

    public void reset(@NonNull String id) {
        prefs.reset(id);
    }

    public void setCustomLabel(@NonNull String id, @Nullable String label) {
        prefs.setCustomLabel(id, label);
    }

    public boolean setCustomIconFromUri(
        @NonNull String id,
        @NonNull android.net.Uri uri
    ) {
        return prefs.setCustomIconFromUri(id, uri) != null;
    }

    /**
     * Persists a custom icon for the given shortcut from a Bitmap.
     * Returns true if saved successfully.
     */
    public boolean setCustomIconFromBitmap(
        @NonNull String id,
        @NonNull android.graphics.Bitmap bitmap
    ) {
        return prefs.setCustomIconFromBitmap(id, bitmap) != null;
    }


    /**
     * Persists a custom icon for the given shortcut from a drawable resource (including adaptive icons).
     * The drawable is rasterized to a 192x192 bitmap before saving.
     */
    public boolean setCustomIconFromResId(
        @NonNull String id,
        @DrawableRes int resId
    ) {
        try {
            // Store the resource id directly so launcher can apply the correct mask/scale
            prefs.setCustomIconRes(id, resId);
            // Ensure any stale bitmap path is ignored (handled inside prefs as well)
            return true;
        } catch (Throwable t) {
            return false;
        }
    }


    public boolean isPinSupported() {
        return ShortcutManagerCompat.isRequestPinShortcutSupported(ctx);
    }

    public void requestPin(@NonNull ShortcutInfoCompat info) {
        // Ensure a dynamic shortcut with this ID exists so the system uses our custom label/icon
        try {
            ShortcutManagerCompat.pushDynamicShortcut(ctx, info);
        } catch (Throwable ignored) {}
        ShortcutManagerCompat.requestPinShortcut(ctx, info, null);
    }

    /**
     * The phone's own menu (a finger held on the app's icon): the rooms the person chose, then the light and filming, with
     * their names and pictures as they are now. A home screen shows the first four or five and drops the rest.
     */
    public void publishAllDynamic() {
        List<ShortcutInfoCompat> list = new ArrayList<>();
        for (HomeRoom r : RoomPicks.read(ctx)) add(list, HomeShortcut.of(r), HomeShortcut.of(r).intent(ctx), r.name, r.name);
        add(list, HomeShortcut.LIGHT, HomeShortcut.LIGHT.intent(ctx), R.string.torch_shortcut_short_label, R.string.torch_shortcut_long_label);
        // Here it films with the camera used last: no camera is named.
        add(list, HomeShortcut.FILM_BACK, new Intent(Intent.ACTION_VIEW).setClass(ctx, RecordingStartActivity.class), R.string.start_recording, R.string.start_recording);
        add(list, HomeShortcut.STOP, HomeShortcut.STOP.intent(ctx), R.string.stop_recording, R.string.stop_recording);
        int most = ShortcutManagerCompat.getMaxShortcutCountPerActivity(ctx);
        ShortcutManagerCompat.setDynamicShortcuts(ctx, list.subList(0, Math.min(most, list.size())));
    }

    private void add(List<ShortcutInfoCompat> list, HomeShortcut s, Intent opens, int name, int longName) {
        String own = prefs.getCustomLabel(s.id);
        ShortcutInfoCompat.Builder b = new ShortcutInfoCompat.Builder(ctx, s.id).setIntent(opens).setRank(list.size())
                .setShortLabel(own != null ? own : ctx.getString(name)).setLongLabel(own != null ? own : ctx.getString(longName));
        IconCompat icon = resolveIcon(s.id, s.picture);
        if (icon != null) b.setIcon(icon);
        list.add(b.build());
    }

    /** A name or picture changed: that menu and the buttons already on the home screen get it, and nobody is asked anything. */
    public void refreshShortcuts() {
        try {
            publishAllDynamic();
            List<ShortcutInfoCompat> onHome = new ArrayList<>();
            for (HomeShortcut s : HomeShortcut.all()) {
                // Under both names a button can have there: it keeps the one it was put on with.
                for (String end : new String[]{PIN, PIN_CUSTOM}) onHome.add(pin(s.id, end, s.intent(ctx), s.picture, ctx.getString(s.name)));
            }
            ShortcutManagerCompat.updateShortcuts(ctx, onHome);
        } catch (RuntimeException e) {
            com.fadcam.FLog.w("Shortcuts", "the home screen did not take the change", e);
        }
    }
}
