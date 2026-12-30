package cc.joycreator.files;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Files saved one after the other into one folder: copied, or moved there. More may be added while it runs. A file has
 * its real name only once all of it is there; a moved one leaves its old place only after that. Plain Java: SaveRunTest.
 */
final class SaveRun {

    /** One file to save. */
    static final class Item {
        final String from, name;
        /** For the progress only: a list may be older than the file. 0 when not known. */
        final long size;
        final boolean move;

        Item(String from, String name, long size, boolean move) {
            this.from = from;
            this.name = name;
            this.size = Math.max(0, size);
            this.move = move;
        }
    }

    /** What the phone does for it. */
    interface Phone {
        InputStream open(String from) throws IOException;
        /** How long the original is now; 0 when nobody can say. */
        long size(String from);
        /** The original goes; false when it cannot. */
        boolean delete(String from);
        long room(File folder);
        /** Whole and under its real name. */
        void saved(File file);
        /** Of 1000, over everything asked for so far. */
        void progress(int done);
    }

    static final class Result {
        int asked, saved;
        /** Moved files whose original would not go: there are two of them now. */
        int stayed;
        boolean noRoom, cancelled;

        boolean all() {
            return saved == asked && stayed == 0;
        }
    }

    /** Never fills the phone to the last byte: Android itself stops working then. */
    private static final long SPARE = 50L << 20;
    private static final String HALF = ".saving";

    private final Deque<Item> waiting = new ArrayDeque<>();
    private final Result result = new Result();
    private long bytesAsked, bytesDone;
    private boolean over;
    private volatile boolean cancelled;

    /** False when it has just ended: these need a run of their own. */
    synchronized boolean add(List<Item> more) {
        if (over || cancelled) return false;
        waiting.addAll(more);
        result.asked += more.size();
        for (Item i : more) bytesAsked += i.size;
        return true;
    }

    void cancel() {
        cancelled = true;
    }

    private synchronized Item next() {
        Item i = cancelled ? null : waiting.poll();
        if (i == null) over = true;
        return i;
    }

    private synchronized int permille(long inThis) {
        return bytesAsked <= 0 ? 0 : (int) Math.min(1000, (bytesDone + inThis) * 1000 / bytesAsked);
    }

    /** Runs until nothing waits any more. */
    Result run(File folder, Phone phone) {
        for (Item i = next(); i != null; i = next()) {
            one(i, folder, phone);
            synchronized (this) {
                bytesDone += i.size;
            }
            phone.progress(permille(0));
        }
        result.cancelled = cancelled;
        return result;
    }

    private void one(Item i, File folder, Phone phone) {
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) return;
        long size = phone.size(i.from);
        if (phone.room(folder) < size + SPARE) {
            result.noRoom = true;
            return;
        }
        File to = free(folder, i.name), half = new File(folder, to.getName() + HALF);
        try {
            long n = copy(i, half, phone);
            if (n < 0 || n < size || !half.renameTo(to)) {       // cancelled, or the original ended too early
                half.delete();
                return;
            }
        } catch (IOException | RuntimeException e) {                               // a provider may throw anything
            half.delete();
            if (phone.room(folder) < SPARE) result.noRoom = true;
            return;
        }
        result.saved++;
        phone.saved(to);
        // An original that grew while it was copied is still being written: what came after is only there, so it stays.
        if (i.move && (phone.size(i.from) != size || !phone.delete(i.from))) result.stayed++;
    }

    private long copy(Item i, File half, Phone phone) throws IOException {
        long n = 0;
        int told = -1;
        try (InputStream in = phone.open(i.from); FileOutputStream out = new FileOutputStream(half)) {
            if (in == null) throw new IOException("nothing to read");
            byte[] some = new byte[256 * 1024];
            for (int r; (r = in.read(some)) >= 0; ) {
                if (cancelled) return -1;
                out.write(some, 0, r);
                n += r;
                int now = permille(Math.min(n, i.size));
                if (now != told) phone.progress(told = now);
            }
            out.getFD().sync();                                                     // before the original may go
        }
        return n;
    }

    /** {@code name}, or "name (2)" when that is taken; never a path out of the folder. */
    static File free(File folder, String name) {
        String n = name == null ? "" : name.replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (n.startsWith(".")) n = n.substring(1);
        if (n.isEmpty()) n = "Joy Creator";
        int dot = n.lastIndexOf('.');
        String stem = dot > 0 ? n.substring(0, dot) : n, end = dot > 0 ? n.substring(dot) : "";
        File f = new File(folder, n);
        for (int k = 2; f.exists(); k++) f = new File(folder, stem + " (" + k + ")" + end);
        return f;
    }

    /** What a run that was cut off (the app was closed by force) left lying. */
    static List<File> halves(File folder) {
        List<File> out = new ArrayList<>();
        File[] all = folder.listFiles();
        if (all != null) for (File f : all) if (f.getName().endsWith(HALF)) out.add(f);
        return out;
    }
}
