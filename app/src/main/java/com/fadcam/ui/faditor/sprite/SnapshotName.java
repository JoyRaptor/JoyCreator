package com.fadcam.ui.faditor.sprite;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** SpriteLab's undo snapshot under another sheet name: a name is saved, but it is never an undo step. */
public final class SnapshotName {
    private SnapshotName() {}

    /** The same state with the sheet called {@code name}; a snapshot that cannot be read comes back unchanged. */
    public static String renamed(String snapshot, String name) {
        try {
            String head = UndoStore.headOf(snapshot);
            JsonObject sheet = JsonParser.parseString(head).getAsJsonObject();
            sheet.addProperty("name", name);
            return sheet + snapshot.substring(head.length());
        } catch (RuntimeException e) {
            return snapshot;
        }
    }
}
