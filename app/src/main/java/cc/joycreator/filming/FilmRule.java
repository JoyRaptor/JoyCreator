package cc.joycreator.filming;

/**
 * Whether one of our recorders has the camera. The saved "a recording is on" is not enough to go by: it is false while a
 * take is paused, and when Android ended the app in the middle of a take it stays true until the next take ends. What the
 * recorder itself says is believed first; the saved word only until the recorder has answered.
 *
 * <p>Knows nothing of Android; {@link Filming} brings it the news.</p>
 */
public final class FilmRule {

    /** What the one-camera recorder says of itself. */
    public enum Says { NOTHING, IDLE, FILMS, PAUSED }

    /** A recorder that does not answer for this long will not. */
    static final long PATIENCE_MS = 2000;

    private Says says = Says.NOTHING;
    private boolean saved;
    private long savedAt = Long.MIN_VALUE, askedAt = Long.MIN_VALUE, firstAsked = Long.MIN_VALUE;

    /** As it was saved when we began to look: nobody knows how old that is. */
    public FilmRule(boolean saved) { this.saved = saved; }

    /** The saved word changed just now, so a recorder that is alive wrote it. */
    public synchronized void saved(boolean now, long at) {
        if (now == saved) return;
        saved = now;
        savedAt = at;
        if (now) says = Says.NOTHING;           // a take begins; the recorder tells of it a moment later
    }

    public synchronized void asked(long at) {
        askedAt = at;
        if (firstAsked == Long.MIN_VALUE) firstAsked = at;
    }

    /** The recorder answered a question. */
    public synchronized void answers(Says s) {
        firstAsked = Long.MIN_VALUE;
        // "idle" from before a take was asked for says nothing about that take
        if (s != Says.IDLE || !saved || askedAt > savedAt) says = s;
    }

    /** The recorder tells of a change by itself. */
    public synchronized void tells(Says s) {
        says = s == Says.IDLE && saved ? Says.NOTHING : s;      // the end of one take, heard when the next has begun
    }

    /** It is not running: nothing it said before holds for the next one. */
    public synchronized void gone() {
        says = Says.NOTHING;
        firstAsked = Long.MIN_VALUE;
    }

    /** It has not said yet, and it matters. */
    public synchronized boolean mustAsk(boolean runs) { return runs && says == Says.NOTHING; }

    /**
     * A camera is making a film or has one open: nobody else may touch the cameras.
     *
     * @param runs   the one-camera recorder is there (it may be idle)
     * @param two    the front-and-back recorder is at work
     * @param webcam the webcam bubble stands in a screen recording that runs
     */
    public synchronized boolean taken(boolean runs, boolean two, boolean webcam, long now) {
        if (two || webcam) return true;
        if (!runs) return false;
        if (says != Says.NOTHING) return says != Says.IDLE;
        return saved || firstAsked == Long.MIN_VALUE || now - firstAsked < PATIENCE_MS;     // it could be a paused take
    }

    /** The lamp is the recorder's. In a pause the one-camera recorder has let its camera go, and the lamp with it. */
    public synchronized boolean hasLamp(boolean runs, boolean two) {
        return two || runs && (says == Says.NOTHING ? saved : says == Says.FILMS);
    }
}
