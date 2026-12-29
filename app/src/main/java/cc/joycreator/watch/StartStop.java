package cc.joycreator.watch;

/**
 * When a take that waits for something begins and ends: what it waits for has to last a little, a short gap in it is forgiven,
 * and after it is gone the take goes on for a while. The same for movement and for sound. Plain Java; one thread.
 */
public final class StartStop {

    public enum Say { NOTHING, START, STOP }

    public enum Stage {
        WAITING,
        /** Seen, but not for long enough yet. */
        SOON,
        FILMING,
        /** Gone; still filming on. */
        TAIL
    }

    /** Before a take begins, a gap this long in what was seen is no gap. */
    static final long GAP_MS = 1000;
    /** No take is shorter, and after one there is a rest, so that it does not flicker on and off. */
    static final long SHORTEST_MS = 2500, REST_MS = 1500;

    private static final long NEVER = Long.MIN_VALUE;

    private boolean filming;
    private long from = NEVER, seen = NEVER, goneFrom = NEVER, begun = NEVER, restTo = NEVER;

    public Stage stage() {
        if (filming) return goneFrom == NEVER ? Stage.FILMING : Stage.TAIL;
        return from == NEVER ? Stage.WAITING : Stage.SOON;
    }

    /**
     * One look.
     *
     * @param level  how much there is of it, 0 to 1
     * @param start  from this level on a waiting take takes notice
     * @param hold   from this level on it still counts as there, once noticed
     * @param lastMs it has to last this long
     * @param tailMs the take goes on this long after it is gone
     */
    public Say look(float level, long now, float start, float hold, int lastMs, int tailMs) {
        boolean there = level >= (stage() == Stage.WAITING ? start : hold);
        return filming ? whileFilming(there, now, tailMs) : whileWaiting(there, now, lastMs);
    }

    private Say whileWaiting(boolean there, long now, int lastMs) {
        if (!there) {
            if (from != NEVER && now - seen > GAP_MS) from = NEVER;
            return Say.NOTHING;
        }
        if (from == NEVER) {
            if (restTo == NEVER || now >= restTo) from = seen = now;
            return Say.NOTHING;
        }
        seen = now;
        if (now - from < lastMs) return Say.NOTHING;
        filming = true;
        begun = now;
        goneFrom = NEVER;
        return Say.START;
    }

    private Say whileFilming(boolean there, long now, int tailMs) {
        if (there) {
            goneFrom = NEVER;
            return Say.NOTHING;
        }
        if (goneFrom == NEVER) {
            goneFrom = now;
            return Say.NOTHING;
        }
        if (now < Math.max(goneFrom + tailMs, begun + SHORTEST_MS)) return Say.NOTHING;
        forget();
        restTo = now + REST_MS;
        return Say.STOP;
    }

    /** What was seen, but not for long enough yet, was nothing after all. A take that runs goes on. */
    public void notYet() {
        if (!filming) from = seen = NEVER;
    }

    /** Back to waiting, whatever was going on. */
    public void forget() {
        filming = false;
        from = seen = goneFrom = begun = NEVER;
    }
}
