package com.fadcam.ui.faditor.tools;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import java.util.List;

/**
 * P017: where each Studio tool's saved presets live, one entry per tool ({@code kind}, e.g.
 * {@code "textlook"}), on the device. The settings themselves are whatever the tool's own model
 * writes; {@link PresetBlob} holds the shape.
 */
public final class UserPresets {

    private static final String PREFS = "studio_user_presets";

    private UserPresets() { }

    private static SharedPreferences prefs(@NonNull Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @NonNull
    public static List<String> names(@NonNull Context ctx, @NonNull String kind) {
        return PresetBlob.names(prefs(ctx).getString(kind, null));
    }

    public static void save(@NonNull Context ctx, @NonNull String kind, @NonNull String name,
                            @NonNull JsonObject settings) {
        SharedPreferences p = prefs(ctx);
        p.edit().putString(kind, PresetBlob.put(p.getString(kind, null), name, settings)).apply();
        com.fadcam.joyfolder.PresetFiles.Kind k = com.fadcam.joyfolder.android.PresetMirror.userKind(kind);
        if (k != null) com.fadcam.joyfolder.android.PresetMirror.saved(ctx, k, name, settings.toString());   // P084: its copy in the folder
    }

    @Nullable
    public static JsonObject load(@NonNull Context ctx, @NonNull String kind, @NonNull String name) {
        return PresetBlob.get(prefs(ctx).getString(kind, null), name);
    }

    public static void delete(@NonNull Context ctx, @NonNull String kind, @NonNull String name) {
        SharedPreferences p = prefs(ctx);
        p.edit().putString(kind, PresetBlob.remove(p.getString(kind, null), name)).apply();
        com.fadcam.joyfolder.PresetFiles.Kind k = com.fadcam.joyfolder.android.PresetMirror.userKind(kind);
        if (k != null) com.fadcam.joyfolder.android.PresetMirror.deleted(ctx, k, name);   // P084
    }
}
