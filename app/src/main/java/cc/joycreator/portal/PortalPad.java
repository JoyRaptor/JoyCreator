package cc.joycreator.portal;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * The typing screen's touchpad, without Android (the same rules as portal/ui/control.js): one finger moves, a tap
 * clicks, two fingers scroll, a two-finger tap right-clicks, tap then press and move drags, three fingers slid sideways
 * set how fast it is. Places are in dp.
 */
final class PortalPad {

    private static final double SPEED = 1.6, NOTCH = 5, SLOP = 8;
    private static final long TAP_MS = 260, AGAIN_MS = 300;

    /** What the fingers mean. */
    interface Out {
        void move(double dx, double dy);

        void scroll(int dx, int dy);

        void button(String name, boolean down);

        /** Three fingers slide sideways: faster to the right. Null when they are gone. */
        default void pace(@androidx.annotation.Nullable Double dx) { }
    }

    /** How fast, times the usual. */
    double pace = 1;

    private static final class Finger {
        double x, y;
        final double x0, y0;

        Finger(double x, double y) {
            this.x = x0 = x;
            this.y = y0 = y;
        }
    }

    private enum Drag { NO, READY, YES }

    private final Out out;
    private final Map<Integer, Finger> fingers = new HashMap<>();
    private int most;
    private boolean moved;
    private long started, lastTap = -1_000_000;
    private double lastX, lastY;
    private Drag drag = Drag.NO;

    PortalPad(Out out) {
        this.out = out;
    }

    void down(int id, double x, double y, long t) {
        if (fingers.isEmpty()) {
            started = t;
            moved = false;
            most = 0;
            drag = t - lastTap < AGAIN_MS && Math.hypot(x - lastX, y - lastY) < 40 ? Drag.READY : Drag.NO;
        }
        fingers.put(id, new Finger(x, y));
        most = Math.max(most, fingers.size());
        if (fingers.size() > 1 && drag == Drag.READY) drag = Drag.NO;
    }

    void move(int id, double x, double y) {
        Finger f = fingers.get(id);
        if (f == null) return;
        double dx = x - f.x, dy = y - f.y;
        f.x = x;
        f.y = y;
        if (!moved) {
            if (Math.hypot(x - f.x0, y - f.y0) < SLOP) return;
            moved = true;
            if (drag == Drag.READY) {
                out.button("left", true);
                drag = Drag.YES;
            }
            return;                                  // the slop itself moves nothing
        }
        if (most == 1) {
            out.move(dx * SPEED * pace, dy * SPEED * pace);
        } else if (most == 2) {
            // Fingers up shows what is further down, as on the phone.
            int sx = (int) Math.round(-dx * NOTCH / fingers.size()), sy = (int) Math.round(dy * NOTCH / fingers.size());
            if (sx != 0 || sy != 0) out.scroll(sx, sy);
        } else if (most == 3) {
            out.pace(dx / 3);
        }
    }

    void up(int id, double x, double y, long t) {
        if (fingers.remove(id) == null || !fingers.isEmpty()) return;
        boolean quick = !moved && t - started < TAP_MS;
        if (drag == Drag.YES) {
            out.button("left", false);
        } else if (quick && most == 1) {
            click("left");
            lastTap = t;
            lastX = x;
            lastY = y;
        } else if (quick && most == 2) {
            click("right");
        }
        if (moved && most == 3) out.pace(null);
        drag = Drag.NO;
        most = 0;
    }

    private void click(String b) {
        out.button(b, true);
        out.button(b, false);
    }

    /** Leaving the screen or a gesture taken away: whatever is held comes up. */
    void cancel() {
        if (drag == Drag.YES) out.button("left", false);
        if (moved && most == 3 && !fingers.isEmpty()) out.pace(null);
        drag = Drag.NO;
        fingers.clear();
        most = 0;
    }

    /**
     * What waits for the computer. Movement is merged while it waits, never stacked up; clicks are never dropped
     * or reordered. {@link #seal} keeps what is added later behind whatever the caller queues on the same lane.
     */
    static final class Queue implements Out {
        /** One thing to carry: "move", "scroll", "to" (a place, in dx and dy, on a screen) or "button". */
        static final class Event {
            final String t;
            double dx, dy;
            String button;
            int screen;
            boolean down;

            Event(String t) {
                this.t = t;
            }
        }

        private final Executor lane;
        private final java.util.function.Consumer<Event> carry;
        private ArrayDeque<Event> batch;

        Queue(Executor lane, java.util.function.Consumer<Event> carry) {
            this.lane = lane;
            this.carry = carry;
        }

        @Override public void move(double dx, double dy) {
            add("move", dx, dy);
        }

        @Override public void scroll(int dx, int dy) {
            add("scroll", dx, dy);
        }

        @Override public synchronized void button(String name, boolean down) {
            Event e = new Event("button");
            e.button = name;
            e.down = down;
            batch().add(e);
        }

        private synchronized void add(String t, double dx, double dy) {
            Event last = batch == null ? null : batch.peekLast();
            if (last == null || !last.t.equals(t)) {
                last = new Event(t);
                batch().add(last);
            }
            last.dx += dx;
            last.dy += dy;
        }

        /** Only the newest place matters, until something else happens there. */
        synchronized void point(int screen, double u, double v) {
            Event last = batch == null ? null : batch.peekLast();
            if (last == null || !last.t.equals("to") || last.screen != screen) {
                last = new Event("to");
                last.screen = screen;
                batch().add(last);
            }
            last.dx = u;
            last.dy = v;
        }

        synchronized void seal() {
            batch = null;
        }

        private ArrayDeque<Event> batch() {
            if (batch == null) {
                final ArrayDeque<Event> mine = new ArrayDeque<>();
                batch = mine;
                lane.execute(() -> drain(mine));
            }
            return batch;
        }

        private void drain(ArrayDeque<Event> mine) {
            for (;;) {
                Event e;
                synchronized (this) {
                    e = mine.poll();
                    if (e == null) {
                        if (batch == mine) batch = null;
                        return;
                    }
                }
                carry.accept(e);
            }
        }
    }
}
