package com.fadcam.ui.faditor.audio.live;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.ChannelMixingAudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.common.audio.SonicAudioProcessor;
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
        SonicAudioProcessor rate = new SonicAudioProcessor();
        rate.setOutputSampleRateHz(LaneMixer.RATE);
        AudioProcessor[] all = java.util.Arrays.copyOf(chain, chain.length + 2);
        all[chain.length] = stereo;
        all[chain.length + 1] = rate;
        return all;
    }

    /** As the export mixes down; beyond 5.1, which Media3 has no answer for, left and right take turns. */
    static ChannelMixingMatrix toStereo(int in) {
        if (in <= 2) return ChannelMixingMatrix.createForConstantGain(in, 2);
        if (in <= 6) return ChannelMixingMatrix.createForConstantPower(in, 2);
        float[] c = new float[in * 2];
        for (int i = 0; i < in; i++) c[i * 2 + i % 2] = 2f / in;
        return new ChannelMixingMatrix(in, 2, c);
    }
}
