package cc.joycreator.film;

import androidx.annotation.NonNull;

import com.fadcam.FLog;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads the opening of every piece of a film ({@link FilmPieces}). Never on the main thread: a long recording on a memory
 * card has thousands. Ask {@link PieceShelf}, which keeps what was found.
 *
 * <p>A piece says when it starts, or its frames' lengths are added up: listed one by one (our own recorder), or named once
 * for the piece or for the whole track (ffmpeg, OBS). Only one that names none at all is taken for 2 seconds.
 * A take stopped on the first picture of a piece lists that picture as 0 long: the piece starts with it and lasts as long
 * as the sound beside it.
 */
final class PieceScan {
    private static final long NO_LENGTH_US = 2_000_000L;
    private static final int LENGTHS_LISTED = 0x100;
    private static final long NOT_YET = Long.MAX_VALUE;

    private final Boxes boxes;
    private long ticks = 1000;
    private int picture;                                        // the picture track's number, 0 when there is none
    private final Map<Integer, Long> usual = new HashMap<>();   // a frame's length where a piece names none, by track

    private int count;
    private long[] at = new long[256], bytes = new long[256], startUs = new long[256], lengthUs = new long[256];
    private long nextUs, oldUs;
    private long shortUs;                                       // see FilmPieces.shortUs; of the last piece only
    private long clockUs = NOT_YET;                             // the earliest start of any track: the film counts from it
    private boolean moves;                                      // the pieces' own start times have been seen to move on
    private long soundAt = -1, soundEndUs;                      // a piece with only sound waits for its picture
    private final Map<Integer, Long> clocks = new HashMap<>();  // ticks in a second, by track

    private PieceScan(Boxes boxes) { this.boxes = boxes; }

    /** With nothing in it, and not {@link FilmPieces#complete}, when the film cannot be opened. */
    @NonNull
    static FilmPieces of(@NonNull File film) {
        try (FileInputStream in = new FileInputStream(film)) {
            return of(in.getChannel());
        } catch (IOException e) {
            FLog.w("PieceScan", "a film could not be opened", e);
            return new FilmPieces(0, new long[0], new long[0], new long[0], new long[0], 0, 0, 1000, false, 0);
        }
    }

    /** The same for a film that is open already; it stays open. */
    @NonNull
    static FilmPieces of(@NonNull FileChannel film) throws IOException {
        PieceScan s = new PieceScan(new Boxes(film));
        boolean whole = true;
        try {
            s.header();
            for (Boxes.Box b = s.boxes.at(0, s.boxes.length); b != null; b = s.boxes.at(b.end, s.boxes.length)) {
                if (b.is("moof")) s.piece(b);
            }
            int last = s.count - 1;                             // the sound may go on after the last picture
            if (s.shortUs > 0) s.shortUs = Math.max(s.shortUs, s.soundEndUs);
            if (last >= 0) s.lengthUs[last] = Math.max(s.lengthUs[last], s.soundEndUs - s.startUs[last]);
        } catch (IOException e) {
            FLog.w("PieceScan", "a film could not be read to its end", e);
            whole = false;
        }
        return new FilmPieces(s.count, s.at, s.bytes, s.startUs, s.lengthUs, s.oldUs, s.shortUs, s.ticks, whole, s.clockUs == NOT_YET ? 0 : s.clockUs);
    }

    // ---- what holds for the whole film

    private void header() throws IOException {
        Boxes.Box moov = find("moov", 0, boxes.length);
        if (moov == null) return;
        long own = 0, first = 0, all = 0;
        int tracks = 0;
        for (Boxes.Box b = boxes.at(moov.body, moov.end); b != null; b = boxes.at(b.end, moov.end)) {
            if (b.is("mvhd")) {
                all = ticksOf(b);
            } else if (b.is("mvex")) {
                for (Boxes.Box t = boxes.at(b.body, b.end); t != null; t = boxes.at(t.end, b.end)) {
                    if (t.is("trex")) usual.put(boxes.i32(t.body + 4), boxes.u32(t.body + 12));
                }
            } else if (b.is("trak")) {
                tracks++;
                Boxes.Box media = find("mdia", b.body, b.end);
                if (media == null) continue;
                Boxes.Box clock = find("mdhd", media.body, media.end), kind = find("hdlr", media.body, media.end);
                long t = clock == null ? 0 : ticksOf(clock);
                if (t <= 0) continue;
                if (first == 0) first = t;
                Boxes.Box head = find("tkhd", b.body, b.end);
                int number = head == null ? tracks : boxes.i32(head.body + (longDates(head) ? 20 : 12));
                clocks.put(number, t);
                if (own == 0 && kind != null && boxes.i32(kind.body + 8) == Boxes.name("vide")) {
                    own = t;
                    picture = number;
                }
            }
        }
        for (long t : new long[]{all, first, own}) if (t > 0) ticks = t;   // the picture's own clock before any other
    }

    private Boxes.Box find(String name, long from, long limit) throws IOException {
        for (Boxes.Box b = boxes.at(from, limit); b != null; b = boxes.at(b.end, limit)) if (b.is(name)) return b;
        return null;
    }

    private boolean longDates(Boxes.Box b) throws IOException { return boxes.i32(b.body) >>> 24 != 0; }

    private long ticksOf(Boxes.Box b) throws IOException { return boxes.u32(b.body + (longDates(b) ? 20 : 12)); }

    // ---- the pieces

    /** One track's share of a piece. */
    private static final class Part {
        int track;
        long ticks, oldTicks, start = -1;
        boolean listed;                                         // its frames' lengths are written one by one, even if they are 0
    }

    private void piece(Boxes.Box moof) throws IOException {
        Part shown = null, first = null;
        long oldShown = 0, oldFirst = 0, endUs = 0;
        for (Boxes.Box b = boxes.at(moof.body, moof.end); b != null; b = boxes.at(b.end, moof.end)) {
            if (!b.is("traf")) continue;
            Part p = part(b);
            if (p.track <= 0) continue;
            if (count == 0) {                                   // up to the first picture
                Long clock = clocks.get(p.track);
                clockUs = Math.min(clockUs, p.start < 0 || clock == null ? 0 : us(p.start, clock));
            }
            if (p.start >= 0) endUs = Math.max(endUs, us(p.start + p.ticks, clockOf(p)));
            if (first == null || first.ticks == 0) first = p;
            if (oldFirst == 0) oldFirst = p.oldTicks;
            if (p.track != picture) continue;
            if (shown == null || shown.ticks == 0) shown = p;
            if (oldShown == 0) oldShown = p.oldTicks;
        }
        boolean one = shown != null && shown.ticks == 0 && shown.listed && shown.start >= 0;
        Part by = one || shown != null && shown.ticks > 0 ? shown : first;
        long plays = one ? Math.max(0, endUs - us(shown.start)) : by == null ? 0 : us(by.ticks, clockOf(by)), listed = us(oldShown > 0 ? oldShown : oldFirst);
        oldUs += listed > 0 ? listed : NO_LENGTH_US;
        if (picture != 0 && shown == null && first != null && first.start >= 0) {
            if (soundAt < 0) soundAt = moof.at;                 // sound and picture take turns: you jump to a picture
            Long clock = clocks.get(first.track);
            if (clock != null) soundEndUs = Math.max(soundEndUs, us(first.start + first.ticks, clock) - clockUs);
            return;
        }
        shortUs = one ? saidShort(first) : 0;
        if (by != null && by.start >= 0) {
            long starts = Math.max(0, us(by.start, clockOf(by)) - clockUs);
            if (count == 0) {
                nextUs = starts;
            } else if (moves || starts > startUs[count - 1]) {  // a writer that leaves them all at 0 says nothing
                moves = true;
                nextUs = Math.max(starts, startUs[count - 1]);
                lengthUs[count - 1] = nextUs - startUs[count - 1];
            }
        }
        Boxes.Box data = boxes.at(moof.end, boxes.length);
        add(moof.at, moof.size() + (data != null && data.is("mdat") ? data.size() : 0), plays > 0 || one ? plays : NO_LENGTH_US);
    }

    /** What the film would last by the old way with one last picture: it took the sound beside it for the piece, by the picture's clock. */
    private long saidShort(Part sound) {
        long starts = sound.start < 0 ? -1 : Math.max(0, us(sound.start) - clockUs), next = nextUs;
        if (starts >= 0 && count == 0) next = starts;
        else if (starts >= 0 && (moves || starts > startUs[count - 1])) next = Math.max(starts, startUs[count - 1]);
        return next + (sound.ticks > 0 ? us(sound.ticks) : NO_LENGTH_US);
    }

    /** A track counts by a clock of its own: sound read by the picture's came out half as long (CAP-lengthlie). */
    private long clockOf(Part p) {
        Long own = clocks.get(p.track);
        return own == null ? ticks : own;
    }

    private long us(long t) { return us(t, ticks); }

    /** A clock that counts from 1970 would not fit when multiplied first. */
    private static long us(long t, long second) { return t / second * 1_000_000L + t % second * 1_000_000L / second; }

    private void add(long place, long size, long plays) {
        if (count == at.length) {
            at = Arrays.copyOf(at, count * 2);
            bytes = Arrays.copyOf(bytes, count * 2);
            startUs = Arrays.copyOf(startUs, count * 2);
            lengthUs = Arrays.copyOf(lengthUs, count * 2);
        }
        at[count] = soundAt < 0 ? place : soundAt;
        bytes[count] = place + size - at[count];
        soundAt = -1;
        startUs[count] = nextUs;
        lengthUs[count++] = plays;
        nextUs += plays;
    }

    private Part part(Boxes.Box traf) throws IOException {
        Part p = new Part();
        long frame = 0;
        for (Boxes.Box b = boxes.at(traf.body, traf.end); b != null; b = boxes.at(b.end, traf.end)) {
            if (b.is("tfhd")) {
                int says = boxes.i32(b.body);
                p.track = boxes.i32(b.body + 4);
                Long known = usual.get(p.track);
                frame = known == null ? 0 : known;
                if ((says & 8) != 0) frame = boxes.u32(b.body + 8 + ((says & 1) != 0 ? 8 : 0) + ((says & 2) != 0 ? 4 : 0));
            } else if (b.is("tfdt") && boxes.has(b.body, longDates(b) ? 12 : 8)) {
                p.start = longDates(b) ? boxes.i64(b.body + 4) : boxes.u32(b.body + 4);
            } else if (b.is("trun")) {
                boolean listed = (boxes.i32(b.body) & LENGTHS_LISTED) != 0;
                long run = listed ? listed(b) : boxes.u32(b.body + 4) * frame;
                p.ticks += run;                                 // a piece may hold several runs
                p.listed |= listed;
                p.oldTicks = listed ? run : 0;                  // the old way counted only the last
            }
        }
        return p;
    }

    /** The frames' lengths, listed one by one: in each frame's row the length comes first. */
    private long listed(Boxes.Box run) throws IOException {
        int says = boxes.i32(run.body);
        long frames = boxes.u32(run.body + 4), from = run.body + 8, sum = 0;
        if ((says & 1) != 0) from += 4;
        if ((says & 4) != 0) from += 4;
        int row = 4 * Integer.bitCount(says & 0xF00);
        if (frames > (boxes.length - from) / row) return 0;     // the list runs out of the file: it says nothing
        for (long i = 0; i < frames; i++) sum += boxes.u32(from + i * row);
        return sum;
    }
}
