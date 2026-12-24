package com.fadcam.ui.faditor.oldfilm;

import androidx.annotation.NonNull;

import com.fadcam.media.OldTakeTimes;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/**
 * The copy of an old recording with its pictures put right (AUD-old). It is written under another name and gets its own only
 * when it is whole and right, so nothing ever plays half a film; stopped, out of room or killed, it leaves nothing that counts,
 * and what a kill leaves is swept away the next time. The recording is only ever read. Plain Java.
 */
public final class FixedCopy {
    private FixedCopy() { }

    public enum End { DONE, NO_ROOM, STOPPED, FAILED }

    public interface Film {
        /** In bytes; 0 or less when nobody knows. */
        long size() throws IOException;
        @NonNull InputStream open() throws IOException;
    }

    static final String HALF = ".mp4.half";
    private static final long SPARE = 64L << 20, OLD_MS = 10 * 60_000L;

    /** The copy, and the version of it the preview plays, need this much. */
    public static long needs(long size) { return size <= 0 ? SPARE : 2 * size + SPARE; }

    /**
     * @param room how much is free where {@code to} goes
     * @param go   false: somebody wants it stopped
     */
    @NonNull
    public static End make(@NonNull Film film, @NonNull File to, long room, @NonNull BooleanSupplier go, @NonNull IntConsumer percent) {
        File half = new File(to.getParentFile(), to.getName().replaceAll("\\.mp4$", "") + HALF);
        End end = End.FAILED;
        try {
            File folder = to.getParentFile();
            if (!folder.isDirectory() && !folder.mkdirs()) return End.FAILED;
            sweep(folder);
            long size = film.size();
            if (needs(size) > room) return end = End.NO_ROOM;
            long done = 0;
            int said = -1;
            try (InputStream in = film.open(); FileOutputStream out = new FileOutputStream(half)) {
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) {
                    if (!go.getAsBoolean()) return end = End.STOPPED;
                    out.write(b, 0, n);
                    done += n;
                    int now = size <= 0 ? -1 : (int) Math.min(100, done * 100 / size);
                    if (now != said) percent.accept(said = now);
                }
                out.getFD().sync();
            }
            if (size > 0 && done != size) return end;       // it was cut short on the way
            if (!OldTakeTimes.repair(half) || OldTakeTimes.look(half) != null) return end;
            if (!go.getAsBoolean()) return end = End.STOPPED;
            return end = half.renameTo(to) ? End.DONE : End.FAILED;
        } catch (IOException e) {
            File folder = to.getParentFile();
            return end = folder != null && folder.isDirectory() && folder.getUsableSpace() < SPARE / 8 ? End.NO_ROOM : End.FAILED;
        } finally {
            if (end != End.DONE) half.delete();
        }
    }

    /** What a killed app left. */
    static void sweep(@NonNull File folder) {
        File[] all = folder.listFiles((d, name) -> name.endsWith(HALF));
        if (all != null) for (File f : all) if (System.currentTimeMillis() - f.lastModified() > OLD_MS) f.delete();
    }
}
