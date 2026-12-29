package cc.joycreator.library;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Remembers the person's one address. It may hold a token, so it is a file of its own in the folder Android never backs
 * up or carries to a new phone, and not among the app's settings, which can be saved to a file and shared.
 */
final class LibraryMemory {

    private static final String FILE = "online-library.txt";

    private LibraryMemory() { }

    @NonNull
    private static File file(@NonNull Context c) { return new File(c.getApplicationContext().getNoBackupFilesDir(), FILE); }

    @Nullable
    static LibraryAddress address(@NonNull Context c) {
        File f = file(c);
        if (!f.isFile()) return null;
        byte[] b = new byte[(int) Math.min(f.length(), 8192)];
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
            in.readFully(b);
            return LibraryAddress.read(new String(b, StandardCharsets.UTF_8));
        } catch (IOException | LibraryTrouble e) {
            return null;   // it is asked for again
        }
    }

    /** False when it couldn't be kept: it then works until the sheet closes. */
    static boolean keep(@NonNull Context c, @NonNull LibraryAddress a) {
        try (FileOutputStream o = new FileOutputStream(file(c))) {
            o.write(a.whole().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    static void forget(@NonNull Context c) {
        //noinspection ResultOfMethodCallIgnored
        file(c).delete();
    }
}
