package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;

/**
 * "Edits against a revision" (BOT-3, Studio first): Joybot must not change positions and times it
 * read earlier if the person has moved things since.
 *
 * <p>The agent keeps a {@link #digest} of the project as it last saw or left it. Before its next
 * changing step it compares that with the project now; if the STRUCTURE differs (an item added,
 * removed, re-ordered or retimed) the step is refused with {@link #REFUSAL} and the model must
 * read the project again first.</p>
 *
 * <p>The digest is deliberately structural: ids, times, durations and positions in the lists. It
 * ignores everything else (text, colours, volumes, {@code lastModified}) because the editor
 * re-saves the file on its own while it is on screen, and a raw-JSON compare would stop Joybot for
 * a change nobody made. A retyped note is a user edit Joybot's id-based tools already survive.</p>
 *
 * <p>Pure org.json, no Android, so the bench and the JVM tests drive it directly.</p>
 */
public final class RevisionGuard {

    private RevisionGuard() {}

    /** Said to the person (and the model) when a step is held back. */
    public static final String REFUSAL = "Error: The project changed while I was working, so I stopped"
            + " before changing it. Read it again (get_project_state), then carry on from what it"
            + " shows now.";

    /** The fields that say where something is in time or in the lists. */
    private static boolean structural(String key) {
        switch (key) {
            case "id": case "layerId": case "clipIndex":
            case "startMs": case "endMs": case "inPointMs": case "outPointMs":
            case "offsetMs": case "durationMs": case "sourceDurationMs":
            case "speedMultiplier": case "zIndex":
                return true;
            default:
                return false;
        }
    }

    /**
     * The structure of a project, or null when {@code projectJson} is missing or unreadable (then
     * no check is made: an unreadable project is not a reason to stop the agent).
     */
    @Nullable
    public static String digest(@Nullable String projectJson) {
        if (projectJson == null) return null;
        try {
            StringBuilder sb = new StringBuilder(2048);
            walk(new JSONObject(projectJson), "", sb);
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static void walk(@NonNull Object node, @NonNull String path, @NonNull StringBuilder sb) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            Iterator<String> keys = o.keys();
            // org.json's key order is unspecified; the digest must not depend on it.
            java.util.TreeSet<String> sorted = new java.util.TreeSet<>();
            while (keys.hasNext()) sorted.add(keys.next());
            for (String k : sorted) {
                Object v = o.opt(k);
                if (v instanceof JSONObject || v instanceof JSONArray) {
                    walk(v, path + "/" + k, sb);
                } else if (structural(k) && v != null && v != JSONObject.NULL) {
                    sb.append(path).append('.').append(k).append('=').append(v).append(';');
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            sb.append(path).append('[').append(a.length()).append("];");
            for (int i = 0; i < a.length(); i++) {
                Object v = a.opt(i);
                if (v instanceof JSONObject || v instanceof JSONArray) walk(v, path + "#" + i, sb);
            }
        }
    }

    /**
     * Whether a changing step must be held back: the agent has a picture of the project
     * ({@code seen}) and the project's structure now ({@code now}) is not it. With either one
     * unknown, never.
     */
    public static boolean moved(@Nullable String seen, @Nullable String now) {
        return seen != null && now != null && !seen.equals(now);
    }

    /** Tools that carry the person somewhere else instead of changing this project. */
    public static boolean exempt(@NonNull String tool) {
        return "open_room".equals(tool) || "open_library_item".equals(tool)
                || "new_project_from".equals(tool);
    }
}
