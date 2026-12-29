package com.fadcam.ui.faditor.audio.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AUD-live: every sound lane of the preview, mixed into one sound, sample by sample on the film's own time.
 *
 * <p>Pieces are read ahead, one decoder for each sound that is heard at once: a lane's next piece is opened when the one
 * before it has been read to its end. An edit ({@link #setPieces}) leaves every piece it did not change as it is, playing on.
 * Everything runs on the thread that calls {@link #mix}, except {@link #setPieces}, which may come from any.
 */
public final class LaneMixer {
    public static final int RATE = 48_000;
    /** How far ahead a piece is opened; one that takes long to open, as much earlier as that ({@link #reach}). */
    static final int AHEAD = RATE * 3 / 2;
    /** A lane may read two pieces at once when the next would be late, as long as there are not more than this altogether. */
    static final int AT_ONCE = 8;
    /** How long a reader goes on for a clip that is another one now. */
    static final int HAND_OVER = RATE * 2 / 5;

    private static final class Open {
        LanePiece piece;
        final PieceSound sound;
        /** The next frame of the piece the sound will give. */
        long next;

        Open(LanePiece p, PieceSound s, long next) { piece = p; sound = s; this.next = next; }
    }

    /** Debug builds' sound proof only: told what every {@link #mix} gave and from which frame. Null in every other run. */
    public static volatile Tap debugTap;

    public interface Tap { void mixed(long at, float[] stereo, int frames); }

    private final PieceSound.Opener opener;
    private final Map<LanePiece, Open> open = new HashMap<>();
    /** Pieces that never overlap, in order: each list needs one decoder at a time. */
    private List<List<LanePiece>> voices = Collections.emptyList();
    private volatile List<LanePiece> wanted;
    private List<LanePiece> pieces = Collections.emptyList();
    private long at;
    private long missed;

    public LaneMixer(PieceSound.Opener opener) { this.opener = opener; }

    /** The pieces as they are from now on. */
    public void setPieces(List<LanePiece> now) { wanted = new ArrayList<>(now); }

    /** The film's frame {@link #mix} gives next. */
    public long position() { return at; }

    /** Frames that should have sounded and were not read in time, since the start. */
    public long missed() { return missed; }

    /** Decoders open now. */
    public int reading() {
        int n = 0;
        for (Open o : open.values()) if (o.sound.reading()) n++;
        return n;
    }

    /** Go on from {@code frame}: what is read already and still ahead is kept. */
    public void seek(long frame) {
        for (Open o : new ArrayList<>(open.values())) {
            long want = Math.max(0, frame - o.piece.start);
            if (want < o.next || frame >= o.piece.end() || o.piece.start > frame + reach(null, o.piece)) close(o);
        }
        at = frame;
        look(false);
    }

    /** While it rests: all that comes within {@link #AHEAD} is being read or has been. */
    public boolean settled() { return look(false); }

    /** Everything that sounds within {@code frames} from here is read far enough to begin. */
    public boolean ready(int frames) {
        look(false);
        for (LanePiece p : pieces) {
            if (p.end() <= at || p.start >= at + frames) continue;
            Open o = open.get(p);
            if (o == null || !o.sound.has((int) Math.min(p.end() - Math.max(p.start, at), RATE / 10))) return false;
        }
        return true;
    }

    /** The next {@code frames} of all lanes together, stereo. */
    public void mix(float[] into, int frames) {
        Arrays.fill(into, 0, frames * 2, 0f);
        look(true);
        for (Open o : new ArrayList<>(open.values())) {
            long from = Math.max(at, o.piece.start), to = Math.min(at + frames, o.piece.end());
            if (to <= from) continue;
            long late = from - o.piece.start - o.next;   // it was not read in time before: leave out what has gone by
            while (late > 0) {
                int n = o.sound.skip((int) Math.min(late, frames));
                if (n <= 0) break;
                o.next += n;
                late -= n;
            }
            int due = (int) (to - from);
            if (late > 0) { missed += due; continue; }
            int got = 0;
            while (got < due) {
                int n = o.sound.add(into, (int) (from - at) + got, due - got);
                if (n < 0) { got = due; o.next = o.piece.length; break; }   // shorter than its place: silence, as in the export
                if (n == 0) break;
                got += n;
                o.next += n;
            }
            missed += due - got;
        }
        Tap tap = debugTap;
        if (tap != null) tap.mixed(at, into, frames);
        at += frames;
        for (Open o : new ArrayList<>(open.values())) if (o.piece.end() <= at) close(o);
    }

    /** How long before it is heard {@code p} is opened: a third of a second more than it takes. */
    private long reach(LanePiece before, LanePiece p) { return Math.max(AHEAD, opener.takes(before, p) + RATE / 3L); }

    public void close() { for (Open o : new ArrayList<>(open.values())) close(o); }

    private void close(Open o) {
        open.remove(o.piece);
        o.sound.close();
    }

    /** Takes a new list of pieces, and opens what comes next; while it plays, nothing that would be over before it is read. */
    private boolean look(boolean playing) {
        List<LanePiece> now = wanted;
        if (now != null) {
            wanted = null;
            take(now);
            voices = voices(pieces);
        }
        int busy = reading();
        boolean all = true;
        for (List<LanePiece> voice : voices) {
            int here = 0;
            LanePiece before = null, reads = null;
            for (LanePiece p : voice) {
                if (p.end() <= at) { before = p; continue; }
                if (p.start > at + reach(before, p)) break;
                int takes = playing ? opener.takes(before, p) : 0;
                if (!open.containsKey(p) && p.end() < at + takes) { before = p; continue; }   // over before it could be heard
                // the lane's reader is still busy: a second one only if this has to be opened anew and would be late otherwise
                if (reads != null && !open.containsKey(p) && (here > 1 || busy >= AT_ONCE || takes == 0 || reads.end() > at + takes * 2L + RATE / 4)) {
                    all &= open.get(reads).sound.has(RATE / 3) || reads.end() >= at + AHEAD;
                    break;
                }
                before = p;
                Open o = open.get(p);
                if (o == null) {
                    long skip = Math.max(0, at - p.start);
                    o = new Open(p, opener.open(p, p.from + skip), skip);
                    open.put(p, o);
                    busy++;
                }
                if (!o.sound.reading()) continue;
                here++;
                if (reads == null) reads = p;
            }
        }
        return all;
    }

    /**
     * The new list, with what is being read kept: a piece cut shorter goes on to its new end, of one made longer only the rest
     * is read. What sounds right now and belongs to another clip since a moment ago (it was cut at the playhead) is carried on
     * by the reader it has for {@link #HAND_OVER}, while the new one is opened: no lane falls silent because of an edit.
     */
    private void take(List<LanePiece> now) {
        List<Open> had = new ArrayList<>(open.values());
        open.clear();
        pieces = new ArrayList<>();
        Map<LanePiece, List<LanePiece>> covered = new HashMap<>();
        for (LanePiece p : now) covered.put(p, new ArrayList<>());
        for (Open o : new ArrayList<>(had)) {
            LanePiece p = o.piece, owner = null;
            long to = p.start;
            if (p.start <= at) {
                long limit = Long.MAX_VALUE;
                for (long x = at; ; ) {   // along the recording that sounds now
                    LanePiece w = null;
                    for (LanePiece c : now) if (c.start <= x && c.end() > x && (c.sameAs(p) || c.line.equals(p.line)) && (w == null || c.sameAs(p))) w = c;
                    if (w == null) break;
                    boolean own = w.sameAs(p);
                    if (!own && limit == Long.MAX_VALUE) limit = x + HAND_OVER;
                    long next = Math.min(Math.min(p.end(), w.end()), limit);
                    if (own) owner = w;
                    covered.get(w).add(w.part(Math.max(w.start, p.start), Math.max(next, x)));
                    to = Math.max(x, next);
                    if (next <= x || next < w.end()) break;
                    x = next;
                }
                if (to <= at) continue;
            } else {
                for (LanePiece c : now) if (c.sameAs(p) && c.end() > p.start && c.start <= p.start) owner = c;
                if (owner == null) continue;
                to = Math.min(p.end(), owner.end());
                covered.get(owner).add(owner.part(p.start, to));
            }
            LanePiece q = (owner == null ? p : new LanePiece(p.key, p.line, p.start, p.length, owner.what, p.from)).part(p.start, to);
            if (open.containsKey(q)) continue;
            had.remove(o);
            o.piece = q;
            o.sound.belongsTo(q);
            open.put(q, o);
            pieces.add(q);
        }
        for (LanePiece p : now) {   // what nobody reads yet
            List<LanePiece> c = covered.get(p);
            Collections.sort(c, (x, y) -> Long.compare(x.start, y.start));
            long done = p.start;
            for (LanePiece q : c) {
                if (q.start > done && q.start > at) pieces.add(p.part(done, q.start));
                done = Math.max(done, q.end());
            }
            if (done < p.end()) pieces.add(c.isEmpty() ? p : p.part(done, p.end()));
        }
        for (Open o : had) o.sound.close();
    }

    /** Pieces shared out so that those in one list never overlap; as many lists as sounds at once. */
    static List<List<LanePiece>> voices(List<LanePiece> all) {
        List<LanePiece> sorted = new ArrayList<>(all);
        Collections.sort(sorted, (a, b) -> Long.compare(a.start, b.start));
        List<List<LanePiece>> out = new ArrayList<>();
        for (LanePiece p : sorted) {
            List<LanePiece> to = null;
            for (List<LanePiece> v : out) if (v.get(v.size() - 1).end() <= p.start) { to = v; break; }
            if (to == null) out.add(to = new ArrayList<>());
            to.add(p);
        }
        return out;
    }
}
