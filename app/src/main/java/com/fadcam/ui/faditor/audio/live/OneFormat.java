package com.fadcam.ui.faditor.audio.live;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.ChannelMixingAudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.common.util.UnstableApi;

/**
 * AUD-live: last in the film player's sound, whatever its clips hold comes out as 48 kHz stereo. Clips of different phones
 * have different sound, and at each change the output was played empty and opened anew: a film cut from two kinds of clip fell
 * 0.19 s behind at every cut (Note 9, 12-23).
 */
@OptIn(markerClass = UnstableApi.class)
public final class OneFormat {
    private OneFormat() {}

    @NonNull
    public static AudioProcessor[] after(@NonNull AudioProcessor... chain) {
        ChannelMixingAudioProcessor stereo = new ChannelMixingAudioProcessor();
        for (int in = 1; in <= 8; in++) stereo.putChannelMixingMatrix(toStereo(in));
        AudioProcessor rate = new com.fadcam.ui.faditor.export.ResamplingAudioProcessor(LaneMixer.RATE, LaneMixer.RATE);   // from whatever rate comes in, as the export does it
        AudioProcessor[] all = java.util.Arrays.copyOf(chain, chain.length + 2);
        all[chain.length] = stereo;
        all[chain.length + 1] = rate;
        return all;
    }

    /** As the export mixes down (Media3's own table puts the voice of a 5.1 film on the left only, see StereoDownmix). */
    static ChannelMixingMatrix toStereo(int in) {
        if (in <= 2) return ChannelMixingMatrix.createForConstantGain(in, 2);
        return com.fadcam.ui.faditor.export.StereoDownmix.matrix(in);
    }
}
