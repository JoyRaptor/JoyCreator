package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.markers.MarkerWorkspace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The editor's bookmarks and regions, as the timeline knows them (STU-regioncut): they go with their footage as the layers do.
 * Not saved with the project: they have a file of their own, which the editor writes when {@link #changed}.
 *
 * <p>A mark goes with the film clip under it, by the layers' rule ({@link MovedStarts}), and stays on its moment through a new
 * speed. Beyond that rule, because a mark names a moment and not a thing: one whose film was cut away lands on the seam; a
 * region's two ends go each with their own film, its end by the last moment inside it, so a region that ends on a seam does not
 * grow into what is put in after it; and a region that lost all its film goes with it. Lost to a clip's own
 * start dragged in, it is back when that start is dragged out again.</p>
 */
public final class FilmMarks {

    @Nullable private MarkerWorkspace.State state;
    /** As last handed over or saved. */
    @Nullable private MarkerWorkspace.State saved;
    private boolean quiet;
    private final List<MarkerWorkspace.Region> untold = new ArrayList<>();

    @Nullable private Map<String, Long> opened;
    private final List<Lay> was = new ArrayList<>();
    private final Set<String> layersWere = new HashSet<>();
    /** Regions gone with a start dragged in, by clip, its start, its speed and their own id ({@link StartDrag#key}). */
    private final Map<String, MarkerWorkspace.Region> cutAway = new HashMap<>();

    /** The marks the editor shows from now on; the same object, so what moves here has moved there. */
    public void set(@Nullable MarkerWorkspace.State s) {
        state = s;
        saved = s == null ? null : s.copy();
    }

    @Nullable public MarkerWorkspace.State state() { return state; }

    /** The marks as they were at {@link #set}. */
    @Nullable public MarkerWorkspace.State before() { return saved; }

    /** An edit moved a mark or took one away since {@link #set}. */
    public boolean changed() {
        if (state == null || saved == null) return false;
        if (state.points.size() != saved.points.size() || state.regions.size() != saved.regions.size()) return true;
        for (int i = 0; i < state.points.size(); i++) {
            MarkerWorkspace.Point a = state.points.get(i), b = saved.points.get(i);
            if (!Objects.equals(a.id, b.id) || a.timeMs != b.timeMs) return true;
        }
        for (int i = 0; i < state.regions.size(); i++) {
            MarkerWorkspace.Region a = state.regions.get(i), b = saved.regions.get(i);
            if (!Objects.equals(a.id, b.id) || a.inMs != b.inMs || a.outMs != b.outMs) return true;
        }
        return false;
    }

    /** What goes until the next {@link #noteGone} goes by Undo or Redo: nobody is told. */
    public void quietly() { quiet = true; }

    /** Before a save: the regions gone since the last one are to be told about, unless Undo or Redo took them. */
    public boolean noteGone() {
        boolean tell = !quiet;
        quiet = false;
        if (!tell || state == null || saved == null) { untold.clear(); return false; }
        for (MarkerWorkspace.Region r : saved.regions) if (r != null && region(state, r.id) == null) untold.add(r);
        return !untold.isEmpty();
    }

    /** The names of the regions that went and are still gone, told once. */
    @NonNull
    public List<String> takeGone() {
        List<String> names = new ArrayList<>();
        for (MarkerWorkspace.Region r : untold) if (state != null && region(state, r.id) == null) names.add(r.name);
        untold.clear();
        return names;
    }

    @Nullable
    static MarkerWorkspace.Region region(@NonNull MarkerWorkspace.State s, @Nullable String id) {
        for (MarkerWorkspace.Region r : s.regions) if (r != null && r.id != null && r.id.equals(id)) return r;
        return null;
    }

    static void remove(@NonNull MarkerWorkspace.State s, @NonNull MarkerWorkspace.Region r) {
        s.regions.remove(r);
        if (r.id != null && r.id.equals(s.activeRegionId)) {
            s.activeRegionId = null;
            s.loopEnabled = false;
        }
    }

    /** Every mark {@code then} knows at the time it has there, regions gone since back in their place; others are left alone. */
    static void putBack(@Nullable MarkerWorkspace.State now, @Nullable MarkerWorkspace.State then) {
        if (now == null || then == null) return;
        for (MarkerWorkspace.Point p : now.points) {
            for (MarkerWorkspace.Point w : then.points) if (p.id != null && p.id.equals(w.id)) p.timeMs = w.timeMs;
        }
        for (int i = 0; i < then.regions.size(); i++) {
            MarkerWorkspace.Region w = then.regions.get(i), r = region(now, w.id);
            if (r != null) {
                r.inMs = w.inMs;
                r.outMs = w.outMs;
                continue;
            }
            now.regions.add(Math.min(i, now.regions.size()), w.copy());
            if (now.activeRegionId == null && w.id != null && w.id.equals(then.activeRegionId)) {
                now.activeRegionId = w.id;
                now.loopEnabled = then.loopEnabled;
            }
        }
    }

    /** The outermost structural edit opens: the film as it lies. */
    void open(@NonNull Timeline tl, @NonNull Map<String, Long> bracket) {
        opened = null;
        quiet = false;
        was.clear();
        layersWere.clear();
        if (state == null || (state.points.isEmpty() && state.regions.isEmpty() && cutAway.isEmpty())) return;
        opened = bracket;
        was.addAll(film(tl));
        for (Clip c : tl.getOverlayClips()) layersWere.add(c.getId());
    }

    /** The edit {@code bracket} opened is done and the layers go with the film: so do the marks. */
    void follow(@NonNull Timeline tl, @NonNull Map<String, Long> bracket) {
        if (state == null || opened != bracket) return;
        Now now = new Now(tl);
        for (MarkerWorkspace.Point p : state.points) if (p != null) p.timeMs = now.at(p.id, p.timeMs, p.timeMs).ms;
        for (MarkerWorkspace.Region r : new ArrayList<>(state.regions)) {
            if (r == null) continue;
            Spot in = now.at(r.id + ":in", r.inMs, r.inMs);
            if (r.outMs <= r.inMs) {                       // still being set: one moment
                r.inMs = r.outMs = in.ms;
                continue;
            }
            Spot out = now.at(r.id + ":out", r.outMs - 1, r.outMs);
            lay(r, in, out, now.parted(in.over, out.over));
            if (!state.regions.contains(r) && in.over == out.over) {
                Lay k = was.get(in.over), n = now.stayed.get(k.id);
                if (dragged(k, n)) cutAway.put(StartDrag.key(k.id, n.in, k.speed, r.id), r.copy());
            }
        }
        for (Lay k : was) {
            Lay n = now.stayed.get(k.id);
            if (!dragged(k, n)) continue;
            // Still there: what an earlier drag, undone since, remembered of it is over.
            for (MarkerWorkspace.Region r : state.regions) if (r != null) cutAway.remove(StartDrag.key(k.id, n.in, k.speed, r.id));
            String mine = StartDrag.key(k.id, k.in, k.speed, "");
            for (Map.Entry<String, MarkerWorkspace.Region> e : new ArrayList<>(cutAway.entrySet())) {
                if (!e.getKey().startsWith(mine) || region(state, e.getValue().id) != null) continue;
                MarkerWorkspace.Region r = e.getValue().copy();
                r.inMs = n.start + k.lead + now.shift(k, n, r.id + ":in", k.lead);
                r.outMs = n.start + k.lead + now.shift(k, n, r.id + ":out", k.lead);
                if (r.outMs > r.inMs) state.regions.add(r);
                else cutAway.put(StartDrag.key(k.id, n.in, k.speed, r.id), r);
            }
        }
    }

    /** The marks after a cut that maps every moment of the old timeline onto the new one. */
    void follow(@NonNull SoundCutRipple how) {
        if (state == null) return;
        for (MarkerWorkspace.Point p : state.points) if (p != null) p.timeMs = Math.max(0L, how.map(p.timeMs));
        for (MarkerWorkspace.Region r : new ArrayList<>(state.regions)) {
            if (r == null) continue;
            long in = how.map(r.inMs), out = r.outMs <= r.inMs ? in : how.mapOut(r.inMs, in, r.outMs);
            if (r.outMs <= r.inMs) r.inMs = r.outMs = Math.max(0L, in);
            else lay(r, new Spot(in, out <= in, -1), new Spot(out, out <= in, -1), false);
        }
    }

    /** The clip's own start was dragged: another one in the same file, and another length. */
    private static boolean dragged(@NonNull Lay k, @Nullable Lay n) {
        return n != null && n.in != k.in && n.length != k.length && n.speed == k.speed && Objects.equals(n.source, k.source);
    }

    private void lay(@NonNull MarkerWorkspace.Region r, @NonNull Spot in, @NonNull Spot out, boolean parted) {
        if (in.cut && out.cut && out.ms <= in.ms) {
            remove(state, r);
            return;
        }
        long length = r.outMs - r.inMs;
        r.inMs = in.ms;
        r.outMs = parted ? in.ms + length : Math.max(in.ms + 1, out.ms);
    }

    /** Where a moment went, whether its film is gone, and which clip it lay over. */
    private static final class Spot {
        final long ms;
        final boolean cut;
        final int over;

        Spot(long ms, boolean cut, int over) {
            this.ms = Math.max(0L, ms);
            this.cut = cut;
            this.over = over;
        }
    }

    /** A clip as it lies: enough to find a moment of its footage again. */
    private static final class Lay {
        final String id;
        final Object source;
        final long start, span, lead, in, out, length, whole;
        final float speed;
        final boolean blank, loops;

        Lay(@NonNull Clip c, long start, long span) {
            id = c.getId();
            source = c.getSourceUri();
            this.start = start;
            this.span = span;
            loops = c.hasLoopExtension();
            lead = loops ? c.getLoopBeforeMs() : 0L;
            in = c.getInPointMs();
            out = c.getOutPointMs();
            length = c.getTrimmedDurationMs();
            whole = c.getSourceDurationMs();
            speed = c.getSpeedMultiplier();
            blank = SpineTail.isAutoBlank(c);
        }

        /** The moment of the footage {@code at} ms into the clip. */
        double film(long at) { return in + SpeedSpan.mediaExact(speed, at - lead); }
    }

    @NonNull
    private static List<Lay> film(@NonNull Timeline tl) {
        List<Lay> out = new ArrayList<>();
        long[] starts = tl.clipStarts();
        for (int i = 0; i < starts.length; i++) out.add(new Lay(tl.getClip(i), starts[i], tl.getClipSpanMs(i)));
        return out;
    }

    /** The film after the edit, asked where a moment of before is. */
    private final class Now {
        /** By id: the clips still in the film; their order among themselves; clips that left it for a lane. */
        final Map<String, Lay> stayed = new HashMap<>(), lifted = new HashMap<>();
        final Map<String, Integer> order = new HashMap<>();
        /** Clips the edit made. */
        final List<Lay> fresh = new ArrayList<>();
        boolean newFilm;
        final StartDrag startDrag;

        Now(@NonNull Timeline tl) {
            startDrag = tl.startDrag;
            Set<String> old = new HashSet<>();
            for (Lay l : was) old.add(l.id);
            for (Lay l : FilmMarks.film(tl)) {
                if (old.contains(l.id)) {
                    order.put(l.id, order.size());
                    stayed.put(l.id, l);
                } else if (!l.blank) {
                    fresh.add(l);
                    newFilm = true;
                }
            }
            for (Clip c : tl.getOverlayClips()) {
                if (layersWere.contains(c.getId())) continue;
                Lay l = new Lay(c, c.getOverlayStartMs(), Long.MAX_VALUE / 4);
                if (old.contains(l.id)) lifted.put(l.id, l); else fresh.add(l);
            }
        }

        /** How far the mark {@code at} ms into the clip goes, whose own start was dragged. */
        long shift(@NonNull Lay k, @NonNull Lay n, @Nullable String mark, long at) {
            return startDrag.shift(k.id, "mark " + mark, k.speed, k.in, n.in, at, k.lead, k.length, n.length);
        }

        /** Where {@code ms} is now, going with the film that {@code by} lay over ({@code by}: itself, or the moment before it). */
        @NonNull
        Spot at(@Nullable String mark, long by, long ms) {
            int i = -1;
            for (int j = 0; j < was.size(); j++) {
                if (was.get(j).start <= by && (i < 0 || was.get(j).start > was.get(i).start)) i = j;
            }
            if (i < 0) return new Spot(ms, false, i);
            Lay k = was.get(i);
            boolean over = by < k.start + k.span;
            Lay n = stayed.containsKey(k.id) ? stayed.get(k.id) : lifted.get(k.id);
            if (n != null) {
                if (n.speed != k.speed) {
                    return new Spot(n.start + SpeedSpan.sameMoment(ms - k.start, k.lead, k.length, n.length), false, i);
                }
                if (dragged(k, n) && (!over || k.loops || k.film(by - k.start) < n.out)) {
                    long at = ms - k.start;
                    return new Spot(n.start + at + shift(k, n, mark, at),
                            over && StartDrag.cutAway(k.speed, k.in, n.in, by - k.start, k.lead), i);
                }
                // Its end came in past this moment. (Not when the app only learnt how long the film really is.)
                boolean cut = over && n.whole == k.whole && by - k.start >= n.span
                        && (n.in == k.in || (!k.loops && k.film(by - k.start) >= n.out));
                if (cut && !k.loops) {                          // or the rest of it became a clip of its own in the same edit
                    double film = k.film(by - k.start);
                    for (Lay p : fresh) {
                        if (Objects.equals(p.source, k.source) && p.start >= n.start + n.span && p.in >= n.out && film >= p.in && film < p.out) {
                            return new Spot(p.start + p.lead + SpeedSpan.editorRound(p.speed, k.film(ms - k.start) - p.in), false, i);
                        }
                    }
                }
                return new Spot(cut ? n.start + n.span : ms + n.start - k.start, cut, i);
            }
            if (!over || k.blank) return new Spot(ms + before(by), false, i);
            double film = k.film(by - k.start);
            Lay next = null, last = null;
            for (Lay p : fresh) {
                if (!Objects.equals(p.source, k.source) || p.out <= k.in || p.in >= k.out) continue;
                if (film >= p.in && film < p.out) {
                    return new Spot(p.start + p.lead + SpeedSpan.editorRound(p.speed, k.film(ms - k.start) - p.in), false, i);
                }
                if (p.in > film && (next == null || p.in < next.in)) next = p;
                if (last == null || p.out > last.out) last = p;
            }
            if (last == null && newFilm || k.loops && last != null) return new Spot(ms + before(by), false, i);   // other film in its place
            if (next != null) return new Spot(next.start, true, i);
            if (last != null) return new Spot(last.start + last.lead + last.length, true, i);
            for (int j = i + 1; j < was.size(); j++) {
                Lay s = stayed.get(was.get(j).id);
                if (s != null) return new Spot(s.start, true, i);
            }
            for (int j = i - 1; j >= 0; j--) {
                Lay s = stayed.get(was.get(j).id);
                if (s != null) return new Spot(s.start + s.span, true, i);
            }
            return new Spot(0L, true, i);
        }

        /** How far the last clip still there that started at or before {@code ms} moved. */
        private long before(long ms) {
            Lay from = null;
            for (Lay l : was) if (l.start <= ms && stayed.containsKey(l.id) && (from == null || l.start > from.start)) from = l;
            return from == null ? 0L : stayed.get(from.id).start - from.start;
        }

        /** Whether the clips from {@code a} to {@code b} no longer lie one after another in that order. */
        boolean parted(int a, int b) {
            int last = -1;
            for (int j = Math.max(0, a); j <= b; j++) {
                Integer at = order.get(was.get(j).id);
                if (at == null) continue;
                if (last >= 0 && at != last + 1) return true;
                last = at;
            }
            return false;
        }
    }
}
