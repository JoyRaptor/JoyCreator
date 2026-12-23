package cc.joycreator.remote;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The newest stretch of the take being filmed, in memory, for browsers to watch: the take's header and its last
 * pieces, half a second each ({@link LiveCutter}). A new header starts a new take. Plain Java; any thread.
 */
public final class LivePieces {

    /** Held in memory, listed for a browser, and how near now there must be a whole picture to begin with. */
    static final long KEEP_MS = 30_000, LISTED_MS = 10_000, NEAR_MS = 4_000;
    private static final long USUAL_MS = 2000L;
    /** Our own mark in the list, for our page; other players skip lines they do not know. */
    static final String WHOLE = "#EXT-X-JOY-WHOLE";

    public static final class Piece {
        public final int number;
        public final byte[] data;
        public final long ms;
        /** A player can begin here: there is a whole picture in it, not only changes to the one before. */
        public final boolean whole;

        Piece(int number, byte[] data, long ms) {
            this.number = number;
            this.data = data;
            this.ms = ms > 0 ? ms : USUAL_MS;
            this.whole = hasWholePicture(data);
        }
    }

    private final ArrayDeque<Piece> pieces = new ArrayDeque<>();
    private byte[] header;
    private int take;

    public synchronized void newTake(byte[] header) {
        pieces.clear();
        this.header = header;
        take++;          // in the header's address, so a player knows the one it holds is out of date
    }

    public synchronized void add(int number, byte[] data, long ms) {
        if (header == null || data == null) return;       // Remote came on in the middle of a take: nothing can play it
        // A list may only count up by one. After a hole, or a count that began again, only the new stretch is true.
        if (!pieces.isEmpty() && number != pieces.peekLast().number + 1) pieces.clear();
        pieces.addLast(new Piece(number, data, ms));
        long held = 0;
        for (Piece p : pieces) held += p.ms;
        while (held > KEEP_MS && pieces.size() > 1) held -= pieces.removeFirst().ms;
    }

    public synchronized void clear() {
        pieces.clear();
        header = null;
    }

    public synchronized byte[] header() {
        return header;
    }

    public synchronized Piece piece(int number) {
        for (Piece p : pieces) if (p.number == number) return p;
        return null;
    }

    /** What a player asks for again and again, or null while there is nothing to play. */
    public synchronized String list() {
        if (header == null || pieces.isEmpty()) return null;
        List<Piece> newest = new ArrayList<>(pieces);
        int start = newest.size();
        for (long told = 0; start > 0 && told < LISTED_MS; ) told += newest.get(--start).ms;
        int back = start;
        while (back > 0 && !hasWhole(newest, start)) if (newest.get(--back).whole) { start = back; break; }
        newest = newest.subList(start, newest.size());
        long longest = 0;
        for (Piece p : newest) longest = Math.max(longest, p.ms);
        StringBuilder s = new StringBuilder("#EXTM3U\n#EXT-X-VERSION:7\n")
                .append("#EXT-X-TARGETDURATION:").append((longest + 999) / 1000).append('\n')
                .append("#EXT-X-MEDIA-SEQUENCE:").append(newest.get(0).number).append('\n')
                .append("#EXT-X-MAP:URI=\"/init.mp4?take=").append(take).append("\"\n");
        for (Piece p : newest) {
            if (p.whole) s.append(WHOLE).append('\n');
            s.append(String.format(Locale.US, "#EXTINF:%.3f,\n/seg-%d.m4s\n", p.ms / 1000.0, p.number));
        }
        return s.toString();
    }

    private static boolean hasWhole(List<Piece> list, int from) {
        for (int i = from; i < list.size(); i++) if (list.get(i).whole) return true;
        return false;
    }

    /** True when someone who starts watching now would find nothing to begin with: the encoder should send a whole picture. */
    public synchronized boolean lacksWholePicture() {
        if (header == null) return false;
        long seen = 0;
        for (java.util.Iterator<Piece> it = pieces.descendingIterator(); it.hasNext() && seen < NEAR_MS; ) {
            Piece p = it.next();
            if (p.whole) return false;
            seen += p.ms;
        }
        return seen > 0;
    }

    /** Every track in the piece has a sample that stands on its own. What cannot be read is taken to be fine. */
    static boolean hasWholePicture(byte[] b) {
        return whole(b, 0, b.length);
    }

    private static boolean whole(byte[] b, int from, int to) {
        for (int at = from; at + 8 <= to; ) {
            long size = u32(b, at);
            if (size < 8 || at + size > to) return true;
            int end = (int) (at + size), kind = (int) u32(b, at + 4);
            if (kind == 0x6d6f6f66 || kind == 0x74726166) {                 // moof, traf
                if (!whole(b, at + 8, end)) return false;
            } else if (kind == 0x7472756e && !runHasWhole(b, at + 8, end)) {  // trun
                return false;
            } else if (kind == 0x6d646174) {                                // mdat: the pictures themselves
                return true;
            }
            at = end;
        }
        return true;
    }

    private static boolean runHasWhole(byte[] b, int at, int end) {
        if (at + 8 > end) return true;
        int flags = (int) u32(b, at) & 0xffffff;
        long samples = u32(b, at + 4);
        if ((flags & 0x400) == 0) return true;                 // no word on each sample
        int o = at + 8 + ((flags & 1) != 0 ? 4 : 0) + ((flags & 4) != 0 ? 4 : 0);
        int before = ((flags & 0x100) != 0 ? 4 : 0) + ((flags & 0x200) != 0 ? 4 : 0);
        int each = before + 4 + ((flags & 0x800) != 0 ? 4 : 0);
        for (long i = 0; i < samples && o + each <= end; i++, o += each) {
            if ((u32(b, o + before) & 0x10000) == 0) return true;   // "depends on others" is not set
        }
        return false;
    }

    private static long u32(byte[] b, int o) {
        return (b[o] & 0xffL) << 24 | (b[o + 1] & 0xff) << 16 | (b[o + 2] & 0xff) << 8 | (b[o + 3] & 0xff);
    }
}
