package cc.joycreator.angles;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Several phones filmed the same moment (FLD-e, pick G4). Each phone's recording lies uncut on its own thin lane, lined
 * up with the others; the film itself is made of pieces that each show one of them.
 *
 * <p>Nothing here is a new kind of object. An angle is a hidden, locked picture clip on a video lane, a piece of the
 * film is an ordinary clip, and both carry the take's id ({@link Clip#getTakeId()}). Which angle a piece shows is read
 * from its file, so trimming, moving or splitting a piece needs no bookkeeping.
 *
 * <p>"Take time" is where a moment lies on the angle lanes. It is worked out from the piece itself, so cutting still
 * works after the film was rearranged. No Android here beyond the clip classes: the JVM harness tests it.
 */
public final class Angles {

    /** Closer than this to an edge, a cut changes the whole piece: a sliver of one or two frames is never wanted. */
    public static final long EDGE_MS = 100;

    private Angles() {}

    /** One phone's lane: its name on the timeline and its recordings in order. */
    public static final class Lane {
        @NonNull public final String layerId;
        @NonNull public final List<Clip> clips = new ArrayList<>();

        Lane(@NonNull String layerId) {
            this.layerId = layerId;
        }

        /** The recording that has this moment, or null when this phone was not filming then. */
        @Nullable
        public Clip at(long takeMs) {
            for (Clip c : clips) if (takeMs >= start(c) && takeMs < end(c)) return c;
            return null;
        }

        /** When this phone next has a picture after a moment, or -1. */
        long nextAfter(long takeMs) {
            long best = -1;
            for (Clip c : clips) if (start(c) > takeMs && (best < 0 || start(c) < best)) best = start(c);
            return best;
        }
    }

    /** One phone's recordings before they are on a timeline. */
    public static final class Source {
        @NonNull public final String name;
        @NonNull public final List<Uri> files = new ArrayList<>();
        @NonNull public final List<Long> lengths = new ArrayList<>();
        /** When it began, on any clock all the phones share. */
        public long startMs;

        public Source(@NonNull String name, long startMs) {
            this.name = name;
            this.startMs = startMs;
        }

        long length() {
            long all = 0;
            for (long l : lengths) all += l;
            return all;
        }
    }

    /**
     * Lay a take on an empty timeline: a thin lane for each phone, and the film showing the first phone wherever it
     * filmed. Time 0 is the first moment anyone filmed.
     *
     * @return the stretches the film is made of, in order; their sound belongs under the film at the same places
     */
    @NonNull
    public static List<Piece> lay(@NonNull Timeline tl, @NonNull String takeId, @NonNull List<Source> phones) {
        long zero = Long.MAX_VALUE, last = Long.MIN_VALUE;
        for (Source p : phones) {
            zero = Math.min(zero, p.startMs);
            last = Math.max(last, p.startMs + p.length());
        }
        for (Source p : phones) {
            String lane = tl.createLayerTrack(TrackKind.VIDEO, p.name);
            tl.getOrCreateTrackFlags(lane).collapsed = true;
            long at = p.startMs - zero;
            for (int i = 0; i < p.files.size(); i++) {
                Clip c = new Clip(p.files.get(i), p.lengths.get(i));
                c.setTakeId(takeId);
                c.setLayerId(lane);
                c.setLabel(p.name);
                c.setOverlayStartMs(at);
                c.setOverlayAudioEnabled(false);
                c.setAudioMuted(true);
                c.setHiddenObject(true);
                c.setLockedObject(true);
                tl.addOverlayClip(c);
                at += p.lengths.get(i);
            }
        }
        List<Lane> lanes = lanes(tl, takeId);
        if (lanes.isEmpty()) return new ArrayList<>();
        List<Piece> film = cover(lanes, lanes.get(0), 0, last - zero);
        for (Piece p : film) tl.addClip(film(p, 1f));
        return film;
    }

    /** What a piece of the film shows: which lane, and the moment it is at. */
    public static final class Showing {
        @NonNull public final Lane lane;
        @NonNull public final Clip angle;
        public final long takeMs;

        Showing(Lane lane, Clip angle, long takeMs) {
            this.lane = lane;
            this.angle = angle;
            this.takeMs = takeMs;
        }
    }

    /** A stretch of one recording, in take time. */
    public static final class Piece {
        @NonNull public final Clip angle;
        public final long fromMs, toMs;

        Piece(Clip angle, long fromMs, long toMs) {
            this.angle = angle;
            this.fromMs = fromMs;
            this.toMs = toMs;
        }
    }

    private static long start(Clip angle) {
        return angle.getOverlayStartMs();
    }

    private static long end(Clip angle) {
        return angle.getOverlayStartMs() + angle.getOutPointMs() - angle.getInPointMs();
    }

    /** The lanes of one take, in the order they were laid down. */
    @NonNull
    public static List<Lane> lanes(@NonNull Timeline tl, @Nullable String takeId) {
        Map<String, Lane> by = new LinkedHashMap<>();
        if (takeId == null) return new ArrayList<>();
        for (Clip c : tl.getOverlayClips()) {
            if (!takeId.equals(c.getTakeId()) || c.getLayerId() == null) continue;
            Lane l = by.get(c.getLayerId());
            if (l == null) by.put(c.getLayerId(), l = new Lane(c.getLayerId()));
            l.clips.add(c);
        }
        return new ArrayList<>(by.values());
    }

    /** What a piece of the film shows at a moment of its own recording, or null when it is not from a take. */
    @Nullable
    public static Showing showing(@NonNull Timeline tl, @Nullable Clip piece, long sourceMs) {
        if (piece == null || piece.getTakeId() == null || piece.isOverlayClip()) return null;
        for (Lane l : lanes(tl, piece.getTakeId())) {
            for (Clip a : l.clips) {
                if (a.getSourceUri().toString().equals(piece.getSourceUri().toString())) {
                    return new Showing(l, a, start(a) + sourceMs - a.getInPointMs());
                }
            }
        }
        return null;
    }

    /**
     * Cover a stretch of the take with one lane, and with the others only where that one has nothing. A stretch nobody
     * filmed is left out.
     */
    @NonNull
    public static List<Piece> cover(@NonNull List<Lane> lanes, @NonNull Lane wanted, long fromMs, long toMs) {
        List<Piece> out = new ArrayList<>();
        long t = fromMs;
        while (t < toMs) {
            Clip c = wanted.at(t);
            long until;
            if (c != null) {
                until = end(c);
            } else {
                long back = wanted.nextAfter(t);
                until = back < 0 ? toMs : back;
                for (Lane l : lanes) {
                    c = l.at(t);
                    if (c != null) {
                        until = Math.min(until, end(c));
                        break;
                    }
                }
                if (c == null) {
                    for (Lane l : lanes) {
                        long n = l.nextAfter(t);
                        if (n >= 0) until = Math.min(until, n);
                    }
                }
            }
            until = Math.min(until, toMs);
            if (c != null) out.add(new Piece(c, t, until));
            t = until;
        }
        return out;
    }

    /** A piece of film made from a stretch of an angle: silent, because the take's sound has its own lane. */
    @NonNull
    public static Clip film(@NonNull Piece p, float speed) {
        Clip c = new Clip(p.angle);
        c.setLayerId(null);
        c.setOverlayStartMs(0);
        c.setHiddenObject(false);
        c.setLockedObject(false);
        c.setLabel(null);
        c.setAudioMuted(true);
        c.setInPointMs(p.angle.getInPointMs() + p.fromMs - start(p.angle));
        c.setOutPointMs(p.angle.getInPointMs() + p.toMs - start(p.angle));
        c.setSpeedMultiplier(speed);
        return c;
    }

    /**
     * Cut to an angle: from {@code sourceMs} in this piece to the piece's end, the film shows {@code to}.
     *
     * @return what takes the piece's place, or null when there is nothing to do: it shows that angle already, it is not
     *         from this take, or that phone was not filming then
     */
    @Nullable
    public static List<Clip> cut(@NonNull Timeline tl, @NonNull Clip piece, long sourceMs, @NonNull String toLayerId) {
        long in = piece.getInPointMs(), out = piece.getOutPointMs();
        long at = sourceMs < in + EDGE_MS ? in : sourceMs;
        if (at > out - EDGE_MS) return null;
        Showing now = showing(tl, piece, at);
        if (now == null || now.lane.layerId.equals(toLayerId)) return null;
        List<Lane> lanes = lanes(tl, piece.getTakeId());
        Lane to = null;
        for (Lane l : lanes) if (l.layerId.equals(toLayerId)) to = l;
        if (to == null || to.at(now.takeMs) == null) return null;

        // Where the wanted phone stops early, the film goes back to the angle it showed.
        List<Lane> back = new ArrayList<>();
        back.add(now.lane);
        List<Clip> made = new ArrayList<>();
        if (at > in) {
            Clip before = new Clip(piece);
            before.setOutPointMs(at);
            made.add(before);
        }
        for (Piece p : cover(back, to, now.takeMs, now.takeMs + out - at)) {
            made.add(p.angle == now.angle ? rest(piece, p, now) : film(p, piece.getSpeedMultiplier()));
        }
        return made;
    }

    /** One cut in the film, both ways: what it puts in, and exactly what was there. */
    public static final class Swap {
        private final Timeline tl;
        private final Clip old;
        private final List<Clip> made;
        private List<Transition> blends;

        public Swap(@NonNull Timeline tl, @NonNull Clip old, @NonNull List<Clip> made) {
            this.tl = tl;
            this.old = old;
            this.made = made;
        }

        public void redo() {
            int at = tl.indexOfClip(old);
            if (at < 0) return;
            blends = tl.snapshotTransitions();
            tl.removeClip(old);
            for (int i = made.size() - 1; i >= 0; i--) tl.addClip(at, made.get(i));
            for (int i = 1; i < made.size(); i++) tl.shiftTransitionsAfterSplit(at + i - 1);
            // Titles held by the piece go with the part they stand on.
            if (made.size() > 1) tl.reanchorAfterManualSplit(old.getId(), at, made.size());
            else tl.reanchorAfterJoin(made.get(0).getId(), old.getId());
        }

        public void undo() {
            int at = tl.indexOfClip(made.get(0));
            if (at < 0) return;
            String[] ids = new String[made.size()];
            for (int i = 0; i < ids.length; i++) {
                ids[i] = made.get(i).getId();
                tl.removeClip(made.get(i));
            }
            tl.addClip(at, old);
            tl.restoreTransitions(blends);
            tl.reanchorAfterJoin(old.getId(), ids);
        }
    }

    /** The old angle again: a copy of the piece itself, so its look stays. */
    private static Clip rest(Clip piece, Piece p, Showing now) {
        Clip c = new Clip(piece);
        c.setInPointMs(now.angle.getInPointMs() + p.fromMs - start(now.angle));
        c.setOutPointMs(now.angle.getInPointMs() + p.toMs - start(now.angle));
        return c;
    }
}
