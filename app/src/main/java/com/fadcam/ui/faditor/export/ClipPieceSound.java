package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.audio.fx.AudioFxChainFactory;
import com.fadcam.ui.faditor.model.Clip;

import java.util.List;

/**
 * The sound treatment every exported piece of a Studio clip gets, after its speed, in the order
 * of the 12-10 design ruling (SPEC_AUDIO_DRAWER_20261209): the clip's voice clean-up when it asks
 * for one, then its audio effect cards in the person's order, then its volume curve and fades
 * (read from where the piece starts on the clip's own clock), then the film's sound-group gain
 * (W1-P020, 1 = no group). The voice chain used to run last, after volume, so its gate heard the
 * faded sound and chopped quiet passages and reverb tails; clean-up belongs to the raw recording.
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
        addTo(out, clip, clipLocalStartMs, fxBypassed, sampleRate, 1f);
    }

    /**
     * @param groupGain the film's sound-group gain in this composition
     *                  ({@code AudioBusPlan.sourceGain}); 1 adds nothing
     */
    public static void addTo(@NonNull List<AudioProcessor> out, @NonNull Clip clip,
                             long clipLocalStartMs, boolean fxBypassed, int sampleRate,
                             float groupGain) {
        // Voice clean-up, then the cards (AudioFxChainFactory.addPreVolumeTo), so volume and fades
        // shape the cleaned, effected sound.
        AudioFxChainFactory.addPreVolumeTo(out, clip, fxBypassed, clip.isVoiceFxEnabled(), sampleRate);
        AudioFxChainFactory.startCardsAt(out, clipLocalStartMs);
        VolumeAudioProcessor vp = VolumeAudioProcessor.forPiece(clip, clipLocalStartMs);
        if (vp != null) out.add(vp);
        if (groupGain != 1f) {
            VolumeAudioProcessor g = new VolumeAudioProcessor();
            g.setVolume(groupGain);
            out.add(g);
        }
    }

    /** How the clip crosses over with its neighbour under a transition ({@code BlendSound}), after all of the above; null adds nothing. */
    public static void addCrossing(@NonNull List<AudioProcessor> out, @androidx.annotation.Nullable com.fadcam.ui.faditor.model.SoundHandOver crossing,
                            long clipLocalStartMs) {
        if (crossing == null) return;
        VolumeAudioProcessor vp = new VolumeAudioProcessor();
        vp.setHandOver(crossing);
        vp.setEnvelopeStartMs(clipLocalStartMs);
        out.add(vp);
    }
}
