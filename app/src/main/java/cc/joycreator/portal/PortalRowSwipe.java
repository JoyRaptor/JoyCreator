package cc.joycreator.portal;

/** One finger on the key bar: a press, a drag of the row, or a change of mode. In dp and ms. No Android. */
final class PortalRowSwipe {

    enum Said { PRESS, NOTHING, RIGHT, LEFT }

    static final long FLICK_MS = 250;
    static final double FLICK = 40, SLOP = 10;

    private double x0, y0;
    private long t0;
    private boolean moved;

    void down(double x, double y, long t) {
        x0 = x;
        y0 = y;
        t0 = t;
        moved = false;
    }

    /** True once it can no longer be a press. */
    boolean move(double x, double y) {
        moved |= Math.hypot(x - x0, y - y0) > SLOP;
        return moved;
    }

    boolean moved() {
        return moved;
    }

    /** `over`: the row holds more than is seen. `modes`: a swipe may change the mode at all. */
    Said up(double x, double y, long t, boolean over, boolean modes) {
        move(x, y);
        if (!moved) return Said.PRESS;
        double dx = x - x0;
        boolean across = Math.abs(dx) >= FLICK && Math.abs(dx) > Math.abs(y - y0);
        if (!modes || !across || over && t - t0 >= FLICK_MS) return Said.NOTHING;
        return dx > 0 ? Said.RIGHT : Said.LEFT;
    }
}
