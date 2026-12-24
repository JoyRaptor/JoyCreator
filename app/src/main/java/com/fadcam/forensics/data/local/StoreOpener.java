package com.fadcam.forensics.data.local;

import android.content.Context;
import android.database.sqlite.SQLiteException;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;

import com.fadcam.FLog;

import java.io.IOException;

/** Opens Detect's store for Room, after {@link StoreMove} has seen to it that it can be. Never empties or deletes it. */
final class StoreOpener implements SupportSQLiteOpenHelper {
    private final Context context;
    private final String name;
    private final Callback room;
    private final StoreMove move;
    private SupportSQLiteOpenHelper open;
    private boolean ahead;

    StoreOpener(Configuration config) {
        context = config.context;
        name = config.name;
        room = config.callback;
        move = new StoreMove(context.getDatabasePath(name),
                file -> helper(file.getPath(), new Tables(room)).getWritableDatabase());
    }

    private SupportSQLiteOpenHelper helper(String file, Callback with) {
        return new FrameworkSQLiteOpenHelperFactory().create(Configuration.builder(context).name(file).callback(with).build());
    }

    private synchronized SupportSQLiteOpenHelper ready() {
        if (open == null) {
            prepare(false);
            open = store();
            try {
                open.getWritableDatabase();
            } catch (IllegalStateException e) {          // Room does not know its shape: carried over into one it knows
                FLog.w("DetectStore", "Another build's store", e);
                close();
                prepare(true);
                open = store();
            } catch (RuntimeException e) {               // a full phone, say: the next call tries again
                close();
                throw e;
            }
        }
        return open;
    }

    private void prepare(boolean again) {
        try {
            move.prepare(again);
        } catch (IOException e) {
            throw new SQLiteException("Detect's store could not be carried over now: " + e.getMessage());
        }
    }

    private SupportSQLiteOpenHelper store() {
        SupportSQLiteOpenHelper h = helper(name, new Quiet());
        h.setWriteAheadLoggingEnabled(ahead);
        return h;
    }

    @Nullable
    @Override
    public String getDatabaseName() { return name; }

    @Override
    public synchronized void setWriteAheadLoggingEnabled(boolean enabled) {
        ahead = enabled;
        if (open != null) open.setWriteAheadLoggingEnabled(enabled);
    }

    @NonNull
    @Override
    public SupportSQLiteDatabase getWritableDatabase() { return ready().getWritableDatabase(); }

    @NonNull
    @Override
    public SupportSQLiteDatabase getReadableDatabase() { return ready().getReadableDatabase(); }

    @Override
    public synchronized void close() {
        if (open != null) open.close();
        open = null;
    }

    /** Room's own, except that a damaged store is noted, not deleted. */
    private final class Quiet extends Callback {
        Quiet() { super(room.version); }

        @Override public void onConfigure(@NonNull SupportSQLiteDatabase d) { room.onConfigure(d); }
        @Override public void onCreate(@NonNull SupportSQLiteDatabase d) { room.onCreate(d); }
        @Override public void onUpgrade(@NonNull SupportSQLiteDatabase d, int from, int to) { room.onUpgrade(d, from, to); }
        @Override public void onDowngrade(@NonNull SupportSQLiteDatabase d, int from, int to) { room.onDowngrade(d, from, to); }
        @Override public void onOpen(@NonNull SupportSQLiteDatabase d) { room.onOpen(d); }

        @Override
        public void onCorruption(@NonNull SupportSQLiteDatabase d) {
            FLog.w("DetectStore", "The store is damaged; it is made again at the next start");
            try {
                move.damagedNote().createNewFile();
            } catch (IOException e) {
                FLog.w("DetectStore", "Not noted", e);
            }
        }
    }

    /** This version's empty tables, and nothing else. */
    private static final class Tables extends Callback {
        private final Callback room;

        Tables(Callback room) {
            super(room.version);
            this.room = room;
        }

        @Override public void onCreate(@NonNull SupportSQLiteDatabase d) { room.onCreate(d); }
        @Override public void onUpgrade(@NonNull SupportSQLiteDatabase d, int from, int to) { }
        @Override public void onCorruption(@NonNull SupportSQLiteDatabase d) { }
    }
}
