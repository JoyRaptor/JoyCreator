package cc.joycreator.textlab;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The looks' moving pictures are named after what drew them, so a new look engine never finds the old ones and they
 * stayed for good (380 files, 22 MB for 43 looks, 12-22). A note beside them says which engine they are from; when it
 * is another one, they all go. No note yet = leave them (they may well be today's) and write one.
 */
final class OldLookPictures {

    static final String NOTE = "engine.txt";

    private OldLookPictures() {}

    /** Whether {@code dir}'s note says another engine, or nothing. Quick: one small file. */
    static boolean due(@NonNull File dir, @NonNull String engine) {
        return dir.isDirectory() && !engine.equals(note(dir));
    }

    /** Clear what another engine made and note this one. Returns how many pictures went. */
    static int clear(@NonNull File dir, @NonNull String engine) {
        String was = note(dir);
        int gone = 0;
        File[] all = dir.listFiles();
        if (all == null || engine.equals(was)) return 0;
        if (!was.isEmpty()) for (File f : all) if (f.isFile() && !f.getName().equals(NOTE) && f.delete()) gone++;
        try (FileOutputStream out = new FileOutputStream(new File(dir, NOTE))) {
            out.write(engine.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // asked again next time
        }
        return gone;
    }

    @NonNull
    private static String note(@NonNull File dir) {
        try (FileInputStream in = new FileInputStream(new File(dir, NOTE))) {
            byte[] b = new byte[64];
            int n = in.read(b);
            return n <= 0 ? "" : new String(b, 0, n, StandardCharsets.UTF_8).trim();
        } catch (IOException none) {
            return "";
        }
    }
}
