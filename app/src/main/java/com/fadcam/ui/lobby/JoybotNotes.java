package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;

/**
 * When Joybot takes notes as you type (owner, 11-15 evening; regression found 12-03): the rule, pure Java so the PC checks it.
 *
 * <p>Why it stopped (12-03): the rule asked for his mood to be exactly IDLE. The chat leaves him in READ, TALK, SHOW,
 * EXCITED or OOPS for a while after a reply, a card or an idea, and some of those moods are never reset, so typing then
 * did nothing. Now any calm mood starts the notes; the moods where he is working, thinking, nervous or listening to your
 * voice are left alone.</p>
 */
public final class JoybotNotes {
    private JoybotNotes() {}

    /** Should typing start the notepad now? {@code mood} is a {@code JoybotView.Mood} name. */
    public static boolean shouldStart(@NonNull String mood, boolean busy, boolean typing, boolean alreadyNotes) {
        if (!typing || busy || alreadyNotes) return false;
        switch (mood) {
            case "IDLE": case "TALK": case "SHOW": case "READ": case "EXCITED": case "OOPS": return true;
            default: return false;                                  // THINK, WORK, NERVOUS, LISTEN (voice)
        }
    }

    /** Put the notepad away now? Only if he is still on it (LISTEN) because of typing, and the chat is not busy. */
    public static boolean shouldStop(@NonNull String mood, boolean tookNotes, boolean busy) {
        return tookNotes && !busy && "LISTEN".equals(mood);
    }
}
