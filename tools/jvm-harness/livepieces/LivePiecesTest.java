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
        check(p.list() == null, "nothing to play yet");
        p.add(1, b(1), 2000);
        check(p.list() != null, "the first piece is enough to begin");
        p.add(2, b(2), 2130);
        String l = p.list();
        check(l != null && l.startsWith("#EXTM3U\n"), "a list");
        check(l.contains("#EXT-X-TARGETDURATION:3\n"), "the longest piece, rounded up");
        check(l.contains("#EXT-X-MEDIA-SEQUENCE:1\n") && l.contains("#EXTINF:2.130,\n/seg-2.m4s\n"), "numbers and lengths");
        String first = header(l);

        for (int i = 3; i <= 40; i++) p.add(i, b(i), 0);
        l = p.list();
        check(l.contains("SEQUENCE:36\n") && l.contains("/seg-40.m4s") && !l.contains("/seg-35.m4s"), "the newest ten seconds are listed");
        check(p.piece(26) != null && p.piece(26).data[0] == 26 && p.piece(25) == null, "half a minute is kept, for a slow browser");
        LivePieces q = new LivePieces();
        q.newTake(b(9));
        for (int i = 1; i <= 100; i++) q.add(i, b(i), 500);
        check(q.list().contains("SEQUENCE:81\n") && q.piece(41) != null && q.piece(40) == null, "short pieces: as many seconds, more of them");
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

        // A piece is two tracks: sound, where every sample stands alone, and the picture.
        byte[] keyed = piece(0x01010000, 0x02000000), changes = piece(0x01010000, 0x01010000);
        p.newTake(b(3));
        p.add(1, keyed, 2000);
        p.add(2, changes, 2000);
        check(p.piece(1).whole && !p.piece(2).whole, "a whole picture is found, wherever it is in the piece");
        l = p.list();
        check(l.contains("#EXT-X-JOY-WHOLE\n#EXTINF:2.000,\n/seg-1.m4s") && l.indexOf("WHOLE") == l.lastIndexOf("WHOLE"), "and marked");
        check(!p.lacksWholePicture(), "someone can still begin");
        p.add(3, changes, 2000);
        check(p.lacksWholePicture(), "nobody can begin near now: ask for a whole picture");
        p.add(4, keyed, 2000);
        check(!p.lacksWholePicture(), "it came");
        for (int i = 5; i <= 14; i++) p.add(i, changes, 2000);
        check(p.list().contains("SEQUENCE:4\n"), "the list reaches back to the last whole picture");
        for (int i = 15; i <= 40; i++) p.add(i, changes, 2000);
        check(p.list().contains("SEQUENCE:36\n"), "or is the usual length when there is none");
        p.clear();
        check(!p.lacksWholePicture(), "nothing to ask for when nothing is filmed");
        p.newTake(b(4));
        p.add(1, java.util.Arrays.copyOf(keyed, 70), 2000);
        check(p.piece(1) != null, "a broken piece does no harm");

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

    static byte[] piece(int... pictureFlags) {
        byte[] sound = box("traf", box("tfhd", ints(0x20000, 1)), box("trun", ints(0x701, 2, 99, 1024, 512, 0x02000000, 1024, 512, 0x02000000)));
        int[] v = new int[3 + pictureFlags.length * 3];
        v[0] = 0x01000701;
        v[1] = pictureFlags.length;
        for (int i = 0; i < pictureFlags.length; i++) { v[3 + i * 3] = 3000; v[4 + i * 3] = 900; v[5 + i * 3] = pictureFlags[i]; }
        byte[] picture = box("traf", box("tfhd", ints(0x20000, 2)), box("trun", ints(v)));
        return join(box("moof", box("mfhd", ints(0, 1)), sound, picture), box("mdat", new byte[40]));
    }

    static byte[] ints(int... v) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(v.length * 4);
        for (int i : v) b.putInt(i);
        return b.array();
    }

    static byte[] join(byte[]... parts) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        for (byte[] p : parts) o.write(p, 0, p.length);
        return o.toByteArray();
    }

    static byte[] box(String name, byte[]... parts) {
        byte[] in = join(parts);
        return join(ints(in.length + 8), name.getBytes(java.nio.charset.StandardCharsets.US_ASCII), in);
    }

    static String header(String list) {
        int i = list.indexOf("#EXT-X-MAP");
        return list.substring(i, list.indexOf('\n', i));
    }
}
