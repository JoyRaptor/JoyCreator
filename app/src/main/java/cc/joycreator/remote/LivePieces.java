package cc.joycreator.remote;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The newest stretch of the take being filmed, in memory, for browsers to watch: the take's header and its last
 * pieces of about two seconds each. A new header starts a new take. Plain Java; any thread.
 */
public final class LivePieces {

    /** Held in memory, listed for a browser, and needed before there is anything to list. */
    public static final int KEEP = 15, LISTED = 8, READY = 2;
    private static final long USUAL_MS = 2000L;

    public static final class Piece {
        public final int number;
        public final byte[] data;
        public final long ms;

        Piece(int number, byte[] data, long ms) {
            this.number = number;
            this.data = data;
            this.ms = ms > 0 ? ms : USUAL_MS;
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
        while (pieces.size() > KEEP) pieces.removeFirst();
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

    /** What a player asks for every second, or null while there is not enough to play. */
    public synchronized String list() {
        if (header == null || pieces.size() < READY) return null;
        List<Piece> newest = new ArrayList<>(pieces);
        newest = newest.subList(Math.max(0, newest.size() - LISTED), newest.size());
        long longest = 0;
        for (Piece p : newest) longest = Math.max(longest, p.ms);
        StringBuilder s = new StringBuilder("#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-INDEPENDENT-SEGMENTS\n")
                .append("#EXT-X-TARGETDURATION:").append((longest + 999) / 1000).append('\n')
                .append("#EXT-X-MEDIA-SEQUENCE:").append(newest.get(0).number).append('\n')
                .append("#EXT-X-MAP:URI=\"/init.mp4?take=").append(take).append("\"\n");
        for (Piece p : newest) {
            s.append(String.format(Locale.US, "#EXTINF:%.3f,\n/seg-%d.m4s\n", p.ms / 1000.0, p.number));
        }
        return s.toString();
    }
}
