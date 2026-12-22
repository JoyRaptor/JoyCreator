package com.fadcam.ui.faditor.audio.bus;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.SoundLayerChain;
import com.fadcam.ui.faditor.compositor.lane.LanePlan;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * GEN-1: which adjustment layers' sound cards a sound passes through. The film and the sound lanes lie beneath every layer;
 * a picture-in-picture only beneath the layers above its own lane, as with pictures. The lowest layer comes first.
 *
 * <p>The export asks {@link #over} once per composition. The preview keeps the current answer in {@link Preview}, which the
 * editor refreshes with the playhead, so any edit to a layer (cards, ends, lane, hide, undo) is heard without a hook of its own.</p>
 */
public final class SoundLayers {
    private SoundLayers() {}

    /** The layers over the film and the sound lanes ({@code pip} null), or over a picture-in-picture. */
    @NonNull
    public static List<SoundLayerChain.Span> over(@NonNull Timeline tl, @Nullable Clip pip) {
        boolean any = false;
        for (AdjustmentLayer a : tl.getAdjustmentLayers()) any |= sounds(a);
        if (!any) return SoundLayerChain.none();
        List<SoundLayerChain.Span> out = new ArrayList<>();
        boolean above = pip == null;
        for (LanePlan.Entry e : LanePlan.of(tl).entries()) {   // lowest first; hidden lanes are not in it
            if (pip != null && e.item.getClip() == pip) above = true;
            AdjustmentLayer a = e.item.getAdjustment();
            if (!above || a == null || !sounds(a)) continue;
            AudioFxStack s = SoundLayerChain.runnable(a.getAudioFx());
            if (s.hasActive()) out.add(new SoundLayerChain.Span(s, a.getStartMs(), a.getDurationMs() <= 0 ? Long.MAX_VALUE : a.getEndMs(), a.soundKeysFromMs()));
        }
        return out;
    }

    private static boolean sounds(@NonNull AdjustmentLayer a) { return !a.isHidden() && a.getAudioFx().hasActive(); }

    /** Export: put the layers at the end of a piece's chain; nothing is added when no layer reaches it. */
    public static void addTo(@NonNull List<AudioProcessor> chain, @NonNull List<SoundLayerChain.Span> layers, long timelineMs, long lengthMs) {
        for (SoundLayerChain.Span s : layers) {
            if (s.startMs >= timelineMs + Math.max(0, lengthMs) || s.endMs <= timelineMs) continue;
            chain.add(SoundLayerChain.fixed(layers, timelineMs));
            return;
        }
    }

    /** What the preview's players run now. Written by the editor's thread, read by the players'. */
    public static final class Preview {
        private static volatile List<SoundLayerChain.Span> all = SoundLayerChain.none();
        private static volatile Map<String, List<SoundLayerChain.Span>> pips = Collections.emptyMap();
        private static volatile long playheadMs;

        private Preview() {}

        /** Every playhead tick and every edit: cheap when no layer has a sound card. */
        public static void sync(@Nullable Timeline tl, long playhead) {
            playheadMs = playhead;
            if (tl == null) { all = SoundLayerChain.none(); pips = Collections.emptyMap(); return; }
            List<SoundLayerChain.Span> now = over(tl, null);
            if (!now.equals(all)) all = now;   // the same object while nothing changed, so the players leave their cards alone
            if (now.isEmpty()) { if (!pips.isEmpty()) pips = Collections.emptyMap(); return; }
            Map<String, List<SoundLayerChain.Span>> next = new HashMap<>();
            for (Clip c : tl.getOverlayClips()) {
                List<SoundLayerChain.Span> own = over(tl, c), was = pips.get(c.getId());
                next.put(c.getId(), own.equals(was) ? was : own);
            }
            pips = next;
        }

        /** For the film's player and a sound lane's. */
        @NonNull public static List<SoundLayerChain.Span> beneathAll() { return all; }

        @NonNull
        public static List<SoundLayerChain.Span> beneath(@Nullable String pipId) {
            List<SoundLayerChain.Span> l = pipId == null ? null : pips.get(pipId);
            return l == null ? SoundLayerChain.none() : l;
        }

        public static long playhead() { return playheadMs; }
    }
}
