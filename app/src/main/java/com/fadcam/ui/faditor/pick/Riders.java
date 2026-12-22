package com.fadcam.ui.faditor.pick;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** The layers and sounds that move with a set or a push, by their starts when the drag began. */
final class Riders {

    private final Timeline tl;
    private final Map<String, String> kinds = new LinkedHashMap<>();
    final Map<String, Long> starts = new LinkedHashMap<>();

    /** {@code ids} plus whatever is linked to them in time; film clips among them are not riders. */
    Riders(@NonNull Timeline tl, @NonNull Collection<String> ids, @NonNull Set<String> movedFilm) {
        this.tl = tl;
        LinkedHashSet<String> all = tl.expandWithTimeLinks(ids);
        for (WaveformOverlayInstance w : tl.getWaveformOverlays()) {
            // A visualizer attached to a clip that moves goes with its clip by itself.
            if (w.getAttachedClipId() != null && movedFilm.contains(w.getAttachedClipId())) all.remove(w.getId());
        }
        for (String id : all) {
            String kind = tl.movableKindOfId(id);
            if (kind == null) continue;
            long start = tl.resolveLinkStartMs(kind, id);
            if (start == Long.MIN_VALUE) continue;
            kinds.put(id, kind);
            starts.put(id, start);
        }
    }

    /** Every layer and sound that starts at or after {@code fromMs}. A visualizer attached to a clip stays with it. */
    @NonNull
    static Set<String> startingFrom(@NonNull Timeline tl, long fromMs) {
        Set<String> out = new LinkedHashSet<>();
        for (TextOverlayItem t : tl.getTextOverlays()) if (t.getStartMs() >= fromMs) out.add(t.getId());
        for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem s : tl.getSpriteOverlays()) {
            if (s.getStartMs() >= fromMs) out.add(s.getId());
        }
        for (Clip c : tl.getOverlayClips()) if (c.getOverlayStartMs() >= fromMs) out.add(c.getId());
        for (AudioClip a : tl.getAudioClips()) if (a.getOffsetMs() >= fromMs) out.add(a.getId());
        for (AdjustmentLayer al : tl.getAdjustmentLayers()) if (al.getStartMs() >= fromMs) out.add(al.getId());
        for (WaveformOverlayInstance w : tl.getWaveformOverlays()) {
            if (w.getAttachedClipId() == null && w.getStartMs() >= fromMs) out.add(w.getId());
        }
        return out;
    }

    boolean isEmpty() { return starts.isEmpty(); }

    boolean hasSound() { return kinds.containsValue("audioClip"); }

    long earliest() {
        long e = Long.MAX_VALUE;
        for (long s : starts.values()) e = Math.min(e, s);
        return e;
    }

    void place(@NonNull String id, long startMs) {
        String kind = kinds.get(id);
        if (kind == null) return;
        long start = Math.max(0L, startMs);
        if ("waveform".equals(kind)) {
            for (WaveformOverlayInstance w : tl.getWaveformOverlays()) {
                if (!id.equals(w.getId()) || w.getAttachedClipId() != null) continue;
                // Free-standing: it stays free. moveStartMs would tie it to the clip it lands on, and to its sound.
                long end = w.getEndMs();
                w.setTimeRange(start, end == Long.MAX_VALUE ? end : start + Math.max(1L, end - w.getStartMs()));
                return;
            }
        }
        tl.moveStartMs(kind, id, start);
    }

    void placeAll(long deltaMs) {
        for (Map.Entry<String, Long> e : starts.entrySet()) place(e.getKey(), e.getValue() + deltaMs);
    }
}
