package com.fadcam.ui.faditor.compositor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.export.VolumeAudioProcessor;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.model.PanShape;

/**
 * AUD-1b: the pan step of a preview player that plays a video clip's or picture-in-picture's sound
 * (the film player, a PiP player). It is the export's own {@link VolumeAudioProcessor} at unity
 * level, mounted last in the player's sink, so the pan law and the channel choice (Both, Left,
 * Right, Mono, Swap) are the file's.
 *
 * <p>Pan keys are followed from the playhead: the owner calls {@link #apply} on every tick with the
 * clip's own clock, as the preview already follows the volume curve. At centre and Both it is a
 * multiply by one.</p>
 */
public final class PreviewPan {

    @NonNull private final VolumeAudioProcessor processor = new VolumeAudioProcessor();

    /** The processor to mount after the player's effect cards. */
    @NonNull
    public VolumeAudioProcessor processor() {
        return processor;
    }

    /** Pan as {@code clip} has it at {@code clipMs} on its own clock; null = centre, Both. */
    public void apply(@Nullable AudioParams clip, long clipMs) {
        if (clip == null) {
            processor.setChannelMode(PanShape.BOTH);
            processor.setPan(0f);
            return;
        }
        processor.setChannelMode(clip.getChannelMode());
        processor.setPan(clip.panAtClipMs(Math.max(0L, clipMs)));
    }
}
