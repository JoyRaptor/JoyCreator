package com.fadcam.media;

/**
 * How a camera's picture is laid into the film: level, never squashed, the middle cut out when the shapes differ. A camera
 * hands over its picture as the phone is held in its usual way (a phone upright, most tablets on their side); a film the
 * other way up needs the picture turned by how the phone is held now. Plain Java, matrices column-major as GL has them.
 */
public final class FilmTurn {
    private FilmTurn() {}

    /**
     * The quarter turn to use. A sideways film follows the hand, and so does any film of a camera that sits sideways in
     * the phone. An upright film of an upright phone stays as the phone is, however it is held.
     */
    static int turn(boolean cameraWide, boolean filmWide, int hold) {
        return filmWide || cameraWide ? hold : 0;
    }

    /**
     * How far clockwise the live picture is turned on the screen, so that the person holding the phone sees the film
     * level: the hold, less what the screen has turned itself. A film that does not follow the hand is shown as it is.
     */
    public static int shown(boolean cameraWide, boolean filmWide, int hold, int screen) {
        return filmWide || cameraWide ? (hold - screen + 360) % 360 : 0;
    }

    /** The width over the height of the camera's whole picture, held level as this film has it. */
    public static float level(float cameraRatio, boolean cameraWide, float filmRatio, int hold) {
        boolean wide = cameraWide != (turn(cameraWide, filmRatio > 1f, hold) % 180 == 90);
        return wide ? cameraRatio : 1f / cameraRatio;
    }

    /**
     * {across, down}: how much of the camera's picture, held level, is in the film (1 is all of it).
     *
     * @param cameraRatio the camera picture's long side over its short side
     * @param cameraWide  it is wide when the phone is held in its usual way
     * @param filmRatio   the film's width over its height, as watched
     * @param hold        how the phone is turned: 0, 90 (its top to the left), 180 or 270 (its top to the right)
     */
    public static float[] keeps(float cameraRatio, boolean cameraWide, float filmRatio, int hold) {
        float level = level(cameraRatio, cameraWide, filmRatio, hold);
        return filmRatio > level ? new float[]{1f, level / filmRatio} : new float[]{filmRatio / level, 1f};
    }

    /**
     * From a place in the film to the place in the camera's picture that is seen there, both 0..1 from the lower left.
     *
     * @param asOthersSee the picture is a front camera's, not mirrored: its left is the phone's right
     */
    public static float[] matrix(float cameraRatio, boolean cameraWide, float filmRatio, int hold, boolean asOthersSee) {
        return matrix(cameraRatio, cameraWide, filmRatio, hold, asOthersSee, false);
    }

    /** @param all the camera's whole picture, held as this film has it, and not only the part that is filmed */
    public static float[] matrix(float cameraRatio, boolean cameraWide, float filmRatio, int hold, boolean asOthersSee, boolean all) {
        float[] k = all ? new float[]{1f, 1f} : keeps(cameraRatio, cameraWide, filmRatio, hold);
        int r = turn(cameraWide, filmRatio > 1f, hold);
        if (asOthersSee) r = (360 - r) % 360;
        // The middle part, about the centre; then the turn, about the centre.
        float a, b, c, d;                       // x = a*u + b*v, y = c*u + d*v
        switch (r) {
            case 90: a = 0; b = 1; c = -1; d = 0; break;
            case 180: a = -1; b = 0; c = 0; d = -1; break;
            case 270: a = 0; b = -1; c = 1; d = 0; break;
            default: a = 1; b = 0; c = 0; d = 1; break;
        }
        a *= k[0];
        c *= k[0];
        b *= k[1];
        d *= k[1];
        return new float[]{
                a, c, 0f, 0f,
                b, d, 0f, 0f,
                0f, 0f, 1f, 0f,
                0.5f - (a + b) / 2f, 0.5f - (c + d) / 2f, 0f, 1f};
    }

    /** Whether a camera's own transform mirrors its picture (a front camera's does on most phones). */
    public static boolean mirrors(float[] transform) {
        return transform[0] * transform[5] - transform[4] * transform[1] > 0f;
    }

    /**
     * The hold for a reading of the phone's own tilt sense (degrees clockwise from upright, below 0 when it lies flat),
     * or {@code was} while it is between two.
     */
    public static int hold(int clockwise, int was) {
        if (clockwise < 0) return was;
        int quarter = Math.round(clockwise / 90f) * 90;
        if (Math.abs(clockwise - quarter) > 30) return was;
        return (360 - quarter % 360) % 360;
    }

    /** The turn a player gives a file made of the camera's raw picture, so that it is seen level. */
    public static int hint(int sensorTurn, boolean front, int hold) {
        return (sensorTurn + (front ? hold : 360 - hold)) % 360;
    }
}
