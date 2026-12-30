package com.fadcam.joyfolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Writes a small file whole or not at all: beside it first, then in its place. When it does not fit (a full phone) the file
 * that was there stays, and the piece that was written is taken away, so it does not hold the last room there is.
 * Pure Java, tested off the phone ({@code run-spritelab-post.sh}, {@code run-avatar-share.sh}).
 */
public final class WholeFile {
    /** Opens the file to write to (a test gives one that runs out of room). */
    public interface Opener {
        OutputStream open(File f) throws IOException;
    }

    private WholeFile() { }

    public static void write(File f, byte[] bytes) throws IOException {
        write(f, bytes, FileOutputStream::new);
    }

    public static void write(File f, byte[] bytes, Opener opener) throws IOException {
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("no folder: " + dir);
        File tmp = new File(f.getPath() + ".tmp");
        boolean done = false;
        try {
            try (OutputStream out = opener.open(tmp)) {
                out.write(bytes);
                if (out instanceof FileOutputStream) ((FileOutputStream) out).getFD().sync();   // on the disk before it takes the old one's place
            }
            if (!tmp.renameTo(f)) {
                f.delete();
                if (!tmp.renameTo(f)) throw new IOException("not put in place: " + f);
            }
            done = true;
        } finally {
            if (!done) tmp.delete();
        }
    }
}
