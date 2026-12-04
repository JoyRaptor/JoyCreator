package com.fadcam.vislab.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * PREVIEW-1: the colours a VisLab layer (or a saved part) will draw with, as five opaque ARGB stops, so a list row can
 * show them as a tiny strip beside its name. A layer's own palette wins; otherwise the look's; otherwise quiet grey.
 */
public final class LayerSwatch {

    public static final int STOPS = 5;
    private static final int GREY = 0xFF808080;

    private LayerSwatch() {}

    public static boolean hasOwn(@NonNull JsonObject layer) {
        return own(layer) != null;
    }

    @NonNull
    public static int[] colours(@NonNull JsonObject layer, @Nullable String[] scenePalette) {
        String[] src = own(layer);
        if (src == null) src = scenePalette;
        int[] out = new int[STOPS];
        for (int i = 0; i < STOPS; i++) {
            out[i] = src == null || src.length == 0 ? GREY : parse(src[Math.min(i, src.length - 1)]);
        }
        return out;
    }

    @Nullable
    private static String[] own(@NonNull JsonObject layer) {
        JsonElement e = layer.get("palette");
        if (e == null || !e.isJsonArray() || e.getAsJsonArray().size() == 0) return null;
        JsonArray a = e.getAsJsonArray();
        String[] out = new String[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).isJsonPrimitive() ? a.get(i).getAsString() : null;
        return out;
    }

    /** "#RGB", "#RRGGBB" or "#AARRGGBB" to opaque ARGB; anything else is grey. */
    static int parse(@Nullable String hex) {
        if (hex == null) return GREY;
        String h = hex.trim();
        if (h.startsWith("#")) h = h.substring(1);
        try {
            if (h.length() == 3) {
                int r = Integer.parseInt(h.substring(0, 1), 16) * 17, g = Integer.parseInt(h.substring(1, 2), 16) * 17,
                        b = Integer.parseInt(h.substring(2, 3), 16) * 17;
                return 0xFF000000 | r << 16 | g << 8 | b;
            }
            if (h.length() == 6 || h.length() == 8) return 0xFF000000 | (int) (Long.parseLong(h, 16) & 0xFFFFFF);
        } catch (NumberFormatException ignored) { /* grey below */ }
        return GREY;
    }
}
