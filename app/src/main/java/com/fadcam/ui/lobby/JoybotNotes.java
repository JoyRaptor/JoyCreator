package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;

/**
 * When Joybot takes notes as you type (owner, 11-15 evening; regression found 12-03): the rule, pure Java so the PC checks it.
 *
 * <p>Today's rule (the one that stopped it working): only while his mood is exactly IDLE.</p>
 */
public final class JoybotNotes {
    private JoybotNotes() {}

    /** Should typing start the notepad now? {@code mood} is a {@code JoybotView.Mood} name. */
    public static boolean shouldStart(@NonNull String mood, boolean busy, boolean typing, boolean alreadyNotes) {
        return typing && !busy && !alreadyNotes && "IDLE".equals(mood);
    }

    /** Put the notepad away now? Only if he is still on it (LISTEN) because of typing, and the chat is not busy. */
    public static boolean shouldStop(@NonNull String mood, boolean tookNotes, boolean busy) {
        return tookNotes && !busy && "LISTEN".equals(mood);
    }
}
