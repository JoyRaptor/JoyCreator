package cc.joycreator.files;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Saving files to the phone: nothing lost, nothing half (FR1-classic). */
public class SaveRunTest {
    private static int bad;

    private static void is(String what, Object want, Object got) {
        boolean ok = want.equals(got);
        if (!ok) bad++;
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : ": wanted " + want + ", got " + got));
    }

    /** Originals in memory. A size told wrongly, a source that breaks, one that will not go. */
    private static final class Pretend implements SaveRun.Phone {
        final Map<String, byte[]> files = new HashMap<>();
        final List<Integer> told = new ArrayList<>();
        final List<String> saved = new ArrayList<>();
        String breaks = "", stays = "";
        long room = 1L << 40;
        Runnable whileReading;

        @Override public InputStream open(String from) throws IOException {
            byte[] b = files.get(from);
            if (b == null) throw new IOException("gone");
            return new ByteArrayInputStream(b) {
                @Override public synchronized int read(byte[] to, int at, int n) {
                    if (whileReading != null) { Runnable r = whileReading; whileReading = null; r.run(); }
                    if (from.equals(breaks) && pos > 0) throw new IllegalStateException("the card was pulled out");
                    return super.read(to, at, Math.min(n, 1000));
                }
            };
        }
        @Override public long size(String from) {
            return from.equals("cut") ? 9000 : from.equals("big") ? 20L << 20 : files.containsKey(from) ? files.get(from).length : 0;
        }
        @Override public boolean delete(String from) { return !from.equals(stays) && files.remove(from) != null; }
        @Override public long room(File folder) { return room; }
        @Override public void saved(File f) { saved.add(f.getName()); }
        @Override public void progress(int done) { told.add(done); }
    }

    private static SaveRun.Item item(Pretend p, String from, String name, int size, boolean move) {
        byte[] b = new byte[size];
        Arrays.fill(b, (byte) from.hashCode());
        p.files.put(from, b);
        return new SaveRun.Item(from, name, size, move);
    }

    private static String in(File folder) {
        String[] n = folder.list();
        if (n == null) return "";
        Arrays.sort(n);
        return String.join(", ", n);
    }

    public static void main(String[] a) throws Exception {
        File top = Files.createTempDirectory("saverun").toFile();

        Pretend p = new Pretend();
        File f = new File(top, "one/Joy Creator");
        SaveRun r = new SaveRun();
        r.add(Arrays.asList(item(p, "x", "dog.jpg", 5000, false), item(p, "y", "dog.jpg", 5000, true)));
        SaveRun.Result got = r.run(f, p);
        is("two of one name are two files", "dog (2).jpg, dog.jpg", in(f));
        is("both saved", 2, got.saved);
        is("the copied one stays, the moved one left", "[x]", p.files.keySet().toString());
        is("byte for byte", true, Arrays.equals(p.files.get("x"), Files.readAllBytes(new File(f, "dog.jpg").toPath())));
        boolean up = true;
        for (int i = 1; i < p.told.size(); i++) up &= p.told.get(i) >= p.told.get(i - 1);
        is("the bar only goes up, to the end", "true 1000", up + " " + p.told.get(p.told.size() - 1));
        SaveRun again = new SaveRun();
        p.files.put("old", new byte[700]);
        again.add(Collections.singletonList(new SaveRun.Item("old", "old.jpg", 5000, false)));
        is("a list older than the file does not stop it", 1, again.run(f, p).saved);
        is("ended: more needs a run of its own", false, r.add(Collections.singletonList(item(p, "z", "z.jpg", 1, false))));

        p = new Pretend();
        f = new File(top, "two");
        r = new SaveRun();
        p.breaks = "bad";
        SaveRun.Item cut = new SaveRun.Item("cut", "cut.mp4", 9000, true);
        p.files.put("cut", new byte[4000]);                       // says 9000, gives 4000
        r.add(Arrays.asList(item(p, "bad", "bad.mp4", 9000, true), cut, item(p, "ok", "ok.mp4", 9000, true), new SaveRun.Item("gone", "gone.mp4", 0, true)));
        got = r.run(f, p);
        is("no half file is left, the good one is there", "ok.mp4", in(f));
        is("nothing that failed lost its original", "true true", p.files.containsKey("bad") + " " + p.files.containsKey("cut"));
        is("one of four", "1 of 4", got.saved + " of " + got.asked);

        p = new Pretend();
        f = new File(top, "three");
        r = new SaveRun();
        final SaveRun run = r;
        p.whileReading = run::cancel;
        r.add(Arrays.asList(item(p, "a", "a.mp4", 9000, true), item(p, "b", "b.mp4", 9000, true)));
        got = r.run(f, p);
        is("cancelled: nothing half, both originals there", " 2 true", in(f) + " " + p.files.size() + " " + got.cancelled);

        p = new Pretend();
        f = new File(top, "four");
        r = new SaveRun();
        final Pretend q = p;
        final SaveRun more = r;
        p.whileReading = () -> more.add(Collections.singletonList(item(q, "late", "late.mp4", 9000, false)));
        r.add(Collections.singletonList(item(p, "first", "first.mp4", 9000, false)));
        got = r.run(f, p);
        is("added while it runs", "first.mp4, late.mp4", in(f));
        is("counted", 2, got.asked);

        p = new Pretend();
        f = new File(top, "five");
        r = new SaveRun();
        p.room = 60L << 20;
        r.add(Arrays.asList(new SaveRun.Item("big", "big.mp4", 20L << 20, true), item(p, "small", "small.jpg", 1000, true)));
        got = r.run(f, p);
        is("no room for the big one, and said so; the small one fits", "small.jpg true", in(f) + " " + got.noRoom);

        p = new Pretend();
        f = new File(top, "six");
        r = new SaveRun();
        p.stays = "s";
        r.add(Collections.singletonList(item(p, "s", "../../out.jpg", 1000, true)));
        got = r.run(f, p);
        is("a name cannot lead out of the folder", "_.._out.jpg", in(f));
        is("an original that will not go is told, not hidden", "1 1 false", got.saved + " " + got.stayed + " " + got.all());

        System.out.println(bad == 0 ? "SaveRunTest: ok" : "SaveRunTest: " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
