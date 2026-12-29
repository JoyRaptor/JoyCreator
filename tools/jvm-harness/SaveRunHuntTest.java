package cc.joycreator.files;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Saving files to the phone, an edge-case hunt (surface/hunt-move): cases SaveRunTest does not have. A fault it found is a
 * {@code known} check: it passes while the fault is there and says so, and fails once the fault is mended.
 * Run: {@code bash tools/jvm-harness/run-move-hunt.sh}.
 */
public class SaveRunHuntTest {
    private static int bad;

    private static void is(String what, Object want, Object got) {
        boolean ok = want.equals(got);
        if (!ok) bad++;
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : ": wanted " + want + ", got " + got));
    }

    /**
     * A check for a fault that is known and written up: it PASSES while the fault is there, and says so loudly, and FAILS the
     * day the fault is mended. Whoever mends it turns the check round: back to is().
     */
    private static void known(String what, Object right, Object got) {
        boolean mended = right.equals(got);
        if (mended) bad++;
        System.out.println(mended ? "FAIL " + what + ": mended: turn this check round (known -> is)"
                : "KNOWN FAULT, still there: " + what + ": wanted " + right + ", got " + got);
    }

    /** Originals in memory; one of them may grow while it is read. */
    private static final class Pretend implements SaveRun.Phone {
        final Map<String, byte[]> files = new HashMap<>();
        Runnable afterReading;
        long room = 1L << 40;

        @Override public InputStream open(String from) throws IOException {
            byte[] b = files.get(from);
            if (b == null) throw new IOException("gone");
            return new ByteArrayInputStream(b) {
                @Override public synchronized int read(byte[] to, int at, int n) {
                    int got = super.read(to, at, Math.min(n, 1000));
                    if (got < 0 && afterReading != null) { Runnable r = afterReading; afterReading = null; r.run(); }
                    return got;
                }
            };
        }
        @Override public long size(String from) { return files.containsKey(from) ? files.get(from).length : 0; }
        @Override public boolean delete(String from) { return files.remove(from) != null; }
        @Override public long room(File folder) { return room; }
        @Override public void saved(File f) { }
        @Override public void progress(int done) { }
    }

    private static String in(File folder) {
        String[] n = folder.list();
        if (n == null) return "";
        Arrays.sort(n);
        return String.join(", ", n);
    }

    public static void main(String[] a) throws Exception {
        File top = Files.createTempDirectory("saverunhunt").toFile();

        // A moved file that something still writes to: what was written after the copy was read must not go with the original.
        Pretend p = new Pretend();
        File f = new File(top, "grows");
        byte[] first = new byte[5000], whole = new byte[8000];
        Arrays.fill(first, (byte) 1);
        Arrays.fill(whole, (byte) 1);
        Arrays.fill(whole, 5000, 8000, (byte) 2);
        p.files.put("film", first);
        final Pretend q = p;
        p.afterReading = () -> q.files.put("film", whole);          // 3000 more bytes arrive once the copy has read to the end
        SaveRun r = new SaveRun();
        r.add(Collections.singletonList(new SaveRun.Item("film", "film.mp4", 5000, true)));
        SaveRun.Result got = r.run(f, p);
        File saved = new File(f, "film.mp4");
        boolean allSomewhere = p.files.containsKey("film") || (saved.isFile() && saved.length() == whole.length);
        known("moved while it grew: all of it is still somewhere", true, allSomewhere);
        known("moved while it grew: it is not told as a whole move", false, got.all() && !p.files.containsKey("film") && saved.length() < whole.length);

        // Two files whose names differ only in case, and one that is only dots: each is a file of its own.
        p = new Pretend();
        f = new File(top, "names");
        p.files.put("a", new byte[10]);
        p.files.put("b", new byte[20]);
        p.files.put("c", new byte[30]);
        r = new SaveRun();
        r.add(Arrays.asList(new SaveRun.Item("a", "Film.mp4", 10, false), new SaveRun.Item("b", "film.MP4", 20, false),
                new SaveRun.Item("c", "...", 30, false)));
        got = r.run(f, p);
        is("three saved, none over another", "3 3", got.saved + " " + (f.list() == null ? 0 : f.list().length));

        // No room at all: nothing half is left, the original stays, and it is said.
        p = new Pretend();
        f = new File(top, "full");
        p.files.put("m", new byte[4000]);
        p.room = 0;
        r = new SaveRun();
        r.add(Collections.singletonList(new SaveRun.Item("m", "m.mp4", 4000, true)));
        got = r.run(f, p);
        is("no room: nothing written, the original stays, said so", " true true", in(f) + " " + p.files.containsKey("m") + " " + got.noRoom);

        System.out.println(bad == 0 ? "SaveRunHuntTest: ok" : "SaveRunHuntTest: " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
