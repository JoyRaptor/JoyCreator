package com.fadcam.ui.faditor.audio.bus;

import androidx.annotation.NonNull;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.audio.fx.AudioFxCardChain;
import com.fadcam.ui.faditor.export.VolumeAudioProcessor;

import java.util.ArrayList;
import java.util.List;

/**
 * The chain a sound GROUP applies to the SUM of what is routed to it: its effect cards in order,
 * then its volume. Export runs it once per group, as the {@code Composition}-level effects of the
 * group's sub-mix pass (every member lane mixed first, then this), so a group reverb hears the
 * whole group, the way one reverb on a mixing desk's bus does. It is never put on a lane.
 *
 * <p>Preview: a summed group preview would need its own mixer in front of the players, so it is
 * not built. The preview applies each member's group volume and mute ({@link AudioGroups#gainFor},
 * exact, because a gain adds up the same either way) and does NOT play group effect cards:
 * those are heard in the export (and the group's stem) only.</p>
 */
public final class AudioGroupChain {

    private AudioGroupChain() {}

    /** Cards (only when one is switched on), then volume (only when not 1). Empty = untouched. */
    @NonNull
    public static List<AudioProcessor> build(@NonNull AudioGroup group) {
        List<AudioProcessor> out = new ArrayList<>();
        if (group.getAudioFx().hasActive()) out.add(new AudioFxCardChain(group.getAudioFx()));
        float g = group.gain();
        if (g != 1f) {
            VolumeAudioProcessor vp = new VolumeAudioProcessor();
            vp.setVolume(g);
            out.add(vp);
        }
        return out;
    }
}
