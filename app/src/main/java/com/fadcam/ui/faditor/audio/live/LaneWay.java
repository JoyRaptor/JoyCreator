package com.fadcam.ui.faditor.audio.live;

/** Which way the preview plays a project's sounds, for each choice of "Preview in step" ({@link LiveLanesSetting}). */
final class LaneWay {
    static final String AUTOMATIC = "auto", ON = "on", OFF = "off";
    /**
     * More pieces of sound than this get the new way by themselves. Note 9 (12-23): with 20 and 21 pieces Android refused
     * nothing, with 76 it refused 181 outputs; Android itself allows an app 40, and the film, pictures in picture and the
     * phone's own sounds want some. Below that the way it was is kept: at dissolves its music is the better one.
     */
    static final int MANY = 16;

    /** The most pieces that get a player each: a talk in 300 pieces ran out of memory on the Note 9 (W1-P014, 12-23). */
    static final int MOST = 40;

    private LaneWay() { }

    /** @param pieces of sound in the project; {@code refused}: Android refused one an output; {@code failed}: the new way did not work here */
    static boolean inStep(String mode, int pieces, boolean refused, boolean failed) {
        if (failed || OFF.equals(mode) && pieces <= MOST) return false;
        return ON.equals(mode) || pieces > MANY || refused;
    }

    /** Which pieces get a player when each has its own: all, or the {@link #MOST} nearest to the playhead. {from, to} each. */
    static boolean[] near(long[][] pieces, long playheadMs) {
        boolean[] out = new boolean[pieces.length];
        Integer[] order = new Integer[pieces.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, java.util.Comparator.comparingLong(i ->
                playheadMs < pieces[i][0] ? pieces[i][0] - playheadMs : Math.max(0, playheadMs - pieces[i][1]) * 2));   // what comes is wanted sooner
        for (int i = 0; i < Math.min(MOST, order.length); i++) out[order[i]] = true;
        return out;
    }
}
