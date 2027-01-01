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
    public final Why why;

    /** LOCKED and UNHEARD: a second microphone that must be cut along. MAY_TALK: one that can't be heard, so somebody may be talking where the cut goes. */
    public enum Why { LOCKED, UNHEARD, MAY_TALK }

    private CutAsk(String projectId, String id, String name, Why why) {
        this.projectId = projectId;
        this.id = id;
        this.name = name;
        this.start = name.isEmpty() ? name : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + name.substring(1);
        this.why = why;
    }

    @Nullable private static CutAsk waiting;

    public static synchronized void ask(@NonNull String projectId, @NonNull String id, @Nullable String name, @NonNull Why why) {
        waiting = new CutAsk(projectId, id, name == null ? "that sound" : name, why);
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
        return start + (why == Why.LOCKED ? " is locked." : " couldn't be listened to.")
                + (why == Why.MAY_TALK ? " If I cut anyway, words said there may go too." : " If I cut without it, it is out of step with the film from the cut on.");
    }

    /** The first button: what it is called, and what it says for the person. */
    @NonNull public String onLabel() { return why == Why.LOCKED ? "Unlock it and cut" : "Listen again"; }
    @NonNull public String onWords() {
        return why == Why.LOCKED ? "Unlock " + name + " (" + id + "), then make that cut, with the sound cut along."
                : "Try that cut again, and listen to " + name + " (" + id + ") once more.";
    }

    @NonNull public String onHint() { return why == Why.MAY_TALK ? "Then only what nobody talks over goes" : "The sound stays in step with the film"; }
    @NonNull public String leaveHint() { return why == Why.MAY_TALK ? "Words said there may go too" : "The sound is out of step from the cut on"; }

    @NonNull public String leaveLabel() { return why == Why.MAY_TALK ? "Cut anyway" : "Cut without it"; }
    @NonNull public String leaveWords() { return "Leave " + name + " as it is (leaveAsIs: " + id + ") and make that cut."; }
}
