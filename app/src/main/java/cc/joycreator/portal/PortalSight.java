package cc.joycreator.portal;

import java.util.HashMap;
import java.util.Map;

/**
 * The far screen as it is seen here: how the picture sits in the view (fit, zoom, pan) and what fingers on it mean.
 * One finger taps where you see (hold for a right click; drag pans a zoomed picture, else drags over there; tap
 * then drag always drags over there; a drag that begins on a window's bar or edge takes hold of it, {@link #grip}); two fingers pinch to zoom, or slide to scroll. On another phone's screen one
 * finger is simply the finger over there ({@link #finger}). No Android: tested on the PC.
 * View places are in pixels; far places are 0 to 1 across the far screen.
 */
final class PortalSight {

    static final long HOLD_MS = 450, TAP_MS = 300, AGAIN_MS = 300;
    /** On a phone's screen: so long a second finger may still make it a pinch, before the first goes down over there. */
    static final long PRESS_MS = 150;

    /** How wide a phone's picture is asked for: as large as it can be seen here, whichever way either is held. */
    static int askWidth(int viewW, int viewH, int farW, int farH) {
        if (farW <= 0 || farH <= 0) return Math.max(320, Math.min(viewW, viewH));
        double fit = Math.min(Math.max(viewW, viewH) / (double) Math.max(farW, farH),
                Math.min(viewW, viewH) / (double) Math.min(farW, farH));
        return (int) Math.max(320, Math.min(1920, Math.round(farW * Math.min(1, fit))));
    }

    /**
     * Whether to ask once more by itself: only before any picture, and only when nobody there decided it (no reason,
     * or the connection was replaced or lost).
     */
    static boolean askAgain(String why, boolean seen) {
        return !seen && (why.isEmpty() || "connection lost".equals(why));
    }

    /** Why a watch ended, in plain words. "stopped there" is someone at that computer taking it back. */
    static String ended(String why, String computer) {
        if ("stopped there".equals(why)) return "Someone at " + computer + " took it back.";
        if (why == null || why.isEmpty()) return "It stopped.";
        return "It ended: " + why + (why.endsWith(".") ? "" : ".");
    }
    private static final double MAX_ZOOM = 8, NOTCH = 5;

    /** What the fingers ask for. */
    interface Out {
        /** Put the far pointer there. */
        void point(double u, double v);

        void button(String name, boolean down);

        /** 120 a notch; positive y is away from the person, as the engine wants it. */
        void scroll(int dx, int dy);

        /** The zoom or the pan changed. */
        void moved();

        /** As a trackpad: move the far pointer by this much of the picture's width and height. */
        default void move(double du, double dv) { }

        /** As a trackpad: three fingers slide sideways, in dp, to set how fast it is. Null when they are gone. */
        default void pace(@androidx.annotation.Nullable Double dx) { }

        /** A finger went down here: what is there to take hold of? Answered with {@link #grip}. */
        default void feel(double u, double v) { }

        /** It has hold of what was there. */
        default void took() { }
    }

    private final Out out;
    /** The glass is a trackpad: one finger pushes the pointer from where it is, and clicks where that stands. */
    boolean pad;
    /** How fast that pushes, times the usual. */
    double pace = 1;
    /**
     * The far screen is a phone's: the finger goes down there where it is here, moves with it and comes up with it, so
     * a tap, a drag and a long press are what they are there. Two fingers only change what is seen here.
     */
    boolean finger;
    private int lead;
    /** The finger is down over there and rests: its trembling is not passed on, or a long press would become a drag. */
    private boolean rests;
    private static final double PUSH = 1.3;
    private final double density;
    private double viewW = 1, viewH = 1, picW = 16, picH = 9;
    private double zoom = 1, panX, panY;
    /** What lies over the bottom of the view (a keyboard), the far place that must stay in sight, the pan before. */
    private double cover, focus = -1, kept;

    PortalSight(Out out, double density) {
        this.out = out;
        this.density = density;
    }

    // ---------------------------------------------------------------- where the picture is

    void view(double w, double h) {
        viewW = Math.max(1, w);
        viewH = Math.max(1, h);
        clamp();
    }

    void picture(double w, double h) {
        picW = Math.max(1, w);
        picH = Math.max(1, h);
        clamp();
    }

    /** The far place being typed in, 0 to 1 down the screen. */
    void focus(double v) {
        if (cover <= 0) kept = panY;
        focus = v;
    }

    /**
     * This much of the bottom is covered: the picture moves up only as far as the place in {@link #focus} needs, or as
     * far as to stand whole above it where there is room.
     */
    void cover(double px) {
        cover = Math.max(0, px);
        if (focus >= 0) {
            panY = kept;
            double below = top() + focus * height() + 48 * density - (viewH - cover);
            if (height() <= viewH - cover) below = Math.max(below, top() + height() - (viewH - cover));
            if (below > 0) panY -= below;
        }
        clamp();
    }

    /** Bring this far place to the middle of what can be seen. */
    void center(double u, double v) {
        focus = -1;
        panX = (0.5 - u) * width();
        panY = (0.5 - v) * height() - cover / 2;
        clamp();
        out.moved();
    }

    /** What is seen of the far screen: left, top, right, bottom, 0 to 1. */
    double[] seen() {
        return new double[]{u(0), v(0), u(viewW), v(viewH - cover)};
    }

    void whole() {
        zoom = 1;
        panX = panY = 0;
        focus = -1;
        out.moved();
    }

    double zoom() {
        return zoom;
    }

    double scale() {
        return Math.min(viewW / picW, viewH / picH) * zoom;
    }

    double width() {
        return picW * scale();
    }

    double height() {
        return picH * scale();
    }

    double left() {
        return (viewW - width()) / 2 + panX;
    }

    double top() {
        return (viewH - height()) / 2 + panY;
    }

    double u(double x) {
        return Math.max(0, Math.min(1, (x - left()) / width()));
    }

    double v(double y) {
        return Math.max(0, Math.min(1, (y - top()) / height()));
    }

    boolean inside(double x, double y) {
        return x >= left() && x <= left() + width() && y >= top() && y <= top() + height();
    }

    void zoomAt(double factor, double x, double y) {
        double u = (x - left()) / width(), v = (y - top()) / height();
        zoom = Math.max(1, Math.min(MAX_ZOOM, zoom * factor));
        focus = -1;
        panX = x - u * width() - (viewW - width()) / 2;
        panY = y - v * height() - (viewH - height()) / 2;
        clamp();
    }

    void pan(double dx, double dy) {
        focus = -1;
        panX += dx;
        panY += dy;
        clamp();
    }

    /** Zoomed in, every edge and corner can be brought well into the view, with the wall behind it. */
    private void clamp() {
        double give = 0.4 * Math.min(1, (zoom - 1) / 0.25);
        double rx = Math.max(0, (width() - viewW) / 2) + give * viewW;
        double ry = Math.max(0, (height() - viewH) / 2) + give * viewH;
        double low = -ry;
        if (cover > 0) low -= Math.max(0, (viewH + height()) / 2 - ry - (viewH - cover));
        panX = Math.max(-rx, Math.min(rx, panX));
        panY = Math.max(low, Math.min(ry, panY));
    }

    // ---------------------------------------------------------------- fingers

    private enum Mode { NONE, ONE, PAN, HOVER, DRAG, TWO, PINCH, SCROLL, PACE, SPENT }

    private final Map<Integer, double[]> fingers = new HashMap<>();
    private Mode mode = Mode.NONE;
    private boolean moved, again;
    private long started, tapAt = -1_000_000;
    /** What the finger went down on: where the pointer catches it, and whether a drag takes it. Known only for this finger. */
    private boolean catches;
    private double catchU, catchV;
    /** How far the pointer is from the finger, so that what is held does not jump. */
    private double offU, offV;
    /** A finger already under way may still find that it began on an edge. */
    static final long LATE_MS = 150;
    private double x0, y0, tapX, tapY, apart0, apart, midX, midY, scrollX, scrollY;

    void down(int id, double x, double y, long t) {
        if (fingers.isEmpty()) {
            mode = Mode.ONE;
            lead = id;
            moved = false;
            started = t;
            x0 = x;
            y0 = y;
            again = t - tapAt < AGAIN_MS && Math.hypot(x - tapX, y - tapY) < 40 * density;
            catches = false;
            offU = offV = 0;
        }
        boolean first = fingers.isEmpty();
        fingers.put(id, new double[]{x, y});
        if (first && !pad && !finger && inside(x, y)) out.feel(u(x), v(y));
        if (fingers.size() == 2 && (mode == Mode.ONE || mode == Mode.PAN || mode == Mode.HOVER)) {
            mode = Mode.TWO;
            measure();
            apart0 = apart;
            x0 = midX;
            y0 = midY;
            scrollX = scrollY = 0;
        } else if (pad && fingers.size() == 3 && mode == Mode.TWO) {
            mode = Mode.PACE;
            moved = true;                           // whatever comes of it, no click
        }
    }

    /**
     * The answer to {@link Out#feel}: a window's bar or edge is there, and the pointer catches it at this place.
     * @param t now, on the fingers' clock
     */
    void grip(double u, double v, long t) {
        if (fingers.size() != 1 || pad || finger) return;
        if (mode == Mode.ONE) {
            catches = true;
            catchU = u;
            catchV = v;
        } else if (mode == Mode.HOVER && t - started <= LATE_MS) {
            catches = true;
            catchU = u;
            catchV = v;
            double[] f = fingers.get(lead);
            if (f != null) take(f[0], f[1]);
        }
    }

    private void take(double x, double y) {
        mode = Mode.DRAG;
        offU = catchU - u(x0);
        offV = catchV - v(y0);
        out.point(catchU, catchV);
        out.button("left", true);
        out.took();
        out.point(heldU(x), heldV(y));
    }

    private double heldU(double x) {
        return Math.max(0, Math.min(1, u(x) + offU));
    }

    private double heldV(double y) {
        return Math.max(0, Math.min(1, v(y) + offV));
    }

    /** One finger points or drags, and nothing else. */
    boolean points() {
        return fingers.size() == 1 && (mode == Mode.ONE || mode == Mode.HOVER || mode == Mode.DRAG);
    }

    /** The finger has set off. */
    boolean underWay() {
        return mode == Mode.HOVER || mode == Mode.DRAG;
    }

    boolean holds() {
        return mode == Mode.DRAG;
    }

    private void measure() {
        double[][] two = fingers.values().toArray(new double[0][]);
        if (two.length < 2) return;
        apart = Math.hypot(two[0][0] - two[1][0], two[0][1] - two[1][1]);
        midX = (two[0][0] + two[1][0]) / 2;
        midY = (two[0][1] + two[1][1]) / 2;
    }

    /** Call when all of one event's fingers have been moved. */
    void moveDone() {
        if (fingers.size() < 2 || mode != Mode.TWO && mode != Mode.PINCH && mode != Mode.SCROLL) return;
        double was = apart, wasX = midX, wasY = midY;
        measure();
        if (mode == Mode.TWO) {
            if (Math.abs(apart - apart0) > 24 * density || finger && Math.hypot(midX - x0, midY - y0) > 10 * density) {
                mode = Mode.PINCH;
            } else if (Math.hypot(midX - x0, midY - y0) > 10 * density) {
                mode = Mode.SCROLL;
                moved = true;
                if (!pad) out.point(u(midX), v(midY));      // the wheel turns where the fingers are
            }
            return;
        }
        moved = true;
        if (mode == Mode.PINCH) {
            zoomAt(was > 0 ? apart / was : 1, midX, midY);
            pan(midX - wasX, midY - wasY);
            out.moved();
        } else {
            scrollX += -(midX - wasX) / density * NOTCH;
            scrollY += (midY - wasY) / density * NOTCH;
            int sx = (int) scrollX, sy = (int) scrollY;
            scrollX -= sx;
            scrollY -= sy;
            if (sx != 0 || sy != 0) out.scroll(sx, sy);
        }
    }

    void move(int id, double x, double y) {
        double[] f = fingers.get(id);
        if (f == null) return;
        double dx = x - f[0], dy = y - f[1];
        f[0] = x;
        f[1] = y;
        if (finger && mode == Mode.DRAG) {
            if (id != lead || rests && Math.hypot(x - x0, y - y0) <= 8 * density) return;
            rests = false;
        }
        if (mode == Mode.PACE) {
            out.pace(dx / 3 / density);
        } else if (mode == Mode.ONE && Math.hypot(x - x0, y - y0) > 8 * density) {
            moved = true;
            if (pad) {
                mode = again ? Mode.DRAG : Mode.HOVER;
                if (again) out.button("left", true);
                push(dx, dy);
            } else if (zoom > 1 && !inside(x0, y0)) {      // the wall around it is taken hold of, not the far screen
                mode = Mode.PAN;
                pan(x - x0, y - y0);
                out.moved();
            } else if (finger) {
                if (inside(x0, y0)) {
                    press();
                    out.point(u(x), v(y));
                } else {
                    mode = Mode.SPENT;
                }
            } else if (catches) {
                take(x, y);
            } else if (again) {
                mode = Mode.DRAG;
                out.point(u(x0), v(y0));
                out.button("left", true);
                out.point(u(x), v(y));
            } else {                                // one finger is the mouse, however near one looks
                mode = Mode.HOVER;
                out.point(u(x), v(y));
            }
        } else if (mode == Mode.PAN) {
            pan(dx, dy);
            out.moved();
        } else if (mode == Mode.DRAG || mode == Mode.HOVER) {
            if (pad) push(dx, dy);
            else out.point(heldU(x), heldV(y));
        }
    }

    private void press() {
        mode = Mode.DRAG;
        out.point(u(x0), v(y0));
        out.button("left", true);
    }

    private void push(double dx, double dy) {
        out.move(dx * PUSH * pace / width(), dy * PUSH * pace / height());
    }

    /**
     * Looked at by a timer: true when the finger has been held still long enough, and the right click went. On a phone's
     * screen the finger went down instead, and stays down for as long as it does here.
     */
    boolean held(long t) {
        if (finger) {
            if (mode != Mode.ONE || t - started < PRESS_MS || !inside(x0, y0)) return false;
            press();
            rests = true;
            return true;
        }
        // A bar or edge under it waits for as long as it likes; two fingers click right there.
        if (pad || catches || mode != Mode.ONE || moved || t - started < HOLD_MS || !inside(x0, y0)) return false;
        mode = Mode.SPENT;
        out.point(u(x0), v(y0));
        click("right");
        return true;
    }

    void up(int id, double x, double y, long t) {
        if (fingers.remove(id) == null) return;
        if (finger && mode == Mode.DRAG && id == lead) {
            if (!rests) out.point(u(x), v(y));
            out.button("left", false);
            rests = false;
            mode = Mode.SPENT;
        }
        if (!fingers.isEmpty()) return;
        boolean quick = !moved && (finger || t - started < TAP_MS);
        if (mode == Mode.DRAG) {
            if (!pad) out.point(heldU(x), heldV(y));
            out.button("left", false);
        } else if (quick && mode == Mode.ONE && (pad || inside(x, y))) {
            if (!pad) out.point(u(x), v(y));
            click("left");
            tapAt = t;
            tapX = x;
            tapY = y;
        } else if (quick && mode == Mode.TWO && !finger) {
            if (!pad) out.point(u(x0), v(y0));
            click("right");
        } else if (mode == Mode.PACE) {
            out.pace(null);
        }
        mode = Mode.NONE;
    }

    private void click(String b) {
        out.button(b, true);
        out.button(b, false);
    }

    /** The gesture was taken away (a pen came near, a call, the screen left): nothing stays held. */
    void cancel() {
        if (mode == Mode.DRAG) out.button("left", false);
        if (mode == Mode.PACE) out.pace(null);
        mode = Mode.NONE;
        rests = false;
        fingers.clear();
    }
}
