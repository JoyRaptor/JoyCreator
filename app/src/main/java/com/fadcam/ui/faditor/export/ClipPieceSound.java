package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.audio.fx.AudioFxChainFactory;
import com.fadcam.ui.faditor.model.Clip;

import java.util.List;

/**
 * The sound treatment every exported piece of a Studio clip gets, after its speed: the clip's
 * audio effect cards, then its volume curve and fades (read from where the piece starts on the
 * clip's own clock), then its voice chain when the clip asks for one.
 *
 * <p>One place for it, because the pieces drifted apart (code review 11-11 E5): the clip's body
 * had all three, the piece under a transition had only the volume, and the sound-only pass of a
 * long export had no voice chain. So a clip with an echo card or the voice chain switched on
 * lost it for the length of the blend, and a long export lost the voice chain everywhere.</p>
 *
 * <p>The caller decides mute and image clips; this only shapes sound that is there.</p>
 */
public final class ClipPieceSound {

    private ClipPieceSound() {}

    /**
     * @param clipLocalStartMs where the piece starts on the clip's own clock
     *                         ({@code TimeMap.clipLocalMsAt})
     * @param fxBypassed       the export's snapshot of the voice-chain bypass
     * @param sampleRate       the project's sample rate, for the voice chain
     */
    public static void addTo(@NonNull List<AudioProcessor> out, @NonNull Clip clip,
                             long clipLocalStartMs, boolean fxBypassed, int sampleRate) {
        // Cards before volume, so volume and fades shape the effected sound (AudioFxChainFactory.addCardsTo).
        AudioFxChainFactory.addCardsTo(out, clip);
        VolumeAudioProcessor vp = VolumeAudioProcessor.forPiece(clip, clipLocalStartMs);
        if (vp != null) out.add(vp);
        AudioFxChainFactory.addTo(out, clip, fxBypassed, clip.isVoiceFxEnabled(), sampleRate);
    }
}
