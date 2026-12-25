package com.fadcam.ui.faditor.ai.joybot.his;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Joybot's changes outside a project (a thing in the Library renamed, a Capture switch): what each Undo is called and how it
 * is taken back. Call {@link #did} right after the change; the chat shows a card with "Undo Joybot's …" under his reply.
 *
 * <p>The person comes first: when what he changed isn't as he left it any more, his Undo does nothing and says so.
 * Pure Java, tested in the bench (AppUndoE2E).</p>
 */
public final class AppUndo {
    private AppUndo() { }

    /** How the thing he changed is now, in any words ("on", "Beach 2"); read again before the Undo. Not on the main thread. */
    public interface Now { @Nullable String read() throws Exception; }

    /** Puts it back; answers one sentence for the person. Throws when it can't, with the sentence saying why. Not on the main thread. */
    public interface Back { @NonNull String run() throws Exception; }

    public static final class Said {
        @NonNull public final String words;
        public final boolean back;

        Said(@NonNull String words, boolean back) { this.words = words; this.back = back; }
    }

    public static final class Change {
        /** "compass": the button says "Undo Joybot's compass". */
        @NonNull public final String noun;
        @Nullable private final Now now;
        @Nullable private final String left;
        private final Back back;
        private boolean gone;

        Change(@NonNull String noun, @Nullable Now now, @NonNull Back back) {
            this.noun = noun;
            this.now = now;
            this.back = back;
            left = read();
        }

        /** Takes it back, once. Not on the main thread. */
        @NonNull
        public synchronized Said undo() {
            if (gone) return new Said("That is taken back already.", false);
            if (now != null && !Objects.equals(left, read())) return new Said("That has changed since I did it, so I left it as it is now.", false);
            try {
                String said = back.run();
                gone = true;
                return new Said(said, true);
            } catch (Exception e) {
                String why = e.getMessage();
                return new Said(why == null || why.isEmpty() ? "I couldn't take that back." : why, false);
            }
        }

        @Nullable
        private String read() {
            try {
                return now == null ? null : now.read();
            } catch (Exception e) {
                return null;
            }
        }
    }

    private static final List<Change> WAITING = new ArrayList<>();

    /**
     * Joybot changed something outside a project.
     *
     * @param noun what the button names: "compass", "new name for “Beach”"
     * @param now  how it is now, to notice that the person changed it since; null when {@code back} looks for itself
     */
    public static void did(@NonNull String noun, @Nullable Now now, @NonNull Back back) {
        Change c = new Change(noun, now, back);
        synchronized (WAITING) { WAITING.add(c); }
    }

    /** What the chat hasn't shown yet, oldest first; each once. */
    @NonNull
    public static List<Change> takeWaiting() {
        synchronized (WAITING) {
            List<Change> l = new ArrayList<>(WAITING);
            WAITING.clear();
            return l;
        }
    }
}
