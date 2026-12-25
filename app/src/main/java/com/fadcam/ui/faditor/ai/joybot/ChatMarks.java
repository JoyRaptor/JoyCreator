package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.markers.MarkerWorkspaceStore;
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

    /** Names, colours and regions (R-ST9); "" when the project had no file for them. */
    private static final String PAGES = "com.fadcam.joybot.chat.marks.v1";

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
            if (!MarkBook.kept(projectDir)) o.put(PAGES, "");
            else {
                String pages = MarkerWorkspaceStore.toSnapshotJson(MarkBook.load(projectDir));
                if (pages != null) o.put(PAGES, new JSONObject(pages));
            }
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

    /** The markers and regions of a snapshot, for a project whose marks are {@code now}; null when it doesn't carry them. */
    @Nullable
    public static MarkerWorkspace.State pages(@Nullable String snapshot, @NonNull MarkerWorkspace.State now) {
        try {
            Object p = snapshot == null ? null : new JSONObject(snapshot).opt(PAGES);
            if (p instanceof JSONObject) return MarkerWorkspaceStore.fromSnapshotJson(p.toString(), now);
            if (!"".equals(p)) return null;
            MarkerWorkspace.State s = now.copy();
            MarkBook.bare(s, of(snapshot));
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    /** Writes the snapshot's markers back beside the project; false when it carries none. */
    public static boolean restore(@NonNull File projectDir, @Nullable String snapshot) {
        List<Long> marks = of(snapshot);
        if (marks == null) return false;
        if (MarkBook.kept(projectDir)) {
            MarkerWorkspace.State s = pages(snapshot, MarkBook.load(projectDir));
            if (s != null && MarkBook.save(projectDir, s)) return true;
        }
        BookmarkStore.save(projectDir, marks);
        return true;
    }
}
