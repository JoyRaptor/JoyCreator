package cc.joycreator.scan;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Puts one scan down: a folder named by its time, with the words and the picture they came from. All of it or nothing: the
 * Library shows a scan by its picture and reads the words beside it. Knows nothing of Android.
 */
public class ScanFolder {

    public interface Picture {
        /** False or an exception: it could not be written. */
        boolean to(OutputStream o) throws IOException;
    }

    /** Never more than this in one second. */
    private static final int MOST = 99;

    /** The folder it is in now. When it cannot be kept nothing is left behind of it. */
    public final File keep(File home, String when, String words, String format, Picture picture) throws IOException {
        File dir = free(home, when);
        File said = new File(dir, "metadata.json"), seen = new File(dir, "FadCam_MiniApps_QRScanner_" + when + ".jpg");
        try {
            try (OutputStream o = open(said)) { o.write(CodeWords.kept(words, format, when).getBytes(StandardCharsets.UTF_8)); }
            try (OutputStream o = open(seen)) {
                if (!picture.to(o)) throw new IOException("the picture was not written");
            }
            return dir;
        } catch (IOException | RuntimeException e) {
            said.delete();
            seen.delete();
            dir.delete();
            throw e;
        }
    }

    /** Its time, or its time with _2, _3 when a scan of the same second is there. */
    private static File free(File home, String when) throws IOException {
        if (!home.isDirectory() && !home.mkdirs() && !home.isDirectory()) throw new IOException("no folder for scans");
        for (int i = 1; i <= MOST; i++) {
            File dir = new File(home, i == 1 ? when : when + "_" + i);
            if (dir.mkdir()) return dir;            // made by us alone, so nobody else writes in it
            if (!dir.exists()) break;               // not taken: it cannot be made
        }
        throw new IOException("no folder for this scan");
    }

    /** A test makes this one fail. */
    protected OutputStream open(File f) throws IOException { return new FileOutputStream(f); }
}
