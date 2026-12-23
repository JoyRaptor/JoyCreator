package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.audio.AudioProcessor;

import static com.fadcam.ui.faditor.audio.fx.AudioFxTypes.ECHO;
import static com.fadcam.ui.faditor.audio.fx.AudioFxTypes.EQ;
import static com.fadcam.ui.faditor.audio.fx.AudioFxTypes.QUIET;
import static com.fadcam.ui.faditor.audio.fx.AudioFxTypes.REVERB;
import static com.fadcam.ui.faditor.audio.fx.AudioFxTypes.STEP_BACK;
import static com.fadcam.ui.faditor.audio.fx.AudioFxTypes.VOICES;
import static com.fadcam.ui.faditor.audio.fx.AudioFxTypes.TONE;

/** The processor behind each card type ({@link AudioFxTypes}), and handing it the card's values. */
final class AudioFxRunners {
    private AudioFxRunners() {}

    /** A fresh processor for a known card type, or null for an unknown one. */
    @Nullable
    static AudioProcessor newProcessor(@NonNull String id) {
        switch (id) {
            case ECHO: return new EchoProcessor();
            case REVERB: return new ReverbProcessor();
            case EQ: return new EqCardProcessor();
            case VOICES:
            case STEP_BACK: return new GainCurveProcessor();
            case TONE:
            case QUIET: return new ToneProcessor();   // quiet = no tone, and the clip turned down
            default: return null;
        }
    }

    /** Push a card's values into a processor {@link #newProcessor} made for its type. */
    static void applyParams(@NonNull AudioProcessor p, @NonNull AudioFxCard card) {
        if (p instanceof EchoProcessor) {
            ((EchoProcessor) p).setParams(card.get("delayMs"), card.get("feedback"),
                    card.get("mix"));
        } else if (p instanceof ReverbProcessor) {
            ((ReverbProcessor) p).setParams(card.get("roomSize"), card.get("damping"),
                    card.get("mix"));
        } else if (p instanceof GainCurveProcessor) {
            ((GainCurveProcessor) p).setCard(card);
        } else if (p instanceof EqCardProcessor) {
            ((EqCardProcessor) p).setCard(card);
        } else if (p instanceof ToneProcessor) {
            if (QUIET.equals(card.id)) ((ToneProcessor) p).setQuiet(1 - card.get("left"));
            else ((ToneProcessor) p).setCard(card);
        }
    }
}
