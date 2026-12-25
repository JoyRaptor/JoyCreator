package cc.joycreator.quiet;

import java.io.File;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

/**
 * The store in which the face library's carrier (com.google.android.datatransport) kept its usage reports until they were
 * sent. Its name and nothing else is known here; the files beside it are the ones SQLite itself makes.
 */
final class StoredReports {
    /** SchemaManager.DB_NAME in transport-runtime 3.1.0. */
    static final String STORE = "com.google.android.datatransport.events";
    private static final String[] FILES = {"", "-journal", "-wal", "-shm"};
    /** So many starts of the app may try. */
    static final int TRIES = 3;

    private StoredReports() {}

    /**
     * @param left     tries left; 0 when the store is gone or was given up
     * @param remember keeps that number; told before anything is touched, so a start that dies counts too
     * @return the tries left now
     */
    static int clear(File folder, int left, Predicate<File> delete, IntConsumer remember) {
        if (left <= 0) return 0;
        remember.accept(--left);
        boolean gone = true;
        for (String end : FILES) {
            File f = new File(folder, STORE + end);
            if (f.exists() && !delete.test(f) && f.exists()) gone = false;
        }
        if (gone && left > 0) remember.accept(left = 0);
        return left;
    }
}
