package com.fadcam.ui.faditor.audio.live;

/** Lets MixSoundTest ask the editor how it folds a sound to stereo. */
public final class OneFormatPeek {
    public static androidx.media3.common.audio.ChannelMixingMatrix toStereo(int in) { return OneFormat.toStereo(in); }
}
