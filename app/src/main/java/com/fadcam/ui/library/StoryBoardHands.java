package com.fadcam.ui.library;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The open Story Board, lent to Joybot (FLD-d2, owner 12-10: the ⋮ goes, its actions are Joybot's buttons), on the
 * model of the player's PlayerHands. The board screen attaches itself while it is in front and detaches as it goes;
 * Joybot's buttons and tools call these and never touch the screen's views. Every change is one step of the
 * screen's own Undo, so Joybot's Undo and the screen's are the same list. Main thread.
 */
public final class StoryBoardHands {

    /** The open board and everything Joybot can do to it. Each returns the words for the chat. */
    public interface Board {
        /** False when there is no board yet: nothing can be changed. */
        boolean hasBoard();
        @NonNull String name();
        int boardCount();
        int cardCount();
        /** "pinboard" or "cards". */
        @NonNull String look();

        @NonNull String newBoard(@Nullable String name);
        @NonNull String rename(@NonNull String name);
        /** Opens the rename box on the board (a button has no words to give). */
        @NonNull String askRename();
        @NonNull String addNote(@NonNull String words);
        /** Opens a new note's editor on the board. */
        @NonNull String askNote();
        /** Cards moved, taken off, noted or tagged by lines ({@link com.fadcam.joyfolder.StoryBoardLines}): one undo step. */
        @NonNull java.util.List<String> cards(@NonNull java.util.List<String> lines) throws com.fadcam.joyfolder.StoryBoardLines.Refused;
        @NonNull String switchTo(@NonNull String name);
        /** Asks the person on the board first (Delete is always confirmed). */
        @NonNull String askToDelete();
        @NonNull String setLook(boolean pinboard);
        @NonNull String send();
        /** What it took back (or, with {@code redo}, put back); null when there is nothing to do, {@code gate} left it, or it was let and the board has no room for it. */
        @Nullable String undo(boolean redo, @NonNull com.fadcam.ui.faditor.ai.joybot.his.WhoseStep gate);
        /** The board's boards, cards and tags, for the AI to read before it answers. */
        @NonNull String describe();
    }

    @Nullable private static Board open;

    private StoryBoardHands() {}

    static void attach(@NonNull Board b) { open = b; }

    static void detach(@NonNull Board b) {
        if (open == b) open = null;
    }

    /** The board in front, or null when none is open. */
    @Nullable
    public static Board open() { return open; }
}
