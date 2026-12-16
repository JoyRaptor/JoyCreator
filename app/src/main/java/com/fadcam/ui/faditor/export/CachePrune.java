package com.fadcam.ui.faditor.export;

import java.io.File;
import java.util.Set;

/**
 * STU-8k: the file deletes of the chunked export's render-cache prune, which now runs AFTER "done" (it used to
 * hold the person at 100 percent while it walked every project's parts). Once "done" is told the next export may
 * already be writing parts into the same folders, so nothing modified after {@code notAfter} (the moment this
 * export finished) is ever deleted. Plain Java, tested off the phone ({@code tools/jvm-harness/run-finishsteps.sh}).
 */
public final class CachePrune {
    private CachePrune() {}

    /** Deletes the files in {@code dir} not named in {@code keep} and not newer than {@code notAfter}; bytes freed. */
    public static long deleteUnkept(File dir, Set<String> keep, long notAfter) {
        long freed = 0L;
        File[] files = dir.listFiles();
        if (files == null) return 0L;
        for (File f : files) {
            if (keep.contains(f.getName()) || f.lastModified() > notAfter) continue;
            long len = f.length();
            if (f.delete()) freed += len;
        }
        return freed;
    }

    /** Empties {@code dir} of files not newer than {@code notAfter}, then removes it if nothing is left; bytes freed. */
    public static long evict(File dir, long notAfter) {
        long freed = 0L;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.lastModified() > notAfter) continue;
                long len = f.length();
                if (f.delete()) freed += len;
            }
        }
        //noinspection ResultOfMethodCallIgnored
        dir.delete();   // only when empty: a folder a new export writes into stays
        return freed;
    }
}
