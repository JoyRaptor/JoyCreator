package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Which sounds a cross-fade pill stands between, for the edits that make the project shorter or longer: a pill has its own
 * place in time, so it goes along like every other layer, or the hand-over is heard over the wrong words.
 */
final class FadesAlong {
    private FadesAlong() { }

    /** The two lanes of a pill, the upper one first; empty when there is none above it any more. */
    @NonNull
    private static List<String> lanes(@NonNull Timeline tl, @NonNull AudioCrossfade x) {
        List<String> out = new ArrayList<>();
        String above = null;
        for (com.fadcam.ui.faditor.layers.Track t : tl.getAudioTracks()) {
            if (t.getId().equals(x.getLowerLaneId())) {
                if (above != null) { out.add(above); out.add(t.getId()); }
                break;
            }
            above = t.getId();
        }
        return out;
    }

    @NonNull private static String lane(@NonNull AudioClip a) { return a.getLayerId() != null ? a.getLayerId() : "audio"; }

    /** Every sound under it was let go of the film, so it keeps its time when the film moves, and the pill with it. */
    static boolean freeOfFilm(@NonNull Timeline tl, @NonNull AudioCrossfade x) {
        List<String> lanes = lanes(tl, x);
        boolean any = false;
        for (AudioClip a : tl.getAudioClips()) {
            if (!lanes.contains(lane(a)) || a.getOffsetMs() >= x.getEndMs() || a.getEndOnTimelineMs() <= x.getStartMs()) continue;
            if (!a.isFreeOfFilm()) return false;
            any = true;
        }
        return any;
    }

    /** There are pieces of a cut on both sides of it. */
    static boolean betweenPieces(@NonNull Timeline tl, @NonNull AudioCrossfade x, @NonNull List<AudioClip> pieces) {
        List<String> lanes = lanes(tl, x);
        boolean up = false, down = false;
        for (AudioClip a : pieces) {
            int i = lanes.indexOf(lane(a));
            up |= i == 0;
            down |= i == 1;
        }
        return up && down;
    }
}
