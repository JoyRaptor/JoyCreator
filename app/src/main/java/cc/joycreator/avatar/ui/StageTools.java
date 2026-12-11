package cc.joycreator.avatar.ui;

/**
 * Which round buttons the stage's right-hand column shows on each stage (AVA-p, 12-09). The pilot's column (al-app.js renderTools):
 * Set up and Arrange have the selection tools, Motion and Perform only Fit (and the phone's Hold), and Perform adds Flip.
 * Stages: 0 Set up, 1 Arrange, 2 Motion, 3 Perform. Pure, so the rule is tested on the PC.
 */
public final class StageTools {
    private StageTools() {}

    /** The selection's look (spotlight, dashes, glow...): only where a selection is shown. */
    public static boolean look(int stage) {
        return stage < 2;
    }

    /** Pick a piece on the picture: only where a selection is shown. */
    public static boolean pick(int stage) {
        return stage < 2;
    }

    /** Onion skin: Set up and Arrange. */
    public static boolean onion(int stage) {
        return stage < 2;
    }

    /** The bend mesh: every stage, as the pilot's (the part in hand while building, every bending drawing while moving). */
    public static boolean mesh(int stage) {
        return stage >= 0 && stage <= 3;
    }

    /** Turn the whole character around: Perform. */
    public static boolean flip(int stage) {
        return stage == 3;
    }
}
