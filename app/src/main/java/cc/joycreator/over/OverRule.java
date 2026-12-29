package cc.joycreator.over;

/** Rules of "Over the picture". Pure Java: {@code tools/jvm-harness/run-overpicture.sh}. */
public final class OverRule {

    /** Where the film draws them, from its top, as parts of its height ({@code GadgetLayerGl}). */
    private static final float FROM = 0.035f, TO = 0.185f;

    private OverRule() {}

    /**
     * Whether a row has a tick box. A phone without the sensor has none to offer, but one that came on with a settings
     * backup from another phone can still be taken off.
     */
    public static boolean box(boolean on, boolean phoneCan) {
        return on || phoneCan;
    }

    /**
     * Whether a touch at x, y lies on them.
     *
     * @param w      the picture's size on the screen; the film stands whole in its middle
     * @param filmW  the film's shape as it is seen on the screen
     * @param turned how far clockwise the film lies turned on the screen: 0, 90, 180 or 270
     */
    public static boolean on(float x, float y, int w, int h, int filmW, int filmH, int turned) {
        if (w <= 0 || h <= 0 || filmW <= 0 || filmH <= 0) return false;
        float fit = Math.min(w / (float) filmW, h / (float) filmH), fw = filmW * fit, fh = filmH * fit;
        float across = (x - (w - fw) / 2f) / fw, down = (y - (h - fh) / 2f) / fh;
        if (across < 0f || across > 1f || down < 0f || down > 1f) return false;
        float fromTop = turned == 90 ? 1f - across : turned == 180 ? 1f - down : turned == 270 ? across : down;
        return fromTop >= FROM && fromTop <= TO;
    }
}
