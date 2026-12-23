package com.fadcam.ui.faditor.compositor;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;

import com.fadcam.ui.faditor.audio.fx.AudioFxCardChain;
import com.fadcam.ui.faditor.audio.fx.AudioFxChainFactory;
import com.fadcam.ui.faditor.audio.fx.FxChain;

/**
 * Renderers for a preview player whose sound must carry a clip's audio effect cards (the
 * picture-in-picture decoders). Mounts one {@link AudioFxCardChain} in the audio sink; the owner
 * hands it the bound clip's cards with {@code cards().setStack(clip.getAudioFx())}. With no card
 * switched on it copies the sound through untouched.
 */
final class AudioCardRenderersFactory extends DefaultRenderersFactory {

    @NonNull private final AudioFxCardChain cards = new AudioFxCardChain(null);
    /**
     * The voice clean-up, in front of the cards (12-10 order ruling), as export's PiP path runs
     * it. Mounted bypassed; the owner switches it on for a bound clip that opted in with
     * {@link #setVoice}. Before this the picture-in-picture preview had no clean-up at all while
     * the export applied it.
     */
    @NonNull private final FxChain voice = FxChain.createVoiceChain(48000, true);
    /** AUD-1b: the bound clip's pan and channel choice, after the cards. */
    @NonNull private final PreviewPan pan = new PreviewPan();
    /** GEN-1: the adjustment layers above the bound clip's lane. */
    @Nullable private volatile String boundId;
    @NonNull private final com.fadcam.ui.faditor.audio.fx.SoundLayerChain layers = new com.fadcam.ui.faditor.audio.fx.SoundLayerChain(
            () -> com.fadcam.ui.faditor.audio.bus.SoundLayers.Preview.beneath(boundId), com.fadcam.ui.faditor.audio.bus.SoundLayers.Preview::playhead);

    AudioCardRenderersFactory(@NonNull Context context) {
        super(context);
    }

    @NonNull
    AudioFxCardChain cards() { return cards; }

    /**
     * Point the sound at {@code clip}: its effect cards, and its voice clean-up when it opted in
     * ({@code isVoiceFxEnabled}) and the A/B bypass is off, as export reads them.
     */
    void bind(@NonNull com.fadcam.ui.faditor.model.Clip clip) {
        boundId = clip.getId();
        cards.setStack(com.fadcam.ui.faditor.audio.fx.AudioFxChainFactory.cardsOf(clip));
        voice.setBypassed(!clip.isVoiceFxEnabled()
                || com.fadcam.ui.faditor.tools.AudioDrawerTabs.fxChainBypassed);
    }

    /** AUD-1b: the clip's pan at {@code clipMs} on its own clock (called every tick, cheap). */
    void pan(@NonNull com.fadcam.ui.faditor.model.Clip clip, long clipMs) {
        pan.apply(clip, clipMs);
        cards.tick(clipMs);   // EQ-1b: its cards' keys
    }

    @Override
    @Nullable
    protected AudioSink buildAudioSink(@NonNull Context context, boolean enableFloatOutput,
                                       boolean enableAudioTrackPlaybackParams) {
        return new DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(AudioFxChainFactory.previewSinkChain(voice, cards, pan.processor(), layers))
                .build();
    }
}
