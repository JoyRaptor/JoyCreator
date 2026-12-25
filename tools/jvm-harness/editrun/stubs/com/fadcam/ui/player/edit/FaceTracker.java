package com.fadcam.ui.player.edit;

import java.util.List;

/** Harness stand-in: no face model on this computer. */
final class FaceTracker {
    static List<FacePath.Sample> track(android.content.Context c, String in, MediaFacts f, double[] t, java.util.function.IntConsumer p) { throw new UnsupportedOperationException(); }
    static boolean nobody(android.content.Context c, String in, MediaFacts f) { return true; }
    static List<FaceBlur.Frame> boxes(android.content.Context c, String in, MediaFacts f, double[] t, java.util.function.IntConsumer p) { throw new UnsupportedOperationException(); }
}
