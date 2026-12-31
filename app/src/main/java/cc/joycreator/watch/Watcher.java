package cc.joycreator.watch;

import java.util.Collection;

/** Whether a take that waits for movement films now: from how much moves and who is seen, look by look. Plain Java; one thread. */
public final class Watcher {
    /** Surely a person: then the least movement is enough. */
    public static final float A_PERSON = 0.6f;

    /** A person in view holds a running take for this long after something last moved where they are, and no longer. */
    public static final long PERSON_STILL_MS = 2 * 60 * 1000;

    /** Less than this is a quiet room: no take begins or goes on from it, however easily (from about 94 on all are alike). */
    private static final float LEAST = 0.12f;

    private final StartStop take = new StartStop();
    private float level;
    private boolean keep = true;
    private static final long NEVER = Long.MIN_VALUE;
    /** When something last moved where a person is, in the take that runs. */
    private long stirred = NEVER;

    /** Whether a person in view keeps a running take going although nothing moves. As it comes: yes. */
    public void keepWhilePerson(boolean keep) {
        this.keep = keep;
    }

    /** How much has to move, 0 to 1, until a take begins, when it begins so easily (0 to 100). */
    public static float start(int easily) {
        return Math.max(LEAST, 0.78f - Math.max(0, Math.min(100, easily)) * 0.007f);
    }

    /** From this much on it goes on: a little less, but not so little that a quiet room is enough. */
    public static float hold(int easily) {
        float start = start(easily);
        return Math.max(LEAST, start - 0.05f);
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
        boolean stays = stays(moves, things, now);
        if (keep && filming() && stays) level = Math.max(level, hold(easily));
        StartStop.Say say = take.look(level, now, start(easily), hold(easily), lastMs, tailMs);
        if (take.stage() == StartStop.Stage.WAITING) stirred = NEVER;            // every take finds out for itself who is alive in it
        return say;
    }

    private boolean filming() {
        return take.stage() == StartStop.Stage.FILMING || take.stage() == StartStop.Stage.TAIL;
    }

    /**
     * Somebody who came in and now sits still is still there: while a person is seen, a take that runs goes on. Only a take
     * that runs: a person who does not move never begins one, so a portrait on the wall cannot. And a portrait must not hold a
     * take that a cat began, nor a figure that was carried in hold it for ever. So the person has to be alive: something moved
     * where they are, in this take or as it began, and not longer ago than {@link #PERSON_STILL_MS}. The living stir long before that;
     * what never stirs is let go, and the take ends by the usual rule and waits for movement again.
     */
    private boolean stays(Movement.Look moves, Collection<Thing> things, long now) {
        boolean seen = false;
        for (Thing t : things) {
            if (!t.kind.equals(Thing.PERSON) || t.sure < A_PERSON) continue;
            seen = true;
            if (moves.level > 0 && movesIn(moves, t)) stirred = now;
        }
        return seen && stirred != NEVER && now - stirred < PERSON_STILL_MS;
    }

    /** Whether any patch moves within the thing's frame, taken half as large again: frames sit tight, and an arm reaches out. */
    private static boolean movesIn(Movement.Look moves, Thing t) {
        if (t.width <= 0 || t.height <= 0) return true;                          // a finder that gives no frames: anywhere will do
        int x0 = Math.max(0, (int) ((t.x - t.width * 0.75f) * Movement.ACROSS)), x1 = Math.min(Movement.ACROSS - 1, (int) ((t.x + t.width * 0.75f) * Movement.ACROSS));
        int y0 = Math.max(0, (int) ((t.y - t.height * 0.75f) * Movement.DOWN)), y1 = Math.min(Movement.DOWN - 1, (int) ((t.y + t.height * 0.75f) * Movement.DOWN));
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) if (moves.where[y * Movement.ACROSS + x] != 0) return true;
        return false;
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
        stirred = NEVER;
        take.forget();
    }
}
