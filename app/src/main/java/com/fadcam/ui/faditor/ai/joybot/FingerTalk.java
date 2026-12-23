package com.fadcam.ui.faditor.ai.joybot;

import java.util.Locale;

/**
 * JBF-m5: what fingers and the pen do in JoyBrush, asked of Joybot in words, with no AI. JoyBrush reads the words and does it
 * ({@code JoybotHands.fingers}); this decides which sentences may be offered to it at all.
 * Pure Java: tested off the phone (HelpQuestionsTest).
 */
public final class FingerTalk {
    private FingerTalk() { }

    /**
     * The words may be an order about fingers. Not a question ("how do I lock turning"), and not a complaint ("the page is
     * turning on its own", "zooming doesn't work"): those get an answer, and the settings stay as they are.
     */
    public static boolean mayBe(String text) {
        String t = HelpWords.mend(text).toLowerCase(Locale.US).replace("’", "").replace("'", "").trim();
        if (t.endsWith("?") && !t.matches("(can|could|will|would) you\\b(?s).*") || HelpBook.asksOnly(text)) return false;
        return !t.matches("(?s).*\\b(turning|rotating|rotation|zoom|zooming|pinch|pinching|twisting|page|canvas|paper|fingers?|pen|gestures?|modes?)"
                + " (is|are|was|isnt|arent|doesnt|dont|wont|cant|keeps?|stopped|went|has|gets?|broke|not)\\b.*")
                && !t.matches("(?s).*\\b(by itself|on its own|by accident|not working|broken)\\b.*");
    }

    /** The change the AI made last ({@code FingerAnswer.undoId}), for the chat's Undo when the answer is in; 0 for none. */
    private static long pending;

    public static synchronized void changed(long undoId) { pending = undoId; }

    public static synchronized long takeChanged() {
        long id = pending;
        pending = 0;
        return id;
    }
}
