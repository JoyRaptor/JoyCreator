package com.fadcam.ui.faditor.waveform;

import java.io.File;
import java.io.RandomAccessFile;

/** A sound copy longer than one mapping: every sample at its place, across the pieces' borders, and quiet when the file has gone. */
public final class MappedShortsTest {
    private static int pass, fail;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++;
        else fail++;
    }

    private static void put(RandomAccessFile f, long sample, int v) throws Exception {
        f.seek(8 + sample * 2);
        f.write(v);
        f.write(v >> 8);
    }

    public static void main(String[] a) throws Exception {
        File file = File.createTempFile("mapped", ".pcm");
        int two = 22050 * 7200, p = MappedShorts.PIECE;                  // two hours
        int[] at = {0, 1, p - 1, p, p + 1, 2 * p - 1, 2 * p, 4 * p, two - 1};
        try (RandomAccessFile f = new RandomAccessFile(file, "rw")) {
            f.setLength(8 + two * 2L);
            for (int i = 0; i < at.length; i++) put(f, at[i], -30000 + i * 7001);
        }
        MappedShorts m = new MappedShorts(file, 8);
        check(m.count == two, "two hours are " + m.count + " samples");
        boolean all = true;
        for (int round = 0; round < 3; round++) for (int i = 0; i < at.length; i++) {
            int k = round == 1 ? at.length - 1 - i : i;                 // there, back, and there again
            all &= m.get(at[k]) == (short) (-30000 + k * 7001);
        }
        check(all, "each sample is where it was put, forwards and backwards over the borders");
        check(m.get(two / 2) == 0, "and nothing between");
        File small = File.createTempFile("mapped", ".pcm");
        try (RandomAccessFile f = new RandomAccessFile(small, "rw")) {
            f.setLength(8 + 6);
            put(f, 2, -5);
        }
        MappedShorts s = new MappedShorts(small, 8);
        check(s.count == 3 && s.get(2) == -5, "three samples are three");
        try (RandomAccessFile f = new RandomAccessFile(small, "rw")) {
            put(f, 1, 9);
        }
        check(new MappedShorts(new File(small.getPath() + ".none"), 8).count == 0, "a file that is not there has none");
        file.deleteOnExit();
        small.deleteOnExit();
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
