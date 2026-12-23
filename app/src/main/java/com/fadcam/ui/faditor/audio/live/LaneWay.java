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

    private LaneWay() { }

    /** @param pieces of sound in the project; {@code refused}: Android refused one an output; {@code failed}: the new way did not work here */
    static boolean inStep(String mode, int pieces, boolean refused, boolean failed) {
        if (failed || OFF.equals(mode)) return false;
        return ON.equals(mode) || pieces > MANY || refused;
    }
}
