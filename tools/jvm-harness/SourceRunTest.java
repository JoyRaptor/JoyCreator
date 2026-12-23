package com.fadcam.ui.faditor.audio.live;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** AUD-live: pieces cut from one running reader are, sample for sample, what the export's reader gives when it opens each by itself. */
public final class SourceRunTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    /** A recording in packets, each with a time of its own. */
    static final class File {
        final int rate, packet;
        final double drift;
        File(int rate, int packet, double drift) { this.rate = rate; this.packet = packet; this.drift = drift; }
        long us(long k) { return Math.round(k * packet * 1e6 / rate * (1 + drift)); }
    }

    static final class Piece implements SourceRun.Feed {
        final long from; final int need, keeps;
        final List<Integer> got = new ArrayList<>();
        int held; boolean over;
        Piece(long fromUs, int need, int keeps) { from = fromUs; this.need = need; this.keeps = keeps; }
        @Override public long fromUs() { return from; }
        @Override public boolean full() { return over || got.size() >= need; }
        @Override public boolean room(int bytes) { return (keeps - held) * 2 >= bytes; }
        @Override public void begins(int rate, int channels) { }
        @Override public int take(byte[] pcm, int at, int frames) {
            int n = Math.min(frames, need - got.size());
            for (int i = 0; i < n; i++) got.add((pcm[(at + i) * 2] & 0xFF) | (pcm[(at + i) * 2 + 1] & 0xFF) << 8);
            held += n;
            return n;
        }
        @Override public void over(Exception e) { over = true; }
    }

    /** What the export's renderer gives (ExoAssetLoaderAudioRenderer.trimToStart): the sample nearest the start, by the packet's time. */
    static List<Integer> alone(File f, long fromUs, int need) {
        List<Integer> out = new ArrayList<>();
        for (long k = 0; out.size() < need; k++) {
            long before = Math.round((fromUs - f.us(k)) * (double) f.rate / 1e6);
            for (int i = (int) Math.max(0, out.isEmpty() ? before : 0); i < f.packet && out.size() < need; i++) out.add((int) ((k * f.packet + i) % 65536));
        }
        return out;
    }

    /** Pieces ({in, out} ms) from one run, asked for one after the other as the mixer does; how often a reader had to be opened. */
    static int[] cut(File f, long[][] pieces, int keepMs) {
        int wrong = 0, opened = 0;
        SourceRun run = null;
        long k = 0, startUs = 0;
        for (long[] p : pieces) {
            int need = (int) Math.round((p[1] - p[0]) * f.rate / 1000.0) + f.rate / 4;   // a piece reads a little past its end, for steps that look ahead (FilePieceSound)
            Piece piece = new Piece(p[0] * 1000, need, keepMs * f.rate / 1000);
            if (run == null || !run.idle() || !run.reaches(piece.from)) {
                run = new SourceRun(startUs = piece.from);
                run.format(f.rate, 1);
                opened++;
                for (k = 0; f.us(k + 1) <= startUs; k++) { }
            }
            run.add(piece);
            for (int turn = 0; !piece.full(); turn++) {
                if (turn > 1_000_000) throw new IllegalStateException("stuck");
                piece.held = Math.max(0, piece.held - f.rate / 100);   // the mixer takes some
                if (!run.room(f.packet * 2)) continue;
                // as the reader gives it: what lies before the place it was opened at is left out
                int skip = (int) Math.max(0, Math.round((startUs - f.us(k)) * (double) f.rate / 1e6));
                byte[] b = new byte[(f.packet - Math.min(skip, f.packet)) * 2];
                for (int i = 0; i < b.length / 2; i++) { int v = (int) ((k * f.packet + skip + i) % 65536); b[i * 2] = (byte) v; b[i * 2 + 1] = (byte) (v >> 8); }
                run.sound(b, b.length / 2, f.us(k) + Math.round(skip * 1e6 / f.rate));
                k++;
            }
            if (!piece.got.equals(alone(f, piece.from, need))) wrong++;
        }
        return new int[]{wrong, opened};
    }

    public static void main(String[] a) {
        Random r = new Random(3);
        long[][] touching = new long[25][], jumps = new long[40][], quiet = new long[60][];
        long at = 40_000;
        for (int i = 0; i < 25; i++) touching[i] = new long[]{at, at += 180 + r.nextInt(700)};
        at = 1_000;
        for (int i = 0; i < 60; i++) { touch(quiet, i, at, at + 300 + r.nextInt(2_000)); at = quiet[i][1] + 100 + r.nextInt(1_500); }
        for (int i = 0; i < 40; i++) { long in = r.nextInt(300_000); jumps[i] = new long[]{in, in + 200 + r.nextInt(600)}; }
        String[] names = {"48 kHz AAC", "44.1 kHz AAC", "MP3", "WAV", "our recorder's AAC, its times 0.1% off its samples"};
        File[] files = {new File(48_000, 1024, 0), new File(44_100, 1024, 0), new File(48_000, 1152, 0), new File(48_000, 4800, 0), new File(48_000, 1024, 0.001)};
        for (int i = 0; i < files.length; i++) {
            int[] t = cut(files[i], touching, 500), q = cut(files[i], quiet, 500), j = cut(files[i], jumps, 500);
            check(t[0] == 0 && t[1] == 1, String.format(Locale.US, "%s: 25 touching pieces, the file opened once (%d wrong, %d opened)", names[i], t[0], t[1]));
            check(q[0] == 0 && q[1] == 1, String.format(Locale.US, "%s: 60 pieces with silences cut out between them, opened once (%d wrong, %d opened)", names[i], q[0], q[1]));
            check(j[0] == 0 && j[1] >= 38, String.format(Locale.US, "%s: 40 pieces from all over, opened for each jump (%d wrong, %d opened)", names[i], j[0], j[1]));
        }
        // cut at the playhead: the reader is a second ahead of what sounds, the new clip begins 0.4 s ahead
        for (File f : files) {
            SourceRun r2 = new SourceRun(0);
            r2.format(f.rate, 1);
            Piece whole = new Piece(0, f.rate * 5, f.rate * 5);
            r2.add(whole);
            long k = 0;
            for (; f.us(k) < 3_000_000; k++) r2.sound(new byte[f.packet * 2], f.packet, f.us(k));
            r2.remove(whole);
            check(r2.reaches(2_400_000), "after a cut at the playhead the same reader goes on, packets of " + f.packet);
        }
        // the film jumps back (a dissolve plays a little of the next clip twice): what was read is given again, not opened again
        for (File f : files) {
            SourceRun r3 = new SourceRun(0);
            r3.format(f.rate, 1);
            Piece whole = new Piece(0, f.rate * 9, f.rate * 9);
            r3.add(whole);
            for (long k = 0; f.us(k) < 5_000_000; k++) {
                byte[] b = new byte[f.packet * 2];
                for (int i = 0; i < f.packet; i++) { int v = (int) ((k * f.packet + i) % 65536); b[i * 2] = (byte) v; b[i * 2 + 1] = (byte) (v >> 8); }
                r3.sound(b, f.packet, f.us(k));
            }
            r3.remove(whole);
            Piece again = new Piece(3_300_000, f.rate / 2, f.rate);
            boolean there = r3.reaches(again.from);
            if (there) r3.add(again);
            check(there && again.got.equals(alone(f, again.from, f.rate / 2)), "0.6 s back while a second ahead is read: the same samples at once, packets of " + f.packet);
        }
        SourceRun run = new SourceRun(0);
        run.format(48_000, 1);
        Piece one = new Piece(0, 48_000, 24_000), gone = new Piece(2_000_000, 4_800, 24_000);
        run.add(one);
        run.add(gone);
        run.sound(new byte[9600], 4800, 0);
        run.end(null);
        check(one.over && gone.over && !run.reaches(3_000_000), "a recording that ends before a piece does tells every piece");
        System.out.println("SourceRunTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static void touch(long[][] into, int i, long a, long b) { into[i] = new long[]{a, b}; }
}
