package cc.joycreator.portal;

/** The live screen's top bar: when it is there, and which touches bring it back. No Android: tested on the PC. */
final class PortalBar {

    static final long STAY_MS = 3000;
    private static final int HINTS = 2;

    /** What Back did: closed the list, brought the bar out, or nothing is left but to leave. */
    enum Back { CLOSED, SHOWED, LEAVE }

    private boolean shown = true, open, wrong, reader;
    private long due;
    private int hints;

    PortalBar(int hintsGiven, long now) {
        hints = hintsGiven;
        due = now + STAY_MS;
    }

    boolean shown() {
        return shown;
    }

    boolean open() {
        return open;
    }

    int hintsGiven() {
        return hints;
    }

    private boolean held() {
        return open || wrong || reader;
    }

    /** Milliseconds until it hides by itself, or -1 when it is staying or already gone. */
    long dueIn(long now) {
        return !shown || held() ? -1 : Math.max(0, due - now);
    }

    /** Shown, or touched: three more seconds. */
    void show(long now) {
        shown = true;
        due = now + STAY_MS;
    }

    /** The screen is touched to work on it. True when the bar went now. */
    boolean work() {
        if (!shown || held()) return false;
        shown = false;
        return true;
    }

    /** True when its time ran out now. */
    boolean tick(long now) {
        return now >= due && work();
    }

    void open(boolean on, long now) {
        if (on == open) return;
        open = on;
        show(now);
    }

    void wrong(boolean on, long now) {
        if (on == wrong) return;
        wrong = on;
        show(now);
    }

    void reader(boolean on, long now) {
        if (on == reader) return;
        reader = on;
        show(now);
    }

    Back back(long now) {
        if (open) {
            open(false, now);
            return Back.CLOSED;
        }
        if (!shown) {
            show(now);
            return Back.SHOWED;
        }
        return Back.LEAVE;
    }

    /** Asked after it went: true the first two times, when the line saying how to get it back is due. */
    boolean hint() {
        if (hints >= HINTS) return false;
        hints++;
        return true;
    }

    /**
     * One finger that starts at the top edge while the bar is gone. Until it has moved it may be a tap or a hold for
     * the computer; going down it is a pull, and the computer hears no more of it; going any other way it is the
     * computer's.
     */
    static final class Pull {
        /** WAIT: not known yet. PASS: the computer's. TAKE: just now a pull. SHOW: bring the bar. MINE: swallow. */
        enum Say { WAIT, PASS, TAKE, SHOW, MINE }

        private enum State { FREE, WAITING, PULLING, DONE }

        private State state = State.FREE;
        private double x0, y0;

        void start(double x, double y, double edge, boolean barShown) {
            state = !barShown && y <= edge ? State.WAITING : State.FREE;
            x0 = x;
            y0 = y;
        }

        boolean taken() {
            return state == State.PULLING || state == State.DONE;
        }

        void free() {
            state = State.FREE;
        }

        /** {@code slop}: how far is still a tap. {@code far}: how far down brings the bar. */
        Say move(double x, double y, double slop, double far) {
            if (state == State.FREE) return Say.PASS;
            if (state == State.DONE) return Say.MINE;
            double dx = x - x0, dy = y - y0;
            if (state == State.WAITING) {
                if (Math.hypot(dx, dy) <= slop) return Say.WAIT;
                if (dy <= Math.abs(dx)) {
                    state = State.FREE;
                    return Say.PASS;
                }
                state = State.PULLING;
                if (dy < far) return Say.TAKE;
            }
            if (dy < far) return Say.MINE;
            state = State.DONE;
            return Say.SHOW;
        }
    }
}
