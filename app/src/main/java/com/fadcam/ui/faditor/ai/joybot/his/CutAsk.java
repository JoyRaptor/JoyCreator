package com.fadcam.ui.faditor.ai.joybot.his;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A cut Joybot left undone because another sound across it is locked or can't be heard: what the chat shows under his answer, with a
 * button for each way on. A button says for the person what they could have typed, so unlocking stays their own word.
 */
public final class CutAsk {
    /** The sound's own words with their first letter large, as they begin a sentence; and as they stand within one. */
    private final String start, name;
    public final String projectId;
    private final String id;
    public final boolean locked;

    private CutAsk(String projectId, String id, String name, boolean locked) {
        this.projectId = projectId;
        this.id = id;
        this.name = name;
        this.start = name.isEmpty() ? name : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + name.substring(1);
        this.locked = locked;
    }

    @Nullable private static CutAsk waiting;

    public static synchronized void ask(@NonNull String projectId, @NonNull String id, @Nullable String name, boolean locked) {
        waiting = new CutAsk(projectId, id, name == null ? "that sound" : name, locked);
    }

    /** The cut is tried again or was made: nothing is left to ask. */
    public static synchronized void forget() { waiting = null; }

    /** What waits for this project, once; what was asked about another is dropped. */
    @Nullable
    public static synchronized CutAsk take(@Nullable String projectId) {
        CutAsk w = waiting;
        waiting = null;
        return w != null && w.projectId.equals(projectId) ? w : null;
    }

    @NonNull public String title() { 
        return start + (locked ? " is locked." : " couldn't be listened to.") + " If I cut without it, it is out of step with the film from the cut on.";
    }

    /** The first button: what it is called, and what it says for the person. */
    @NonNull public String onLabel() { return locked ? "Unlock it and cut" : "Listen again"; }
    @NonNull public String onWords() {
        return locked ? "Unlock " + name + " (" + id + "), then make that cut, with the sound cut along."
                : "Try that cut again, and listen to " + name + " (" + id + ") once more.";
    }

    @NonNull public String leaveLabel() { return "Cut without it"; }
    @NonNull public String leaveWords() { return "Leave " + name + " as it is (leaveAsIs: " + id + ") and make that cut."; }
}
