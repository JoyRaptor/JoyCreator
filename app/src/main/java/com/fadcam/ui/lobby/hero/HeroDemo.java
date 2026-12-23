package com.fadcam.ui.lobby.hero;

/**
 * LOB-DEMO (owner, 12-23): "if something doesn't have an example, then it's going to have a demo video playing in there
 * on a loop in the background for that particular room." The rules, in plain Java so they are tested off the phone.
 *
 * <p><b>To add a room's clip:</b> put one file in {@code app/src/main/assets/lobby_demos/}, named as {@link #fileFor}
 * says. Nothing else changes. {@code tools/lobby-demos/make_clip.py} makes that file from any video;
 * {@code tools/check_lobby_demos.py} refuses one that breaks the numbers below; the words for people are in
 * {@code tasks/lobby-demos/README.md}.</p>
 */
public final class HeroDemo {

    /** The folder in the app's assets. */
    public static final String DIR = "lobby_demos";

    // What a clip must be. tools/check_lobby_demos.py reads these numbers from this file.
    public static final int CLIP_W = 1280;
    public static final int CLIP_H = 720;
    public static final int CLIP_MIN_MS = 4000;
    public static final int CLIP_MAX_MS = 10000;
    /** One clip, in bytes: 1.5 MB. */
    public static final int CLIP_MAX_BYTES = 1572864;
    /** All of them together, in bytes: 8 MB. */
    public static final int ALL_MAX_BYTES = 8388608;

    /** The rooms, by the name their file carries. */
    public enum Room { STUDIO, CAPTURE, SPRITELAB, AVATAR, MUSICSCAPE, JOYBRUSH, TITLESCREEN }

    private HeroDemo() {}

    /** "studio.mp4", "joybrush.mp4"... */
    public static String fileFor(Room r) {
        return r.name().toLowerCase(java.util.Locale.ROOT) + ".mp4";
    }

    /**
     * Whether a room's box plays its demo.
     *
     * @param read        the person's own work in this room has been looked for (before that, a demo could flash up and go)
     * @param own         there is something of theirs
     * @param liveExample the room shows a live example of its own
     * @param folderAway  their folder can't be reached: what is missing is not gone, so nothing stands in for it
     * @param hasClip     the room's file is there
     */
    public static boolean shows(boolean read, boolean own, boolean liveExample, boolean folderAway, boolean hasClip) {
        return read && !own && !liveExample && !folderAway && hasClip;
    }

    /** Whether examples in the box move, or rest on their first picture. */
    public static boolean moves(HeroPick.Mode mode, boolean animationsOff, boolean batterySaver) {
        return mode != HeroPick.Mode.STILL && !animationsOff && !batterySaver;
    }

    // ---- the words over it ---------------------------------------------------------------------------

    /** How dark the band behind the words is (0 to 255): enough for {@link #WORDS_CONTRAST} over a pure white picture. */
    public static final int BAND_ALPHA = 0xB0;
    /** What small text needs to be read by everyone (WCAG AA). */
    public static final double WORDS_CONTRAST = 4.5;

    /** The contrast between {@code ink} and {@code picture} seen through {@code ground} at {@code alpha} (0 to 255). */
    public static double contrast(int ink, int ground, int alpha, int picture) {
        double l1 = light(ink, ink, 1), l2 = light(ground, picture, alpha / 255.0);
        return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
    }

    private static double light(int over, int under, double a) {
        double sum = 0;
        int[] shift = {16, 8, 0};
        double[] weight = {0.2126, 0.7152, 0.0722};
        for (int i = 0; i < 3; i++) {
            double v = (a * ((over >> shift[i]) & 255) + (1 - a) * ((under >> shift[i]) & 255)) / 255.0;
            sum += weight[i] * (v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
        }
        return sum;
    }
}
