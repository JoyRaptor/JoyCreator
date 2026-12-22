package cc.joycreator.avatar.file;

/**
 * AVA-i path B (owner 12-10): Joybot walks a person with no art through it, body, then face, then hair (only for a
 * character that has some), then colours, one question at a time, and they can stop any time. The walk starts on a character that already moves (Topps, ready to play) and every pick is a whole
 * starter part, so after any step, or before the first, what is on the stage moves.
 *
 * <p>Only the order lives here (pure Java, checked on the PC by FirstRunWalkTest); the picks are {@link StarterOps} edits the room
 * runs as one named undo step each.</p>
 */
public final class GuidedWalk {
    /** The questions, in the owner's order, then the end. */
    public enum Step { BODY, FACE, HAIR, COLOURS, DONE }

    private Step at = Step.BODY;
    private boolean stopped, hair;
    private int picks;

    /** The question being asked (DONE once all are answered). */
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

    /** Does the character on the stage have hair or a beard to colour? Said before each answer: without any, its question is left out. */
    public void hair(boolean has) {
        hair = has;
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

    private Step next(Step s) {
        switch (s) {
            case BODY: return Step.FACE;
            case FACE: return hair ? Step.HAIR : Step.COLOURS;
            case HAIR: return Step.COLOURS;
            default: return Step.DONE;
        }
    }
}
