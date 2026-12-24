package com.fadcam.forensics.data.local;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteDatabaseCorruptException;
import android.system.Os;
import android.system.OsConstants;

import androidx.sqlite.db.SupportSQLiteDatabase;

import com.fadcam.FLog;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * Nobody's moments may ever be lost. Before Detect's store is opened: one of another version (older or newer), or a damaged one,
 * is never altered or emptied. A new one is made beside it, every line is carried over and counted, and only then do the two
 * change places. The old file stays, under a name that says what it was. Killed at any instant, the next opening goes on from there.
 *
 * <p>The files beside {@code digital_forensics.db}: {@code .new} is being made, {@code .ready} is complete, {@code .v3} was the
 * store of version 3, {@code .damaged-…} a damaged one, {@code .day} yesterday's copy of a sound store.
 */
final class StoreMove {
    /**
     * The builds already on phones empty a store whose number is not theirs, so the number stays 5: raise it, and an older build
     * put back on top loses everything. New needs get a table or file of their own.
     */
    static final int VERSION = 5;
    private static final long DAY_MS = 24 * 3_600_000L;
    private static final String[] TABLES = {"media_asset", "ai_event", "ai_event_snapshot", "integrity_link_log", "sync_queue"};
    private static final Map<String, String> IF_ABSENT = new HashMap<>();
    static {
        // What a moment of an older version did not say yet. "s" is the old line, "o" the old store.
        String seen = "COALESCE((SELECT m.first_seen_at FROM o.media_asset m WHERE m.media_uid = s.media_uid), 0) + s.start_ms";
        IF_ABSENT.put("class_name", "LOWER(COALESCE(s.event_type, 'object'))");
        IF_ABSENT.put("detected_at_epoch_ms", seen);
        IF_ABSENT.put("status", "'CLOSED'");
        IF_ABSENT.put("first_seen_epoch_ms", seen);
        IF_ABSENT.put("last_seen_epoch_ms", seen + " + MAX(0, s.end_ms - s.start_ms)");
        IF_ABSENT.put("sample_count", "1");
        IF_ABSENT.put("peak_confidence", "s.confidence");
    }

    /** Tests end the app here. */
    static volatile IntConsumer atStep;

    private final File db, fresh, ready, day;
    /** Opens a file with this version's empty tables in it, for writing. */
    private final Function<File, SupportSQLiteDatabase> blank;

    StoreMove(File db, Function<File, SupportSQLiteDatabase> blank) {
        this.db = db;
        this.blank = blank;
        fresh = beside(".new");
        ready = beside(".ready");
        day = beside(".day");
    }

    private File beside(String end) { return new File(db.getPath() + end); }

    /** Set when a store was found damaged while in use: it is made again at the next opening. */
    File damagedNote() { return beside(".is-damaged"); }

    /** Call before the store is opened, with nobody else in it. {@code again}: it has the right number but could not be opened. */
    void prepare(boolean again) throws IOException {
        if (ready.exists() && !db.exists()) {            // killed while the two changed places
            setSideFilesAside();
            swapIn();
        }
        delete(fresh);
        delete(ready);
        if (!db.exists()) {
            if (day.exists()) {
                FLog.w("DetectStore", "The store is gone; the last day's copy takes its place");
                copy(day, fresh);
                if (!fresh.renameTo(ready)) throw new IOException("not renamed");
                setSideFilesAside();
                swapIn();
            } else {
                return;                                   // a first start
            }
        }
        int version;
        boolean damaged = damagedNote().exists();
        try {
            version = look(!damaged && !again && dayIsOver());
        } catch (SQLiteDatabaseCorruptException e) {
            FLog.w("DetectStore", "The store is damaged; what can be read is carried over", e);
            damaged = true;
            version = -1;
        }
        if (!damaged && !again && (version == 0 || version == VERSION)) return;
        remake(version, damaged);
    }

    /** The store's number; 0 for one without tables. Also folds its write-ahead file in, and copies it for the day when asked. */
    private int look(boolean copyIt) throws IOException {
        int version;
        try (SQLiteDatabase d = SQLiteDatabase.openDatabase(db.getPath(), null,
                SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS, broken -> { })) {
            version = d.getVersion();
            long tables = one(d, "SELECT COUNT(*) FROM sqlite_master WHERE name = 'media_asset'");
            if (tables == 0) return 0;
            if (version == 0) version = -1;               // lines without a number: not a first start
            if (version == VERSION && !copyIt) return version;
            if (copyIt) {
                try (Cursor c = d.rawQuery("PRAGMA quick_check(1)", null)) {
                    if (!c.moveToFirst() || !"ok".equals(c.getString(0))) throw new SQLiteDatabaseCorruptException("quick_check");
                }
            }
            try (Cursor c = d.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null)) {
                c.moveToFirst();
            }
        }
        if (copyIt && version == VERSION) {
            File half = beside(".day-new");
            try {
                copy(db, half);
                if (!half.renameTo(day)) throw new IOException("not renamed");
            } catch (IOException e) {                     // a full phone: the copy we have stays
                delete(half);
                FLog.w("DetectStore", "No copy for today", e);
            }
        }
        return version;
    }

    private boolean dayIsOver() {
        long age = System.currentTimeMillis() - day.lastModified();
        return !day.exists() || age > DAY_MS || age < 0;
    }

    private void remake(int version, boolean damaged) throws IOException {
        String kept = damaged ? ".damaged-" + System.currentTimeMillis() : ".v" + version;
        if (beside(kept).exists()) kept += "-" + System.currentTimeMillis();
        step(1);
        Map<String, Long> lines = new LinkedHashMap<>();
        SupportSQLiteDatabase to = blank.apply(fresh);
        try {
            step(2);
            to.execSQL("PRAGMA foreign_keys = OFF");
            carryOver(to, db, damaged, lines);
            if (damaged && day.exists()) carryOver(to, day, true, lines);     // what the damage took
            to.execSQL("PRAGMA user_version = " + VERSION);
        } finally {
            to.close();
        }
        sync(fresh);
        if (!fresh.renameTo(ready)) throw new IOException("not renamed");
        sync(db.getParentFile());
        step(4);
        if (!db.renameTo(beside(kept))) throw new IOException("not renamed");
        step(5);
        setSideFilesAside();
        step(6);
        swapIn();
        damagedNote().delete();
        delete(fresh);                                    // its side files
        step(7);
        FLog.i("DetectStore", "Made again from " + kept + ": " + lines);
    }

    /** Every line of {@code from}, those already there left alone. */
    private void carryOver(SupportSQLiteDatabase to, File from, boolean damaged, Map<String, Long> lines) throws IOException {
        try {
            to.execSQL("ATTACH DATABASE ? AS o", new Object[]{from.getPath()});
            one(to, "SELECT COUNT(*) FROM o.sqlite_master");
        } catch (RuntimeException e) {
            if (!damaged) throw e;
            FLog.w("DetectStore", "Nothing can be read of " + from.getName(), e);
            detach(to);
            return;
        }
        try {
            for (String table : TABLES) {
                String copy = copying(to, table);
                if (copy == null) continue;
                try {
                    to.beginTransaction();
                    try {
                        to.execSQL(copy);
                        step(3);
                        to.setTransactionSuccessful();
                    } finally {
                        to.endTransaction();
                    }
                } catch (RuntimeException e) {
                    if (!damaged) throw e;
                    lineByLine(to, table, copy);
                }
                long now = one(to, "SELECT COUNT(*) FROM main." + table);
                lines.put(table, now);
                if (!damaged && now != one(to, "SELECT COUNT(*) FROM o." + table)) {
                    throw new IOException(table + ": " + now + " lines carried over, not all");     // the old store stays as it is
                }
            }
        } finally {
            detach(to);
        }
    }

    private static void detach(SupportSQLiteDatabase d) {
        try {
            d.execSQL("DETACH DATABASE o");
        } catch (RuntimeException ignored) {
            // it was never attached
        }
    }

    /** Around the damage: one line at a time from the front, then from the back. */
    private static void lineByLine(SupportSQLiteDatabase to, String table, String copy) {
        int kept = 0;
        for (String way : new String[]{"ASC", "DESC"}) {
            try (Cursor c = to.query("SELECT rowid FROM o." + table + " NOT INDEXED ORDER BY rowid " + way)) {
                while (c.moveToNext()) {
                    to.execSQL(copy + " WHERE s.rowid = ?", new Object[]{c.getLong(0)});
                    kept++;
                }
                break;
            } catch (RuntimeException e) {
                FLog.w("DetectStore", table + ": damaged after " + kept + " lines (" + way + ")");
            }
        }
    }

    /** The statement that carries one table over, or null when the old store has none. */
    private static String copying(SupportSQLiteDatabase d, String table) {
        List<String> old = new ArrayList<>();
        try (Cursor c = d.query("PRAGMA o.table_info(" + table + ")")) {
            while (c.moveToNext()) old.add(c.getString(1));
        }
        if (old.isEmpty()) return null;
        StringBuilder names = new StringBuilder(), values = new StringBuilder();
        try (Cursor c = d.query("PRAGMA main.table_info(" + table + ")")) {
            while (c.moveToNext()) {
                String name = c.getString(1), type = c.getString(2);
                boolean must = c.getInt(3) != 0;
                String empty = must ? ("TEXT".equals(type) ? "''" : "0") : "NULL";
                String value = old.contains(name) ? "s." + name
                        : "ai_event".equals(table) && IF_ABSENT.containsKey(name) ? IF_ABSENT.get(name) : empty;
                if (must) value = "COALESCE(" + value + ", " + empty + ")";
                names.append(names.length() == 0 ? "" : ", ").append(name);
                values.append(values.length() == 0 ? "" : ", ").append(value);
            }
        }
        return "INSERT OR IGNORE INTO main." + table + " (" + names + ") SELECT " + values + " FROM o." + table + " s";
    }

    private void swapIn() throws IOException {
        if (!ready.renameTo(db)) throw new IOException("not renamed");
        sync(db.getParentFile());
    }

    /** The old store's own side files must never be read as the new one's. */
    private void setSideFilesAside() throws IOException {
        for (String end : new String[]{"-wal", "-shm", "-journal"}) {
            File f = beside(end);
            if (!f.exists()) continue;
            if (f.length() == 0 || "-shm".equals(end)) f.delete();
            else if (!f.renameTo(beside(".left" + end))) throw new IOException("not renamed");
        }
    }

    private static void delete(File f) {
        for (String end : new String[]{"", "-wal", "-shm", "-journal"}) new File(f.getPath() + end).delete();
    }

    private static long one(SQLiteDatabase d, String sql) {
        try (Cursor c = d.rawQuery(sql, null)) {
            return c.moveToFirst() ? c.getLong(0) : 0;
        }
    }

    private static long one(SupportSQLiteDatabase d, String sql) {
        try (Cursor c = d.query(sql)) {
            return c.moveToFirst() ? c.getLong(0) : 0;
        }
    }

    private static void copy(File from, File to) throws IOException {
        try (FileInputStream in = new FileInputStream(from); FileOutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            out.getFD().sync();
        }
    }

    /** On the disk itself, not only on its way there. */
    private static void sync(File f) {
        try {
            FileDescriptor d = Os.open(f.getPath(), OsConstants.O_RDONLY, 0);
            try {
                Os.fsync(d);
            } finally {
                Os.close(d);
            }
        } catch (Exception ignored) {
            // some file systems refuse this for a folder
        }
    }

    private static void step(int n) {
        IntConsumer t = atStep;
        if (t != null) t.accept(n);
    }
}
