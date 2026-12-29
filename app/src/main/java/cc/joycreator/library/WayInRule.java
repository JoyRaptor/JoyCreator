package cc.joycreator.library;

/**
 * When the words on a card show, and what a tap there means. They cover a little of the card, so they fade; and nobody
 * can press what they can't see: a tap where they were only brings them back.
 */
public final class WayInRule {

    private static final long GONE = Long.MIN_VALUE;

    private boolean free, onThem;
    private long until = GONE;

    /** @param is a full-screen card is in the preview and its corner is free; said again and again, only a change counts */
    public void free(boolean is, long now, long stay) {
        if (is == free) return;
        free = is;
        onThem = false;
        until = is ? now + stay : GONE;
    }

    public boolean isFree() { return free; }

    public boolean showing(long now) { return free && now < until; }

    /** How long they still show, or 0. */
    public long left(long now) { return showing(now) ? until - now : 0; }

    /** A finger came down. What it meant is decided here, not when the tap is known to be one: they may fade in between. */
    public void down(boolean there, long now) { onThem = there && showing(now); }

    /** The finger's tap was a single one: whether the library opens. Any tap on the card brings them back. */
    public boolean tap(long now, long stay) {
        boolean open = free && onThem;
        onThem = false;
        if (free) until = now + stay;
        return open;
    }

    /**
     * How large the letters are in the room there is, or 0 when they could no longer be read.
     *
     * @param longest how wide the longest word is in the size the person chose
     */
    public static float letters(float chosen, float longest, float room, float least) {
        if (longest <= room) return chosen;
        float fits = (float) Math.floor(chosen * room / longest);
        return fits >= least ? fits : 0;
    }
}
