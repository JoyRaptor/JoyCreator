package com.fadcam.ui.faditor.sprite;

import androidx.annotation.NonNull;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Whether one of Joybot's changes reached further than Sprite Lab's own Undo does. That Undo holds the open sheet and
 * nothing else (and never its name), so a new baked sheet, a sprite put on the video or a new name is still there after
 * it: his "Taken back." must then go the project's way instead (HisBack).
 */
public final class SheetReach {
    private SheetReach() { }

    /** True when two versions of a project differ in anything but the work on this sheet. */
    public static boolean beyond(@NonNull String before, @NonNull String after, @NonNull String sheetId) {
        try {
            return !rest(before, sheetId).equals(rest(after, sheetId));
        } catch (RuntimeException e) {
            return true;   // unreadable: the careful way
        }
    }

    @NonNull
    private static JsonObject rest(@NonNull String json, @NonNull String sheetId) {
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        o.remove("lastModified");
        if (o.has("spriteSheets")) for (JsonElement e : o.getAsJsonArray("spriteSheets")) {
            JsonObject s = e.getAsJsonObject();
            if (!s.has("id") || !sheetId.equals(s.get("id").getAsString())) continue;
            for (String k : new java.util.ArrayList<>(s.keySet())) if (!k.equals("id") && !k.equals("name")) s.remove(k);
        }
        return o;
    }
}
