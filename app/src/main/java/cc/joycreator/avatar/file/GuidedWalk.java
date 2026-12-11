package cc.joycreator.avatar.file;

/**
 * AVA-i path B (owner 12-10): Joybot walks a person with no art through it, body, then face, then colours, one question at a time,
 * and they can stop any time. The walk starts on a character that already moves (Topps, ready to play) and every pick is a whole
 * starter part, so after any step, or before the first, what is on the stage moves.
 *
 * <p>Only the order lives here (pure Java, checked on the PC by FirstRunWalkTest); the picks are {@link StarterOps} edits the room
 * runs as one named undo step each.</p>
 */
public final class GuidedWalk {
    /** The questions, in the owner's order, then the end. */
    public enum Step { BODY, FACE, COLOURS, DONE }

    private Step at = Step.BODY;
    private boolean stopped;
    private int picks;

    /** The question being asked (DONE once all three are answered). */
    public Step at() {
        return at;
    }

    /** The person said Stop here. */
    public boolean stopped() {
        return stopped;
    }

    /** Still asking: not stopped and not done. */
    public boolean open() {
        return !stopped && at != Step.DONE;
    }

    /** How many picks were made (a kept one does not count). */
    public int picks() {
        return picks;
    }

    /** 1, 2 or 3 for the three questions; 4 when done. */
    public int number() {
        return at.ordinal() + 1;
    }

    /** A pick for {@code s} went in: the next question. Refused (false) out of order, after a stop or at the end. */
    public boolean picked(Step s) {
        if (!open() || s != at) return false;
        picks++;
        at = next(at);
        return true;
    }

    /** "Keep this one": the next question without a change. */
    public boolean keep() {
        if (!open()) return false;
        at = next(at);
        return true;
    }

    /** "Stop here": any time; nothing is taken back (Undo does that, one step at a time). */
    public void stop() {
        stopped = true;
    }

    public static Step next(Step s) {
        switch (s) {
            case BODY: return Step.FACE;
            case FACE: return Step.COLOURS;
            default: return Step.DONE;
        }
    }
}
