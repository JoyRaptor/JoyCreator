package com.fadcam.ui.faditor.export;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.audio.bus.AudioBusPlan;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.List;

/** W1-P020: a project's sound lanes as {@link StemPlan} wants them. The export sheet and Joybot's export card both ask here. */
public final class StemLanes {
    private StemLanes() { }

    /** Top to bottom; a lane is heard when it isn't muted and holds a sound that isn't. */
    @NonNull
    public static List<StemPlan.Lane> of(@NonNull Timeline tl) {
        List<StemPlan.Lane> lanes = new ArrayList<>();
        for (var track : tl.getAudioTracks()) {
            boolean heard = false;
            if (!track.isMuted()) {
                for (var item : track.getItems()) {
                    AudioClip ac = item.getAudioClip();
                    if (ac != null && !ac.isMuted()) { heard = true; break; }
                }
            }
            lanes.add(new StemPlan.Lane(track.getId(), track.getName(), heard));
        }
        return lanes;
    }

    /** The film has its own sound to stem (spine clips or picture-in-picture clips). */
    public static boolean film(@NonNull Timeline tl) { return tl.getClipCount() > 0 || !tl.getOverlayClips().isEmpty(); }

    /** The files a separate-sounds export writes; none when no sound lane is heard. A sound group is one of them, not its lanes. */
    @NonNull
    public static List<StemPlan.Stem> plan(@NonNull Context c, @NonNull FaditorProject p, @NonNull String named) {
        Timeline tl = p.getTimeline();
        return StemPlan.create(named, film(tl), of(tl), c.getString(R.string.export_stems_film),
                AudioBusPlan.stemGroups(tl.getAudioGroups()), tl.getAudioGroups().routes());
    }
}
