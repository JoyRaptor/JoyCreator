package cc.joycreator.watch;

import java.util.Collection;

/** Whether a take that waits for movement films now: from how much moves and who is seen, look by look. Plain Java; one thread. */
public final class Watcher {
    /** Surely a person: then the least movement is enough. */
    public static final float A_PERSON = 0.6f;

    private final StartStop take = new StartStop();
    private float level;

    /** How much has to move, 0 to 1, until a take begins, when it begins so easily (0 to 100). */
    public static float start(int easily) {
        return 0.78f - Math.max(0, Math.min(100, easily)) * 0.007f;
    }

    /** From this much on it goes on: a little less, but not so little that a quiet room is enough. */
    public static float hold(int easily) {
        float start = start(easily);
        return Math.min(start, Math.max(0.12f, start - 0.05f));
    }

    /**
     * @param easily how easily a take begins, 0 to 100
     * @param lastMs movement has to last this long
     * @param tailMs the take goes on this long after everything stands still
     */
    public StartStop.Say look(Movement.Look moves, Collection<Thing> things, long now, int easily, int lastMs, int tailMs) {
        float much = moves.level;
        // The camera was moved, or the light switched. Its very first moment can look like a thing; what was seen just before,
        // and has not begun a take yet, was that. A take that runs is left alone: it ends by its own rule.
        if (moves.all && much == 0 && take.stage() != StartStop.Stage.FILMING && take.stage() != StartStop.Stage.TAIL) {
            level = 0;
            take.notYet();
        }
        if (much > 0 && Thing.person(things) >= A_PERSON) much = Math.max(much, start(easily) + 0.03f);
        level += (much - level) * (much >= level ? 0.72f : 0.34f);              // up at once, down slowly
        if (much > start(easily)) level = Math.max(level, start(easily));       // a small beginning is not smoothed away
        return take.look(level, now, start(easily), hold(easily), lastMs, tailMs);
    }

    /** How much moves, 0 to 1, smoothed. */
    public float level() {
        return level;
    }

    public StartStop.Stage stage() {
        return take.stage();
    }

    /** Another place, or another take. */
    public void forget() {
        level = 0;
        take.forget();
    }
}
