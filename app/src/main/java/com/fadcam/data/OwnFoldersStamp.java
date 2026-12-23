package com.fadcam.data;

import java.io.File;
import java.util.List;

/**
 * One number for everything in the app's own recording folders: it changes when a film comes, goes, grows or is renamed.
 *
 * <p>The recordings index ({@link VideoIndexRepository}) is read without looking at the disk, and was only told to look
 * again by FadCam's old Home and Records screens. A film that came any other way was never listed (Note 9, 12-23: a take
 * in the old folder's Camera/Back stayed unseen from 12-11 on). Only names, sizes and dates are read, no file is opened.
 * Plain Java; not on the main thread.</p>
 */
final class OwnFoldersStamp {

    /** Base / Camera / Back / one more: nothing the app makes is deeper, and a link that points back cannot loop for ever. */
    private static final int DEEPEST = 4;

    private OwnFoldersStamp() {}

    static long of(List<File> bases) {
        long sum = 17;
        for (File base : bases) sum = sum * 31 + in(base, 0);
        return sum;
    }

    /** Added up, so the order in which the phone names the files does not matter. */
    private static long in(File dir, int depth) {
        File[] all = depth > DEEPEST ? null : dir.listFiles();
        if (all == null) return 0;
        long sum = 0;
        for (File f : all) {
            long one = f.getPath().hashCode();
            sum += f.isDirectory() ? mixed(one) + in(f, depth + 1)
                    : mixed(one * 1_000_003L + f.length() * 31 + f.lastModified());
        }
        return sum;
    }

    /** Spreads a number out, so that two small changes do not cancel each other in the sum. */
    private static long mixed(long v) {
        v = (v ^ (v >>> 30)) * 0xbf58476d1ce4e5b9L;
        v = (v ^ (v >>> 27)) * 0x94d049bb133111ebL;
        return v ^ (v >>> 31);
    }
}
