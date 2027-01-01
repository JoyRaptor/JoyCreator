package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * STU-8 C-3: ONE edit bracket. Every edit that can change the clips' length records the timing of every clip and
 * every layer before it and after it, and from the two:
 * <ul>
 *   <li>checks the invariants ({@link #check}): no clip without length, every text anchored to a clip still at that
 *   clip's start plus its offset, and every other layer still over the same footage (in a ripple project it moved
 *   exactly as far as the clip it sat over; in a gap project it did not move);</li>
 *   <li>derives the edit's undo step from the difference ({@link #stepBetween}): the changed clips' trims, speed,
 *   cuts and silence marks go back (Undo) or forward (Redo) by clip id, so a new timing edit needs no hand-written
 *   undo. Layers are not in the step: the editor's Undo already restores every layer to the time recorded before the
 *   step ({@link RiderPositions}).</li>
 * </ul>
 *
 * <p>The moving itself stays where it was: the timeline's structural step ({@link Timeline#beginStructural} /
 * {@link Timeline#endStructural}), closed by the editor's ripple check (STU-5, owner ruling 11-27: any length change
 * offers to move the layers, one undo). This class is the record and the referee around it. Before it, six edits
 * changed clips without the structural step (review section C); the two that changed a clip's length, replacing a
 * clip's file and re-rendering an edited slide, left every layer after them over the wrong footage.</p>
 *
 * <p>Plain Java on the real model classes, tested off the phone ({@code tools/jvm-harness/run-editbracket.sh}).</p>
 */
public final class EditBracket {
    private EditBracket() {}

    /** Edits that put a recorded state back: the layers are restored from their own record afterwards, not rippled. */
    public static boolean putsBack(String where) {
        return where == null || where.startsWith("undo") || where.startsWith("redo") || where.startsWith("jump");
    }

    /** Every clip's and every layer's timing at one moment. Cheap: a few longs per object. */
    public static final class Timing {
        /** Clip id: its start on the timeline. Insertion order is the timeline's order. */
        final Map<String, Long> starts = new LinkedHashMap<>();
        /** Clip id: span on the timeline, in, out, speed (float bits), loop before the footage, the footage's length, its file. */
        final Map<String, long[]> clips = new LinkedHashMap<>();
        final Map<String, List<long[]>> cuts = new LinkedHashMap<>();
        final Map<String, List<long[]>> marks = new LinkedHashMap<>();
        /** Layer key: start (and end where the layer has one). */
        final Map<String, Long> layerStarts = new LinkedHashMap<>();
        /** Text layer key: the clip it is anchored to (absent = floating). */
        final Map<String, String> hosts = new LinkedHashMap<>();
        final Map<String, Long> hostOffsets = new LinkedHashMap<>();
        long trackMs;
        boolean ripple;

        public long trackMs() { return trackMs; }
        public int clipCount() { return starts.size(); }
        public int layerCount() { return layerStarts.size(); }

        @NonNull
        public static Timing capture(@NonNull Timeline tl) {
            Timing t = new Timing();
            java.util.Map<String, Long> starts = tl.captureClipStarts();
            for (int i = 0; i < tl.getClipCount(); i++) {
                Clip c = tl.getClip(i);
                t.starts.put(c.getId(), starts.get(c.getId()));
                t.clips.put(c.getId(), new long[]{tl.getClipSpanMs(i), c.getInPointMs(), c.getOutPointMs(),
                        Float.floatToIntBits(c.getSpeedMultiplier()), c.hasLoopExtension() ? c.getLoopBeforeMs() : 0L,
                        c.getTrimmedDurationMs(), c.getSourceUri() == null ? 0L : c.getSourceUri().hashCode()});
                t.cuts.put(c.getId(), copy(c.getRemovedSpans()));
                t.marks.put(c.getId(), copy(c.getSilenceCandidates()));
            }
            for (TextOverlayItem o : tl.getTextOverlays()) {
                String k = "t:" + o.getId();
                t.layerStarts.put(k, o.getStartMs());
                if (o.getHostClipId() != null) {
                    t.hosts.put(k, o.getHostClipId());
                    t.hostOffsets.put(k, o.getHostOffsetMs());
                }
            }
            for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem s : tl.getSpriteOverlays()) {
                t.layerStarts.put("s:" + s.getId(), s.getStartMs());
            }
            for (Clip c : tl.getOverlayClips()) t.layerStarts.put("p:" + c.getId(), c.getOverlayStartMs());
            // A sound whose stitch is open keeps its own time: nothing the film does is wrong for it.
            for (AudioClip a : tl.getAudioClips()) if (!a.isFreeOfFilm()) t.layerStarts.put("a:" + a.getId(), a.getOffsetMs());
            for (AdjustmentLayer l : tl.getAdjustmentLayers()) t.layerStarts.put("l:" + l.getId(), l.getStartMs());
            for (WaveformOverlayInstance w : tl.getWaveformOverlays()) {
                // An attached visualiser re-derives its window from its clip; it is not rippled, so not judged here.
                if (w.getAttachedClipId() == null) t.layerStarts.put("w:" + w.getId(), w.getStartMs());
            }
            for (AudioCrossfade x : tl.getAudioCrossfades()) {
                if (!FadesAlong.freeOfFilm(tl, x)) t.layerStarts.put("x:" + x.getId(), x.getStartMs());
            }
            t.trackMs = tl.getVideoTrackDurationMs();
            t.ripple = !"gap".equals(tl.getRippleMode());
            return t;
        }
    }

    /** What one bracketed edit did, and anything wrong after it. */
    public static final class Report {
        @NonNull public final String where;
        public final long lengthChangeMs;
        public final int clipsChanged;
        public final int layersMoved;
        @NonNull public final List<String> problems;

        Report(@NonNull String where, long lengthChangeMs, int clipsChanged, int layersMoved, @NonNull List<String> problems) {
            this.where = where;
            this.lengthChangeMs = lengthChangeMs;
            this.clipsChanged = clipsChanged;
            this.layersMoved = layersMoved;
            this.problems = problems;
        }

        public boolean ok() { return problems.isEmpty(); }

        /** One log line: {@code EDITBRACKET[where] change=-4000 clips=1 layersMoved=2 problems=0}. */
        @NonNull
        public String line() {
            StringBuilder b = new StringBuilder("EDITBRACKET[").append(where).append("] change=").append(lengthChangeMs)
                    .append(" clips=").append(clipsChanged).append(" layersMoved=").append(layersMoved)
                    .append(" problems=").append(problems.size());
            for (String p : problems) b.append(" | ").append(p);
            return b.toString();
        }
    }

    /**
     * The invariants after an edit that opened with [before] and has just closed its structural step.
     *
     * <ol>
     *   <li>No clip is without length.</li>
     *   <li>Every text anchored to a clip starts at that clip's start plus its offset.</li>
     *   <li>Every other layer that was there before and still is sits over the same footage: in a ripple project it
     *   moved as far as the latest clip that started at or before it (the clip it sat over, or the last clip for a
     *   layer past the clips), and on with the footage where that clip got a new speed or had its start dragged; in a gap project it did not move. A layer whose clip went is not judged (the edit's
     *   own question settles it), nor is any layer after an edit that puts a recorded state back.</li>
     * </ol>
     */
    @NonNull
    public static Report check(@NonNull String where, @NonNull Timeline tl, @NonNull Timing before) {
        Timing after = Timing.capture(tl);
        List<String> problems = new ArrayList<>();
        int clipsChanged = 0;
        for (Map.Entry<String, long[]> e : after.clips.entrySet()) {
            long[] was = before.clips.get(e.getKey());
            if (was == null || !java.util.Arrays.equals(was, e.getValue())
                    || !sameSpans(before.cuts.get(e.getKey()), after.cuts.get(e.getKey()))) clipsChanged++;
            if (e.getValue()[0] <= 0) problems.add("clip " + e.getKey() + " has no length");
        }
        for (Map.Entry<String, String> e : after.hosts.entrySet()) {
            Long hostStart = after.starts.get(e.getValue());
            if (hostStart == null) continue;                 // orphaned: the delete's own question settles it
            long want = hostStart + after.hostOffsets.get(e.getKey());
            long got = after.layerStarts.get(e.getKey());
            if (got != want) problems.add(e.getKey() + " at " + got + ", its clip says " + want);
        }
        int moved = 0;
        for (Map.Entry<String, Long> e : after.layerStarts.entrySet()) {
            Long was = before.layerStarts.get(e.getKey());
            if (was == null) continue;                       // the edit made it
            if (was.longValue() != e.getValue().longValue()) moved++;
            if (putsBack(where) || after.hosts.containsKey(e.getKey())) continue;
            Long want = expectedStart(was, before, after);
            if (want != null && want.longValue() != e.getValue().longValue()) {
                problems.add(e.getKey() + " at " + e.getValue() + ", its footage is at " + want + " (was " + was + ")");
            }
        }
        return new Report(where, after.trackMs - before.trackMs, clipsChanged, moved, problems);
    }

    /** Where a floating layer that started at [was] belongs after the edit, or null when that is not decided here. */
    static Long expectedStart(long was, @NonNull Timing before, @NonNull Timing after) {
        if (!before.ripple) return was;
        String host = null;
        long hostStart = Long.MIN_VALUE;
        for (Map.Entry<String, Long> c : before.starts.entrySet()) {
            long s = c.getValue();
            if (s <= was && s > hostStart) { hostStart = s; host = c.getKey(); }
        }
        if (host == null) return was;                       // before every clip: nothing before it moved
        Long now = after.starts.get(host);
        if (now == null) return null;                       // its clip went
        long[] c = before.clips.get(host), d = after.clips.get(host);
        long in = was - hostStart;
        if (c != null && d != null && c[3] != d[3]) in = SpeedSpan.sameMoment(in, c[4], c[5], d[5]);
        else if (c != null && d != null && c[1] != d[1] && c[5] != d[5] && c[6] == d[6]) {   // its start was dragged (StartDrag)
            long x = in - c[4], front = StartDrag.front(Float.intBitsToFloat((int) c[3]), c[1], d[1]);
            if (x == 0 && front < 0) return null;           // dragged out: what an earlier drag took away goes back to its own place
            if (x >= c[5]) in += d[5] - c[5];
            else if (x >= 0) in = c[4] + Math.max(0L, x - front);
        }
        return now + in;
    }

    /** An undo step derived from two timings: the changed clips' trims, speed, cuts and silence marks, by clip id. */
    public static final class TimingStep {
        private final Timeline tl;
        private final Map<String, long[]> clipsBefore = new LinkedHashMap<>(), clipsAfter = new LinkedHashMap<>();
        private final Map<String, List<long[]>> cutsBefore = new LinkedHashMap<>(), cutsAfter = new LinkedHashMap<>();
        private final Map<String, List<long[]>> marksBefore = new LinkedHashMap<>(), marksAfter = new LinkedHashMap<>();

        TimingStep(@NonNull Timeline tl) { this.tl = tl; }

        /** Nothing changed: record no step (one press, one step; no press, no step). */
        public boolean isEmpty() { return clipsBefore.isEmpty(); }

        public void undo() { put(clipsBefore, cutsBefore, marksBefore); }

        public void redo() { put(clipsAfter, cutsAfter, marksAfter); }

        private void put(Map<String, long[]> clips, Map<String, List<long[]>> cuts, Map<String, List<long[]>> marks) {
            for (int i = 0; i < tl.getClipCount(); i++) {
                Clip c = tl.getClip(i);
                long[] v = clips.get(c.getId());
                if (v == null) continue;
                c.setInPointMs(v[1]);
                c.setOutPointMs(v[2]);
                c.setSpeedMultiplier(Float.intBitsToFloat((int) v[3]));
                c.setRemovedSpans(copy(cuts.get(c.getId())));
                c.setSilenceCandidates(copy(marks.get(c.getId())));
            }
        }
    }

    /**
     * The undo step between two timings of the same clips. A clip that only one of them has is left out: adding and
     * removing clips is the edit's own action (it needs the clip object), not a timing difference.
     */
    @NonNull
    public static TimingStep stepBetween(@NonNull Timeline tl, @NonNull Timing before, @NonNull Timing after) {
        TimingStep s = new TimingStep(tl);
        for (Map.Entry<String, long[]> e : after.clips.entrySet()) {
            String id = e.getKey();
            long[] was = before.clips.get(id);
            if (was == null) continue;
            boolean same = was[1] == e.getValue()[1] && was[2] == e.getValue()[2] && was[3] == e.getValue()[3]
                    && sameSpans(before.cuts.get(id), after.cuts.get(id))
                    && sameSpans(before.marks.get(id), after.marks.get(id));
            if (same) continue;
            s.clipsBefore.put(id, was.clone());
            s.clipsAfter.put(id, e.getValue().clone());
            s.cutsBefore.put(id, copy(before.cuts.get(id)));
            s.cutsAfter.put(id, copy(after.cuts.get(id)));
            s.marksBefore.put(id, copy(before.marks.get(id)));
            s.marksAfter.put(id, copy(after.marks.get(id)));
        }
        return s;
    }

    @NonNull
    static List<long[]> copy(List<long[]> src) {
        List<long[]> out = new ArrayList<>();
        if (src != null) for (long[] s : src) out.add(s.clone());
        return out;
    }

    static boolean sameSpans(List<long[]> a, List<long[]> b) {
        int na = a == null ? 0 : a.size(), nb = b == null ? 0 : b.size();
        if (na != nb) return false;
        for (int i = 0; i < na; i++) if (!java.util.Arrays.equals(a.get(i), b.get(i))) return false;
        return true;
    }
}
