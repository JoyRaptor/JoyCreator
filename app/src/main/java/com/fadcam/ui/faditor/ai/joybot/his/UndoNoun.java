package com.fadcam.ui.faditor.ai.joybot.his;

/** {@link UndoWords} for one plain noun: something of Joybot's that is not a change to a project (a setting, the player's speed). */
public final class UndoNoun {
    private UndoNoun() { }

    /** "Undo Joybot's speed change". */
    public static String brief(String noun) { return "Undo Joybot's " + noun; }

    /** "My speed change is gone." */
    public static String gone(String noun) { return "My " + noun + (noun.endsWith("s") ? " are gone." : " is gone."); }
}
