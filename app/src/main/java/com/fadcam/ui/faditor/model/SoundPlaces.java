package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

import java.util.HashMap;
import java.util.Map;

/** Where every sound stands (its start and its lane), to put back in one Undo after a move that may have pushed others to new lanes. */
public final class SoundPlaces {
    private final Map<AudioClip, Long> starts = new HashMap<>();
    private final Map<AudioClip, String> lanes = new HashMap<>();

    private SoundPlaces() {}

    @NonNull
    public static SoundPlaces of(@NonNull Timeline timeline) {
        SoundPlaces p = new SoundPlaces();
        for (AudioClip c : timeline.getAudioClips()) {
            p.starts.put(c, c.getOffsetMs());
            p.lanes.put(c, c.getLayerId());
        }
        return p;
    }

    public void putBack() {
        for (Map.Entry<AudioClip, Long> e : starts.entrySet()) {
            e.getKey().setOffsetMs(e.getValue());
            e.getKey().setLayerId(lanes.get(e.getKey()));
        }
    }
}
