package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The ripple check's answer, with a way back (STU-5, owner ruling 11-27: "length changes never desync layers; offer to
 * move the layers above; one undo").
 *
 * <p>An edit that makes the clips shorter or longer closes the way the project is set (ripple: the layers after the
 * point move with their clips; gap: they stay), exactly as before. This class also works out where every layer WOULD
 * be under the other answer, without leaving it applied, so the editor can offer that answer in one tap and fold it
 * into the edit's own undo step. Nothing here decides the answer or shows anything.</p>
 *
 * <p><b>Why the other answer is applied as a fold and not by closing the edit differently.</b> The editor's Undo of a
 * trim, speed or loop change re-runs the timeline's structural step in the project's own mode. Had the edit closed
 * the other way, that Undo would move the layers a second time. Closing the project's way and folding the difference
 * on top means Undo takes the fold back first and then the edit, each the way it was done.</p>
 */
public final class RippleAnswer {
    private RippleAnswer() {}

    /** Every layer's place in time (start, end) and a text's host anchor: all an anchor shift can change. */
    public static final class Times {
        final Map<String, long[]> spans = new LinkedHashMap<>();
        final Map<String, String> hosts = new LinkedHashMap<>();
        /** The bookmarks and regions (not counted as layers), and the regions the edit took away in this answer. */
        @Nullable com.fadcam.ui.faditor.markers.MarkerWorkspace.State marks;
        final Map<String, String> goneRegions = new LinkedHashMap<>();

        /** The names of the regions that went with their film in this answer. */
        @NonNull public java.util.List<String> goneRegions() { return new java.util.ArrayList<>(goneRegions.values()); }

        private void lacks(@NonNull Times other) {
            if (marks == null || other.marks == null) return;
            for (com.fadcam.ui.faditor.markers.MarkerWorkspace.Region r : other.marks.regions) {
                if (FilmMarks.region(marks, r.id) == null) goneRegions.put(r.id, r.name);
            }
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Times)) return false;
            Times t = (Times) o;
            if (!hosts.equals(t.hosts) || !spans.keySet().equals(t.spans.keySet())) return false;
            for (Map.Entry<String, long[]> e : spans.entrySet()) {
                if (!java.util.Arrays.equals(e.getValue(), t.spans.get(e.getKey()))) return false;
            }
            return true;
        }

        @Override public int hashCode() { return Objects.hash(spans.keySet(), hosts); }

        /**
         * True when every layer that [a] and [b] place differently sits where [a] has it in time (start and end only:
         * the editor's tidy-up after an edit may re-home a text's anchor without moving it).
         */
        public boolean placedAs(@NonNull Times a, @NonNull Times b) {
            for (Map.Entry<String, long[]> e : a.spans.entrySet()) {
                String k = e.getKey();
                long[] av = e.getValue(), bv = b.spans.get(k), now = spans.get(k);
                if (bv == null || sameTime(av, bv)) continue;
                if (now == null || !sameTime(now, av)) return false;
            }
            return true;
        }

        private static boolean sameTime(long[] x, long[] y) {
            int n = Math.min(2, Math.min(x.length, y.length));
            for (int i = 0; i < n; i++) if (x[i] != y[i]) return false;
            return x.length == y.length || n == 2;
        }

        /** How many layers sit somewhere else in [other]. */
        public int differences(@NonNull Times other) {
            int n = 0;
            for (Map.Entry<String, long[]> e : spans.entrySet()) {
                String k = e.getKey();
                if (!java.util.Arrays.equals(e.getValue(), other.spans.get(k))
                        || !Objects.equals(hosts.get(k), other.hosts.get(k))) n++;
            }
            return n;
        }
    }

    /** What closing an edit gave: the project's own result, the layers as done, and as the other answer would put them. */
    public static final class Outcome {
        @NonNull public final Timeline.AnchorShiftResult result;
        @NonNull public final Times asDone;
        @NonNull public final Times other;
        /** True when the project's own way moved the layers (ripple), so the other answer leaves them. */
        public final boolean moved;

        Outcome(@NonNull Timeline.AnchorShiftResult result, @NonNull Times asDone, @NonNull Times other, boolean moved) {
            this.result = result;
            this.asDone = asDone;
            this.other = other;
            this.moved = moved;
            asDone.lacks(other);
            other.lacks(asDone);
        }

        /** How many layers the other answer would put somewhere else; 0 = nothing to offer. */
        public int layersThatDiffer() { return asDone.differences(other); }
    }

    @NonNull
    public static Times capture(@NonNull Timeline tl) {
        Times t = new Times();
        for (TextOverlayItem o : tl.getTextOverlays()) {
            String k = "t:" + o.getId();
            t.spans.put(k, new long[]{o.getStartMs(), o.getEndMs(), o.getHostOffsetMs()});
            t.hosts.put(k, o.getHostClipId());
        }
        for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem s : tl.getSpriteOverlays()) {
            t.spans.put("s:" + s.getId(), new long[]{s.getStartMs(), s.getEndMs()});
        }
        for (Clip c : tl.getOverlayClips()) t.spans.put("p:" + c.getId(), new long[]{c.getOverlayStartMs()});
        for (AudioClip a : tl.getAudioClips()) t.spans.put("a:" + a.getId(), new long[]{a.getOffsetMs()});
        for (AdjustmentLayer l : tl.getAdjustmentLayers()) t.spans.put("l:" + l.getId(), new long[]{l.getStartMs(), l.getDurationMs()});
        for (WaveformOverlayInstance w : tl.getWaveformOverlays()) {
            t.spans.put("w:" + w.getId(), new long[]{w.getStartMs(), w.getEndMs()});
        }
        for (AudioCrossfade x : tl.getAudioCrossfades()) t.spans.put("x:" + x.getId(), new long[]{x.getStartMs(), x.getEndMs()});
        if (tl.marks().state() != null) t.marks = tl.marks().state().copy();
        return t;
    }

    /**
     * {@link #restore} as the end of an edit, an Undo or a Redo: where things now are is what groups keep to. Without
     * it a group sees one of its things moved, and moves the others after it.
     */
    public static void place(@NonNull Timeline tl, @NonNull Times t) {
        restore(tl, t);
        tl.rebaselineLinkOffsets();
    }

    /** Puts every layer named in [t] back where [t] has it. Layers [t] does not know are left alone. */
    public static void restore(@NonNull Timeline tl, @NonNull Times t) {
        for (TextOverlayItem o : tl.getTextOverlays()) {
            String k = "t:" + o.getId();
            long[] v = t.spans.get(k);
            if (v == null) continue;
            o.setTimeRange(v[0], v[1]);
            o.setHostAnchor(t.hosts.get(k), v[2]);
        }
        for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem s : tl.getSpriteOverlays()) {
            long[] v = t.spans.get("s:" + s.getId());
            if (v != null) s.setTimeRange(v[0], v[1]);
        }
        for (Clip c : tl.getOverlayClips()) {
            long[] v = t.spans.get("p:" + c.getId());
            if (v != null) c.moveOverlayTo(v[0]);
        }
        for (AudioClip a : tl.getAudioClips()) {
            long[] v = t.spans.get("a:" + a.getId());
            if (v != null) a.setOffsetMs(v[0]);
        }
        for (AdjustmentLayer l : tl.getAdjustmentLayers()) {
            long[] v = t.spans.get("l:" + l.getId());
            if (v == null) continue;
            l.setStartMs(v[0]);
            l.setDurationMs(v[1]);
        }
        for (WaveformOverlayInstance w : tl.getWaveformOverlays()) {
            long[] v = t.spans.get("w:" + w.getId());
            if (v != null) w.moveTimeRange(v[0], v[1]);
        }
        for (AudioCrossfade x : tl.getAudioCrossfades()) {
            long[] v = t.spans.get("x:" + x.getId());
            if (v != null) x.setTimeRange(v[0], v[1]);
        }
        com.fadcam.ui.faditor.markers.MarkerWorkspace.State marks = tl.marks().state();
        FilmMarks.putBack(marks, t.marks);
        for (String id : t.goneRegions.keySet()) {
            com.fadcam.ui.faditor.markers.MarkerWorkspace.Region r = marks == null ? null : FilmMarks.region(marks, id);
            if (r != null) FilmMarks.remove(marks, r);
        }
    }

    /**
     * Closes the edit's structural bracket the project's own way (exactly {@link Timeline#endStructural}), then works
     * out the other answer's layer places and puts the layers back as done. Returns null for a nested bracket (the
     * outer one owns the shift, so there is nothing to answer here) after closing it as before.
     */
    @Nullable
    public static Outcome close(@NonNull Timeline tl, @NonNull Map<String, Long> before) {
        if (!tl.closesStructural(before)) {
            tl.endStructural(before);
            return null;
        }
        Times pre = capture(tl);
        String mode = tl.getRippleMode();
        boolean moved = !"gap".equals(mode);
        Timeline.AnchorShiftResult r = tl.endStructural(before);
        Times done = capture(tl);
        restore(tl, pre);
        Map<WaveformOverlayInstance, String> ride = new LinkedHashMap<>();
        for (WaveformOverlayInstance w : tl.getWaveformOverlays()) ride.put(w, w.getAttachedClipId());
        tl.trying = true;
        try {
            tl.setRippleMode(moved ? "gap" : "ripple");
            tl.applyAnchorShift(before);
        } finally {
            tl.setRippleMode(mode);
            tl.trying = false;
        }
        for (Map.Entry<WaveformOverlayInstance, String> w : ride.entrySet()) w.getKey().setAttachedClipId(w.getValue());
        Times other = capture(tl);
        Outcome o = new Outcome(r, done, other, moved);   // (first: it finds what each answer took away)
        restore(tl, done);
        return o;
    }
}
