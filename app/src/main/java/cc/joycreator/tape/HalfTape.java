package cc.joycreator.tape;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * What is read of a long sound's tape so far, on the disk: each stretch is written behind the last one as soon as it is read, so an
 * app that closes, or is closed, in the middle goes on from there. A stretch that did not get in whole is left out, with all behind
 * it. The file goes once the whole tape is kept. No Android in here.
 */
public final class HalfTape implements Closeable {
    private static final int MAGIC = 0x4A544831;
    /** Half-read tapes that are kept at most; the oldest go. An hour's is 25 MB at its end. */
    private static final int MOST = 4;
    public static final String END = ".half";

    private final File file;
    private final byte[] head;
    private final int frames;
    private FileOutputStream out;
    /** The disk is full or gone: the tape is read on, only not kept on the way. */
    private boolean broken;

    /** @param what everything that has to be the same for what is in the file to be of use */
    public HalfTape(File file, String what, int frames) throws IOException {
        this.file = file;
        this.frames = frames;
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(b)) {
            o.writeInt(MAGIC);
            o.writeUTF(what);
            o.writeInt(frames);
        }
        head = b.toByteArray();
    }

    /** Puts what is kept into {@code into}, and makes ready to write on behind it. How many stretches there were. */
    public synchronized int open(TapeGrowth into) {
        int many = 0;
        long good = 0;
        if (file.isFile()) {
            try (Counted c = new Counted(new BufferedInputStream(new FileInputStream(file), 1 << 16)); DataInputStream in = new DataInputStream(c)) {
                byte[] h = new byte[head.length];
                in.readFully(h);
                if (Arrays.equals(h, head)) {
                    good = c.at;
                    while (one(in, into)) {
                        many++;
                        good = c.at;
                    }
                }
            } catch (IOException e) {
                // It ends in the middle of a stretch, or cannot be read on: what came before holds.
            }
        }
        try {
            if (good == 0) {
                tidy();
                out = new FileOutputStream(file);
                out.write(head);
            } else {
                if (good < file.length()) try (RandomAccessFile r = new RandomAccessFile(file, "rw")) { r.setLength(good); }
                out = new FileOutputStream(file, true);
            }
        } catch (IOException e) {
            fail();
        }
        return many;
    }

    private boolean one(DataInputStream in, TapeGrowth into) throws IOException {
        int size = in.readInt();
        long sum = in.readLong();
        if (size < 24 || size > 24 + 5L * 4 * frames) return false;
        byte[] a = new byte[size];
        in.readFully(a);
        CRC32 c = new CRC32();
        c.update(a);
        if (c.getValue() != sum) return false;
        try (DataInputStream d = new DataInputStream(new java.io.ByteArrayInputStream(a))) {
            int from = d.readInt(), to = d.readInt(), n = d.readInt(), late = d.readInt(), bands = d.readInt(), has = d.readInt();
            if (from < 0 || to > frames || from >= to || n < 0 || n > to - from || from % into.per != 0 || late < 0 || bands != into.raw.rms.length) return false;
            float[][] env = new float[bands][];
            for (int b = 0; b < bands; b++) if ((has >> b & 1) != 0) env[b] = numbers(d, n);
            into.put(from, to, env, numbers(d, n), n, late, true);
        } catch (EOFException e) {
            return false;
        }
        return true;
    }

    private static float[] numbers(DataInputStream d, int n) throws IOException {
        float[] a = new float[n];
        for (int i = 0; i < n; i++) a[i] = d.readFloat();
        return a;
    }

    /** A stretch as {@link TapeGrowth#put} gets it, read to its end. Any thread; in one piece, so that another's cannot get between. */
    public void add(int from, int to, float[][] env, float[] peak, int n, int late) {
        n = Math.min(n, to - from);
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream(36 + n * 20);
            DataOutputStream o = new DataOutputStream(b);
            int has = 0;
            for (int i = 0; i < env.length; i++) if (env[i] != null) has |= 1 << i;
            for (int v : new int[]{from, to, n, late, env.length, has}) o.writeInt(v);
            for (float[] e : env) if (e != null) for (int i = 0; i < n; i++) o.writeFloat(e[i]);
            for (int i = 0; i < n; i++) o.writeFloat(peak[i]);
            byte[] a = b.toByteArray();
            CRC32 c = new CRC32();
            c.update(a);
            b.reset();
            o.writeInt(a.length);
            o.writeLong(c.getValue());
            o.write(a);
            synchronized (this) { if (out != null && !broken) out.write(b.toByteArray()); }
        } catch (IOException e) {
            synchronized (this) { fail(); }
        }
    }

    private void fail() {
        broken = true;
        close();
    }

    @Override public synchronized void close() {
        if (out != null) try { out.close(); } catch (IOException ignored) { }
        out = null;
    }

    /** The whole is kept elsewhere now. */
    public synchronized void drop() {
        close();
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private void tidy() {
        File[] old = file.getParentFile() == null ? null : file.getParentFile().listFiles((d, n) -> n.endsWith(END));
        if (old == null || old.length < MOST) return;
        long[] when = new long[old.length];
        Integer[] order = new Integer[old.length];
        for (int i = 0; i < old.length; i++) {
            when[i] = old[i].lastModified();
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Long.compare(when[b], when[a]));
        //noinspection ResultOfMethodCallIgnored
        for (int i = MOST - 1; i < order.length; i++) if (!old[order[i]].equals(file)) old[order[i]].delete();
    }

    /** Knows how far it was read. */
    private static final class Counted extends java.io.FilterInputStream {
        long at;

        Counted(java.io.InputStream in) { super(in); }

        @Override public int read() throws IOException {
            int b = super.read();
            if (b >= 0) at++;
            return b;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) at += n;
            return n;
        }
    }
}
