package com.fadcam.ui.faditor.compositor;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;

import com.fadcam.ui.faditor.audio.fx.AudioFxCardChain;

/**
 * Renderers for a preview player whose sound must carry a clip's audio effect cards (the
 * picture-in-picture decoders). Mounts one {@link AudioFxCardChain} in the audio sink; the owner
 * hands it the bound clip's cards with {@code cards().setStack(clip.getAudioFx())}. With no card
 * switched on it copies the sound through untouched.
 */
final class AudioCardRenderersFactory extends DefaultRenderersFactory {

    @NonNull private final AudioFxCardChain cards = new AudioFxCardChain(null);

    AudioCardRenderersFactory(@NonNull Context context) {
        super(context);
    }

    @NonNull
    AudioFxCardChain cards() { return cards; }

    @Override
    @Nullable
    protected AudioSink buildAudioSink(@NonNull Context context, boolean enableFloatOutput,
                                       boolean enableAudioTrackPlaybackParams) {
        return new DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(new AudioProcessor[] {cards})
                .build();
    }
}
