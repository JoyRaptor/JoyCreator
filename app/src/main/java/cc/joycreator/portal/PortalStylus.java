package cc.joycreator.portal;

import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** A pen point as the engine takes it (portal/crates/engine/README.md, "Pen"). No Android: tested on the PC. */
final class PortalStylus {

    static final int TOUCHING = 1, SIDE = 2, SECOND = 4, ERASER = 8, TILT_KNOWN = 16, THIRD = 64, FOURTH = 128;

    private PortalStylus() { }

    /**
     * Android gives the pen's lean from upright (radians) and the way its tip points (0 up the glass, clockwise).
     * The engine wants degrees of lean to the right and towards the person: the lean is of the pen's body, which
     * goes the other way from its tip.
     *
     * Android made its two numbers from the pen's own two leans x and y (source.android.com, "Touch devices"):
     * pointing = atan2(-sin x, sin y), lean = acos(cos x * cos y). This is that, backwards, so x and y come out as the
     * pen said them. With the pen upright the direction means nothing, and here it then changes nothing.
     */
    static double[] tilt(double lean, double pointing) {
        double u = Math.pow(Math.sin(lean), 2), s = Math.sin(pointing), c = Math.cos(pointing), q = s * s * c * c;
        double k = Math.sqrt(q < 1e-9 ? u : (1 - Math.sqrt(Math.max(0, 1 - 4 * q * u))) / (2 * q));
        return new double[]{angle(-s * k), angle(c * k)};
    }

    private static double angle(double sine) {
        return Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, sine))));
    }

    /** The engine's button and end flags from what Android says. Older ones say 2 and 4 where newer say 32 and 64. */
    static int buttons(int state, boolean eraser) {
        return ((state & (32 | 2)) != 0 ? SIDE : 0) | ((state & (64 | 4)) != 0 ? SECOND : 0)
                | ((state & 8) != 0 ? THIRD : 0) | ((state & 16) != 0 ? FOURTH : 0) | (eraser ? ERASER : 0);
    }

    /**
     * Takes the shiver out of the lean. Only the lean: place and pressure go as they came. A small change is evened
     * out over about 20 ms, a real turn of the hand goes through at once.
     */
    static final class Steady {
        private static final double OVER_US = 20_000, SMALL = 1.5, REAL = 5;
        private double x, y;
        private long at = -1;

        double[] next(double[] tilt, long micros) {
            double far = Math.hypot(tilt[0] - x, tilt[1] - y), dt = micros - at;
            if (at < 0 || dt < 0 || dt > 100_000 || far >= REAL) {
                x = tilt[0];
                y = tilt[1];
            } else {
                double over = OVER_US * Math.min(1, (REAL - far) / (REAL - SMALL)), part = dt / (dt + over);
                x += (tilt[0] - x) * part;
                y += (tilt[1] - y) * part;
            }
            at = micros;
            return new double[]{x, y};
        }

        void reset() {
            at = -1;
        }
    }

    /**
     * Points on their way to the engine. While the sending lane is busy they gather in one command, so nothing is
     * dropped and nothing waits in a row of small ones.
     */
    static final class Lane {
        private static final class Batch {
            final String head;
            final StringBuilder points = new StringBuilder();

            Batch(String head) {
                this.head = head;
            }
        }

        private final Executor lane;
        private final Consumer<String> carry;
        private Batch open;

        Lane(Executor lane, Consumer<String> carry) {
            this.lane = lane;
            this.carry = carry;
        }

        synchronized void add(String head, CharSequence points) {
            if (open != null && open.head.equals(head) && open.points.length() < 20_000) {
                open.points.append(',').append(points);
                return;
            }
            Batch b = new Batch(head);
            b.points.append(points);
            open = b;
            lane.execute(() -> {
                String command;
                synchronized (this) {
                    if (open == b) open = null;
                    command = head + b.points + "]}}";
                }
                carry.accept(command);
            });
        }

        /** Something else goes on the lane now: later points come after it. */
        synchronized void seal() {
            open = null;
        }
    }

    /** One point: {@code [t_us,x,y,pressure,tilt_x,tilt_y,twist,flags]}. */
    static void point(StringBuilder to, long micros, double u, double v, double pressure, double[] tilt, int flags) {
        if (to.length() > 0) to.append(',');
        boolean touching = (flags & TOUCHING) != 0;
        to.append(String.format(Locale.ROOT, "[%d,%.6f,%.6f,%.5f,%.2f,%.2f,0,%d]", micros, u, v,
                touching ? Math.max(0, Math.min(1, pressure)) : 0.0,
                tilt == null ? 0.0 : tilt[0], tilt == null ? 0.0 : tilt[1],
                tilt == null ? flags & ~TILT_KNOWN : flags | TILT_KNOWN));
    }

    /** The command up to its points; {@code pen} is what {@link #about} gave. */
    static String head(String to, int screen, String pen) {
        return "{\"cmd\":\"pen\",\"args\":{\"to\":\"" + to + "\",\"screen\":" + screen + ",\"pen\":" + pen + ",\"pts\":[";
    }

    /** Which pen this is, as far as Android can tell: one kind of glass and pen, not one single pen. */
    static String about(int vendor, int product, String name, boolean tilt, boolean pressure, boolean hover) {
        String clean = name.replaceAll("[\"\\\\\\p{Cntrl}]", " ").trim();
        return "{\"id\":\"" + vendor + ":" + product + ":" + clean + "\",\"name\":\"" + clean + "\",\"tilt\":" + tilt
                + ",\"pressure\":" + pressure + (hover ? ",\"hover\":true}" : "}");
    }

    /** The far side says it takes no pen from this device; anything else (a lost link) is not that. */
    static boolean cannotDraw(String why) {
        return why.contains("does not let this one draw") || why.contains("cannot do that");
    }

    static String leave(String to) {
        return "{\"cmd\":\"pen\",\"args\":{\"to\":\"" + to + "\",\"leave\":true}}";
    }
}
