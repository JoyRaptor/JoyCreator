package com.fadcam.joyfolder;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The finished recordings, photos and exports that are kept only inside the app ({@code files/Joy Creator} and the old
 * {@code files/FadCam}), where uninstalling the app would delete them (FR2-d). What the Space page counts is exactly what the
 * move may take along. Only names and sizes are read. Plain Java.
 */
public final class InsideTakes {

    /** Smart Detection's own working pictures: its database holds their full paths, so they are not anybody's takes. */
    private static final String DETECTION = "Forensics";
    private static final int DEEPEST = 6;

    private InsideTakes() {}

    /** Every take in these folders, by path. */
    public static List<File> list(List<File> bases) {
        List<File> out = new ArrayList<>();
        for (File b : bases) into(b, 0, out);
        return out;
    }

    public static long bytes(List<File> takes) {
        long n = 0;
        for (File f : takes) n += f.length();
        return n;
    }

    private static void into(File dir, int depth, List<File> out) {
        File[] all = depth > DEEPEST ? null : dir.listFiles();
        if (all == null) return;
        Arrays.sort(all);
        for (File f : all) {
            if (f.isDirectory()) {
                if (!f.getName().startsWith(".") && !(depth == 0 && f.getName().equals(DETECTION))) into(f, depth + 1, out);
            } else if (isTake(f)) {
                out.add(f);
            }
        }
    }

    /** A film, photo or sound with something in it; not one that is half made. */
    static boolean isTake(File f) {
        String n = f.getName();
        if (n.startsWith("temp_") || n.startsWith(".") || f.length() == 0) return false;
        FileKind k = FileKind.of(n);
        return k == FileKind.VIDEO || k == FileKind.IMAGE || k == FileKind.AUDIO;
    }
}
