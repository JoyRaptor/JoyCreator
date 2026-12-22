package com.fadcam.ui.player.edit;

import java.util.Locale;

/**
 * PTK-15 a MusicScape look over a video: the look is drawn frame by frame and laid on as light ("screen"), so its
 * black is see-through and the video stays visible under it. Pure: sizes and the FFmpeg graph.
 */
public final class LookOver {

    /** Glows are soft: drawn this big at most (longer side), then stretched. A phone reads each picture back from its GPU. */
    private static final int LONGEST = 960;

    private LookOver() {}

    /** {width, height} to draw the look at for a w x h video. */
    public static int[] size(int w, int h) {
        double s = Math.min(1, LONGEST / (double) Math.max(w, h));
        return new int[]{FrameMath.even(w * s), FrameMath.even(h * s)};
    }

    /** Pictures of the look a second. */
    public static double fps(double videoFps) { return videoFps < 1 ? 30 : Math.min(30, videoFps); }

    /** Input 0 the video, input 1 the look's pictures; {@code strength} 0..1. Ends in [v]. */
    public static String filter(int w, int h, double strength) {
        double s = Math.max(0, Math.min(1, strength));
        return String.format(Locale.ROOT, "[1:v]scale=%d:%d,format=gbrp,lutrgb=r=val*%.3f:g=val*%.3f:b=val*%.3f[look];"
                + "[0:v:0]scale=%d:%d,format=gbrp[pic];[pic][look]blend=all_mode=screen[v]", w, h, s, s, s, w, h);
    }
}
