package com.fadcam.ui.faditor.compositor;

/** Harness-only door into the package-private {@link PreviewWorkSize} (PreviewWorkSizeTest). */
public final class PreviewWorkSizeProbe {
    private PreviewWorkSizeProbe() {}

    public static int[] choose(int vw, int vh, int surfaceW, int surfaceH, boolean playing,
                               boolean shutterPlaying, boolean exact) {
        return PreviewWorkSize.choose(vw, vh, surfaceW, surfaceH, playing, shutterPlaying, exact);
    }
}
