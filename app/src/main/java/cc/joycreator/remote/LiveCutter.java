package cc.joycreator.remote;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cuts the film for browsers (12-23). The take's file is written in pieces of two seconds or more, and a browser that
 * waits for those sees nothing for five seconds. This cuts the same film again into pieces of half a second, the first
 * one shorter still, in memory only: the file on the phone is not touched. It reads the tracks from the file's own
 * header, so both speak of the same tracks and times. Plain Java; the recorder's sound and picture threads both call it.
 */
public final class LiveCutter {

    public interface Out {
        void piece(int number, byte[] data, long ms);
    }

    static final long FIRST_US = 250_000, PIECE_US = 500_000;
    /** A microphone that is slow to begin is waited for this long: a film opened without sound has to be opened again. */
    static final long WAIT_FOR_ALL_US = 1_500_000;
    /** Sound with no picture beside it does not pile up. */
    private static final long MOST_US = 2_000_000;
    /**
     * The recorder reads the time of each bit of sound off a clock, a little early or late, though each lasts exactly as
     * long as the one before. Laid out by that clock, sound crackles and the picture stops; so only a gap this long is one.
     */
    private static final long GAP_US = 100_000;

    private static final class Sample {
        byte[] data;
        long us;
        boolean whole;
    }

    private static final class Track {
        int id;
        long perSecond = 90_000;
        boolean picture;
        long each;              // how long one bit of sound lasts, or nought for pictures
        long end = -1;          // where the last piece ended
        final List<Sample> waiting = new ArrayList<>();

        long ticks(long us) {
            return us * perSecond / 1_000_000L;
        }

        /**
         * How many samples can go now. How long the last one lasts is known only once its follower is here, so it waits
         * for the next piece: a guess leaves a hole, and a browser stops at a hole.
         */
        int ready(boolean followed) {
            return followed ? waiting.size() : waiting.size() - 1;
        }
    }

    private final Map<Integer, Track> tracks = new LinkedHashMap<>();
    private final Out out;
    private int made;
    /** Where the film begins, one moment for pictures and sound, as in the file: its first picture. */
    private long zero = Long.MIN_VALUE;

    public LiveCutter(byte[] header, Out out) {
        this.out = out;
        readTracks(header, 0, header.length, null);
    }

    /** One encoded sample, as the file got it. `track` counts from nought, in the order the tracks were added. */
    public synchronized void add(int track, ByteBuffer data, long us, boolean whole) {
        Track t = tracks.get(track + 1);
        if (t == null || !data.hasRemaining()) return;
        if (made > 0 && us < zero) return;
        if (!t.waiting.isEmpty()) {
            long since = us - t.waiting.get(0).us;
            boolean due = t.picture ? whole || since >= (made == 0 ? FIRST_US : PIECE_US) : since >= MOST_US;
            if (due && (made > 0 || since >= WAIT_FOR_ALL_US || allThere())) cut(t, us);
        }
        Sample s = new Sample();
        s.us = us;
        s.whole = whole || !t.picture;
        s.data = new byte[data.remaining()];
        data.duplicate().get(s.data);
        if (t.picture) s.data = withLengths(s.data);
        t.waiting.add(s);
        if (made == 0) begin();
    }

    /** Until the first piece is cut: sound from before the first picture is no part of the film. */
    private void begin() {
        long first = Long.MAX_VALUE, picture = Long.MIN_VALUE;
        for (Track t : tracks.values()) {
            if (t.waiting.isEmpty()) continue;
            first = Math.min(first, t.waiting.get(0).us);
            if (t.picture) picture = t.waiting.get(0).us;
        }
        zero = picture == Long.MIN_VALUE ? first : picture;
        for (Track t : tracks.values()) if (!t.picture) t.waiting.removeIf(s -> s.us < zero);
    }

    private boolean allThere() {
        for (Track t : tracks.values()) if (t.waiting.size() < 2) return false;
        return true;
    }

    private void cut(Track by, long nextUs) {
        List<Track> in = new ArrayList<>();
        int head = 8 + 16;                                                          // moof, mfhd
        for (Track t : tracks.values()) {
            if (t.ready(t == by) < 1) continue;
            in.add(t);
            head += 8 + 16 + 20 + 20 + 12 * t.ready(t == by);                       // traf, tfhd, tfdt, trun
        }
        long ms = Math.max(1, (nextUs - by.waiting.get(0).us) / 1000);
        ByteArrayOutputStream trafs = new ByteArrayOutputStream(), film = new ByteArrayOutputStream();
        for (Track t : in) {
            int n = t.ready(t == by);
            ByteBuffer run = ByteBuffer.allocate(12 + 12 * n);
            run.putInt(0x01000701).putInt(n).putInt(head + 8 + film.size());
            long starts = t.each > 0 && t.end >= 0 ? t.end : t.ticks(t.waiting.get(0).us - zero), at = starts;
            for (int i = 0; i < n; i++) {
                Sample s = t.waiting.get(i);
                long next = i + 1 < t.waiting.size() ? t.waiting.get(i + 1).us : nextUs;
                long lasts = t.ticks(next - zero) - at;
                if (t.each > 0 && Math.abs(lasts - t.each) < t.ticks(GAP_US)) lasts = t.each;
                lasts = Math.max(1, lasts);
                at += lasts;
                run.putInt((int) lasts).putInt(s.data.length).putInt(s.whole ? 0x02000000 : 0x01010000);
                film.write(s.data, 0, s.data.length);
            }
            t.end = at;
            byte[] traf = box("traf", box("tfhd", ints(0x00020000, t.id)),
                    box("tfdt", ByteBuffer.allocate(12).putInt(0x01000000).putLong(starts).array()),
                    box("trun", run.array()));
            trafs.write(traf, 0, traf.length);
            t.waiting.subList(0, n).clear();
        }
        int number = ++made;
        out.piece(number, join(box("moof", box("mfhd", ints(0, number)), trafs.toByteArray()),
                box("mdat", film.toByteArray())), ms);
    }

    // ---- the header: which track is which, and how it counts time ----

    private void readTracks(byte[] b, int from, int to, Track in) {
        for (int at = from; at + 8 <= to; ) {
            long size = u32(b, at);
            if (size < 8 || at + size > to) return;
            int end = (int) (at + size), body = at + 8;
            boolean longTimes = body < end && b[body] == 1;
            switch (new String(b, at + 4, 4, StandardCharsets.US_ASCII)) {
                case "moov": case "mdia": case "minf": case "stbl":
                    readTracks(b, body, end, in);
                    break;
                case "trak":
                    Track t = new Track();
                    readTracks(b, body, end, t);
                    if (t.id > 0) tracks.put(t.id, t);
                    break;
                case "tkhd":
                    if (in != null) in.id = (int) u32(b, body + (longTimes ? 20 : 12));
                    break;
                case "mdhd":
                    if (in != null) in.perSecond = Math.max(1, u32(b, body + (longTimes ? 20 : 12)));
                    break;
                case "hdlr":
                    if (in != null) in.picture = u32(b, body + 8) == 0x76696465;     // vide
                    break;
                case "stsd":
                    readTracks(b, body + 8, end, in);
                    break;
                case "mp4a":
                    long rate = u32(b, body + 24) >>> 16;
                    if (in != null && rate > 0) in.each = 1024 * in.perSecond / rate;
                    break;
                default:
            }
            at = end;
        }
    }

    // ---- bytes ----

    /** The encoder marks where each part of a picture begins (0 0 1); inside an MP4 each part is led by its length. */
    static byte[] withLengths(byte[] b) {
        int first = mark(b, 0);
        if (first != 0 && !(first == 1 && b[0] == 0)) return b;                     // it has lengths already
        ByteArrayOutputStream o = new ByteArrayOutputStream(b.length + 16);
        for (int at = first; at < b.length; ) {
            int from = at + 3, next = mark(b, from), end = next;
            while (end > from && b[end - 1] == 0) end--;                            // the next mark's own leading noughts
            if (end > from) {
                byte[] size = ints(end - from);
                o.write(size, 0, 4);
                o.write(b, from, end - from);
            }
            at = next;
        }
        return o.toByteArray();
    }

    private static int mark(byte[] b, int from) {
        for (int i = from; i + 3 <= b.length; i++) if (b[i] == 0 && b[i + 1] == 0 && b[i + 2] == 1) return i;
        return b.length;
    }

    private static byte[] box(String kind, byte[]... parts) {
        byte[] in = join(parts);
        return join(ints(in.length + 8), kind.getBytes(StandardCharsets.US_ASCII), in);
    }

    private static byte[] join(byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) n += p.length;
        ByteBuffer o = ByteBuffer.allocate(n);
        for (byte[] p : parts) o.put(p);
        return o.array();
    }

    private static byte[] ints(int... v) {
        ByteBuffer o = ByteBuffer.allocate(v.length * 4);
        for (int i : v) o.putInt(i);
        return o.array();
    }

    private static long u32(byte[] b, int o) {
        return o + 4 > b.length ? 0 : ByteBuffer.wrap(b).getInt(o) & 0xffffffffL;
    }
}
