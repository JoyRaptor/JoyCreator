package com.fadcam.joyfolder.studio;

import com.fadcam.joyfolder.Fingerprint;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Work that was finished while the Joy Creator folder was out of reach and is still sitting in a folder of
 * the app's own (FILE-b, 2026-12-09). A finished TextLab export that could not be placed in the folder is kept
 * under the app's external files ("TextLab exports"); that folder goes away with an uninstall, so the file is
 * copied into the folder as soon as it can be reached.
 *
 * <p>Copy forward only: the app's copy is never deleted (the person may still be looking at it, and a copy that
 * failed to verify must not cost the only one). A file whose contents the folder already holds, anywhere in it, is
 * not copied again, so this can run at every start. Folder I/O: run on the folder thread. Plain {@code java.io},
 * so the JVM harness tests it.</p>
 */
public final class StrandedCopy {

    private StrandedCopy() {}

    /**
     * Copy every finished file under {@code stranded} that the folder does not hold into the folder's place for
     * {@code what}, under its own name (a free name when taken by a different file).
     *
     * @return how many were copied; one that fails does not stop the others (it is tried again next time)
     */
    public static int copyForward(JoyFolder jf, File stranded, Placement.What what, String origin) throws IOException {
        if (stranded == null || !stranded.isDirectory()) return 0;
        java.util.List<File> files = new java.util.ArrayList<>();
        collect(stranded, files, 0);
        if (files.isEmpty()) return 0;
        jf.index.scan(jf.fs);
        String dir = null;
        int copied = 0;
        for (File f : files) {
            try {
                String fp;
                try (InputStream in = new FileInputStream(f)) {
                    fp = Fingerprint.of(in, f.length());
                }
                if (jf.index.find(jf.fs, null, fp) != null) continue;   // the folder already holds this one
                if (dir == null) dir = jf.prepareDir(what, null, null, null);
                try (InputStream in = new FileInputStream(f)) {
                    jf.addFile(dir, f.getName(), in, origin);
                }
                copied++;
            } catch (IOException | RuntimeException e) {
                // left for the next start
            }
        }
        if (copied > 0) jf.saveIndex();
        return copied;
    }

    private static void collect(File dir, java.util.List<File> out, int depth) {
        File[] all = dir.listFiles();
        if (all == null) return;
        java.util.Arrays.sort(all);
        for (File f : all) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth < 2) collect(f, out, depth + 1);
            } else if (f.length() > 0 && !n.endsWith(".part") && !n.endsWith(".tmp") && !n.endsWith(".joytmp")) {
                out.add(f);   // a half-written export is left until it is whole
            }
        }
    }
}
