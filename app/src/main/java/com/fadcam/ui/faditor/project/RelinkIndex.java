package com.fadcam.ui.faditor.project;

/**
 * How a row of the relink list says what it is: main clips are 0 and up, sounds -1 and down (as they
 * always were), and picture layers sit far below the sounds.
 */
public final class RelinkIndex {
    private static final int IMAGE_LAYER = -1_000_000;

    private RelinkIndex() {}

    public static int ofImageLayer(int position) { return IMAGE_LAYER - position; }

    public static boolean isImageLayer(int index) { return index <= IMAGE_LAYER; }

    public static int imageLayer(int index) { return IMAGE_LAYER - index; }
}
