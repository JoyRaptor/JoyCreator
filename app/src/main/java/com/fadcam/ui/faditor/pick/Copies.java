package com.fadcam.ui.faditor.pick;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.LinkFollower;
import com.fadcam.ui.faditor.model.SpaceLink;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.Collection;
import java.util.Map;

/** What a copy of something on the timeline is, wherever it is asked for: by hand or by Joybot. */
public final class Copies {
    private Copies() { }

    /** A copy of a sound, right after it: on top of it there would only be a louder one. On its lane if there is room, else on a new one. */
    @NonNull
    public static AudioClip soundAfter(@NonNull Timeline tl, @NonNull AudioClip sound) {
        AudioClip copy = new AudioClip(sound);
        copy.setLocked(false);
        copy.setOffsetMs(sound.getEndOnTimelineMs());
        for (AudioClip o : tl.getAudioClips()) {
            if (String.valueOf(o.getLayerId()).equals(String.valueOf(sound.getLayerId())) && o.getOffsetMs() < copy.getEndOnTimelineMs()
                    && copy.getOffsetMs() < o.getEndOnTimelineMs()) {
                copy.setLayerId(tl.createLayerTrack(TrackKind.AUDIO, "Audio"));
                break;
            }
        }
        tl.addAudioClip(copy, false);
        return copy;
    }

    /** Things copied together: one that follows another follows that one's copy, not the original. */
    public static void followEachOther(@NonNull Collection<? extends LinkFollower> copies, @NonNull Map<String, String> copyOf) {
        for (LinkFollower c : copies) {
            SpaceLink link = c.getSpaceLink();
            if (link != null) c.setSpaceLink(link.led(copyOf));
        }
    }
}
