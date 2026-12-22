import cc.joycreator.remote.LivePieces;
import cc.joycreator.remote.Watchers;

/** The live picture Remote hands to a browser, and who is watching. See run-livepieces.sh. */
public class LivePiecesTest {
    static int passes, fails;

    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL: " + what); }
    }

    static byte[] b(int n) { return new byte[]{(byte) n}; }

    public static void main(String[] a) {
        try {
            all();
        } catch (Throwable t) {
            check(false, "stopped by " + t);
        }
        System.out.println((fails == 0 ? "PASS" : "FAIL") + " LivePiecesTest " + passes + "/" + (passes + fails));
        System.exit(fails == 0 ? 0 : 1);
    }

    static void all() {
        LivePieces p = new LivePieces();
        check(p.list() == null && p.header() == null, "nothing before a take");
        p.add(7, b(7), 2000);
        check(p.piece(7) == null, "pieces without their header are not kept");

        p.newTake(b(1));
        p.add(1, b(1), 2000);
        check(p.list() == null, "one piece is not enough to begin");
        p.add(2, b(2), 2130);
        String l = p.list();
        check(l != null && l.startsWith("#EXTM3U\n"), "two are");
        check(l.contains("#EXT-X-TARGETDURATION:3\n"), "the longest piece, rounded up");
        check(l.contains("#EXT-X-MEDIA-SEQUENCE:1\n") && l.contains("#EXTINF:2.130,\n/seg-2.m4s\n"), "numbers and lengths");
        String first = header(l);

        for (int i = 3; i <= 40; i++) p.add(i, b(i), 0);
        l = p.list();
        check(l.contains("SEQUENCE:33\n") && l.contains("/seg-40.m4s") && !l.contains("/seg-32.m4s"), "the newest eight are listed");
        check(p.piece(26) != null && p.piece(26).data[0] == 26 && p.piece(25) == null, "fifteen are kept, for a slow browser");
        check(l.contains("#EXTINF:2.000,\n/seg-40.m4s"), "a piece of unknown length counts as two seconds");
        check(header(l).equals(first), "one take, one header");

        p.add(43, b(43), 2000);
        p.add(44, b(44), 2000);
        l = p.list();
        check(l.contains("SEQUENCE:43\n") && !l.contains("/seg-40.m4s"), "after a hole only the new stretch is listed");

        p.newTake(b(2));
        check(p.list() == null && p.piece(44) == null, "a new take starts empty");
        p.add(1, b(1), 2000);
        p.add(2, b(2), 2000);
        check(!header(p.list()).equals(first), "a new take has another header address");
        p.clear();
        check(p.list() == null && p.header() == null && p.piece(1) == null, "Remote off leaves nothing behind");

        Watchers w = new Watchers();
        check(w.now(0) == 0, "nobody");
        w.gave("a", 100, 1000);
        w.gave("a", 50, 2000);
        w.gave("b", 50, 5000);
        check(w.now(6000) == 2 && w.bytes() == 200, "two watchers and what they were sent");
        check(w.now(13000) == 1, "one stopped watching");
        check(w.now(60000) == 0, "then the other");
        w.reset();
        check(w.bytes() == 0, "a fresh start");
    }

    static String header(String list) {
        int i = list.indexOf("#EXT-X-MAP");
        return list.substring(i, list.indexOf('\n', i));
    }
}
