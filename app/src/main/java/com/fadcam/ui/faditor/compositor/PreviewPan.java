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
 * <p>Pan keys are followed on the sound's own clock ({@link SoundClock}): {@link #at} before every buffer. Until that
 * clock has spoken the owner's {@link #apply} on every tick stands in. At centre and Both it is a multiply by one.</p>
 */
public final class PreviewPan {

    @NonNull private final VolumeAudioProcessor processor = new VolumeAudioProcessor();

    /** The processor to mount after the player's effect cards. */
    @NonNull
    public VolumeAudioProcessor processor() {
        return processor;
    }

    /** A clip's pan as it is now, for another thread to follow. */
    static final class Shot {
        final int mode;
        final float flat;
        final long[] times;
        final float[] pans;

        Shot(@NonNull AudioParams a) {
            mode = a.getChannelMode();
            flat = a.getPan();
            java.util.SortedMap<Long, Float> k = a.getPanKeys();
            times = new long[k.size()];
            pans = new float[times.length];
            int i = 0;
            for (java.util.Map.Entry<Long, Float> e : k.entrySet()) { times[i] = e.getKey(); pans[i++] = e.getValue(); }
        }
    }

    /** The next buffer stands at {@code clipMs}. */
    void at(@NonNull Shot s, double clipMs) {
        processor.setChannelMode(s.mode);
        processor.setPan(s.times.length == 0 ? s.flat : PanShape.panAt(s.times, s.pans, Math.max(0, Math.round(clipMs)), s.flat));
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
