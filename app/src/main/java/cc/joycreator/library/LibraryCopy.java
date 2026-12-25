package cc.joycreator.library;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * The project's own copy of a picked file, beside its cards: it goes wherever the project goes. Its name holds a mark of
 * its contents, so a file that changed on the website never changes a card that is already made. Copies are never thrown
 * away here: Undo, or another card, may still want the one that was replaced.
 */
public final class LibraryCopy {

    public static final String FOLDER = "library";

    private LibraryCopy() { }

    /** Keeps {@code body} in the cards' folder; returns the name a card calls it by. */
    @NonNull
    public static String put(@NonNull File slides, @NonNull String path, @NonNull String ending, @NonNull byte[] body) throws LibraryTrouble {
        String name = plain(path) + "-" + hex(digest().digest(body)) + "." + ending;
        File dir = new File(slides, FOLDER);
        File to = new File(dir, name), part = new File(dir, name + ".part");
        try {
            if (!holds(to, name)) {
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no folder");
                try (FileOutputStream o = new FileOutputStream(part)) {
                    o.write(body);
                    o.getFD().sync();
                }
                if (to.isFile() && !to.delete() || !part.renameTo(to)) throw new IOException("not kept");
            }
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw new LibraryTrouble(LibraryTrouble.Kind.NOT_SAVED);
        }
        return FOLDER + "/" + name;
    }

    /** Whether {@code f} is there and whole: its contents still match the mark in its name. */
    private static boolean holds(@NonNull File f, @NonNull String name) throws IOException {
        if (!f.isFile()) return false;
        MessageDigest d = digest();
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) != -1; ) d.update(buf, 0, n);
        }
        return name.contains("-" + hex(d.digest()) + ".");
    }

    /** The file's own name in letters every phone and computer can hold. */
    @NonNull
    private static String plain(@NonNull String path) {
        String n = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        int dot = n.lastIndexOf('.');
        if (dot >= 0) n = n.substring(0, dot);
        n = n.replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (n.length() > 40) n = n.substring(0, 40);
        return n.isEmpty() ? "item" : n;
    }

    @NonNull
    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);   // every Java has it
        }
    }

    @NonNull
    private static String hex(@NonNull byte[] d) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 6; i++) b.append(String.format(Locale.ROOT, "%02x", d[i]));
        return b.toString();
    }
}
