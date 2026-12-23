package com.fadcam.ui.faditor.project;

/**
 * How a row of the relink list says what it is: main clips are 0 and up, sounds -1 and down (as they
 * always were), films on layers and picture layers sit far below the sounds.
 *
 * <p>12-23: "no row is waiting" was -1 too, which is the first sound. Every row below 0 was therefore taken for
 * none: a file picked for a missing sound or a layer was ADDED to the project, and the missing one stayed missing.
 * {@link #NONE} is a number no row has.</p>
 */
public final class RelinkIndex {
    /** No row is waiting for a file. */
    public static final int NONE = Integer.MIN_VALUE;
    private static final int LAYER_FILM = -500_000;
    private static final int IMAGE_LAYER = -1_000_000;

    private RelinkIndex() {}

    public static int ofSound(int position) { return -(position + 1); }

    public static int ofLayerFilm(int position) { return LAYER_FILM - position; }

    public static int ofImageLayer(int position) { return IMAGE_LAYER - position; }

    public static boolean isMainClip(int index) { return index >= 0; }

    public static boolean isSound(int index) { return index < 0 && index > LAYER_FILM; }

    public static boolean isLayerFilm(int index) { return index <= LAYER_FILM && index > IMAGE_LAYER; }

    public static boolean isImageLayer(int index) { return index <= IMAGE_LAYER && index != NONE; }

    public static int imageLayer(int index) { return IMAGE_LAYER - index; }

    /** The row's place among its own kind, from 0; -1 for {@link #NONE}. */
    public static int position(int index) {
        if (index == NONE) return -1;
        if (isMainClip(index)) return index;
        if (isSound(index)) return -(index + 1);
        return isLayerFilm(index) ? LAYER_FILM - index : IMAGE_LAYER - index;
    }
}
