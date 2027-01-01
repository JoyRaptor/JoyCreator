package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Where every layer object sat in time at one moment: text and pictures, characters, picture-in-picture
 * clips, sound clips, adjustment layers and visualizers. Cheap (ids to a few longs), so it is taken after
 * EVERY edit, unlike the full project snapshot, which large projects only take now and then.
 *
 * <p><b>Why it exists (owner, 12-13).</b> In-session undo replays each action's own undo and then the
 * editor's ripple pass shifts layers by how far the clips moved. Any edit whose forward path did not
 * ripple the same way (adding a clip never did) left undo shifting layers by an amount they had never
 * moved, so after a few steps the layers no longer lined up with their footage, while undo after a
 * reopen (snapshot restore) lined up exactly. Restoring these recorded positions after every in-session
 * undo or redo makes the two agree: undo now puts each layer back exactly where it was.</p>
 *
 * <p>Objects that the recorded moment did not have are left alone (the edit created them, and the
 * action's own undo has removed them). Visualizers attached to a clip are skipped: they re-derive
 * their window from that clip.</p>
 */
public final class RiderPositions {

    /** start, end (or duration for adjustment layers), host offset; host id kept apart. */
    private final Map<String, long[]> times = new HashMap<>();
    private final Map<String, String> textHosts = new HashMap<>();
    /** Its lane: a layer pushed onto another in its lane goes to a lane of its own, and Undo brings it back (12-24). */
    private final Map<String, String> lanes = new HashMap<>();

    /** Bookmarks and regions: a region a cut took away comes back whole. */
    @Nullable private com.fadcam.ui.faditor.markers.MarkerWorkspace.State marks;

    private RiderPositions() { }

    @NonNull
    public static RiderPositions capture(@NonNull Timeline tl) {
        RiderPositions p = new RiderPositions();
        for (TextOverlayItem t : tl.getTextOverlays()) {
            p.times.put(t.getId(), new long[]{t.getStartMs(), t.getEndMs(), t.getHostOffsetMs()});
            p.textHosts.put(t.getId(), t.getHostClipId());
            p.lanes.put(t.getId(), t.getLayerId());
        }
        for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem s : tl.getSpriteOverlays()) {
            p.times.put(s.getId(), new long[]{s.getStartMs(), s.getEndMs(), 0L});
            p.lanes.put(s.getId(), s.getLayerId());
        }
        for (Clip c : tl.getOverlayClips()) {
            p.times.put(c.getId(), new long[]{c.getOverlayStartMs(), 0L, 0L});
            p.lanes.put(c.getId(), c.getLayerId());
        }
        for (AudioClip a : tl.getAudioClips()) {
            p.times.put(a.getId(), new long[]{a.getOffsetMs(), 0L, 0L});
            p.lanes.put(a.getId(), a.getLayerId());
        }
        for (AdjustmentLayer al : tl.getAdjustmentLayers()) {
            p.times.put(al.getId(), new long[]{al.getStartMs(), al.getDurationMs(), 0L});
            p.lanes.put(al.getId(), al.getLayerId());
        }
        for (WaveformOverlayInstance w : tl.getWaveformOverlays()) {
            if (w.getAttachedClipId() != null) continue;
            p.times.put(w.getId(), new long[]{w.getStartMs(), w.getEndMs(), 0L});
        }
        for (AudioCrossfade x : tl.getAudioCrossfades()) p.times.put(x.getId(), new long[]{x.getStartMs(), x.getEndMs(), 0L});
        if (tl.marks().state() != null) p.marks = tl.marks().state().copy();
        return p;
    }

    public int size() { return times.size(); }

    /**
     * Put every object this record knows back at its recorded time. Returns how many moved.
     * Link groups are re-baselined afterwards so their next pass does not pull a restored rider
     * to an offset the undone edit had written.
     */
    public int restore(@NonNull Timeline tl) {
        int moved = 0;
        for (TextOverlayItem t : tl.getTextOverlays()) {
            long[] v = times.get(t.getId());
            if (v == null) continue;
            String host = textHosts.get(t.getId());
            boolean hostDiffers = host == null ? t.getHostClipId() != null : !host.equals(t.getHostClipId());
            if (t.getStartMs() != v[0] || t.getEndMs() != v[1] || hostDiffers || t.getHostOffsetMs() != v[2]) {
                t.setTimeRange(v[0], v[1]);
                t.setHostAnchor(host, v[2]);
                moved++;
            }
        }
        for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem s : tl.getSpriteOverlays()) {
            long[] v = times.get(s.getId());
            if (v == null) continue;
            if (s.getStartMs() != v[0] || s.getEndMs() != v[1]) { s.setTimeRange(v[0], v[1]); moved++; }
        }
        for (Clip c : tl.getOverlayClips()) {
            long[] v = times.get(c.getId());
            if (v == null) continue;
            if (c.getOverlayStartMs() != v[0]) { c.moveOverlayTo(v[0]); moved++; }
        }
        for (AudioClip a : tl.getAudioClips()) {
            long[] v = times.get(a.getId());
            if (v == null) continue;
            if (a.getOffsetMs() != v[0]) { a.setOffsetMs(v[0]); moved++; }
        }
        for (AdjustmentLayer al : tl.getAdjustmentLayers()) {
            long[] v = times.get(al.getId());
            if (v == null) continue;
            if (al.getStartMs() != v[0] || al.getDurationMs() != v[1]) {
                al.setStartMs(v[0]);
                al.setDurationMs(v[1]);
                moved++;
            }
        }
        for (WaveformOverlayInstance w : tl.getWaveformOverlays()) {
            if (w.getAttachedClipId() != null) continue;
            long[] v = times.get(w.getId());
            if (v == null) continue;
            if (w.getStartMs() != v[0] || w.getEndMs() != v[1]) { w.moveTimeRange(v[0], v[1]); moved++; }
        }
        for (AudioCrossfade x : tl.getAudioCrossfades()) {
            long[] v = times.get(x.getId());
            if (v == null) continue;
            if (x.getStartMs() != v[0] || x.getEndMs() != v[1]) { x.setTimeRange(v[0], v[1]); moved++; }
        }
        if (moved > 0) tl.rebaselineLinkOffsets();
        restoreLanes(tl);
        FilmMarks.putBack(tl.marks().state(), marks);
        return moved;
    }

    private void restoreLanes(@NonNull Timeline tl) {
        for (TextOverlayItem t : tl.getTextOverlays()) if (lanes.containsKey(t.getId())) t.setLayerId(lanes.get(t.getId()));
        for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem s : tl.getSpriteOverlays()) {
            if (lanes.containsKey(s.getId())) s.setLayerId(lanes.get(s.getId()));
        }
        for (Clip c : tl.getOverlayClips()) if (lanes.containsKey(c.getId())) c.setLayerId(lanes.get(c.getId()));
        for (AudioClip a : tl.getAudioClips()) if (lanes.containsKey(a.getId())) a.setLayerId(lanes.get(a.getId()));
        for (AdjustmentLayer al : tl.getAdjustmentLayers()) if (lanes.containsKey(al.getId())) al.setLayerId(lanes.get(al.getId()));
    }

    /** Debug aid: the recorded start of one object, or null. */
    @Nullable
    public Long startOf(@NonNull String id) {
        long[] v = times.get(id);
        return v == null ? null : v[0];
    }
}
