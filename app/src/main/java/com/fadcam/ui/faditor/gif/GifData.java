package com.fadcam.ui.faditor.gif;

import java.util.ArrayList;
import java.util.List;

/** A decoded animated GIF: every frame already composed onto the full canvas (ARGB), with its delay. Pure Java. */
public final class GifData {
    public int width, height;
    /** Netscape loop count: 0 = forever, n = n extra plays, -1 = no loop extension (play once). */
    public int loopCount = -1;
    public final List<int[]> frames = new ArrayList<>();
    public final List<Integer> delaysMs = new ArrayList<>();

    public int frameCount() { return frames.size(); }
    public boolean loopsForever() { return loopCount == 0; }
    /** A one-frame GIF is a still picture, not a clip. */
    public boolean isAnimated() { return frames.size() > 1; }
}
