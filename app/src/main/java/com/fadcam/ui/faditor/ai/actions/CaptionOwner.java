package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.transcript.NamedTranscript;

import java.util.ArrayList;
import java.util.List;

/**
 * What wears captions: a film clip or a sound. The two keep the same tracks in twin classes, so a sound's are handed out as
 * a clip's and written back by {@link #done()}.
 */
final class CaptionOwner {
    final Object o;
    final String id, name;
    /** Its caption tracks, to change in place; call {@link #done()} after. */
    final List<Clip.CaptionBinding> tracks;

    private CaptionOwner(Clip c) {
        o = c;
        id = c.getId();
        name = c.getDisplayName() == null ? "" : c.getDisplayName().trim();
        tracks = c.getCaptionBindings();
    }

    private CaptionOwner(AudioClip a) {
        o = a;
        id = a.getId();
        name = a.getLabel() == null ? "" : a.getLabel().trim();
        tracks = new ArrayList<>();
        for (AudioClip.CaptionBinding b : a.getCaptionBindings()) {
            Clip.CaptionBinding c = new Clip.CaptionBinding(b.transcriptId, b.styleId, b.enabled, b.centerX, b.centerY, b.sizeFraction, b.label);
            c.fadeInMs = b.fadeInMs;
            c.fadeOutMs = b.fadeOutMs;
            c.boxWidthFraction = b.boxWidthFraction;
            c.anchor = b.anchor;
            c.justify = b.justify;
            tracks.add(c);
        }
    }

    @NonNull
    static List<CaptionOwner> all(@NonNull FaditorProject p) {
        List<CaptionOwner> out = new ArrayList<>();
        for (Clip c : p.getTimeline().getClips()) out.add(new CaptionOwner(c));
        for (AudioClip a : p.getTimeline().getAudioClips()) out.add(new CaptionOwner(a));
        return out;
    }

    /** "“Beach”", or "a clip" for one that has no name. */
    @NonNull
    String label() { return !name.isEmpty() ? "\"" + name + "\"" : o instanceof AudioClip ? "a sound" : "a clip"; }

    /** The tracks as they are now are its tracks. */
    void done() {
        if (o instanceof Clip) {
            ((Clip) o).syncLegacyFromBindings();
            return;
        }
        AudioClip a = (AudioClip) o;
        List<AudioClip.CaptionBinding> live = new ArrayList<>();
        for (Clip.CaptionBinding c : tracks) {
            AudioClip.CaptionBinding b = new AudioClip.CaptionBinding(c.transcriptId, c.styleId, c.enabled, c.centerX, c.centerY, c.sizeFraction, c.label);
            b.fadeInMs = c.fadeInMs;
            b.fadeOutMs = c.fadeOutMs;
            b.boxWidthFraction = c.boxWidthFraction;
            b.anchor = c.anchor;
            b.justify = c.justify;
            live.add(b);
        }
        a.setCaptionBindings(live);
    }

    @NonNull
    List<NamedTranscript> transcripts() { return o instanceof Clip ? ((Clip) o).getTranscripts() : ((AudioClip) o).getTranscripts(); }

    int activeTranscript() { return o instanceof Clip ? ((Clip) o).getActiveTranscriptIndex() : ((AudioClip) o).getActiveTranscriptIndex(); }

    float animIn() { return o instanceof Clip ? ((Clip) o).getCaptionAnimInPct() : ((AudioClip) o).getCaptionAnimInPct(); }

    float animOut() { return o instanceof Clip ? ((Clip) o).getCaptionAnimOutPct() : ((AudioClip) o).getCaptionAnimOutPct(); }

    void animPreset(@NonNull String p) { if (o instanceof Clip) ((Clip) o).setCaptionAnimPreset(p); else ((AudioClip) o).setCaptionAnimPreset(p); }

    void animBy(@NonNull String g) { if (o instanceof Clip) ((Clip) o).setCaptionAnimGranularity(g); else ((AudioClip) o).setCaptionAnimGranularity(g); }

    void animZones(float in, float out) { if (o instanceof Clip) ((Clip) o).setCaptionAnimZones(in, out); else ((AudioClip) o).setCaptionAnimZones(in, out); }
}
