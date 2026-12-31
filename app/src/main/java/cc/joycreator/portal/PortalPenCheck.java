package cc.joycreator.portal;

import java.util.Arrays;

/**
 * Tells a fault of the glass from a fault of the pen. A crack stays in its place: the lean shivers, or the pen is lost
 * while it presses, always in the same patches. A pen that shivers does so everywhere. No Android: tested on the PC.
 */
final class PortalPenCheck {

    static final int ACROSS = 6, DOWN = 12;
    /** Points a patch needs, and patches a verdict needs. */
    private static final int POINTS = 20, PATCHES = 12;
    /** Degrees of shiver from one point to the next that are too many. */
    private static final double MUCH = 1.5;

    enum Verdict { MORE, FINE, GLASS, PEN }

    private final int[] points = new int[ACROSS * DOWN], lost = new int[ACROSS * DOWN];
    private final double[] shiver = new double[ACROSS * DOWN];
    private double[] one, two;
    private double pressed;
    private int at;
    private long time;

    /** A touching point: its place on the glass from 0 to 1, its lean across and down in degrees, 0 to 1 pressure. */
    double touch(double x, double y, double[] lean, double pressure, long ms) {
        if (ms - time > 100) one = two = null;
        time = ms;
        at = cell(x, y);
        pressed = pressure;
        points[at]++;
        // How far the lean is from going on as it went: an even turn of the hand is no shiver.
        double off = two == null ? 0 : Math.hypot(lean[0] - 2 * one[0] + two[0], lean[1] - 2 * one[1] + two[1]);
        shiver[at] += off;
        two = one;
        one = lean;
        return off;
    }

    /** The pen is off the glass. A hand lets the pressure go first; a pen that was pressing was lost. */
    void lift() {
        if (one != null && pressed > 0.3) lost[at]++;
        one = two = null;
    }

    static int cell(double x, double y) {
        int c = (int) Math.max(0, Math.min(ACROSS - 1, x * ACROSS)), r = (int) Math.max(0, Math.min(DOWN - 1, y * DOWN));
        return r * ACROSS + c;
    }

    double shiver(int cell) {
        return points[cell] < POINTS ? 0 : shiver[cell] / points[cell];
    }

    boolean known(int cell) {
        return points[cell] >= POINTS;
    }

    private double middle() {
        double[] all = java.util.stream.IntStream.range(0, points.length).filter(this::known)
                .mapToDouble(this::shiver).sorted().toArray();
        return all.length == 0 ? 0 : all[all.length / 2];
    }

    boolean bad(int cell) {
        return lost[cell] >= 2 || known(cell) && shiver(cell) > Math.max(MUCH, 3 * middle());
    }

    Verdict verdict() {
        if (Arrays.stream(points).filter(n -> n >= POINTS).count() < PATCHES) return Verdict.MORE;
        if (middle() > MUCH) return Verdict.PEN;
        for (int i = 0; i < points.length; i++) if (bad(i)) return Verdict.GLASS;
        return Verdict.FINE;
    }

    void clear() {
        Arrays.fill(points, 0);
        Arrays.fill(lost, 0);
        Arrays.fill(shiver, 0);
        one = two = null;
    }
}
