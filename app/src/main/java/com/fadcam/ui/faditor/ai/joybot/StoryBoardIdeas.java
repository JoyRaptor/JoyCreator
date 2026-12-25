package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * Joybot's buttons on the Story Board (FLD-d2, owner 12-10): the ⋮ is gone and its actions are these, each one app
 * action ({@code com.fadcam.ui.faditor.ai.actions.StoryBoardActions}) that runs with no AI connected, plus "What is
 * this?" so he can explain the board. Typing anything else goes to the AI, which can read the board.
 */
public final class StoryBoardIdeas {

    /** Every button shows (they scroll), plus "Something else?". */
    public static final int MAX = 10;

    private StoryBoardIdeas() {}

    static void add(@NonNull List<Idea> out) {
        out.add(direct("storyboard_send", "Send to Studio", "Send this board to Studio",
                "A new project in story order, notes as marks", 60));
        out.add(direct("storyboard_note", "Add a note", "Add a note card", "A card of words in the story order", 58));
        out.add(direct("storyboard_new", "New board", "Start a new board", "One board for each story", 56));
        out.add(direct("storyboard_rename", "Rename", "Rename this board", "Give the board a new name", 54));
        out.add(Idea.of("storyboard_look", Idea.Kind.DIRECT, "Change the look")
                .say("Change how the board looks").hint("Pinboard paper, or the Library's flat cards")
                .step(Idea.Step.of("storyboard_look", "look", "toggle")).priority(52).build());
        out.add(direct("storyboard_explain", "What is this?", "What is a Story Board?", "How the board works", 50));
        out.add(direct("storyboard_delete", "Delete board", "Delete this board",
                "Asks first; the files on it stay", 40));
        out.add(direct("storyboard_undo", "Undo last board change", "Undo that", "Takes back the last change to the board", 30));
        out.add(Idea.of("storyboard_redo", Idea.Kind.DIRECT, "Redo board change").say("Redo that")
                .hint("Puts back what was undone last").step(Idea.Step.of("storyboard_undo", "redo", "true")).priority(28).build());
    }

    private static Idea direct(String tool, String label, String say, String hint, int priority) {
        return Idea.of(tool, Idea.Kind.DIRECT, label).say(say).hint(hint).step(Idea.Step.of(tool)).priority(priority).build();
    }
}
