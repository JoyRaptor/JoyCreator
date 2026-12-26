package cc.joycreator.portal;

import java.util.Locale;

/** A pen point as the engine takes it (portal/crates/engine/README.md, "Pen"). No Android: tested on the PC. */
final class PortalStylus {

    static final int TOUCHING = 1, SIDE = 2, SECOND = 4, ERASER = 8, TILT_KNOWN = 16;

    private PortalStylus() { }

    /**
     * Android gives the pen's lean from upright (radians) and the way its tip points (0 up the glass, clockwise).
     * The engine wants degrees of lean to the right and towards the person: the lean is of the pen's body, which
     * goes the other way from its tip.
     */
    static double[] tilt(double lean, double pointing) {
        double up = Math.cos(lean);
        double right = -Math.sin(pointing) * Math.sin(lean), near = Math.cos(pointing) * Math.sin(lean);
        return new double[]{Math.toDegrees(Math.atan2(right, up)), Math.toDegrees(Math.atan2(near, up))};
    }

    /** One point: {@code [t_us,x,y,pressure,tilt_x,tilt_y,twist,flags]}. */
    static void point(StringBuilder to, long micros, double u, double v, double pressure, double[] tilt, int flags) {
        if (to.length() > 0) to.append(',');
        boolean touching = (flags & TOUCHING) != 0;
        to.append(String.format(Locale.ROOT, "[%d,%.5f,%.5f,%.4f,%.2f,%.2f,0,%d]", micros, u, v,
                touching ? Math.max(0, Math.min(1, pressure)) : 0.0,
                tilt == null ? 0.0 : tilt[0], tilt == null ? 0.0 : tilt[1],
                tilt == null ? flags & ~TILT_KNOWN : flags | TILT_KNOWN));
    }

    static String command(String to, int screen, CharSequence points) {
        return "{\"cmd\":\"pen\",\"args\":{\"to\":\"" + to + "\",\"screen\":" + screen + ",\"pts\":[" + points + "]}}";
    }

    /** The far side says it takes no pen from this device; anything else (a lost link) is not that. */
    static boolean cannotDraw(String why) {
        return why.contains("does not let this one draw") || why.contains("cannot do that");
    }

    static String leave(String to) {
        return "{\"cmd\":\"pen\",\"args\":{\"to\":\"" + to + "\",\"leave\":true}}";
    }
}
