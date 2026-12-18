package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.project.BookmarkStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Timeline markers inside the chat's undo steps (BOT1-d, 12-17).
 *
 * <p>Markers live beside project.json, in bookmarks.json. The chat parks each request's before-state
 * as project JSON, so with no Studio on screen (a phone held upright opens the chat as its own screen)
 * a marker Joybot added survived the chat's Undo, and a marker-only request did not even count as a
 * change. Each snapshot therefore carries the marker times under {@link #KEY}: the before/after
 * comparison sees them, the chat's Undo writes them back, and the Studio's own Undo gets them for
 * every step it takes over. {@code ProjectStorage.fromJson} ignores the extra key.</p>
 */
public final class ChatMarks {

    /** Only ever in an undo snapshot, never in a saved project. */
    public static final String KEY = "com.fadcam.joybot.chat.bookmarks.v1";

    private ChatMarks() {}

    /** {@code projectJson} with the project's current marker times added. */
    @Nullable
    public static String with(@NonNull File projectDir, @Nullable String projectJson) {
        if (projectJson == null) return null;
        try {
            JSONObject o = new JSONObject(projectJson);
            JSONArray marks = new JSONArray();
            for (long ms : BookmarkStore.load(projectDir)) marks.put(ms);
            o.put(KEY, marks);
            return o.toString();
        } catch (Exception e) {
            return projectJson;
        }
    }

    /** The marker times a snapshot carries, or null when it carries none (an older step). */
    @Nullable
    public static List<Long> of(@Nullable String snapshot) {
        if (snapshot == null) return null;
        try {
            JSONArray a = new JSONObject(snapshot).optJSONArray(KEY);
            if (a == null) return null;
            List<Long> out = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) out.add(a.getLong(i));
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    /** Writes the snapshot's markers back to bookmarks.json; false when it carries none. */
    public static boolean restore(@NonNull File projectDir, @Nullable String snapshot) {
        List<Long> marks = of(snapshot);
        if (marks == null) return false;
        BookmarkStore.save(projectDir, marks);
        return true;
    }
}
