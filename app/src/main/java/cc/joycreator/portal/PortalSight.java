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
    static final double MAX_ZOOM = 8, NOTCH = 5;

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
        if (settling) arrive();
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
        if (settling) arrive();
        focus = -1;
        panX = (0.5 - u) * width() - aside();
        panY = (0.5 - v) * height() - cover / 2;
        clamp();
        out.moved();
    }

    /** What is seen of the far screen: left, top, right, bottom, 0 to 1. */
    double[] seen() {
        return new double[]{u(0), v(0), u(viewW), v(viewH - cover)};
    }

    void whole() {
        focus = -1;
        rolling = false;
        zoomV = panXV = panYV = 0;
        settle(1);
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
        return (viewW - width()) / 2 + aside() + panX;
    }

    private double aside() {
        return Math.max(0, viewW - width()) / 2 * lean;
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

    /** To one side of the glass, so that what lies on the other covers nothing: -1 left, 0 the middle, 1 right. */
    void lean(double to, boolean now) {
        if (to == leanTo && !now) return;
        leanTo = to;
        if (!now) return;
        lean = to;
        leanV = 0;
    }

    /** Free room beside the whole picture, both sides together. */
    double beside() {
        return Math.max(0, viewW - picW * Math.min(viewW / picW, viewH / picH));
    }

    void zoomAt(double factor, double x, double y) {
        stopMoving();
        double u = (x - left()) / width(), v = (y - top()) / height();
        zoom = Math.max(1, Math.min(MAX_ZOOM, zoom * factor));
        focus = -1;
        hang(u, v, x, y);
        clamp();
    }

    /** This far place, as a share of the picture, comes to stand under this place of the glass. */
    private void hang(double u, double v, double x, double y) {
        panX = x - u * width() - (viewW - width()) / 2 - aside();
        panY = y - v * height() - (viewH - height()) / 2;
    }

    void pan(double dx, double dy) {
        if (settling) arrive();
        focus = -1;
        panX += dx;
        panY += dy;
        clamp();
    }

    /** Zoomed in, every edge and corner can be brought well into the view, with the wall behind it. */
    private void clamp() {
        if (settling || mode == Mode.PINCH) return;         // it may hang over its edges, and comes back by itself
        panX = within(panX, sides());
        panY = within(panY, heights());
    }

    private double give() {
        return 0.4 * Math.max(0, Math.min(1, (zoom - 1) / 0.25));
    }

    private double[] sides() {
        double rx = Math.max(0, (width() - viewW) / 2) + give() * viewW;
        return new double[]{-rx, rx};
    }

    private double[] heights() {
        double ry = Math.max(0, (height() - viewH) / 2) + give() * viewH, low = -ry;
        if (cover > 0) low -= Math.max(0, (viewH + height()) / 2 - ry - (viewH - cover));
        return new double[]{low, ry};
    }

    private static double within(double v, double[] ends) {
        return Math.max(ends[0], Math.min(ends[1], v));
    }

    // ---------------------------------------------------------------- the spring

    /** How fast the spring is, and how much it swings past: below 1 it swings a little. */
    private static final double QUICK = 21, FIRM = 0.74;
    /** A pinch past the smallest or largest gives way less and less, up to this much of it. */
    private static final double GIVE = 0.3;
    private double lean, leanTo, leanV;
    private boolean settling;
    private double zoomTo, panXTo, panYTo, zoomV, panXV, panYV;
    /** The pinch: what is held under the middle of the fingers, and how large it was when they took it. */
    private double heldPicU, heldPicV, pinchZoom, pinchApart;
    /** The fingers' speed: notches a second for the wheel, a share a second for a pinch. */
    private double wheelX, wheelY, pinchV;
    private boolean rolling;
    private long movedAt;

    /** As far as it gives there: one to one at first, then ever less. */
    private static double soft(double over, double most) {
        return over <= 0 ? 0 : most * (1 - Math.exp(-over / most));
    }

    static double softZoom(double raw) {
        if (raw < 1) return 1 - soft(1 - raw, GIVE);
        if (raw > MAX_ZOOM) return MAX_ZOOM * (1 + soft(raw / MAX_ZOOM - 1, GIVE));
        return raw;
    }

    private double softPan(double v, double[] ends, double most) {
        return v < ends[0] ? ends[0] - soft(ends[0] - v, most) : v > ends[1] ? ends[1] + soft(v - ends[1], most) : v;
    }

    private void stopMoving() {
        settling = rolling = false;
        zoomV = panXV = panYV = 0;
    }

    /** Anything still on its way: {@link #step} is to be called for each picture of the phone. */
    boolean moving() {
        return settling || rolling || lean != leanTo;
    }

    /** All of it where it is going, at once: for who has movement switched off. */
    void arrive() {
        rolling = false;
        lean = leanTo;
        leanV = 0;
        if (settling) {
            zoom = zoomTo;
            panX = panXTo;
            panY = panYTo;
        }
        stopMoving();
        clamp();
        out.moved();
    }

    private void settle(double to) {
        double was = zoom, x = panX, y = panY;
        zoomTo = Math.max(1, Math.min(MAX_ZOOM, to));
        // A hair from whole is meant as whole.
        if (zoomTo < 1.05) zoomTo = 1;
        zoom = zoomTo;
        if (was != zoomTo && zoomTo > 1) hang(heldPicU, heldPicV, midX, midY);
        panXTo = within(panX, sides());
        panYTo = within(panY, heights());
        zoom = was;
        panX = x;
        panY = y;
        settling = true;
    }

    /** {@code seconds} have gone by. */
    void step(double seconds) {
        double left = Math.min(0.05, seconds);
        boolean was = moving();
        while (left > 0) {
            double d = Math.min(0.004, left), k = QUICK * QUICK, c = 2 * FIRM * QUICK;
            left -= d;
            if (settling) {
                zoomV += (k * (zoomTo - zoom) - c * zoomV) * d;
                zoom += zoomV * d;
                panXV += (k * (panXTo - panX) - c * panXV) * d;
                panX += panXV * d;
                panYV += (k * (panYTo - panY) - c * panYV) * d;
                panY += panYV * d;
            }
            if (lean != leanTo) {
                leanV += (k * (leanTo - lean) - c * leanV) * d;
                lean += leanV * d;
            }
        }
        if (Math.abs(lean - leanTo) < 0.002 && Math.abs(leanV) < 0.02) lean = leanTo;
        if (settling && Math.abs(zoom - zoomTo) < 0.0005 && Math.abs(zoomV) < 0.01 && Math.hypot(panX - panXTo, panY - panYTo) < 0.4
                && Math.hypot(panXV, panYV) < 8) {
            zoom = zoomTo;
            panX = panXTo;
            panY = panYTo;
            stopMoving();
        }
        if (rolling) {
            wheel(wheelX * seconds, wheelY * seconds);
            double slower = Math.exp(-seconds / 0.22);
            wheelX *= slower;
            wheelY *= slower;
            if (Math.hypot(wheelX, wheelY) < 120 * ROLL / 4) rolling = false;
        }
        if (was) out.moved();
    }

    private void wheel(double dx, double dy) {
        scrollX += dx;
        scrollY += dy;
        int sx = (int) scrollX, sy = (int) scrollY;
        scrollX -= sx;
        scrollY -= sy;
        if (sx != 0 || sy != 0) out.scroll(sx, sy);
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

    /** So far apart or along that it is meant; once they differ this much, it is what there is more of. */
    private static final double SPREAD = 12, SLIDE = 9;
    /** Notches a second, in turns of the wheel, from which on it rolls on after the fingers have left. */
    private static final double ROLL = 9;
    /** What the fingers did just now, older movement fading: how far apart, and which way along. */
    private double lateApart, lateX, lateY;
    /** 1: only up and down, 2: only sideways, 0: both. */
    private int along;

    private void takePicture() {
        settling = false;
        zoomV = panXV = panYV = pinchV = 0;
        mode = Mode.PINCH;
        moved = true;
        focus = -1;
        heldPicU = (midX - left()) / width();
        heldPicV = (midY - top()) / height();
        pinchZoom = zoom;
        pinchApart = Math.max(apart, 24 * density);
        lateApart = lateX = lateY = 0;
    }

    private void startWheel() {
        mode = Mode.SCROLL;
        moved = true;
        scrollX = scrollY = wheelX = wheelY = 0;
        lateApart = 0;
        double dx = Math.abs(midX - x0), dy = Math.abs(midY - y0);
        along = dy >= 1.6 * dx ? 1 : dx >= 1.6 * dy ? 2 : 0;
        if (!pad) out.point(u(midX), v(midY));      // the wheel turns where the fingers are
    }

    /** All fingers were lifted from two, or one of them: the picture goes where it belongs, a wheel rolls on. */
    private void letTwo(long t) {
        if (mode == Mode.PINCH) {
            boolean swung = t - movedAt < 60;
            zoomV = swung ? Math.max(-4, Math.min(4, pinchV * zoom)) : 0;
            settle(zoom + (zoom > 1 ? zoomV * 0.05 : 0));
            pinchV = 0;
            out.moved();
        } else if (mode == Mode.SCROLL) {
            rolling = t - movedAt < 50 && Math.hypot(wheelX, wheelY) > 120 * ROLL;
            if (rolling) out.moved();
        }
    }

    void down(int id, double x, double y, long t) {
        rolling = false;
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
            lateApart = lateX = lateY = 0;
            movedAt = t;
        } else if (fingers.size() == 2 && mode == Mode.PINCH) {     // one was lifted and is back: it goes on from here
            measure();
            takePicture();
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

    /**
     * Call when all of one event's fingers have been moved. Two fingers are at first neither: what they do more of, go apart
     * or go along, says which it is. That may change under way, without lifting them.
     */
    void moveDone() {
        moveDone(movedAt + 16);
    }

    void moveDone(long t) {
        if (fingers.size() < 2 || mode != Mode.TWO && mode != Mode.PINCH && mode != Mode.SCROLL) return;
        double was = apart, wasX = midX, wasY = midY;
        measure();
        double seconds = Math.max(1, t - movedAt) / 1000.0;
        movedAt = t;
        lateApart = .8 * lateApart + apart - was;
        lateX = .8 * lateX + midX - wasX;
        lateY = .8 * lateY + midY - wasY;
        double late = Math.hypot(lateX, lateY);
        if (mode == Mode.TWO) {
            double spread = Math.abs(apart - apart0), slide = Math.hypot(midX - x0, midY - y0);
            if (finger ? spread > SPREAD * density || slide > SLIDE * density : spread > SPREAD * density && spread > 1.1 * slide) takePicture();
            else if (slide > SLIDE * density && slide > 1.25 * spread) startWheel();
            return;
        }
        if (mode == Mode.SCROLL && Math.abs(lateApart) > 14 * density && Math.abs(lateApart) > 2.2 * late) {
            takePicture();
            return;
        }
        // The whole picture is seen, and the fingers only go along: there is nothing to move here, so it is the wheel.
        if (mode == Mode.PINCH && !finger && zoom > 0.85 && zoom < 1.05 && late > 14 * density && late > 3 * Math.abs(lateApart)) {
            x0 = wasX;
            y0 = wasY;
            settle(1);
            startWheel();
            out.moved();
            return;
        }
        if (mode == Mode.PINCH) {
            double before = zoom;
            zoom = softZoom(pinchZoom * Math.max(apart, 12 * density) / pinchApart);
            hang(heldPicU, heldPicV, midX, midY);
            panX = softPan(panX, sides(), 0.12 * viewW);
            panY = softPan(panY, heights(), 0.12 * viewH);
            pinchV = .6 * pinchV + .4 * (zoom / before - 1) / seconds;
            out.moved();
        } else {
            double dx = along == 1 ? 0 : -(midX - wasX) / density * NOTCH, dy = along == 2 ? 0 : (midY - wasY) / density * NOTCH;
            // Well off its way: he means both after all.
            if (along != 0 && late > 20 * density && Math.abs(along == 1 ? lateX : lateY) > Math.abs(along == 1 ? lateY : lateX)) along = 0;
            wheelX = .6 * wheelX + .4 * dx / seconds;
            wheelY = .6 * wheelY + .4 * dy / seconds;
            wheel(dx, dy);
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
        if (!fingers.containsKey(id)) return;
        if (fingers.size() == 2) letTwo(t);
        fingers.remove(id);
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
        boolean held = mode == Mode.PINCH;
        mode = Mode.NONE;
        rests = false;
        fingers.clear();
        rolling = false;
        if (held && !settling) {
            settle(zoom);
            out.moved();
        }
    }
}
