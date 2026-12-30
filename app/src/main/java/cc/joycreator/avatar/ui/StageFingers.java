package cc.joycreator.avatar.ui;

/**
 * Fingers on a live stage (Motion and Perform), each on its own: one may hold the head while another holds a hand. Coordinates
 * are the character's own. {@link LiveGrab} decides what each one takes; {@link StageView} hands them over.
 */
public interface StageFingers {
    /** A finger came down: does it take something? */
    boolean down(int id, float x, float y);

    void move(int id, float x, float y);

    void up(int id);

    /** Every finger lets go (the gesture was cancelled, or the stage stopped being live). */
    void upAll();

    boolean holds(int id);

    boolean any();
}
